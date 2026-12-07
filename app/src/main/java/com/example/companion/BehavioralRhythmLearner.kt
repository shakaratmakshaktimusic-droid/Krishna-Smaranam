package com.example.companion

import android.os.SystemClock
import com.example.data.local.FastBlockStateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Event-driven, privacy-preserving 24-hour rhythm learner.
 * Only coarse category aggregates are persisted; package names, URLs and screen text are not.
 */
class BehavioralRhythmLearner(
    private val memoryRepository: CompanionMemoryRepository,
    private val stateStore: FastBlockStateStore
) {
    private val mutableSnapshot = MutableStateFlow(BehavioralRhythmSnapshot())
    val snapshot: StateFlow<BehavioralRhythmSnapshot> = mutableSnapshot.asStateFlow()

    private var lastObservedBucket = AppBehaviorBucket.OTHER
    private var continuousNonStudyStartedElapsedMs = 0L
    private var lastPersistedMinuteElapsedMs = 0L
    private var practicalSevaSessionsToday = 0

    suspend fun onForegroundBucketObserved(bucket: AppBehaviorBucket): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return publishDisabled()
        val now = SystemClock.elapsedRealtime()
        val isStudy = bucket in STUDY_BUCKETS

        if (isStudy) {
            continuousNonStudyStartedElapsedMs = 0L
        } else if (continuousNonStudyStartedElapsedMs == 0L ||
            (lastObservedBucket in STUDY_BUCKETS && bucket !in STUDY_BUCKETS)) {
            continuousNonStudyStartedElapsedMs = now
        }

        if (lastPersistedMinuteElapsedMs == 0L) {
            lastPersistedMinuteElapsedMs = now
        } else {
            val elapsed = now - lastPersistedMinuteElapsedMs
            if (elapsed >= MINUTE_MS) {
                val (key, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
                val minutes = (elapsed / MINUTE_MS).toInt().coerceIn(1, 5)
                memoryRepository.upsertHourlyBehaviorSlot(
                    hourSlotKey = key,
                    isWeekend = weekend,
                    hourOfDay = hour,
                    addActiveUsageMinutes = minutes,
                    addFocusMinutes = if (isStudy) minutes else 0
                )
                lastPersistedMinuteElapsedMs = now
            }
        }
        lastObservedBucket = bucket
        return refreshSnapshot()
    }

    suspend fun onRiskOrShieldEvent(
        targetSurfaceTag: String = "PROTECTION_EVENT",
        isPreLoadBlock: Boolean = false
    ): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return publishDisabled()
        val (key, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
        memoryRepository.upsertHourlyBehaviorSlot(
            hourSlotKey = key,
            isWeekend = weekend,
            hourOfDay = hour,
            addPreLoadBlocks = if (isPreLoadBlock) 1 else 0,
            addDistractionPauses = if (isPreLoadBlock) 0 else 1,
            triggerChainKey = targetSurfaceTag.take(40)
        )
        return refreshSnapshot()
    }

    suspend fun onPracticalSevaActivated(): BehavioralRhythmSnapshot {
        practicalSevaSessionsToday++
        resetContinuousAttachmentTimer()
        return refreshSnapshot()
    }

    suspend fun onFocusCompleted(durationMinutes: Int): BehavioralRhythmSnapshot {
        val minutes = durationMinutes.coerceIn(0, 240)
        if (stateStore.isBehavioralLearningEnabled() && minutes > 0) {
            val (key, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
            memoryRepository.upsertHourlyBehaviorSlot(
                hourSlotKey = key,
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
        val enabled = stateStore.isBehavioralLearningEnabled()
        if (!enabled) return publishDisabled()
        val profiles = memoryRepository.getAllHourlyBehaviorProfiles()
        val peakUsage = profiles.groupBy { it.hourOfDay }
            .mapValues { (_, rows) -> rows.sumOf { it.activeUsageMinutes } }
        val peakFocus = profiles.groupBy { it.hourOfDay }
            .mapValues { (_, rows) -> rows.sumOf { it.focusMinutes } }
        val risk = profiles.groupBy { it.hourOfDay }
            .mapValues { (_, rows) -> rows.sumOf { it.preLoadBlocks + it.distractionPauses + it.rapidScrollBursts } }
        val currentMinutes = currentContinuousNonStudyMinutes()
        val highRiskHours = risk.filterValues { it >= 3 }.keys.sorted()
        val posture = when {
            currentMinutes >= 45 -> AdaptiveVigilancePosture.ATTACHMENT_ALERT
            highRiskHours.contains(CompanionMemoryRepository.currentHourSlotKey().third) ->
                AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE
            (peakFocus.maxByOrNull { it.value }?.value ?: 0) >= 20 -> AdaptiveVigilancePosture.FOCUSED
            else -> AdaptiveVigilancePosture.CALM
        }
        val topChains = profiles.flatMap { profile ->
            profile.triggerChainCountsCsv.split(',').mapNotNull { token ->
                val split = token.lastIndexOf('=')
                if (split <= 0) null else token.substring(0, split) to
                    (token.substring(split + 1).toIntOrNull() ?: 0)
            }
        }.groupBy({ it.first }, { it.second })
            .mapValues { (_, counts) -> counts.sum() }
            .toList().sortedByDescending { it.second }.take(5)

        val result = BehavioralRhythmSnapshot(
            posture = posture,
            peakUsageHours = peakUsage.toList().sortedByDescending { it.second }.take(3).map { it.first },
            peakFocusHours = peakFocus.toList().sortedByDescending { it.second }.take(3).map { it.first },
            highRiskHours = highRiskHours,
            topTriggerChains = topChains,
            continuousNonStudyMinutes = currentMinutes,
            practicalSevaSessionsToday = practicalSevaSessionsToday,
            learningEnabled = true,
            summaryNote = when (posture) {
                AdaptiveVigilancePosture.ATTACHMENT_ALERT -> "A long continuous non-study session is underway. Consider putting the phone down for practical seva."
                AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE -> "A locally observed higher-risk time window; protection remains active."
                AdaptiveVigilancePosture.FOCUSED -> "Your local history shows a useful focus window."
                AdaptiveVigilancePosture.CALM -> "Learning your natural daily rhythm locally, using coarse aggregate signals only."
            }
        )
        mutableSnapshot.value = result
        return result
    }

    suspend fun clearLearnedRhythm() {
        memoryRepository.clearHourlyBehaviorProfiles()
        practicalSevaSessionsToday = 0
        resetContinuousAttachmentTimer()
        mutableSnapshot.value = BehavioralRhythmSnapshot()
    }

    fun resetContinuousAttachmentTimer() {
        continuousNonStudyStartedElapsedMs = 0L
        lastPersistedMinuteElapsedMs = SystemClock.elapsedRealtime()
    }

    fun currentContinuousNonStudyMinutes(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Int {
        val started = continuousNonStudyStartedElapsedMs
        return if (started <= 0L || lastObservedBucket in STUDY_BUCKETS) 0
        else ((nowElapsedMs - started).coerceAtLeast(0L) / MINUTE_MS).toInt()
    }

    private fun publishDisabled(): BehavioralRhythmSnapshot {
        return BehavioralRhythmSnapshot(learningEnabled = false,
            summaryNote = "Local behavioral learning is paused; protection remains active.")
            .also { mutableSnapshot.value = it }
    }

    private companion object {
        const val MINUTE_MS = 60_000L
        val STUDY_BUCKETS = setOf(
            AppBehaviorBucket.DEVOTIONAL_STUDY,
            AppBehaviorBucket.PRODUCTIVE_UTILITY
        )
    }
}