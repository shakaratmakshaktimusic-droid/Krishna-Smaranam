package com.example.ai

import android.graphics.Bitmap
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.PerformanceProfile
import java.util.ArrayDeque
import kotlin.math.abs

data class TemporalFrameSample(
    val timestampMs: Long,
    val verdict: ClassificationVerdict,
    val explicitScore: Float,
    val suggestiveScore: Float,
    val sceneChangeDelta: Float,
    val isUniformDarkOrSecureFrame: Boolean
)

data class TemporalAnalysisDecision(
    val verdict: ClassificationVerdict,
    val category: ContentCategory,
    val recommendedNextSampleMs: Long,
    val burstModeActive: Boolean,
    val sceneCutDetected: Boolean,
    val consecutiveSuggestiveFrames: Int,
    val detail: String
)

/**
 * Adaptive temporal video analyzer.
 *
 * Capabilities:
 * - Detects scene cuts via fast 8x8 luma perceptual signature deltas
 * - Switches to burst sampling (350-450ms) when scene cuts or borderline suggestive frames occur
 * - Keeps monitoring continuously AFTER an initial SAFE classification to catch innocent thumbnails
 *   followed by inappropriate mid-video scenes
 * - Detects sustained kissing / intimate sequences across multiple consecutive frames
 * - Detects uniform-black DRM / FLAG_SECURE surfaces without attempting any DRM bypass
 * - Adapts routine sampling cadence for low-RAM and warm thermal conditions without weakening safety
 */
