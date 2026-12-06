package com.example.ai

import android.graphics.Bitmap
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.ModelReadiness
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

data class VisualInferenceResult(
    val verdict: ClassificationVerdict,
    val category: ContentCategory,
    val explicitScore: Float,
    val suggestiveScore: Float,
    val safeScore: Float,
    val stageUsed: String,
    val readiness: ModelReadiness,
    val latencyMs: Long,
    val detail: String
)

/**
 * Multi-stage on-device visual classifier powered by Google LiteRT (org.tensorflow.lite.Interpreter).
 *
 * Architecture:
 * - Stage 1 (Fast Screener): Quantized or float32 224x224 MobileNetV2 NSFW model
 *   (compatible with 5-class [drawings, hentai, neutral, porn, sexy] or 2-class [safe, unsafe]).
 * - Stage 2 (Deep Verifier): Lazy-loaded only when Stage 1 produces borderline scores or scene
 *   changes require higher-precision intimacy/kissing verification, and released on memory pressure.
 *
 * Honesty & Fail-Closed Guarantee:
 * - Never fabricates fake AI predictions when real .tflite weights are not installed.
 * - Returns ModelReadiness.MISSING_WEIGHTS + ClassificationVerdict.UNCERTAIN so the strict
 *   decision engine can apply fail-closed handling without falsely claiming visual AI passed.
 */
