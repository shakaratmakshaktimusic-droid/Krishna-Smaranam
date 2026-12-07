package com.example.companion

import androidx.compose.runtime.Immutable
import com.example.domain.DevotionalVerse
import com.example.semantic.GaudiyaPolicyPrinciple
import com.example.semantic.SemanticIntent
import com.example.vision.AiVerdict

/**
 * Immutable 4-tier Governance Hierarchy for Smaranam's Unified Intelligence.
 * Lower [priorityRank] always wins during inter-model conflict resolution.
 */
enum class GovernanceTier(val priorityRank: Int, val label: String) {
    PRIVACY_SECURITY_SAFETY(1, "Privacy, Security & User Safety"),
    GAUDIYA_VAISHNAVA_PRINCIPLES(2, "Gaudiya Vaishnava Principles"),
    SMARANAM_PROTECTION_POLICY(3, "Smaranam Protection Policies"),
    USER_PREFERENCES_ADAPTATION(4, "User Preferences & Adaptation")
}

/**
 * Distinct specialist models/subsystems collaborating inside the unified intelligence brain.
 */
enum class SpecialistRole(val displayName: String) {
    DETERMINISTIC_PROTECTION("Deterministic Shield"),
    LANGUAGE_SEMANTIC("Multilingual Semantic Engine"),
    VISUAL_RECOGNITION("On-Device Visual ML (LiteRT)"),
    BEHAVIORAL_GROWTH("Behaviour & Growth Awareness"),
    SPIRITUAL_KNOWLEDGE("Gaudiya Scripture Corpus"),
    MEMORY_ADAPTATION("Local Bounded Memory"),
    RESEARCH_AGENT("Autonomous Study & Research"),
    OPTIONAL_CLOUD_REASONING("Optional Cloud Specialist")
}

enum class SpecialistHealth(val label: String) {
    READY("Ready"),
    DEGRADED("Degraded"),
    OFFLINE("Offline Fallback"),
    DISABLED_BY_PRIVACY("Off (Approval Required)")
}

@Immutable
data class SpecialistSnapshot(
    val role: SpecialistRole,
    val health: SpecialistHealth,
    val detail: String,
    val lastActiveMs: Long = 0L
)

/**
 * Strict epistemic tagging so the companion never mixes verified scripture/sources
 * with commentary, heuristics, or unverified assumptions.
 */
enum class EpistemicKind(val label: String) {
    VERIFIED_SCRIPTURE("Direct Scripture"),
    VERIFIED_SOURCE("Verified Source"),
    BEHAVIORAL_OBSERVATION("Local Observation"),
    INTERPRETATION("Contextual Reflection"),
    UNCERTAINTY("Technical Limit / Uncertainty")
}

/**
 * Privacy-safe, abstract behavioral & protection events fed into the unified brain.
 * Deliberately excludes raw URLs, raw screenshots, typed text, or notification bodies.
 */
sealed interface IntelligenceSignal {
    val timestampMs: Long

    data class ForegroundCategoryObserved(
        val appBucket: AppBehaviorBucket,
        val durationMs: Long,
        override val timestampMs: Long
    ) : IntelligenceSignal

    data class RapidScrollingBurst(
        val appBucket: AppBehaviorBucket,
        val scrollEventsInWindow: Int,
        override val timestampMs: Long
    ) : IntelligenceSignal

    data class ProtectionTriggered(
        val category: ProtectionSignalCategory,
        val verdict: AiVerdict,
        val crossVerifiedBy: Set<SpecialistRole>,
        override val timestampMs: Long
    ) : IntelligenceSignal

    data class FocusSessionCompleted(
        val durationMinutes: Int,
        val strictMode: Boolean,
        val blockedAttempts: Int,
        override val timestampMs: Long
    ) : IntelligenceSignal

    data class SadhanaUpdated(
        val completedCount: Int,
        val totalCount: Int,
        override val timestampMs: Long
    ) : IntelligenceSignal

    data class DevicePowerState(
        val batteryPercent: Int,
        val isPowerSaveMode: Boolean,
        override val timestampMs: Long
    ) : IntelligenceSignal
}

enum class AppBehaviorBucket(val label: String) {
    DEVOTIONAL_STUDY("Devotional & Study"),
    PRODUCTIVE_UTILITY("Productive Utility"),
    BROWSER_GENERAL("Web Browsing"),
    VIDEO_MEDIA("Video & Media"),
    SOCIAL_FEED("Social & Feeds"),
    OTHER("General")
}

enum class ProtectionSignalCategory(val label: String) {
    EXPLICIT_VISUAL("Explicit Visual"),
    ROMANTIC_SUGGESTIVE("Romantic / Suggestive"),
    ADULT_TEXT_OR_URL("Adult Text / URL"),
    OTT_OR_PIRACY("OTT / Piracy"),
    YOUTUBE_STUDY_GUARD("YouTube Study Guard"),
    SESSION_APP_BLOCK("Focus App Shield")
}

