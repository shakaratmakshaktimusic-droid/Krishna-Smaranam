package com.example.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, strictly offline LiteRT 2.3.0 multi-stage visual scene classifier.
 *
 * Resource & Lifecycle Architecture:
 * - Single dedicated background thread executor (`SmaranamVisionML`) for ALL `CompiledModel`
 *   creation, inference, and disposal (never touches Android main thread).
 * - Copies bundled INT8/FP16 `.tflite` assets once into `context.noBackupFilesDir` via atomic
 *   `.tmp` rename so LiteRT mmaps weights from disk instead of holding duplicate copies in RAM.
 * - Pre-allocates reusable `TensorBuffer`s, scaled bitmaps, and pixel arrays once per loaded
 *   model (zero per-frame C++ native leaks, minimal GC churn).
 * - Sub-millisecond perceptual dHash static-frame skip and `FLAG_SECURE` blank-frame skip BEFORE
 *   invoking any neural network.
 * - Cascaded execution:
 *     Stage 1: `nsfw_explicit_int8.tflite` (224x224 UINT8) on cropped content viewport
 *              + optional 2x2 quadrant scan on thumbnail-grid apps (Google App, browsers) with
 *              immediate short-circuit if any tile hits high-confidence explicit (>= 0.86).
 *     Stage 2: `blaze_face_short_range.tflite` (128x128 FLOAT32) + [BlazeFaceDecoder] for
 *              lip-kissing & close romantic face proximity (only when strict romantic recognition
 *              is active and frame wasn't already hard-explicit).
 *     Stage 3: `scene_context_int8.tflite` (224x224 UINT8, ImageNet-1000) for religious/devotional
 *              artwork/architecture protection, suggestive apparel/bedroom scenes, and comic/anime
 *              domain recognition.
 * - Unloads models cleanly when idle or screen sleeps via [releaseIdleModels].
 */
class OnDeviceVisualClassifier(
    private val context: Context
) {
    private val mlExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "SmaranamVisionML").apply {
            priority = Thread.NORM_PRIORITY - 1
            isDaemon = true
        }
    }
    private val mlDispatcher = mlExecutor.asCoroutineDispatcher()

    private val _stats = MutableStateFlow(VisualRuntimeStats())
    val stats: StateFlow<VisualRuntimeStats> = _stats.asStateFlow()

    // Owned strictly by mlDispatcher thread
    private var nsfwRunner: Uint8ModelRunner? = null
    private var faceRunner: BlazeFaceModelRunner? = null
    private var sceneRunner: Uint8ModelRunner? = null

    private var lastFrameHash: Long = 0L
    private var hasLastFrameHash: Boolean = false
    private var lastFramePackage: String = ""
    private var lastInferenceElapsedMs: Long = 0L
    private var totalInferenceMs: Long = 0L
    private var analyzedCount: Long = 0L

    // Reusable scratch buffers on mlDispatcher thread (zero per-frame heap churn)
    private val bitmap224: Bitmap by lazy {
        Bitmap.createBitmap(224, 224, Bitmap.Config.ARGB_8888)
    }
    private val canvas224: Canvas by lazy { Canvas(bitmap224) }
    private val pixels224 = IntArray(224 * 224)
    private val rgbBytes224 = ByteArray(224 * 224 * 3)

    private val bitmap128: Bitmap by lazy {
        Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    }
    private val canvas128: Canvas by lazy { Canvas(bitmap128) }
    private val pixels128 = IntArray(128 * 128)
    private val rgbFloats128 = FloatArray(128 * 128 * 3)

    private val srcRect = Rect()
    private val dstRect224 = Rect(0, 0, 224, 224)
    private val dstRect128 = Rect(0, 0, 128, 128)

    /**
     * Analyzes an ARGB_8888 screen/video frame strictly on-device in RAM.
     * Note: This method does NOT recycle [sourceBitmap]; the caller owns and MUST recycle it
     * in a `finally` block immediately after this call returns.
     */
    suspend fun analyzeBitmap(
        sourceBitmap: Bitmap,
        packageName: String,
        includeQuadrants: Boolean,
        strictRomanticKissingEnabled: Boolean,
        bypassStaticSkip: Boolean = false
    ): VisualFrameAnalysisResult = withContext(mlDispatcher) {
        if (sourceBitmap.isRecycled || sourceBitmap.width < 32 || sourceBitmap.height < 32) {
            return@withContext VisualFrameAnalysisResult.Unavailable("Invalid frame dimensions")
        }

        val startMs = SystemClock.elapsedRealtime()
        try {
            // Crop out top 7% status bar & bottom 8% navigation bar to avoid system chrome bias
            val cropTop = (sourceBitmap.height * 0.07f).toInt().coerceIn(0, sourceBitmap.height / 4)
            val cropBottom = (sourceBitmap.height * 0.92f).toInt().coerceIn(cropTop + 16, sourceBitmap.height)
            val cropLeft = 0
            val cropRight = sourceBitmap.width

            // Scale full content viewport into reusable 224x224 ARGB buffer
            srcRect.set(cropLeft, cropTop, cropRight, cropBottom)
            canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, null)
            bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)

            // 1. Blank / FLAG_SECURE / Widevine DRM check (sub-ms)
            if (AdaptiveVisualScheduler.isBlankOrSecureFrame(pixels224, 224, 224)) {
                _stats.update { it.copy(framesSkippedSecure = it.framesSkippedSecure + 1) }
                return@withContext VisualFrameAnalysisResult.SkippedSecureOrBlank
            }

            // 2. Perceptual dHash static-screen skip (sub-ms)
            val currentHash = AdaptiveVisualScheduler.computeDHash64(pixels224, 224, 224)
            val samePkg = packageName == lastFramePackage
            if (!bypassStaticSkip &&
                samePkg &&
                AdaptiveVisualScheduler.isStaticFrame(lastFrameHash, currentHash, hasLastFrameHash)
            ) {
                _stats.update { it.copy(framesSkippedStatic = it.framesSkippedStatic + 1) }
                return@withContext VisualFrameAnalysisResult.SkippedStatic
            }
            lastFrameHash = currentHash
            hasLastFrameHash = true
            lastFramePackage = packageName

            // 3. Stage 1 — Primary INT8 explicit/nudity classifier on full content viewport
            val nsfw = ensureNsfwRunner()
                ?: return@withContext VisualFrameAnalysisResult.Unavailable("Explicit model unavailable")

            packRgbBytes224(pixels224, rgbBytes224)
            val fullNsfwOut = nsfw.infer(rgbBytes224)
            val explicitFull = if (fullNsfwOut.size >= 2) {
                (fullNsfwOut[1].toInt() and 0xFF) / 255f
            } else {
                0f
            }

            // 4. Optional Stage 1b — 2x2 quadrant scan on thumbnail-grid apps (Google App Images, browsers)
            var maxCropExplicit = 0f
            var quadrantScanned = false
            if (includeQuadrants && explicitFull < 0.84f) {
                quadrantScanned = true
                val midX = (cropLeft + cropRight) / 2
                val midY = (cropTop + cropBottom) / 2
                val quadCoords = arrayOf(
                    intArrayOf(cropLeft, cropTop, midX, midY),
                    intArrayOf(midX, cropTop, cropRight, midY),
                    intArrayOf(cropLeft, midY, midX, cropBottom),
                    intArrayOf(midX, midY, cropRight, cropBottom)
                )
                for (q in quadCoords) {
                    if (q[2] - q[0] < 24 || q[3] - q[1] < 24) continue
                    srcRect.set(q[0], q[1], q[2], q[3])
                    canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, null)
                    bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                    packRgbBytes224(pixels224, rgbBytes224)
                    val qOut = nsfw.infer(rgbBytes224)
                    val qProb = if (qOut.size >= 2) (qOut[1].toInt() and 0xFF) / 255f else 0f
                    if (qProb > maxCropExplicit) {
                        maxCropExplicit = qProb
                    }
                    // Short-circuit immediately on unmistakable explicit thumbnail!
                    if (maxCropExplicit >= 0.86f) break
                }
                // Restore full content pixels in rgbBytes224 if Stage 3 needs them
                srcRect.set(cropLeft, cropTop, cropRight, cropBottom)
                canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, null)
                bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                packRgbBytes224(pixels224, rgbBytes224)
            }

            val peakExplicit = max(explicitFull, maxCropExplicit)

            // 5. Stage 2 — BlazeFace 128x128 face & lip-kissing geometry
            // Run whenever strict romantic recognition is enabled and frame isn't already hard-block (>= 0.93)
            var faceInteractions = BlazeFaceDecoder.FaceInteractionScores()
            if (strictRomanticKissingEnabled && peakExplicit < 0.93f) {
                val face = ensureFaceRunner()
                if (face != null) {
                    srcRect.set(cropLeft, cropTop, cropRight, cropBottom)
                    canvas128.drawBitmap(sourceBitmap, srcRect, dstRect128, null)
                    bitmap128.getPixels(pixels128, 0, 128, 0, 0, 128, 128)
                    packNormalizedRgbFloats128(pixels128, rgbFloats128)
                    val (regressors, classificators) = face.infer(rgbFloats128)
                    val faces = BlazeFaceDecoder.decodeFaces(regressors, classificators)
                    faceInteractions = BlazeFaceDecoder.analyzeFaceInteractions(faces)
                }
            }

            // 6. Stage 3 — Scene Context EfficientNet-Lite0 INT8
            // Runs to verify religious/devotional protection, suggestive apparel/bedroom, and comic/anime domain.
            var religiousScore = 0f
            var suggestiveApparelScore = 0f
            var animeDomainScore = 0f
            var ordinaryNeutralScore = 0f

            val shouldRunSceneContext = peakExplicit >= 0.25f ||
                faceInteractions.kissingGeometryScore >= 0.35f ||
                faceInteractions.intimateProximityScore >= 0.45f ||
                strictRomanticKissingEnabled

            if (shouldRunSceneContext) {
                val scene = ensureSceneRunner()
                if (scene != null) {
                    val probs = scene.infer(rgbBytes224)
                    if (probs.size >= 1000) {
                        religiousScore = sumAndPeakClassGroup(probs, RELIGIOUS_DEVOTIONAL_INDICES)
                        suggestiveApparelScore = sumAndPeakClassGroup(probs, SUGGESTIVE_APPAREL_BEDROOM_INDICES)
                        animeDomainScore = sumAndPeakClassGroup(probs, ANIME_COMIC_INDICES)
                        ordinaryNeutralScore = sumAndPeakClassGroup(probs, ORDINARY_NEUTRAL_INDICES)
                    }
                }
            }

            val elapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            lastInferenceElapsedMs = SystemClock.elapsedRealtime()
            analyzedCount++
            totalInferenceMs += elapsed

            _stats.update {
                it.copy(
                    modelReady = true,
                    initError = null,
                    avgInferenceMs = totalInferenceMs / max(1L, analyzedCount),
                    framesAnalyzed = analyzedCount
                )
            }

            val scores = VisualClassScores(
                explicitNudityScore = explicitFull,
                maxCropExplicitScore = maxCropExplicit,
                kissingGeometryScore = faceInteractions.kissingGeometryScore,
                intimateProximityScore = faceInteractions.intimateProximityScore,
                suggestiveApparelScore = suggestiveApparelScore,
                animeDomainScore = animeDomainScore,
                religiousDevotionalScore = religiousScore,
                ordinaryNeutralScore = ordinaryNeutralScore,
                faceCount = faceInteractions.faceCount,
                hasLipContact = faceInteractions.hasLipContact
            )

            VisualFrameAnalysisResult.Analyzed(
                scores = scores,
                inferenceMs = elapsed,
                quadrantScanPerformed = quadrantScanned
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Visual frame inference error: ${t.message}")
            _stats.update { it.copy(initError = t.message ?: "Inference error") }
            VisualFrameAnalysisResult.Unavailable(t.message ?: "Inference error")
        }
    }

    fun recordBlockCategory(category: VisualCategory) {
        _stats.update {
            it.copy(
                lastVerdict = AiVerdict.UNSAFE,
                lastBlockCategory = category.displayLabel
            )
        }
    }

    fun recordPolicyOutcome(verdict: AiVerdict, blockCategory: VisualCategory? = null) {
        _stats.update { current ->
            current.copy(
                lastVerdict = verdict,
                uncertainFrames = if (verdict == AiVerdict.UNCERTAIN) current.uncertainFrames + 1 else current.uncertainFrames,
                lastBlockCategory = blockCategory?.displayLabel ?: current.lastBlockCategory
            )
        }
    }

    fun updateBurstServiceActive(active: Boolean) {
        _stats.update { it.copy(burstServiceActive = active) }
    }

    /**
     * Releases loaded LiteRT models and native TensorBuffers back to the OS when the screen
     * sleeps or visual protection has been idle, keeping idle RAM near zero.
     */
    suspend fun releaseIdleModels(force: Boolean = false) = withContext(mlDispatcher) {
        val now = SystemClock.elapsedRealtime()
        if (!force &&
            lastInferenceElapsedMs > 0L &&
            (now - lastInferenceElapsedMs) < AdaptiveVisualScheduler.IDLE_UNLOAD_MS
        ) {
            return@withContext
        }
        closeAllRunnersLocked()
        hasLastFrameHash = false
        lastFramePackage = ""
    }

    fun shutdown() {
        mlExecutor.execute {
            closeAllRunnersLocked()
        }
        mlExecutor.shutdown()
    }

    private fun closeAllRunnersLocked() {
        try {
            nsfwRunner?.close()
        } catch (_: Throwable) {
        }
        nsfwRunner = null

        try {
            faceRunner?.close()
        } catch (_: Throwable) {
        }
        faceRunner = null

        try {
            sceneRunner?.close()
        } catch (_: Throwable) {
        }
        sceneRunner = null
    }

    private fun ensureNsfwRunner(): Uint8ModelRunner? {
        nsfwRunner?.let { return it }
        return try {
            val file = stageModelAsset(context, ASSET_NSFW_EXPLICIT, MODEL_VERSION)
            val runner = Uint8ModelRunner(file.absolutePath, 224 * 224 * 3)
            nsfwRunner = runner
            _stats.update { it.copy(modelReady = true, initError = null) }
            runner
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load $ASSET_NSFW_EXPLICIT", t)
            _stats.update {
                it.copy(
                    modelReady = false,
                    initError = "Explicit visual model failed: ${t.message ?: "unavailable"}",
                    lastVerdict = AiVerdict.UNCERTAIN
                )
            }
            null
        }
    }

    private fun ensureFaceRunner(): BlazeFaceModelRunner? {
        faceRunner?.let { return it }
        return try {
            val file = stageModelAsset(context, ASSET_BLAZE_FACE, MODEL_VERSION)
            val runner = BlazeFaceModelRunner(file.absolutePath)
            faceRunner = runner
            _stats.update { current ->
                if (current.degradedReason?.contains("face", ignoreCase = true) == true) {
                    current.copy(degradedReason = null)
                } else {
                    current
                }
            }
            runner
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load $ASSET_BLAZE_FACE: ${t.message}")
            _stats.update { it.copy(degradedReason = "Kissing face model degraded (${t.message ?: "load failed"})") }
            null
        }
    }

    private fun ensureSceneRunner(): Uint8ModelRunner? {
        sceneRunner?.let { return it }
        return try {
            val file = stageModelAsset(context, ASSET_SCENE_CONTEXT, MODEL_VERSION)
            val runner = Uint8ModelRunner(file.absolutePath, 224 * 224 * 3)
            sceneRunner = runner
            _stats.update { current ->
                if (current.degradedReason?.contains("scene", ignoreCase = true) == true) {
                    current.copy(degradedReason = null)
                } else {
                    current
                }
            }
            runner
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load $ASSET_SCENE_CONTEXT: ${t.message}")
            _stats.update { it.copy(degradedReason = "Scene context model degraded (${t.message ?: "load failed"})") }
            null
        }
    }

    private fun packRgbBytes224(pixels: IntArray, outBytes: ByteArray) {
        var o = 0
        for (i in pixels.indices) {
            val px = pixels[i]
            outBytes[o++] = ((px ushr 16) and 0xFF).toByte()
            outBytes[o++] = ((px ushr 8) and 0xFF).toByte()
            outBytes[o++] = (px and 0xFF).toByte()
        }
    }

    private fun packNormalizedRgbFloats128(pixels: IntArray, outFloats: FloatArray) {
        var o = 0
        val inv = 1f / 127.5f
        for (i in pixels.indices) {
            val px = pixels[i]
            outFloats[o++] = (((px ushr 16) and 0xFF) - 127.5f) * inv
            outFloats[o++] = (((px ushr 8) and 0xFF) - 127.5f) * inv
            outFloats[o++] = ((px and 0xFF) - 127.5f) * inv
        }
    }

    private fun sumAndPeakClassGroup(quantizedProbs: ByteArray, indices: IntArray): Float {
        var sum = 0f
        var peak = 0f
        for (idx in indices) {
            if (idx in quantizedProbs.indices) {
                val p = (quantizedProbs[idx].toInt() and 0xFF) / 255f
                sum += p
                if (p > peak) peak = p
            }
        }
        return min(1f, max(peak, sum * 0.85f))
    }

    private class Uint8ModelRunner(
        modelPath: String,
        inputByteCount: Int
    ) : AutoCloseable {
        private val model: CompiledModel = CompiledModel.create(
            modelPath,
            CompiledModel.Options(Accelerator.CPU).apply {
                cpuOptions = CompiledModel.CpuOptions(numThreads = 2)
            },
            sharedEnvironment
        )
        private val inputs: List<TensorBuffer> = model.createInputBuffers()
        private val outputs: List<TensorBuffer> = model.createOutputBuffers()

        init {
            try {
                // Warm-up run once on background ML thread
                inputs[0].writeInt8(ByteArray(inputByteCount))
                model.run(inputs, outputs)
                outputs[0].readInt8()
            } catch (t: Throwable) {
                close()
                throw t
            }
        }

        fun infer(inputRgbBytes: ByteArray): ByteArray {
            inputs[0].writeInt8(inputRgbBytes)
            model.run(inputs, outputs)
            return outputs[0].readInt8()
        }

        override fun close() {
            (inputs + outputs).forEach { buf ->
                try {
                    buf.close()
                } catch (_: Throwable) {
                }
            }
            try {
                model.close()
            } catch (_: Throwable) {
            }
        }
    }

    private class BlazeFaceModelRunner(
        modelPath: String
    ) : AutoCloseable {
        private val model: CompiledModel = CompiledModel.create(
            modelPath,
            CompiledModel.Options(Accelerator.CPU).apply {
                cpuOptions = CompiledModel.CpuOptions(numThreads = 2)
            },
            sharedEnvironment
        )
        private val inputs: List<TensorBuffer> = model.createInputBuffers()
        private val outputs: List<TensorBuffer> = model.createOutputBuffers()
        private var regressorIndex: Int = 0
        private var classificatorIndex: Int = 1

        init {
            try {
                inputs[0].writeFloat(FloatArray(128 * 128 * 3))
                model.run(inputs, outputs)
                val out0 = outputs[0].readFloat()
                val out1 = outputs[1].readFloat()
                if (out0.size >= out1.size) {
                    regressorIndex = 0
                    classificatorIndex = 1
                } else {
                    regressorIndex = 1
                    classificatorIndex = 0
                }
            } catch (t: Throwable) {
                close()
                throw t
            }
        }

        fun infer(inputFloats: FloatArray): Pair<FloatArray, FloatArray> {
            inputs[0].writeFloat(inputFloats)
            model.run(inputs, outputs)
            val regressors = outputs[regressorIndex].readFloat()
            val classificators = outputs[classificatorIndex].readFloat()
            return regressors to classificators
        }

        override fun close() {
            (inputs + outputs).forEach { buf ->
                try {
                    buf.close()
                } catch (_: Throwable) {
                }
            }
            try {
                model.close()
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val TAG = "OnDeviceVisualML"
        private const val MODEL_VERSION = "v1"
        private const val ASSET_NSFW_EXPLICIT = "ml/nsfw_explicit_int8.tflite"
        private const val ASSET_BLAZE_FACE = "ml/blaze_face_short_range.tflite"
        private const val ASSET_SCENE_CONTEXT = "ml/scene_context_int8.tflite"

        private val sharedEnvironment: Environment by lazy { Environment.create() }

        // Verified ImageNet-1000 class indices from embedded labels_without_background.txt
        private val RELIGIOUS_DEVOTIONAL_INDICES = intArrayOf(
            406, // altar
            442, // bell cote
            470, // candle
            494, // chime
            497, // church
            538, // dome
            577, // gong
            663, // monastery
            668, // mosque
            682, // obelisk
            698, // palace
            741, // prayer rug
            832, // stupa
            863, // totem pole / carved deity sculpture
            873, // triumphal arch / temple gopuram
            887  // vestment
        )

        private val SUGGESTIVE_APPAREL_BEDROOM_INDICES = intArrayOf(
            445, // bikini
            459, // brassiere
            564, // four-poster bed
            638, // maillot
            639, // maillot tank suit
            655, // miniskirt
            697, // pajama
            750, // quilt
            775, // sarong
            831, // studio couch
            842  // swimming trunks
        )

        private val ANIME_COMIC_INDICES = intArrayOf(
            917, // comic book
            921  // book jacket / illustrated cover
        )

        private val ORDINARY_NEUTRAL_INDICES = intArrayOf(
            454, // bookshop
            526, // desk
            527, // desktop computer
            620, // laptop
            624, // library
            664, // monitor
            681  // notebook
        )

        /**
         * Verifies that a staged `.tflite` file exists, meets minimum FlatBuffer size, and carries
         * the mandatory `"TFL3"` FlatBuffer file identifier at byte offsets 4..7.
         */
        internal fun verifyTfliteFlatBufferHeader(file: File): Boolean {
            if (!file.isFile || file.length() < 16L) return false
            val header = ByteArray(8)
            val read = try {
                file.inputStream().use { it.read(header) }
            } catch (_: Throwable) {
                return false
            }
            if (read < 8) return false
            return header[4] == 'T'.code.toByte() &&
                header[5] == 'F'.code.toByte() &&
                header[6] == 'L'.code.toByte() &&
                header[7] == '3'.code.toByte()
        }

        private fun stageModelAsset(context: Context, assetPath: String, version: String): File {
            val safeFileName = assetPath.substringAfterLast('/')
            val targetDir = context.noBackupFilesDir
            val targetFile = File(targetDir, "$version-$safeFileName")
            if (verifyTfliteFlatBufferHeader(targetFile)) {
                return targetFile
            }
            // Delete corrupt or truncated staged copy before re-extracting
            if (targetFile.exists()) {
                runCatching { targetFile.delete() }
            }
            targetDir.listFiles()?.forEach { existing ->
                if (existing.name.endsWith("-$safeFileName") && existing != targetFile) {
                    existing.delete()
                }
            }
            val tmpFile = File("${targetFile.path}.tmp")
            context.assets.open(assetPath).use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (!verifyTfliteFlatBufferHeader(tmpFile)) {
                runCatching { tmpFile.delete() }
                throw IllegalStateException("Corrupt or invalid TFLite FlatBuffer header for $safeFileName")
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            if (!verifyTfliteFlatBufferHeader(targetFile)) {
                runCatching { targetFile.delete() }
                throw IllegalStateException("Staged model integrity check failed for $safeFileName")
            }
            return targetFile
        }
    }
}
