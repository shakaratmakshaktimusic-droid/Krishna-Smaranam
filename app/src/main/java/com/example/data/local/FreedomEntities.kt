package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.ScheduleCalculator

@Entity(tableName = "blocklists")
data class BlocklistProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val fullInternetBrowsingBlock: Boolean = false,
    val blockedWebCategoriesCsv: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "blocklist_allowed_apps",
    primaryKeys = ["blocklistId", "packageName"],
    indices = [Index("blocklistId")]
)
data class BlocklistAllowedAppEntity(
    val blocklistId: Long,
    val packageName: String,
    val appLabel: String
)

/**
 * User-entered Website Allowlist exceptions (domain or URL path prefix)
 * taking highest precedence over all 16 filter categories, synced community lists,
 * Full Internet Browsing Block, and unknown-site auto-learning.
 */
@Entity(tableName = "allowed_websites")
data class AllowedWebsiteEntity(
    @PrimaryKey val pattern: String,
    val isPathRule: Boolean = false,
    val addedAtMs: Long = System.currentTimeMillis()
)

/**
 * Optional user-entered custom blocked domains (never mixed with hidden community lists).
 */
@Entity(tableName = "custom_blocked_websites")
data class CustomBlockedWebsiteEntity(
    @PrimaryKey val domain: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

/**
 * Hidden 64-bit hashes of unrecognized distracting/adult domains automatically detected
 * from the local website/domain catalog. Plain-text domains are NOT stored or displayed.
 */
@Entity(tableName = "auto_learned_hashes")
data class AutoLearnedHashEntity(
    @PrimaryKey val domainHash64: Long,
    val categoryId: String,
    val learnedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "filter_feed_status")
data class FilterFeedStatusEntity(
    @PrimaryKey val feedId: String,
    val categoryId: String,
    val domainCount: Int = 0,
    val etag: String? = null,
    val lastSyncedMs: Long = 0L,
    val lastError: String? = null
)

@Entity(tableName = "schedules")
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val blocklistId: Long = 1L,
    val isRecurring: Boolean = true,
    val daysMask: Int = ScheduleCalculator.WEEKDAYS_MASK,
    val startMinuteOfDay: Int = 9 * 60,
    val endMinuteOfDay: Int = 17 * 60,
    val oneTimeStartMs: Long = 0L,
    val oneTimeEndMs: Long = 0L,
    val strictMode: Boolean = true,
    val enabled: Boolean = true
) {
    fun toSpec(): ScheduleCalculator.ScheduleSpec = ScheduleCalculator.ScheduleSpec(
        id = id,
        name = name,
        blocklistId = blocklistId,
        isRecurring = isRecurring,
        daysMask = daysMask,
        startMinuteOfDay = startMinuteOfDay,
        endMinuteOfDay = endMinuteOfDay,
        oneTimeStartMs = oneTimeStartMs,
        oneTimeEndMs = oneTimeEndMs,
        strictMode = strictMode,
        enabled = enabled
    )
}

@Entity(tableName = "focus_sessions")
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val blocklistId: Long = 1L,
    val label: String,
    val startWallMs: Long,
    val endWallMs: Long,
    val endElapsedRealtimeMs: Long,
    val strictMode: Boolean,
    val fullInternetBrowsingBlock: Boolean = false,
    val blockedWebCategoriesCsv: String = "",
    val isScheduled: Boolean = false,
    val scheduleId: Long? = null,
    val active: Boolean = true,
    val completedNormally: Boolean = false,
    val blockedAttemptsCount: Int = 0
)

@Entity(tableName = "block_events")
data class BlockEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val packageName: String,
    val appLabel: String,
    val reason: String
)

/**
 * Shared approved YouTube channel allowlist across Official YouTube, Morphe YT,
 * YouTube ReVanced, and supported third-party YouTube clients.
 * Anchored by permanent canonical YouTube channel ID (UC..., 24 characters).
 */
@Entity(tableName = "approved_youtube_channels")
data class ApprovedYouTubeChannelEntity(
    @PrimaryKey val channelId: String,
    val handle: String = "",
    val title: String,
    val avatarUrl: String = "",
    val subscriberSummary: String = "",
    val verifiedSource: String = "PUBLIC_METADATA",
    val verifiedAtMs: Long = System.currentTimeMillis()
)

/**
 * Local offline cache mapping verified YouTube video IDs to their permanent UC... channel ID
 * so direct video links (youtube.com/watch?v=..., youtu.be/...) resolve instantaneously offline.
 */
