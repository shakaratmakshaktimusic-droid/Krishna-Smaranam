package com.example.data

enum class ClassificationVerdict {
    SAFE,
    SUGGESTIVE,
    EXPLICIT,
    UNCERTAIN
}

enum class ContentCategory {
    NONE,
    EXPLICIT_NUDITY_PORN,
    SUGGESTIVE_SEXUALIZED,
    KISSING_INTIMATE,
    BLOCKED_OTT_STREAMING,
    BLOCKED_PIRACY_DIRECTORY,
    UNKNOWN_STREAMING_PLATFORM,
    UNVERIFIED_FAIL_CLOSED,
    SENSITIVE_EXCLUDED
}

enum class DomainCategory {
    ADULT_EXPLICIT,
    OTT_STREAMING,
    PIRACY_FMHY,
    CUSTOM_BLOCKED
}

enum class PackageRuleType {
    BLOCKED_OTT,
    MONITORED_VIDEO_CLIENT,
    MONITORED_BROWSER,
    SENSITIVE_EXCLUDED
}

enum class ModelStage {
    STAGE1_FAST_VISUAL,
    STAGE2_DEEP_VERIFIER,
    STAGE3_ON_DEVICE_OCR,
    STAGE4_CONTEXTUAL_TEXT
}

enum class ModelReadiness {
    READY,
    MISSING_WEIGHTS,
    CHECKSUM_FAILED,
    LOAD_ERROR
}

enum class PerformanceProfile {
    BALANCED,
    LOW_MEMORY_SAVING,
    HIGH_SENSITIVITY
}

enum class EnforcementActionStep {
    BLOCK_CONTENT,
    STOP_PLAYBACK,
    CLOSE_OR_RESTRICT_APP,
    LOCK_DEVICE
}

data class EnforcementStepResult(
    val step: EnforcementActionStep,
    val succeeded: Boolean,
    val mechanismUsed: String,
    val limitationNote: String? = null
)

data class EnforcementOutcome(
    val verdict: ClassificationVerdict,
    val category: ContentCategory,
    val offendingPackage: String,
    val triggeredLock: Boolean,
    val steps: List<EnforcementStepResult>,
    val latencyMs: Long,
    val timestampMs: Long = System.currentTimeMillis()
)