/**
 * Controlled RAM-only shared context blackboard so cooperating specialists exchange
 * abstract findings without duplicating inference or leaking private raw content.
 */
@Immutable
data class SharedIntelligenceContext(
    val activeBucket: AppBehaviorBucket = AppBehaviorBucket.OTHER,
    val lastSemanticVerdict: AiVerdict = AiVerdict.SAFE,
    val lastSemanticIntent: SemanticIntent = SemanticIntent.NEUTRAL_CONVERSATION,
    val lastSemanticConfidence: Float = 0f,
    val lastSemanticAtMs: Long = 0L,
    val lastVisualVerdict: AiVerdict = AiVerdict.SAFE,
    val lastVisualConfidence: Float = 0f,
    val lastVisualAtMs: Long = 0L,
    val lastDeterministicBlockedAtMs: Long = 0L,
    val recentScrollBurstsLast15m: Int = 0,
    val recentDistractionPausesLast30m: Int = 0,
    val continuousStudyMinutes: Int = 0,
    val isFocusSessionActive: Boolean = false,
    val isStrictModeActive: Boolean = false,
    val isLowBatteryMode: Boolean = false,
    val activePackageHash: Int = 0
)

/**
 * Conflict resolution audit record when two or more specialists disagree.
 */
@Immutable
data class CrossVerificationOutcome(
    val finalVerdict: AiVerdict,
    val governingTier: GovernanceTier,
    val contributingSpecialists: Set<SpecialistRole>,
    val hadConflict: Boolean,
    val resolutionSummary: String,
    val policyPrinciple: GaudiyaPolicyPrinciple,
    val skippedRedundantWork: Boolean = false
)

enum class CompanionInterventionKind(val label: String) {
    SILENT("Silent"),
    ENCOURAGE_GROWTH("Growth Recognition"),
    KRISHNA_SMARANAM("Krishna Smaranam"),
    GENTLE_REDIRECT("Gentle Redirect"),
    STUDY_SUPPORT("Study Support"),
    COMPASSIONATE_RECOVERY("Compassionate Support")
}

/**
 * Permitted in-app actions the companion may recommend (always executed only with explicit user approval).
 */
@Immutable
sealed class CompanionActionProposal(
    val id: String,
    val label: String,
    val description: String,
    val requiresApproval: Boolean = true
) {
    data class StartFocusSession(
        val suggestedLabel: String,
        val durationMinutes: Int,
        val strictMode: Boolean
    ) : CompanionActionProposal(
        id = "action_focus_${durationMinutes}_${strictMode}",
        label = "Start ${durationMinutes}m Focus",
        description = "Launch a $suggestedLabel session (${if (strictMode) "Locked Mode" else "Standard"})"
    )

    data class ReflectOnVerse(
        val verseId: String,
        val citation: String
    ) : CompanionActionProposal(
        id = "action_verse_$verseId",
        label = "Read $citation",
        description = "Open this authentic Gaudiya Vaishnava verse for quiet contemplation"
    )

    data class OpenResearchTopic(
        val topicQuery: String
    ) : CompanionActionProposal(
        id = "action_research_${topicQuery.hashCode()}",
        label = "Research Topic",
        description = "Gather verified scripture & web sources for \"$topicQuery\""
    )

    data class SaveGoalMemory(
        val title: String,
        val content: String
    ) : CompanionActionProposal(
        id = "action_memory_${title.hashCode()}",
        label = "Save to Memory",
        description = "Remember \"$title\" locally so Smaranam adapts to your goal"
    )

    data class OpenYouTubeStudyMode(
        val reason: String
    ) : CompanionActionProposal(
        id = "action_yt_study",
        label = "YouTube Study Mode",
        description = reason
    )
}

@Immutable
data class BehavioralGrowthSummary(
    val todayFocusMinutes: Int = 0,
    val baselineAvgFocusMinutes: Int = 0,
    val todayDistractionPauses: Int = 0,
    val baselineAvgDistractionPauses: Int = 0,
    val todayScrollBursts: Int = 0,
    val sadhanaCompletedToday: Int = 0,
    val sadhanaTotalToday: Int = 3,
    val activeDaysTracked: Int = 0,
    val positiveTrendHeadline: String = "Building a calm baseline together",
    val compassionateNote: String = "Smaranam compares your progress only against your own previous rhythm — never harsh targets."
) {
    val isFocusImproving: Boolean
        get() = activeDaysTracked >= 2 && todayFocusMinutes > baselineAvgFocusMinutes && todayFocusMinutes >= 15

    val isDistractionImproving: Boolean
        get() = activeDaysTracked >= 2 &&
            baselineAvgDistractionPauses >= 2 &&
            todayDistractionPauses < baselineAvgDistractionPauses
}