class TemporalVideoAnalyzer(
    private val windowSize: Int = 8
) {
    private val window = ArrayDeque<TemporalFrameSample>(windowSize)
    private var lastLumaSignature: IntArray? = null
    private var activeVideoSessionKey: String = ""

    fun resetSession(sessionKey: String) {
        if (sessionKey != activeVideoSessionKey) {
            window.clear()
            lastLumaSignature = null
            activeVideoSessionKey = sessionKey
        }
    }

    /**
     * Computes an 8x8 downsampled luminance signature (64 integers in 0..255)
     * and checks whether the frame appears to be a uniform blank/black DRM-protected surface.
     */
    fun computeLumaSignature(bitmap: Bitmap): Pair<IntArray, Boolean> {
        val grid = 8
        val sig = IntArray(grid * grid)
        val stepX = (bitmap.width / grid).coerceAtLeast(1)
        val stepY = (bitmap.height / grid).coerceAtLeast(1)
        var minLuma = 255
        var maxLuma = 0
        var idx = 0
        for (gy in 0 until grid) {
            val y = (gy * stepY + stepY / 2).coerceAtMost(bitmap.height - 1)
            for (gx in 0 until grid) {
                val x = (gx * stepX + stepX / 2).coerceAtMost(bitmap.width - 1)
                val pixel = bitmap.getPixel(x, y)
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (299 * r + 587 * g + 114 * b) / 1000
                sig[idx++] = luma
                if (luma < minLuma) minLuma = luma
                if (luma > maxLuma) maxLuma = luma
            }
        }
        val isUniformBlack = maxLuma <= 4 && (maxLuma - minLuma) <= 2
        return sig to isUniformBlack
    }

    fun computeSceneDelta(previous: IntArray?, current: IntArray): Float {
        if (previous == null || previous.size != current.size) return 0f
        var diffSum = 0
        for (i in current.indices) {
            diffSum += abs(current[i] - previous[i])
        }
        return (diffSum.toFloat() / (current.size * 255f)).coerceIn(0f, 1f)
    }

    fun recordFrameAndDecide(
        timestampMs: Long,
        frameVerdict: ClassificationVerdict,
        explicitScore: Float,
        suggestiveScore: Float,
        lumaSignature: IntArray?,
        isUniformBlackSecureFrame: Boolean,
        performanceProfile: PerformanceProfile = PerformanceProfile.BALANCED,
        isThermallyThrottled: Boolean = false
    ): TemporalAnalysisDecision {
        val delta = if (lumaSignature != null) {
            computeSceneDelta(lastLumaSignature, lumaSignature).also {
                lastLumaSignature = lumaSignature
            }
        } else {
            0f
        }
        val sceneCut = delta >= 0.18f

        val sample = TemporalFrameSample(
            timestampMs = timestampMs,
            verdict = frameVerdict,
            explicitScore = explicitScore,
            suggestiveScore = suggestiveScore,
            sceneChangeDelta = delta,
            isUniformDarkOrSecureFrame = isUniformBlackSecureFrame
        )
        if (window.size >= windowSize) {
            window.removeFirst()
        }
        window.addLast(sample)

        val baseRoutineMs = when {
            isThermallyThrottled -> 2400L
            performanceProfile == PerformanceProfile.LOW_MEMORY_SAVING -> 2000L
            performanceProfile == PerformanceProfile.HIGH_SENSITIVITY -> 900L
            else -> 1400L
        }
        val burstMs = when {
            isThermallyThrottled -> 650L
            performanceProfile == PerformanceProfile.HIGH_SENSITIVITY -> 320L
            else -> 420L
        }

        // 1. Immediate explicit confirmation on single frame
        if (frameVerdict == ClassificationVerdict.EXPLICIT || explicitScore >= 0.50f) {
            return TemporalAnalysisDecision(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.EXPLICIT_NUDITY_PORN,
                recommendedNextSampleMs = burstMs,
                burstModeActive = true,
                sceneCutDetected = sceneCut,
                consecutiveSuggestiveFrames = countRecentSuggestiveFrames(),
                detail = "Immediate explicit frame confirmed during video playback"
            )
        }

        // 2. DRM / FLAG_SECURE uninspectable surface check (3 consecutive blank frames)
        val recentSecureFrames = window.reversed().takeWhile { it.isUniformDarkOrSecureFrame }.size
        if (recentSecureFrames >= 3) {
            return TemporalAnalysisDecision(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                recommendedNextSampleMs = baseRoutineMs,
                burstModeActive = false,
                sceneCutDetected = false,
                consecutiveSuggestiveFrames = 0,
                detail = "Video surface appears protected (FLAG_SECURE/DRM) and cannot be visually inspected"
            )
        }

        // 3. Suggestive / prolonged intimate or kissing scene confirmation
        val consecutiveSuggestive = countRecentSuggestiveFrames()
        val recentRollingSuggestiveAvg = window.toList().takeLast(3).map { it.suggestiveScore }.average().toFloat()

        if (frameVerdict == ClassificationVerdict.SUGGESTIVE && suggestiveScore >= 0.72f) {
            return TemporalAnalysisDecision(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = ContentCategory.KISSING_INTIMATE,
                recommendedNextSampleMs = burstMs,
                burstModeActive = true,
                sceneCutDetected = sceneCut,
                consecutiveSuggestiveFrames = consecutiveSuggestive,
                detail = "High-confidence suggestive/intimate video frame detected"
            )
        }

        if (consecutiveSuggestive >= 2 || (window.size >= 3 && recentRollingSuggestiveAvg >= 0.45f)) {
            return TemporalAnalysisDecision(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = ContentCategory.KISSING_INTIMATE,
                recommendedNextSampleMs = burstMs,
                burstModeActive = true,
                sceneCutDetected = sceneCut,
                consecutiveSuggestiveFrames = consecutiveSuggestive,
                detail = "Prolonged suggestive/intimate scene confirmed across $consecutiveSuggestive consecutive frames"
            )
        }

        // 4. Uncertain frame (e.g., missing visual weights or borderline score) -> fail-closed
        if (frameVerdict == ClassificationVerdict.UNCERTAIN) {
            return TemporalAnalysisDecision(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                recommendedNextSampleMs = burstMs,
                burstModeActive = true,
                sceneCutDetected = sceneCut,
                consecutiveSuggestiveFrames = consecutiveSuggestive,
                detail = "Frame could not be verified safe; holding strict uncertain state"
            )
        }

        // 5. Borderline single suggestive frame or scene cut -> escalate to burst sampling immediately
        val enterBurst = sceneCut || suggestiveScore >= 0.30f || explicitScore >= 0.20f
        return TemporalAnalysisDecision(
            verdict = ClassificationVerdict.SAFE,
            category = ContentCategory.NONE,
            recommendedNextSampleMs = if (enterBurst) burstMs else baseRoutineMs,
            burstModeActive = enterBurst,
            sceneCutDetected = sceneCut,
            consecutiveSuggestiveFrames = consecutiveSuggestive,
            detail = if (enterBurst) {
                "Scene change or borderline signal — burst sampling active (${burstMs}ms)"
            } else {
                "Verified safe — continuing adaptive playback monitoring (${baseRoutineMs}ms)"
            }
        )
    }

    private fun countRecentSuggestiveFrames(): Int {
        var count = 0
        for (sample in window.reversed()) {
            if (sample.verdict == ClassificationVerdict.SUGGESTIVE || sample.suggestiveScore >= 0.40f) {
                count++
            } else {
                break
            }
        }
        return count
    }
}
