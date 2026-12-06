package com.example.vision

import androidx.compose.runtime.Immutable

enum class VisualVerdict { SAFE, UNSAFE, UNCERTAIN }

enum class VisualCategory(val displayLabel: String) {
    EXPLICIT_NUDITY("Explicit nudity or adult content"),
    SEXUALIZED_ANIME("Sexualized animation or anime"),
    KISSING_ROMANTIC("Kissing or romantic intimacy"),
    INTIMATE_SUGGESTIVE("Suggestive or intimate scene"),
    RELIGIOUS_DEVOTIONAL("Religious or devotional content"),
    UNCERTAIN_CONTENT("Unverified or inaccessible content"),
    ORDINARY_SAFE("Ordinary safe content")
}

data class VisualClassScores(
    val explicitNudityScore: Float = 0f,
    val maxCropExplicitScore: Float = 0f,
    val kissingGeometryScore: Float = 0f,
    val intimateProximityScore: Float = 0f,
    val suggestiveApparelScore: Float = 0f,
    val animeDomainScore: Float = 0f,
    val religiousDevotionalScore: Float = 0f,
    val ordinaryNeutralScore: Float = 0f,
    val faceCount: Int = 0,
    val hasLipContact: Boolean = false
) {
    val peakExplicitScore: Float
        get() = maxOf(explicitNudityScore, maxCropExplicitScore)
}

data class VisualAnalysisContext(
    val packageName: String,
    val contextSnippets: List<String> = emptyList(),
    val strictRomanticKissingEnabled: Boolean = true,
    val isVideoPlayback: Boolean = false,
    val hasExplicitTextCue: Boolean = false
)

sealed class VisualFrameAnalysisResult {
    data class Analyzed(
        val scores: VisualClassScores,
        val inferenceMs: Long,
        val quadrantScanPerformed: Boolean
    ) : VisualFrameAnalysisResult()

    data object SkippedStatic : VisualFrameAnalysisResult()
    data object SkippedSecureOrBlank : VisualFrameAnalysisResult()
    data class Unavailable(val reason: String) : VisualFrameAnalysisResult()
}

sealed class VisualDecision {
    abstract val verdict: VisualVerdict

    data class Allow(
        val reason: String,
        val religiousProtected: Boolean = false
    ) : VisualDecision() {
        override val verdict: VisualVerdict = VisualVerdict.SAFE
    }

    data class EscalateBorderlineBurst(
        val reason: String,
        val category: VisualCategory,
        val confidence: Float,
        val consecutiveHits: Int,
        val requiredHits: Int
    ) : VisualDecision() {
        override val verdict: VisualVerdict = VisualVerdict.UNCERTAIN
    }

    data class BlockImmediate(
        val reason: String,
        val notificationText: String,
        val category: VisualCategory,
        val confidence: Float,
        val zeroDelayExplicit: Boolean
    ) : VisualDecision() {
        override val verdict: VisualVerdict = VisualVerdict.UNSAFE
    }

    data class BlockUncertain(
        val reason: String,
        val notificationText: String = "Content could not be verified and was blocked by Smaranam."
    ) : VisualDecision() {
        override val verdict: VisualVerdict = VisualVerdict.UNCERTAIN
    }
}

@Immutable
data class VisualRuntimeStats(
    val modelReady: Boolean = false,
    val initError: String? = null,
    val acceleratorLabel: String = "On-device INT8 CPU",
    val burstServiceActive: Boolean = false,
    val avgInferenceMs: Long = 0L,
    val framesAnalyzed: Long = 0L,
    val framesSkippedStatic: Long = 0L,
    val framesSkippedSecure: Long = 0L,
    val lastBlockCategory: String? = null
)