@Entity(tableName = "youtube_video_channel_cache")
data class YouTubeVideoChannelCacheEntity(
    @PrimaryKey val videoId: String,
    val channelId: String,
    val channelTitle: String = "",
    val verifiedAtMs: Long = System.currentTimeMillis()
)

/**
 * Legacy SafeSearch provider table retained only for existing Room database compatibility.
 * No runtime code reads or enforces these rules.
 * Pre-seeded offline and safely updated with rollback-to-last-valid-state on sync failure.
 */
@Entity(tableName = "safesearch_provider_rules")
data class SafeSearchProviderRuleEntity(
    @PrimaryKey val providerId: String,
    val displayName: String,
    val hostsCsv: String,
    val searchPathsCsv: String,
    val strictParamKey: String,
    val strictParamValue: String,
    val unsafeParamValuesCsv: String = "",
    val settingsPathsCsv: String = "",
    val imageIndicatorsCsv: String = "",
    val enforceMethod: String = "URL_PARAM",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Selective, bounded, user-inspectable local memory for Smaranam's autonomous companion.
 * Hard-capped at 120 records in [com.example.companion.CompanionMemoryRepository] so storage
 * never grows unbounded. Stores ONLY high-level goals, study interests, spiritual practices,
 * habit patterns, and intervention preferences — NEVER raw URLs, screenshots, or private chats.
 */
@Entity(
    tableName = "companion_memories",
    indices = [Index("category"), Index("updatedAtMs")]
)
data class CompanionMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val title: String,
    val content: String,
    val source: String = "USER",
    val pinned: Boolean = false,
    val helpfulScore: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Bounded 30-day rolling daily aggregate of privacy-safe behavioral growth metrics.
 * Contains ONLY anonymous numeric counts per calendar day — zero URLs, app dumps, or content.
 */
@Entity(tableName = "daily_behavioral_summaries")
data class DailyBehavioralSummaryEntity(
    @PrimaryKey val dateKey: String,
    val focusMinutes: Int = 0,
    val completedSessions: Int = 0,
    val distractionPauses: Int = 0,
    val rapidScrollBursts: Int = 0,
    val studyMinutes: Int = 0,
    val sadhanaCompletedCount: Int = 0,
    val sadhanaTotalCount: Int = 3,
    val helpfulNudges: Int = 0,
    val dismissedNudges: Int = 0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persisted local conversation turns for continuous cross-entry-point Companion sessions.
 * Bounded to 200 turns locally, excluded from cloud backup.
 */
@Entity(
    tableName = "companion_conversation_turns",
    indices = [Index("timestampMs")]
)
data class CompanionConversationTurnEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val turnUid: String,
    val isUser: Boolean,
    val text: String,
    val backendLabel: String,
    val entryPoint: String = "COMPANION_TAB",
    val scriptureCitation: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Persisted history of Android-wide Agentic task executions (plan, status, steps, verification).
 * Bounded to 100 entries locally so storage stays tiny and auditable.
 */
@Entity(
    tableName = "agent_task_executions",
    indices = [Index("updatedAtMs")]
)
data class AgentTaskExecutionEntity(
    @PrimaryKey val taskId: String,
    val commandText: String,
    val intentSummary: String,
    val status: String,
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    val riskLevel: String = "SAFE_AUTO",
    val verificationSummary: String = "",
    val backendLabel: String = "Local Agent",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Structured learned user preferences (tone, detachment goal, preferred devotional topics,
 * voice cadence, auto-invocation sensitivity). Bounded to 80 items locally.
 */
@Entity(tableName = "companion_learned_preferences")
data class CompanionLearnedPreferenceEntity(
    @PrimaryKey val prefKey: String,
    val label: String,
    val valueText: String,
    val confidence: Float = 1.0f,
    val source: String = "USER",
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Compact 24-hour x weekday/weekend behavioral rhythm heatmap ("WD_00".."WE_23", max 48 rows).
 * Stores ONLY abstract numerical counts and high-level category transitions (never URLs or text).
 */
@Entity(tableName = "hourly_behavior_profile")
data class HourlyBehaviorProfileEntity(
    @PrimaryKey val hourSlotKey: String,
    val isWeekend: Boolean = false,
    val hourOfDay: Int = 0,
    val activeUsageMinutes: Int = 0,
    val focusMinutes: Int = 0,
    val distractionPauses: Int = 0,
    val rapidScrollBursts: Int = 0,
    val preLoadBlocks: Int = 0,
    val attachmentAlerts: Int = 0,
    val triggerChainCountsCsv: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)