/**
 * Unified proactive output surfaced naturally in Smaranam's Today card and Companion workspace.
 */
@Immutable
data class CompanionPulse(
    val interventionKind: CompanionInterventionKind = CompanionInterventionKind.KRISHNA_SMARANAM,
    val headline: String = "Steady remembrance, calm mind",
    val body: String = "Smaranam is quietly guarding your focus offline and ready whenever you want to study or reflect.",
    val epistemicKind: EpistemicKind = EpistemicKind.INTERPRETATION,
    val anchorVerse: DevotionalVerse? = null,
    val situationalWisdom: SituationalSpiritualWisdomEngine.SituationalWisdomCard? = null,
    val suggestedAction: CompanionActionProposal? = null,
    val growthSummary: BehavioralGrowthSummary = BehavioralGrowthSummary(),
    val specialists: List<SpecialistSnapshot> = emptyList(),
    val shouldNotifyProactively: Boolean = false,
    val autonomyPausedReason: String? = null,
    val updatedAtMs: Long = 0L
)

/**
 * Conversational reasoning backend mode (switched naturally via voice/text commands in backend —
 * never exposed as a cluttered manual on/off switch).
 */
enum class ReasoningBackendMode(val id: String, val label: String) {
    HYBRID_LOCAL_DECIDES("HYBRID_LOCAL_DECIDES", "Hybrid (Local AI Decides)"),
    LOCAL_ONLY("LOCAL_ONLY", "Local AI Only (Offline)"),
    FIREBASE_AI_PREFERRED("FIREBASE_AI_PREFERRED", "Firebase AI Preferred");

    companion object {
        fun fromId(raw: String?): ReasoningBackendMode =
            entries.firstOrNull { it.id == raw } ?: LOCAL_ONLY
    }
}

@Immutable
data class CompanionTurn(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val backendLabel: String,
    val wisdomCard: SituationalSpiritualWisdomEngine.SituationalWisdomCard? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val entryPoint: String = "COMPANION_TAB"
)

enum class CompanionVoicePersona(
    val voiceId: String,
    val displayName: String,
    val styleHint: String
) {
    CHARON("Charon", "Charon", "Calm, grounded & steady"),
    AOEDE("Aoede", "Aoede", "Warm, serene & gentle"),
    KORE("Kore", "Kore", "Clear, crisp & devotional"),
    FENRIR("Fenrir", "Fenrir", "Firm, disciplined & focused"),
    PUCK("Puck", "Puck", "Friendly, light & conversational");

    companion object {
        fun fromId(raw: String?): CompanionVoicePersona =
            entries.firstOrNull { it.voiceId.equals(raw, ignoreCase = true) } ?: CHARON
    }
}

enum class LiveVoiceSessionState(val label: String) {
    IDLE("Off"),
    CONNECTING("Connecting Live Voice…"),
    ACTIVE("Live Voice Active"),
    ERROR("Live Voice Unavailable")
}