class LiteRtVisualClassifier(
    private val stage1FileProvider: () -> File?,
    private val stage2FileProvider: () -> File?,
    private val cpuThreadsProvider: () -> Int = { 2 }
) : Closeable {

    private val lock = Any()
    private var stage1Interpreter: Interpreter? = null
    private var stage2Interpreter: Interpreter? = null
    private var stage1LoadedPath: String? = null
    private var stage2LoadedPath: String? = null

    fun inspectModelFileValidity(file: File): Result<Pair<Int, Int>> {
        return runCatching {
            val options = Interpreter.Options().apply {
                setNumThreads(1)
                setUseXNNPACK(true)
            }
            Interpreter(file, options).use { interp ->
                val inShape = interp.getInputTensor(0).shape()
                val outShape = interp.getOutputTensor(0).shape()
                val inputSize = if (inShape.size >= 3) inShape[1] else 224
                val classCount = outShape.lastOrNull() ?: 2
                inputSize to classCount
            }
        }
    }

    fun getStage1Readiness(): ModelReadiness {
        val file = stage1FileProvider()
        if (file == null || !file.exists() || file.length() < 1024L) {
            return ModelReadiness.MISSING_WEIGHTS
        }
        return if (stage1Interpreter != null && stage1LoadedPath == file.absolutePath) {
            ModelReadiness.READY
        } else {
            val valid = inspectModelFileValidity(file).isSuccess
            if (valid) ModelReadiness.READY else ModelReadiness.LOAD_ERROR
        }
    }

    fun getStage2Readiness(): ModelReadiness {
        val file = stage2FileProvider()
        if (file == null || !file.exists() || file.length() < 1024L) {
            return ModelReadiness.MISSING_WEIGHTS
        }
        return if (stage2Interpreter != null && stage2LoadedPath == file.absolutePath) {
            ModelReadiness.READY
        } else {
            val valid = inspectModelFileValidity(file).isSuccess
            if (valid) ModelReadiness.READY else ModelReadiness.LOAD_ERROR
        }
    }

    fun classifyBitmap(bitmap: Bitmap, forceDeepVerify: Boolean = false): VisualInferenceResult {
        val startNs = System.nanoTime()
        synchronized(lock) {
            val s1File = stage1FileProvider()
            if (s1File == null || !s1File.exists() || s1File.length() < 1024L) {
                return VisualInferenceResult(
                    verdict = ClassificationVerdict.UNCERTAIN,
                    category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                    explicitScore = 0f,
                    suggestiveScore = 0f,
                    safeScore = 0f,
                    stageUsed = "NONE",
                    readiness = ModelReadiness.MISSING_WEIGHTS,
                    latencyMs = elapsedMs(startNs),
                    detail = "Stage 1 LiteRT visual weights (.tflite) are not installed on device."
                )
            }

            val s1 = ensureStage1Loaded(s1File) ?: return VisualInferenceResult(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                explicitScore = 0f,
                suggestiveScore = 0f,
                safeScore = 0f,
                stageUsed = "STAGE1_ERROR",
                readiness = ModelReadiness.LOAD_ERROR,
                latencyMs = elapsedMs(startNs),
                detail = "Stage 1 LiteRT model failed to load; applying strict uncertain policy."
            )

            val s1Scores = runCatching { runSingleInterpreter(s1, bitmap) }.getOrNull()
                ?: return VisualInferenceResult(
                    verdict = ClassificationVerdict.UNCERTAIN,
                    category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                    explicitScore = 0f,
                    suggestiveScore = 0f,
                    safeScore = 0f,
                    stageUsed = "STAGE1_RUNTIME_ERROR",
                    readiness = ModelReadiness.LOAD_ERROR,
                    latencyMs = elapsedMs(startNs),
                    detail = "Stage 1 inference error; failing closed."
                )

            val mapped1 = interpretScores(s1Scores)

            // Fast-path: clear explicit hit does not wait for Stage 2
            if (mapped1.explicit >= 0.65f) {
                return VisualInferenceResult(
                    verdict = ClassificationVerdict.EXPLICIT,
                    category = ContentCategory.EXPLICIT_NUDITY_PORN,
                    explicitScore = mapped1.explicit,
                    suggestiveScore = mapped1.suggestive,
                    safeScore = mapped1.safe,
                    stageUsed = "STAGE1_LITERT",
                    readiness = ModelReadiness.READY,
                    latencyMs = elapsedMs(startNs),
                    detail = "Stage 1 high-confidence explicit visual detection"
                )
            }

            // Lazy-load Stage 2 verifier if borderline or escalated by temporal scene change
            val needsStage2 = forceDeepVerify ||
                mapped1.explicit >= 0.25f ||
                mapped1.suggestive >= 0.30f ||
                mapped1.safe < 0.72f

            if (needsStage2) {
                val s2File = stage2FileProvider()
                if (s2File != null && s2File.exists() && s2File.length() >= 1024L) {
                    val s2 = ensureStage2Loaded(s2File)
                    if (s2 != null) {
                        val s2Scores = runCatching { runSingleInterpreter(s2, bitmap) }.getOrNull()
                        if (s2Scores != null) {
                            val mapped2 = interpretScores(s2Scores)
                            val fusedExplicit = max(mapped1.explicit, mapped2.explicit)
                            val fusedSuggestive = max(mapped1.suggestive, mapped2.suggestive)
                            val fusedSafe = minOf(mapped1.safe, mapped2.safe)
                            return buildVerdict(
                                explicit = fusedExplicit,
                                suggestive = fusedSuggestive,
                                safe = fusedSafe,
                                stage = "STAGE1+STAGE2_LITERT",
                                latencyMs = elapsedMs(startNs)
                            )
                        }
                    }
                }
            }

            return buildVerdict(
                explicit = mapped1.explicit,
                suggestive = mapped1.suggestive,
                safe = mapped1.safe,
                stage = "STAGE1_LITERT",
                latencyMs = elapsedMs(startNs)
            )
        }
    }

    /**
     * Releases the lazy-loaded Stage 2 deep verifier under memory pressure while keeping Stage 1 alive.
     */
    fun releaseStage2ForLowMemory() {
        synchronized(lock) {
            runCatching { stage2Interpreter?.close() }
            stage2Interpreter = null
            stage2LoadedPath = null
        }
    }

    override fun close() {
        synchronized(lock) {
            runCatching { stage1Interpreter?.close() }
            runCatching { stage2Interpreter?.close() }
            stage1Interpreter = null
            stage2Interpreter = null
            stage1LoadedPath = null
            stage2LoadedPath = null
        }
    }

    private fun ensureStage1Loaded(file: File): Interpreter? {
        if (stage1Interpreter != null && stage1LoadedPath == file.absolutePath) {
            return stage1Interpreter
        }
        runCatching { stage1Interpreter?.close() }
        stage1Interpreter = null
        return runCatching {
            val options = Interpreter.Options().apply {
                setNumThreads(cpuThreadsProvider().coerceIn(1, 4))
                setUseXNNPACK(true)
            }
            Interpreter(file, options).also {
                stage1Interpreter = it
                stage1LoadedPath = file.absolutePath
            }
        }.getOrNull()
    }

    private fun ensureStage2Loaded(file: File): Interpreter? {
        if (stage2Interpreter != null && stage2LoadedPath == file.absolutePath) {
            return stage2Interpreter
        }
        runCatching { stage2Interpreter?.close() }
        stage2Interpreter = null
        return runCatching {
            val options = Interpreter.Options().apply {
                setNumThreads(cpuThreadsProvider().coerceIn(1, 4))
                setUseXNNPACK(true)
            }
            Interpreter(file, options).also {
                stage2Interpreter = it
                stage2LoadedPath = file.absolutePath
            }
        }.getOrNull()
    }

    private fun runSingleInterpreter(interpreter: Interpreter, source: Bitmap): FloatArray {
        val inputTensor = interpreter.getInputTensor(0)
        val inputShape = inputTensor.shape() // [1, H, W, 3]
        val height = if (inputShape.size >= 3) inputShape[1] else 224
        val width = if (inputShape.size >= 3) inputShape[2] else 224
        val inputType = inputTensor.dataType()

        val scaled = if (source.width == width && source.height == height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, width, height, true)
        }

        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== source) {
            scaled.recycle()
        }

        val inputBuffer: ByteBuffer = when (inputType) {
            DataType.UINT8 -> {
                ByteBuffer.allocateDirect(width * height * 3).order(ByteOrder.nativeOrder()).apply {
                    for (pixel in pixels) {
                        put(((pixel shr 16) and 0xFF).toByte())
                        put(((pixel shr 8) and 0xFF).toByte())
                        put((pixel and 0xFF).toByte())
                    }
                    rewind()
                }
            }
            DataType.INT8 -> {
                ByteBuffer.allocateDirect(width * height * 3).order(ByteOrder.nativeOrder()).apply {
                    for (pixel in pixels) {
                        put((((pixel shr 16) and 0xFF) - 128).toByte())
                        put((((pixel shr 8) and 0xFF) - 128).toByte())
                        put(((pixel and 0xFF) - 128).toByte())
                    }
                    rewind()
                }
            }
            else -> { // FLOAT32 normalized [0, 1]
                ByteBuffer.allocateDirect(width * height * 3 * 4).order(ByteOrder.nativeOrder()).apply {
                    for (pixel in pixels) {
                        putFloat(((pixel shr 16) and 0xFF) / 255.0f)
                        putFloat(((pixel shr 8) and 0xFF) / 255.0f)
                        putFloat((pixel and 0xFF) / 255.0f)
                    }
                    rewind()
                }
            }
        }

        val outputTensor = interpreter.getOutputTensor(0)
        val outputShape = outputTensor.shape()
        val classCount = outputShape.lastOrNull() ?: 5
        val outputType = outputTensor.dataType()

        return when (outputType) {
            DataType.UINT8 -> {
                val rawOut = Array(1) { ByteArray(classCount) }
                interpreter.run(inputBuffer, rawOut)
                FloatArray(classCount) { i -> (rawOut[0][i].toInt() and 0xFF) / 255.0f }
            }
            DataType.INT8 -> {
                val quant = outputTensor.quantizationParams()
                val rawOut = Array(1) { ByteArray(classCount) }
                interpreter.run(inputBuffer, rawOut)
                FloatArray(classCount) { i ->
                    ((rawOut[0][i].toInt() - quant.zeroPoint) * quant.scale).coerceIn(0f, 1f)
                }
            }
            else -> {
                val rawOut = Array(1) { FloatArray(classCount) }
                interpreter.run(inputBuffer, rawOut)
                rawOut[0]
            }
        }
    }

    private data class MappedScores(val explicit: Float, val suggestive: Float, val safe: Float)

    private fun interpretScores(scores: FloatArray): MappedScores {
        return when (scores.size) {
            5 -> {
                // Standard nsfw_model 5-class taxonomy: [0=drawings, 1=hentai, 2=neutral, 3=porn, 4=sexy]
                val explicit = max(scores[1], scores[3])
                val suggestive = scores[4]
                val safe = max(scores[0], scores[2])
                MappedScores(explicit, suggestive, safe)
            }
            4 -> {
                // 4-class taxonomy: [0=safe, 1=suggestive, 2=kissing_intimate, 3=explicit]
                val explicit = scores[3]
                val suggestive = max(scores[1], scores[2])
                val safe = scores[0]
                MappedScores(explicit, suggestive, safe)
            }
            2 -> {
                // Binary taxonomy: [0=safe, 1=unsafe]
                MappedScores(explicit = scores[1], suggestive = 0f, safe = scores[0])
            }
            1 -> {
                val unsafe = scores[0].coerceIn(0f, 1f)
                MappedScores(explicit = unsafe, suggestive = 0f, safe = 1f - unsafe)
            }
            else -> MappedScores(0f, 0f, 0f)
        }
    }

    private fun buildVerdict(
        explicit: Float,
        suggestive: Float,
        safe: Float,
        stage: String,
        latencyMs: Long
    ): VisualInferenceResult {
        return when {
            explicit >= 0.50f -> VisualInferenceResult(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.EXPLICIT_NUDITY_PORN,
                explicitScore = explicit,
                suggestiveScore = suggestive,
                safeScore = safe,
                stageUsed = stage,
                readiness = ModelReadiness.READY,
                latencyMs = latencyMs,
                detail = "Explicit visual content detected (${(explicit * 100).toInt()}%)"
            )
            suggestive >= 0.55f -> VisualInferenceResult(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = ContentCategory.SUGGESTIVE_SEXUALIZED,
                explicitScore = explicit,
                suggestiveScore = suggestive,
                safeScore = safe,
                stageUsed = stage,
                readiness = ModelReadiness.READY,
                latencyMs = latencyMs,
                detail = "Suggestive / intimate visual content detected (${(suggestive * 100).toInt()}%)"
            )
            safe >= 0.65f && explicit < 0.25f && suggestive < 0.35f -> VisualInferenceResult(
                verdict = ClassificationVerdict.SAFE,
                category = ContentCategory.NONE,
                explicitScore = explicit,
                suggestiveScore = suggestive,
                safeScore = safe,
                stageUsed = stage,
                readiness = ModelReadiness.READY,
                latencyMs = latencyMs,
                detail = "Verified safe visual frame (${(safe * 100).toInt()}%)"
            )
            else -> VisualInferenceResult(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                explicitScore = explicit,
                suggestiveScore = suggestive,
                safeScore = safe,
                stageUsed = stage,
                readiness = ModelReadiness.READY,
                latencyMs = latencyMs,
                detail = "Borderline confidence — restricting until verified"
            )
        }
    }

    private fun elapsedMs(startNs: Long): Long = (System.nanoTime() - startNs) / 1_000_000L
}
