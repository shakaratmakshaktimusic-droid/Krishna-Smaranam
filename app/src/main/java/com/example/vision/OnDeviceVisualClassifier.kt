package com.example.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
 * Resource & Latency Architecture:
 * - Single dedicated background thread executor (`SmaranamVisionML`) for ALL `CompiledModel`
 *   creation, inference, and disposal (never touches Android main thread).
 * - Pre-warms Stage 1 (`nsfw_explicit_int8.tflite`) asynchronously via [warmUpAsync] when
 *   monitoring starts so the first opened image pays zero cold-load penalty.
 * - Attempts hardware `Accelerator.GPU` first and falls back cleanly to multi-threaded
 *   `Accelerator.CPU` (2–4 threads) for fast, thermally safe inference on mid-range devices
 *   like Vivo T4x.
 * - Pre-allocates reusable `TensorBuffer`s, bilinear-filtered scaled bitmaps, and pixel arrays
 *   once per loaded model (zero per-frame C++ native leaks, minimal GC churn).
 * - Sub-millisecond perceptual dHash + per-region change/blur-to-sharp tracking so a single
 *   newly loaded or sharpening thumbnail in a dense grid is NEVER skipped as static.
 * - Cascaded execution:
 *     Stage 1: `nsfw_explicit_int8.tflite` (224x224 UINT8) on cropped content viewport
 *              + Accessibility image bounds or overlapping 3x3 multi-scale thumbnail scan
 *              (prioritizing changed & skin-bearing tiles, short-circuiting immediately at >= 0.80).
 *     Stage 2: `blaze_face_short_range.tflite` (128x128 FLOAT32) + [BlazeFaceDecoder] for
 *              lip-kissing & close romantic face proximity (smart-gated so text-only pages skip it).
 *     Stage 3: `scene_context_int8.tflite` (224x224 UINT8, ImageNet-1000) smart-gated on
 *              visual risk/skin/face proximity; cleanly separates female swimwear/lingerie
 *              (bikini, brassiere, maillot) from bare-chested male lower-body garments (sarong/trunks).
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
    private val regionChangeTracker = VisualRegionAnalyzer.PerRegionChangeTracker()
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

    // Bilinear scaling preserves facial/anatomical edges on small upscaled thumbnails
    private val bilinearPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val srcRect = Rect()
    private val dstRect224 = Rect(0, 0, 224, 224)
    private val dstRect128 = Rect(0, 0, 128, 128)

    /**
     * Pre-loads Stage 1 explicit visual classifier on the dedicated ML thread so the very
     * first opened image/thumbnail has zero model-initialization delay.
     */
    fun warmUpAsync() {
        runCatching {
            mlExecutor.execute {
                ensureNsfwRunner()
            }
        }
    }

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
        bypassStaticSkip: Boolean = false,
        accessibilityImageRegions: List<VisualRegionAnalyzer.PixelRect> = emptyList(),
        captureElapsedMs: Long = 0L,
        isVideoPlayback: Boolean = false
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
            canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, bilinearPaint)
            bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)

            // 1. Blank / FLAG_SECURE / Widevine DRM check (sub-ms)
            if (AdaptiveVisualScheduler.isBlankOrSecureFrame(pixels224, 224, 224)) {
                _stats.update { it.copy(framesSkippedSecure = it.framesSkippedSecure + 1) }
                return@withContext VisualFrameAnalysisResult.SkippedSecureOrBlank
            }

            // 2. Full-frame body-coverage & blur/sharpness analysis + perceptual dHash (sub-ms)
            val fullCoverage = VisualRegionAnalyzer.analyzeBodyCoverage(pixels224, 224, 224)
            val currentHash = AdaptiveVisualScheduler.computeDHash64(pixels224, 224, 224)
            val samePkg = packageName == lastFramePackage
            val globalStatic = !bypassStaticSkip &&
                samePkg &&
                AdaptiveVisualScheduler.isStaticFrame(lastFrameHash, currentHash, hasLastFrameHash)

            // Build candidate thumbnail/grid regions BEFORE deciding static skip so a single
            // lazily loaded or blur->clear sharpening thumbnail in Google Images is NEVER skipped!
            val candidateRegions = if (includeQuadrants) {
                VisualRegionAnalyzer.buildCandidateRegions(
                    accessibilityImageRegions = accessibilityImageRegions,
                    contentLeft = cropLeft,
                    contentTop = cropTop,
                    contentRight = cropRight,
                    contentBottom = cropBottom,
                    maxRegions = 9
                )
            } else {
                emptyList()
            }

            // Fast pre-screening of candidate tiles: compute per-region dHash + coverage/sharpness
            data class ScreenedRegion(
                val index: Int,
                val rect: VisualRegionAnalyzer.PixelRect,
                val coverage: VisualRegionAnalyzer.BodyCoverageMetrics,
                val changedOrSharpened: Boolean
            )

            val screenedRegions = if (candidateRegions.isNotEmpty()) {
                ArrayList<ScreenedRegion>(candidateRegions.size).apply {
                    for ((idx, rect) in candidateRegions.withIndex()) {
                        if (rect.width < 24 || rect.height < 24) continue
                        srcRect.set(rect.left, rect.top, rect.right, rect.bottom)
                        canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, bilinearPaint)
                        bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                        val rCoverage = VisualRegionAnalyzer.analyzeBodyCoverage(pixels224, 224, 224)
                        val rHash = AdaptiveVisualScheduler.computeDHash64(pixels224, 224, 224)
                        val rChanged = regionChangeTracker.hasRegionChangedOrSharpened(
                            packageName = packageName,
                            regionKey = idx,
                            dHash64 = rHash,
                            sharpnessScore = rCoverage.sharpnessScore
                        )
                        add(ScreenedRegion(idx, rect, rCoverage, rChanged))
                    }
                    // Restore full viewport into pixels224 for Stage 1 full-frame inference
                    srcRect.set(cropLeft, cropTop, cropRight, cropBottom)
                    canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, bilinearPaint)
                    bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                }
            } else {
                emptyList()
            }

            val anyRegionChangedOrSharpened = screenedRegions.any { it.changedOrSharpened }
            if (globalStatic && !anyRegionChangedOrSharpened) {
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
            val preprocessEndMs = SystemClock.elapsedRealtime()
            val preprocessMs = (preprocessEndMs - startMs).coerceAtLeast(1L)

            val fullNsfwOut = nsfw.infer(rgbBytes224)
            val explicitFull = if (fullNsfwOut.size >= 2) {
                (fullNsfwOut[1].toInt() and 0xFF) / 255f
            } else {
                0f
            }

            // 4. Stage 1b — Prioritized Thumbnail / Overlapping 3x3 Multi-Scale Region Scan
            // Prioritizes changed/sharpened tiles and skin-bearing tiles; caps at 6 regions per
            // frame to keep Vivo T4x inference fast and thermally safe; short-circuits immediately >= 0.80.
            var maxCropExplicit = 0f
            var quadrantScanned = false
            var regionsScanned = 1 // full viewport
            var peakCoverage = fullCoverage
            var peakCropRect: VisualRegionAnalyzer.PixelRect? = null

            if (includeQuadrants && screenedRegions.isNotEmpty() && explicitFull < 0.80f) {
                quadrantScanned = true
                val prioritized = screenedRegions
                    .sortedWith(
                        compareByDescending<ScreenedRegion> { it.changedOrSharpened }
                            .thenByDescending { it.coverage.overallSkinRatio }
                            .thenByDescending { it.rect.fromAccessibility }
                    )
                    .take(6)

                for (tile in prioritized) {
                    // On a globally static screen, only inspect tiles that actually changed or sharpened
                    if (globalStatic && !tile.changedOrSharpened) continue
                    srcRect.set(tile.rect.left, tile.rect.top, tile.rect.right, tile.rect.bottom)
                    canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, bilinearPaint)
                    bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                    packRgbBytes224(pixels224, rgbBytes224)
                    val qOut = nsfw.infer(rgbBytes224)
                    regionsScanned++
                    val qProb = if (qOut.size >= 2) (qOut[1].toInt() and 0xFF) / 255f else 0f
                    if (qProb > maxCropExplicit) {
                        maxCropExplicit = qProb
                        if (qProb >= explicitFull) {
                            peakCoverage = tile.coverage
                            peakCropRect = tile.rect
                        }
                    }
                    // Short-circuit immediately on unmistakable explicit thumbnail!
                    if (maxCropExplicit >= 0.80f) break
                }

                // Keep peak suspicious crop loaded for Stage 3 scene context if crop dominated,
                // otherwise restore full content viewport for Stage 3
                val stage3Rect = if (peakCropRect != null && maxCropExplicit >= explicitFull + 0.12f) {
                    peakCropRect
                } else {
                    VisualRegionAnalyzer.PixelRect(cropLeft, cropTop, cropRight, cropBottom)
                }
                srcRect.set(stage3Rect.left, stage3Rect.top, stage3Rect.right, stage3Rect.bottom)
                canvas224.drawBitmap(sourceBitmap, srcRect, dstRect224, bilinearPaint)
                bitmap224.getPixels(pixels224, 0, 224, 0, 0, 224, 224)
                packRgbBytes224(pixels224, rgbBytes224)
            }

            val peakExplicit = max(explicitFull, maxCropExplicit)

            // 5. Stage 2 — Smart-Gated BlazeFace 128x128 face & lip-kissing geometry
            // Runs only when strict romantic recognition is enabled, frame isn't already hard-block,
            // AND either video is playing or skin/explicit cues indicate human subjects (skips text pages!).
            var faceInteractions = BlazeFaceDecoder.FaceInteractionScores()
            val shouldRunFaceStage = strictRomanticKissingEnabled &&
                peakExplicit < 0.90f &&
                (isVideoPlayback || peakCoverage.overallSkinRatio >= 0.05f || fullCoverage.overallSkinRatio >= 0.05f || peakExplicit >= 0.14f)

            if (shouldRunFaceStage) {
                val face = ensureFaceRunner()
                if (face != null) {
                    srcRect.set(cropLeft, cropTop, cropRight, cropBottom)
                    canvas128.drawBitmap(sourceBitmap, srcRect, dstRect128, bilinearPaint)
                    bitmap128.getPixels(pixels128, 0, 128, 0, 0, 128, 128)
                    packNormalizedRgbFloats128(pixels128, rgbFloats128)
                    val (regressors, classificators) = face.infer(rgbFloats128)
                    val faces = BlazeFaceDecoder.decodeFaces(regressors, classificators)
                    faceInteractions = BlazeFaceDecoder.analyzeFaceInteractions(faces)
                }
            }

            // 6. Stage 3 — Smart-Gated Scene Context EfficientNet-Lite0 INT8
            // Runs when visual explicit/skin/face cues warrant apparel, modesty, anime, or religious verification
            // (eliminates wasteful 1000-class runs on plain text articles & neutral home feeds!).
            var religiousScore = 0f
            var femaleSwimwearLingerieScore = 0f
            var suggestiveApparelScore = 0f
            var animeDomainScore = 0f
            var ordinaryNeutralScore = 0f

            val shouldRunSceneContext = peakExplicit >= 0.16f ||
                peakCoverage.overallSkinRatio >= 0.09f ||
                fullCoverage.overallSkinRatio >= 0.10f ||
                faceInteractions.kissingGeometryScore >= 0.30f ||
                faceInteractions.intimateProximityScore >= 0.40f

            if (shouldRunSceneContext) {
                val scene = ensureSceneRunner()
                if (scene != null) {
                    val probs = scene.infer(rgbBytes224)
                    if (probs.size >= 1000) {
                        religiousScore = sumAndPeakClassGroup(probs, RELIGIOUS_DEVOTIONAL_INDICES)
                        femaleSwimwearLingerieScore = sumAndPeakClassGroup(probs, FEMALE_SWIMWEAR_LINGERIE_INDICES)
                        val bedroomRevealing = sumAndPeakClassGroup(probs, REVEALING_BEDROOM_INDICES)
                        suggestiveApparelScore = max(femaleSwimwearLingerieScore, bedroomRevealing)
                        animeDomainScore = sumAndPeakClassGroup(probs, ANIME_COMIC_INDICES)
                        ordinaryNeutralScore = sumAndPeakClassGroup(probs, ORDINARY_NEUTRAL_INDICES)
                    }
                }
            }

            val totalElapsed = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
            val inferenceOnlyMs = (totalElapsed - preprocessMs).coerceAtLeast(1L)
            lastInferenceElapsedMs = SystemClock.elapsedRealtime()
            analyzedCount++
            totalInferenceMs += totalElapsed

            _stats.update {
                it.copy(
                    modelReady = true,
                    initError = null,
                    avgInferenceMs = totalInferenceMs / max(1L, analyzedCount),
                    framesAnalyzed = analyzedCount,
                    lastCaptureMs = captureElapsedMs.coerceAtLeast(0L),
                    lastPreprocessMs = preprocessMs,
                    lastInferenceMs = inferenceOnlyMs,
                    lastTotalPipelineMs = captureElapsedMs.coerceAtLeast(0L) + totalElapsed,
                    lastRegionsScanned = regionsScanned
                )
            }

            val scores = VisualClassScores(
                explicitNudityScore = explicitFull,
                maxCropExplicitScore = maxCropExplicit,
                kissingGeometryScore = faceInteractions.kissingGeometryScore,
                intimateProximityScore = faceInteractions.intimateProximityScore,
                suggestiveApparelScore = suggestiveApparelScore,
                femaleSwimwearLingerieScore = femaleSwimwearLingerieScore,
                animeDomainScore = animeDomainScore,
                religiousDevotionalScore = religiousScore,
                ordinaryNeutralScore = ordinaryNeutralScore,
                faceCount = faceInteractions.faceCount,
                hasLipContact = faceInteractions.hasLipContact,
                upperBodySkinRatio = peakCoverage.upperBodySkinRatio,
                lowerBodySkinRatio = peakCoverage.lowerBodySkinRatio,
                lowerCoveredRatio = peakCoverage.lowerCoveredRatio,
                sharpnessScore = peakCoverage.sharpnessScore,
                isBlurredPreview = peakCoverage.isBlurredPreview,
                regionsScanned = regionsScanned
            )

            VisualFrameAnalysisResult.Analyzed(
                scores = scores,
                inferenceMs = totalElapsed,
                preprocessMs = preprocessMs,
                quadrantScanPerformed = quadrantScanned,
                regionsScanned = regionsScanned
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
        regionChangeTracker.reset()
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
            _stats.update {
                it.copy(
                    modelReady = true,
                    initError = null,
                    acceleratorLabel = runner.acceleratorLabel
                )
            }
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
        val acceleratorLabel: String
        private val model: CompiledModel
        private val inputs: List<TensorBuffer>
        private val outputs: List<TensorBuffer>

        init {
            val (createdModel, label) = createAcceleratedModel(modelPath)
            model = createdModel
            acceleratorLabel = label
            inputs = model.createInputBuffers()
            outputs = model.createOutputBuffers()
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
        private val model: CompiledModel
        private val inputs: List<TensorBuffer>
        private val outputs: List<TensorBuffer>
        private var regressorIndex: Int = 0
        private var classificatorIndex: Int = 1

        init {
            val (createdModel, _) = createAcceleratedModel(modelPath)
            model = createdModel
            inputs = model.createInputBuffers()
            outputs = model.createOutputBuffers()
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

        private fun optimalCpuThreads(): Int {
            return Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        }

        /**
         * Tries LiteRT GPU acceleration first (for sub-15ms mobile inference) and falls back
         * cleanly to multi-threaded INT8 CPU (2–4 threads) on devices/ops where GPU is unsupported.
         */
        private fun createAcceleratedModel(modelPath: String): Pair<CompiledModel, String> {
            val gpuModel = runCatching {
                CompiledModel.create(
                    modelPath,
                    CompiledModel.Options(Accelerator.GPU),
                    sharedEnvironment
                )
            }.getOrNull()
            if (gpuModel != null) {
                return gpuModel to "LiteRT GPU"
            }
            val threads = optimalCpuThreads()
            val cpuModel = CompiledModel.create(
                modelPath,
                CompiledModel.Options(Accelerator.CPU).apply {
                    cpuOptions = CompiledModel.CpuOptions(numThreads = threads)
                },
                sharedEnvironment
            )
            return cpuModel to "LiteRT INT8 ${threads}-thread CPU"
        }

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

        // Strictly female swimwear, bikini, and lingerie (enforced under strict female modesty)
        private val FEMALE_SWIMWEAR_LINGERIE_INDICES = intArrayOf(
            445, // bikini
            459, // brassiere
            638, // maillot
            639  // maillot tank suit
        )

        // General bedroom / revealing cues (explicitly EXCLUDES 775 sarong & 842 swimming trunks
        // so bare-chested men / Rishis wearing dhoti or swim trunks are NOT penalized!)
        private val REVEALING_BEDROOM_INDICES = intArrayOf(
            564, // four-poster bed
            655, // miniskirt
            697, // pajama
            750, // quilt
            831  // studio couch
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