@Immutable
data class LiveCaptionState(
    val isSpeaking: Boolean = false,
    val isListening: Boolean = false,
    val isThinking: Boolean = false,
    val isLiveVoiceActive: Boolean = false,
    val isLiveConnecting: Boolean = false,
    val activeBackendLabel: String = "Local AI Core",
    val voiceEngineLabel: String = "Gemini Natural Voice",
    val liveUserTranscript: String = "",
    val currentCaptionText: String = "",
    val recentTranscript: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

@Immutable
data class SystemIntegrityDiagnostics(
    val reasoningMode: ReasoningBackendMode,
    val localProtectionReady: Boolean,
    val visualClassifierReady: Boolean,
    val firebaseAiReady: Boolean,
    val quarantinedVideosCount: Int,
    val monthlyPatternsCount: Int,
    val lastMonthlyResearchWallMs: Long,
    val honestLimitsNote: String
)

enum class MemoryCategory(val id: String, val label: String) {
    GOAL("GOAL", "Personal Goal"),
    SPIRITUAL_PRACTICE("SPIRITUAL_PRACTICE", "Spiritual Practice"),
    STUDY_INTEREST("STUDY_INTEREST", "Study Interest"),
    HABIT_PATTERN("HABIT_PATTERN", "Habit Pattern"),
    INTERVENTION_FEEDBACK("INTERVENTION_FEEDBACK", "Guidance Preference");

    companion object {
        fun fromId(raw: String?): MemoryCategory =
            entries.firstOrNull { it.id == raw } ?: GOAL
    }
}

@Immutable
data class CompanionAutonomyConfig(
    val proactiveGuidanceEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 5,
    val minNudgeIntervalMinutes: Int = 90,
    val onlineResearchEnabled: Boolean = true,
    val batteryAwareThrottling: Boolean = true
)

@Immutable
data class ResearchCitation(
    val title: String,
    val sourceName: String,
    val url: String,
    val excerpt: String,
    val epistemicKind: EpistemicKind,
    val timestampLabel: String? = null,
    val timestampSeconds: Int? = null
)

@Immutable
data class ResearchReport(
    val query: String,
    val isBlockedBySafetyPolicy: Boolean = false,
    val safetyReason: String? = null,
    val executiveSummary: String = "",
    val verifiedScriptureMatches: List<DevotionalVerse> = emptyList(),
    val webAndVideoCitations: List<ResearchCitation> = emptyList(),
    val sourceComparisonNote: String = "",
    val interpretationNote: String = "",
    val uncertaintyAndLimits: String = "",
    val suggestedActions: List<CompanionActionProposal> = emptyList(),
    val specialistsUsed: Set<SpecialistRole> = emptySet(),
    val generatedAtMs: Long = System.currentTimeMillis()
)

// -----------------------------------------------------------------------------
// Agentic OS Presence, Local Resource Profile, Behavioral Learning & Visuals
// -----------------------------------------------------------------------------

enum class DevicePerformanceProfile(val id: String, val label: String, val summary: String) {
    AUTO("AUTO", "Auto (Detect Hardware)", "Adapts automatically to your device RAM and battery"),
    LOW_END_4GB("LOW_END_4GB", "Featherweight (4 GB RAM)", "Zero persistent ML in RAM; instant on-demand vision only"),
    BALANCED_6_8GB("BALANCED_6_8GB", "Balanced (6–8 GB RAM)", "Fast LiteRT vision + optional on-demand local model with 90s auto-unload"),
    HIGH_PERFORMANCE("HIGH_PERFORMANCE", "High Performance (12 GB+)", "Faster multi-specialist local inference with thermal safety");

    companion object {
        fun fromId(raw: String?): DevicePerformanceProfile =
            entries.firstOrNull { it.id == raw } ?: AUTO
    }
}

enum class PreLoadNetworkPolicy(val id: String, val label: String) {
    AUTO("AUTO", "Wi-Fi & Mobile Data"),
    WIFI_ONLY("WIFI_ONLY", "Wi-Fi Only"),
    OFF("OFF", "Offline Only (No Pre-Load)");

    companion object {
        fun fromId(raw: String?): PreLoadNetworkPolicy =
            entries.firstOrNull { it.id == raw } ?: AUTO
    }
}

@Immutable
data class AutoInvokeConfig(
    val enabled: Boolean = true,
    val spokenVoiceEnabled: Boolean = true,
    val attachmentThresholdMinutes: Int = 25,
    val cooldownMinutes: Int = 35,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 5,
    val mutedUntilWallMs: Long = 0L
)

@Immutable
data class OutboundTelemetryCounters(
    val dateKey: String = "",
    val preLoadChecksToday: Int = 0,
    val devotionalImagesToday: Int = 0,
    val cloudAiCallsToday: Int = 0,
    val firewallBlockedSecretsToday: Int = 0
)

enum class AdaptiveVigilancePosture(val label: String, val guidanceHint: String) {
    CALM("Calm & Grounded", "Steady rhythm. Remember Krishna in everyday service."),
    FOCUSED("Deep Focus Rhythm", "You are in one of your strongest focus hours."),
    HEIGHTENED_VIGILANCE("Heightened Shield", "Learned vulnerability hour — pre-load & visual shields are tightened."),
    ATTACHMENT_ALERT("Detach & Serve", "Continuous non-study screen time noticed — consider putting the phone down for practical seva.")
}

@Immutable
data class BehavioralRhythmSnapshot(
    val posture: AdaptiveVigilancePosture = AdaptiveVigilancePosture.CALM,
    val peakUsageHours: List<Int> = emptyList(),
    val peakFocusHours: List<Int> = emptyList(),
    val highRiskHours: List<Int> = emptyList(),
    val topTriggerChains: List<Pair<String, Int>> = emptyList(),
    val continuousNonStudyMinutes: Int = 0,
    val practicalSevaSessionsToday: Int = 0,
    val learningEnabled: Boolean = true,
    val summaryNote: String = "Learning your natural daily focus & vulnerability rhythm locally on this device."
)

@Immutable
data class PreLoadEventRecord(
    val id: String,
    val surfaceLabel: String,
    val actionTaken: String,
    val blocked: Boolean,
    val visionVerified: Boolean,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class DevotionalVisualCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val sourceLabel: String,
    val localDrawableResId: Int? = null,
    val localCachedFilePath: String? = null,
    val remoteUrl: String? = null,
    val verseCitation: String = "",
    val verifiedByLiteRt: Boolean = true
)

