package com.example.service

import java.util.Locale

data class BrowserInspectionSnapshot(
    val packageName: String,
    val urlOrDomain: String,
    val searchQuery: String,
    val visibleText: String,
    val triggerEvent: InspectionTrigger,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class InspectionTrigger {
    WINDOW_STATE_CHANGED,
    CONTENT_CHANGED,
    VIEW_SCROLLED,
    TEXT_CHANGED,
    BACK_OR_RETURN_NAVIGATION,
    REPEATED_SEARCH_OR_REFRESH
}

data class BrowserRecheckDecision(
    val shouldInspectNow: Boolean,
    val reason: String,
    val inspectionEpoch: Long
)

/**
 * Stateful browser, Google Search, and Google Images inspection tracker designed specifically
 * to prevent the classic "blocked on first attempt, allowed on back/return/repeat/scroll" bug.
 *
 * Guarantees:
 * - Never suppresses re-inspection of a repeated query (even identical text/URL) after back
 *   navigation, tab switch, refresh, scroll, or dynamic result loading.
 * - Only coalesces truly identical rapid-fire layout noise (< 250ms apart) within the exact
 *   same non-scrolled, non-navigated static frame.
 * - Any scroll, window transition, text change, or previously unsafe signature forces immediate
 *   re-evaluation.
 */
class BrowserInspectionStateTracker(
    private val staticNoiseCoalesceMs: Long = 250L
) {
    private var lastPackage: String = ""
    private var lastContentHash: Int = 0
    private var lastQueryNormalized: String = ""
    private var lastInspectTimestampMs: Long = 0L
    private var lastSnapshotWasUnsafe: Boolean = false
    private var inspectionEpoch: Long = 0L

    @Synchronized
    fun onWindowTransition(newPackage: String) {
        inspectionEpoch++
        lastContentHash = 0
        lastInspectTimestampMs = 0L
        lastPackage = newPackage
    }

    @Synchronized
    fun onScrollDetected(packageName: String) {
        if (packageName == lastPackage || packageName.isNotBlank()) {
            inspectionEpoch++
            lastContentHash = 0
            lastInspectTimestampMs = 0L
        }
    }

    @Synchronized
    fun onEnforcementTriggered() {
        // Returning after a block MUST immediately re-check any repeated search or restored tab
        inspectionEpoch++
        lastContentHash = 0
        lastInspectTimestampMs = 0L
        lastSnapshotWasUnsafe = true
    }

    @Synchronized
    fun evaluateShouldInspect(snapshot: BrowserInspectionSnapshot): BrowserRecheckDecision {
        val normalizedQuery = snapshot.searchQuery.trim().lowercase(Locale.ROOT)
        val combinedFingerprint = buildString {
            append(snapshot.packageName)
            append('|')
            append(snapshot.urlOrDomain.trim().lowercase(Locale.ROOT))
            append('|')
            append(normalizedQuery)
            append('|')
            append(snapshot.visibleText.trim())
        }.hashCode()

        // 1. Always inspect immediately on scroll, window change, text edit, return, or repeat
        if (snapshot.triggerEvent == InspectionTrigger.VIEW_SCROLLED ||
            snapshot.triggerEvent == InspectionTrigger.WINDOW_STATE_CHANGED ||
            snapshot.triggerEvent == InspectionTrigger.TEXT_CHANGED ||
            snapshot.triggerEvent == InspectionTrigger.BACK_OR_RETURN_NAVIGATION ||
            snapshot.triggerEvent == InspectionTrigger.REPEATED_SEARCH_OR_REFRESH
        ) {
            inspectionEpoch++
            updateState(snapshot.packageName, combinedFingerprint, normalizedQuery, snapshot.timestampMs)
            return BrowserRecheckDecision(
                shouldInspectNow = true,
                reason = "Mandatory recheck on ${snapshot.triggerEvent.name}",
                inspectionEpoch = inspectionEpoch
            )
        }

        // 2. Always inspect if returning after a previous block (prevents repeat-search bypass)
        if (lastSnapshotWasUnsafe) {
            inspectionEpoch++
            lastSnapshotWasUnsafe = false
            updateState(snapshot.packageName, combinedFingerprint, normalizedQuery, snapshot.timestampMs)
            return BrowserRecheckDecision(
                shouldInspectNow = true,
                reason = "Post-block repeat-search/return guard triggered",
                inspectionEpoch = inspectionEpoch
            )
        }

        // 3. Always inspect if package changed, query changed, or visible DOM content changed (dynamic load)
        if (snapshot.packageName != lastPackage ||
            normalizedQuery != lastQueryNormalized ||
            combinedFingerprint != lastContentHash
        ) {
            inspectionEpoch++
            updateState(snapshot.packageName, combinedFingerprint, normalizedQuery, snapshot.timestampMs)
            return BrowserRecheckDecision(
                shouldInspectNow = true,
                reason = "Dynamic content, URL, or query changed",
                inspectionEpoch = inspectionEpoch
            )
        }

        // 4. Even for identical content, recheck if enough time elapsed (covers silent refresh / SPA reload)
        val elapsed = snapshot.timestampMs - lastInspectTimestampMs
        if (elapsed >= staticNoiseCoalesceMs) {
            inspectionEpoch++
            updateState(snapshot.packageName, combinedFingerprint, normalizedQuery, snapshot.timestampMs)
            return BrowserRecheckDecision(
                shouldInspectNow = true,
                reason = "Periodic / refresh recheck elapsed (${elapsed}ms)",
                inspectionEpoch = inspectionEpoch
            )
        }

        return BrowserRecheckDecision(
            shouldInspectNow = false,
            reason = "Identical static frame coalesced within ${staticNoiseCoalesceMs}ms",
            inspectionEpoch = inspectionEpoch
        )
    }

    private fun updateState(
        pkg: String,
        contentHash: Int,
        normalizedQuery: String,
        timestampMs: Long
    ) {
        lastPackage = pkg
        lastContentHash = contentHash
        lastQueryNormalized = normalizedQuery
        lastInspectTimestampMs = timestampMs
    }
}
