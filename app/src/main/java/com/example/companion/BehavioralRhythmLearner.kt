package com.example.companion

import android.os.SystemClock
import com.example.data.local.FastBlockStateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Privacy-preserving, event-driven learner for the Companion's local 24-hour rhythm.
 *
 * Only aggregate counters and coarse app-category buckets are persisted. Package names,
 * URLs, screen text and conversation content are never stored by this class.
 */
class BehavioralRhythmLearner(
    private val memoryRepository: CompanionMemoryRepository,
    private val stateStore: FastBlockStateStore
) {
    private val mutableSnapshot = MutableStateFlow(BehavioralRhythmSnapshot())
    val snapshot: StateFlow<BehavioralRhythmSnapshot> = mutableSnapshot.asStateFlow()

    private var lastObservationElapsedMs: Long = 0L
    private var lastObservedBucket: AppBehaviorBucket = AppBehaviorBucket.OTHER
    private var continuousNonStudyStartedElapsedMs: Long = 0L
    private var lastPersistedMinuteElapsedMs: Long = 0L

    /**
     * Records coarse foreground activity at most once per completed minute.
     * Callers may invoke this from accessibility events; this method performs no polling.
     */
    suspend fun onForegroundBucketObserved(bucket: AppBehaviorBucket): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return mutableSnapshot.value

        val now = SystemClock.elapsedRealtime()
        val isStudy = bucket == AppBehaviorBucket.DEVOTIONAL_STUDY ||
            bucket == AppBehaviorBucket.PRODUCTIVE_UTILITY

        if (isStudy) {
            continuousNonStudyStartedElapsedMs = 0L
        } else if (continuousNonStudyStartedElapsedMs == 0L || lastObservedBucket != bucket && lastObservedBucket in STUDY_BUCKETS) {
            continuousNonStudyStartedElapsedMs = now
        }

        val elapsedSinceLastPersist = if (lastPersistedMinuteElapsedMs == 0L) {
            0L
        } else {
            now - lastPersistedMinuteElapsedMs
        }

        if (lastPersistedMinuteElapsedMs == 0L) {
            lastPersistedMinuteElapsedMs = now
        } else if (elapsedSinceLastPersist >= MINUTE_MS) {
            val (slotKey, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
            val wholeMinutes = (elapsedSinceLastPersist / MINUTE_MS).toInt().coerceAtMost(5)
            memoryRepository.upsertHourlyBehaviorSlot(
                hourSlotKey = slotKey,
                isWeekend = weekend,
                hourOfDay = hour,
                addActiveUsageMinutes = wholeMinutes,
                addFocusMinutes = if (isStudy) wholeMinutes else 0
            )
            lastPersistedMinuteElapsedMs = now
        }

        lastObservationElapsedMs = now
        lastObservedBucket = bucket
        return refreshSnapshot()
    }

    /** Records a shield event using only its broad category, never the intercepted content. */
    suspend fun onRiskOrShieldEvent(
        targetSurfaceTag: String = "PROTECTION_EVENT",
        isPreLoadBlock: Boolean = false
    ): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return mutableSnapshot.value
        val (slotKey, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
        memoryRepository.upsertHourlyBehaviorSlot(
            hourSlotKey = slotKey,
            isWeekend = weekend,
            hourOfDay = hour,
            addPreLoadBlocks = if (isPreLoadBlock) 1 else 0,
            addDistractionPauses = if (isPreLoadBlock) 0 else 1,
            triggerChainKey = targetSurfaceTag.take(40)
        )
        return refreshSnapshot()
    }

    suspend fun onPracticalSevaActivated(): BehavioralRhythmSnapshot {
        resetContinuousAttachmentTimer()
        return refreshSnapshot()
    }

    suspend fun onFocusCompleted(durationMinutes: Int): BehavioralRhythmSnapshot {
        val minutes = durationMinutes.coerceIn(0, 240)
        val (slotKey, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
        if (stateStore.isBehavioralLearningEnabled() && minutes > 0) {
            memoryRepository.upsertHourlyBehaviorSlot(
                hourSlotKey = slotKey,
                isWeekend = weekend,
                hourOfDay = hour,
                addFocusMinutes = minutes
            )
            memoryRepository.updateTodayBehavioralCounts(
                addFocusMinutes = minutes,
                addCompletedSessions = 1
            )
        }
        resetContinuousAttachmentTimer()
        return refreshSnapshot()
    }

    suspend fun refreshSnapshot(): BehavioralRhythmSnapshot {
        // Load the bounded local profile so the repository remains the single source of truth.
        // Snapshot posture stays conservative until the local profile has enough observations.
        if (stateStore.isBehavioralLearningEnabled()) {
            memoryRepository.getAllHourlyBehaviorProfiles()
        }
        return mutableSnapshot.value
    }

    suspend fun clearLearnedRhythm() {
        memoryRepository.clearHourlyBehaviorProfiles()
        resetContinuousAttachmentTimer()
        mutableSnapshot.value = BehavioralRhythmSnapshot()
    }

    fun resetContinuousAttachmentTimer() {
        continuousNonStudyStartedElapsedMs = 0L
        lastObservationElapsedMs = SystemClock.elapsedRealtime()
        lastPersistedMinuteElapsedMs = lastObservationElapsedMs
    }

    fun currentContinuousNonStudyMinutes(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Int {
        val started = continuousNonStudyStartedElapsedMs
        return if (started <= 0L || lastObservedBucket in STUDY_BUCKETS) {
            0
        } else {
            ((nowElapsedMs - started).coerceAtLeast(0L) / MINUTE_MS).toInt()
        }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        val STUDY_BUCKETS = setOf(
            AppBehaviorBucket.DEVOTIONAL_STUDY,
            AppBehaviorBucket.PRODUCTIVE_UTILITY
        )
    }
}
