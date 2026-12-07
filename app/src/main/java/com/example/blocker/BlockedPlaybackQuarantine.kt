package com.example.blocker

import com.example.domain.InAppAdultFilterEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure-Kotlin thread-safe Blocked-Video & Media-Session Quarantine Latch.
 *
 * Guarantees that once a YouTube / Morphe / ReVanced / NewPipe / LibreTube video (or URL) is
 * blocked by adult, semantic, visual, or pre-load inspection:
 *  1. Its `videoId` and normalized `title` remain quarantined for a bounded TTL so pressing Back,
 *     switching apps, restoring a mini-player, entering PiP, or tapping back into the recently
 *     opened video IMMEDIATELY terminates playback before rendering or audio buffering resumes.
 *  2. The offending client package enters a short "hard-kill window" so [FreedomNotificationListenerService]
 *     can immediately invoke `MediaSessionManager` `transportControls.stop()` on any newly posted
 *     or lingering background media transport notification — even when YouTube Study Mode is off.
 *  3. Strictly bounded in RAM (no browsing history written to disk).
 */
object BlockedPlaybackQuarantine {

    private const val VIDEO_QUARANTINE_TTL_MS = 10 * 60 * 1000L // 10 minutes in RAM
    private const val PACKAGE_HARD_KILL_WINDOW_MS = 12_000L // 12 seconds after a block cut
    private const val MAX_ENTRIES = 64

    private data class QuarantineEntry(
        val packageName: String,
        val key: String,
        val reason: String,
        val expiresAtElapsedMs: Long
    )

    private val quarantinedVideoIds = ConcurrentHashMap<String, QuarantineEntry>()
    private val quarantinedTitles = ConcurrentHashMap<String, QuarantineEntry>()
    private val packageHardKillUntilMs = ConcurrentHashMap<String, Long>()

    fun recordBlockedPlayback(
        packageName: String,
        videoId: String? = null,
        title: String? = null,
        reason: String = "Blocked unsafe playback",
        nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()
    ) {
        pruneExpired(nowElapsedMs)
        packageHardKillUntilMs[packageName] = nowElapsedMs + PACKAGE_HARD_KILL_WINDOW_MS

        val cleanVid = videoId?.trim()?.takeIf { it.length == 11 }
        if (cleanVid != null) {
            if (quarantinedVideoIds.size >= MAX_ENTRIES) {
                quarantinedVideoIds.keys.firstOrNull()?.let { quarantinedVideoIds.remove(it) }
            }
            quarantinedVideoIds[cleanVid] = QuarantineEntry(
                packageName = packageName,
                key = cleanVid,
                reason = reason,
                expiresAtElapsedMs = nowElapsedMs + VIDEO_QUARANTINE_TTL_MS
            )
        }

        val normTitle = normalizeTitleKey(title)
        if (normTitle.length >= 6) {
            if (quarantinedTitles.size >= MAX_ENTRIES) {
                quarantinedTitles.keys.firstOrNull()?.let { quarantinedTitles.remove(it) }
            }
            val compositeKey = "$packageName|$normTitle"
            quarantinedTitles[compositeKey] = QuarantineEntry(
                packageName = packageName,
                key = normTitle,
                reason = reason,
                expiresAtElapsedMs = nowElapsedMs + VIDEO_QUARANTINE_TTL_MS
            )
        }
    }

    /**
     * Checks whether an active/re-entered video or background media session matches a recently
     * quarantined blocked video. Returns the original block reason if quarantined, or null if clear.
     */
    fun findQuarantineReason(
        packageName: String,
        videoId: String? = null,
        title: String? = null,
        nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()
    ): String? {
        val cleanVid = videoId?.trim()?.takeIf { it.length == 11 }
        if (cleanVid != null) {
            val entry = quarantinedVideoIds[cleanVid]
            if (entry != null) {
                if (nowElapsedMs <= entry.expiresAtElapsedMs) return entry.reason
                quarantinedVideoIds.remove(cleanVid)
            }
        }

        val normTitle = normalizeTitleKey(title)
        if (normTitle.length >= 6) {
            val compositeKey = "$packageName|$normTitle"
            val entry = quarantinedTitles[compositeKey]
            if (entry != null) {
                if (nowElapsedMs <= entry.expiresAtElapsedMs) return entry.reason
                quarantinedTitles.remove(compositeKey)
            }
        }
        return null
    }

    fun isPackageInHardKillWindow(
        packageName: String,
        nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()
    ): Boolean {
        val until = packageHardKillUntilMs[packageName] ?: return false
        if (nowElapsedMs <= until) return true
        packageHardKillUntilMs.remove(packageName)
        return false
    }

    fun activeQuarantineCount(): Int =
        quarantinedVideoIds.size + quarantinedTitles.size

    fun clearAll() {
        quarantinedVideoIds.clear()
        quarantinedTitles.clear()
        packageHardKillUntilMs.clear()
    }

    internal fun normalizeTitleKey(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return InAppAdultFilterEngine.normalizeUnicodeForMatching(raw)
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
    }

    private fun pruneExpired(nowElapsedMs: Long) {
        quarantinedVideoIds.entries.removeIf { it.value.expiresAtElapsedMs < nowElapsedMs }
        quarantinedTitles.entries.removeIf { it.value.expiresAtElapsedMs < nowElapsedMs }
        packageHardKillUntilMs.entries.removeIf { it.value < nowElapsedMs }
    }
}
