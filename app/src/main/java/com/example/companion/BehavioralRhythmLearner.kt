package com.example.companion

import android.os.SystemClock
import com.example.data.local.FastBlockStateStore
import com.example.data.local.HourlyBehaviorProfileEntity
import java.util.Calendar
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
    private var lastSnapshotRefreshElapsedMs: Long = 0L
    private var lastObservedBucket: AppBehaviorBucket = AppBehaviorBucket.OTHER
    private var continuousNonStudyStartedElapsedMs: Long = 0L
    private var lastPersistedMinuteElapsedMs: Long = 0L

    /**
     * Records coarse foreground activity at most once per completed minute.
     * Callers may invoke this from accessibility events; this method performs no polling.
     */
    suspend fun onForegroundBucketObserved(bucket: AppBehaviorBucket): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return publishLearningDisabled()

        val now = SystemClock.elapsedRealtime()
        val firstObservation = lastObservationElapsedMs == 0L
        val bucketChanged = firstObservation || bucket != lastObservedBucket
        val isStudy = bucket in STUDY_BUCKETS

        if (isStudy) {
            continuousNonStudyStartedElapsedMs = 0L
        } else if (
            continuousNonStudyStartedElapsedMs == 0L ||
            (bucketChanged && lastObservedBucket in STUDY_BUCKETS)
        ) {
            continuousNonStudyStartedElapsedMs = now
        }

        var persistedMinute = false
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
                addFocusMinutes = if (lastObservedBucket in STUDY_BUCKETS) wholeMinutes else 0
            )
            lastPersistedMinuteElapsedMs = now
            persistedMinute = true
        }

        lastObservationElapsedMs = now
        lastObservedBucket = bucket

        return if (
            bucketChanged ||
            persistedMinute ||
            lastSnapshotRefreshElapsedMs == 0L ||
            now - lastSnapshotRefreshElapsedMs >= MINUTE_MS
        ) {
            refreshSnapshot()
        } else {
            mutableSnapshot.value.copy(
                continuousNonStudyMinutes = currentContinuousNonStudyMinutes(now)
            ).also { mutableSnapshot.value = it }
        }
    }

    /** Records a shield event using only its broad category, never the intercepted content. */
    suspend fun onRiskOrShieldEvent(
        targetSurfaceTag: String = "PROTECTION_EVENT",
        isPreLoadBlock: Boolean = false
    ): BehavioralRhythmSnapshot {
        if (!stateStore.isBehavioralLearningEnabled()) return publishLearningDisabled()
        val (slotKey, weekend, hour) = CompanionMemoryRepository.currentHourSlotKey()
        memoryRepository.upsertHourlyBehaviorSlot(
            hourSlotKey = slotKey,
            isWeekend = weekend,
            hourOfDay = hour,
            addPreLoadBlocks = if (isPreLoadBlock) 1 else 0,
            addDistractionPauses = if (isPreLoadBlock) 0 else 1,
            triggerChainKey = sanitizeTriggerTag(targetSurfaceTag)
        )
        return refreshSnapshot()
    }

    suspend fun onPracticalSevaActivated(): BehavioralRhythmSnapshot {
        resetContinuousAttachmentTimer()
        lastObservedBucket = AppBehaviorBucket.DEVOTIONAL_STUDY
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
        if (!stateStore.isBehavioralLearningEnabled()) return publishLearningDisabled()

        val profiles = memoryRepository.getAllHourlyBehaviorProfiles()
        val now = Calendar.getInstance()
        val threshold = stateStore.readAutoInvokeConfig().attachmentThresholdMinutes
        val computed = calculateSnapshot(
            profiles = profiles,
            currentHour = now.get(Calendar.HOUR_OF_DAY),
            continuousNonStudyMinutes = currentContinuousNonStudyMinutes(),
            attachmentThresholdMinutes = threshold,
            learningEnabled = true
        )
        mutableSnapshot.value = computed
        lastSnapshotRefreshElapsedMs = SystemClock.elapsedRealtime()
        return computed
    }

    suspend fun clearLearnedRhythm() {
        memoryRepository.clearHourlyBehaviorProfiles()
        resetContinuousAttachmentTimer()
        mutableSnapshot.value = calculateSnapshot(
            profiles = emptyList(),
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            continuousNonStudyMinutes = 0,
            attachmentThresholdMinutes = stateStore.readAutoInvokeConfig().attachmentThresholdMinutes,
            learningEnabled = stateStore.isBehavioralLearningEnabled()
        )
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

    private fun publishLearningDisabled(): BehavioralRhythmSnapshot {
        return BehavioralRhythmSnapshot(
            learningEnabled = false,
            summaryNote = "Behavioral rhythm learning is disabled. No activity profile is being updated."
        ).also { mutableSnapshot.value = it }
    }

    companion object {
        private const val MINUTE_MS = 60_000L
        private fun sanitizeTriggerTag(raw: String): String {
            val normalized = raw.trim().uppercase(java.util.Locale.ROOT)
            return if (normalized.matches(Regex("[A-Z][A-Z0-9_]{0,39}"))) {
                normalized
            } else {
                "OTHER_PROTECTION_EVENT"
            }
        }

        private val STUDY_BUCKETS = setOf(
            AppBehaviorBucket.DEVOTIONAL_STUDY,
            AppBehaviorBucket.PRODUCTIVE_UTILITY
        )

        /** Pure aggregation function so the 24-hour learner can be verified without Android services. */
        internal fun calculateSnapshot(
            profiles: List<HourlyBehaviorProfileEntity>,
            currentHour: Int,
            continuousNonStudyMinutes: Int,
            attachmentThresholdMinutes: Int,
            learningEnabled: Boolean
        ): BehavioralRhythmSnapshot {
            if (!learningEnabled) {
                return BehavioralRhythmSnapshot(
                    learningEnabled = false,
                    summaryNote = "Behavioral rhythm learning is disabled. No activity profile is being updated."
                )
            }

            val usageByHour = IntArray(24)
            val focusByHour = IntArray(24)
            val riskByHour = IntArray(24)
            val triggerCounts = LinkedHashMap<String, Int>()

            profiles.forEach { profile ->
                val hour = profile.hourOfDay.coerceIn(0, 23)
                usageByHour[hour] += profile.activeUsageMinutes.coerceAtLeast(0)
                focusByHour[hour] += profile.focusMinutes.coerceAtLeast(0)
                riskByHour[hour] +=
                    profile.distractionPauses.coerceAtLeast(0) +
                    profile.rapidScrollBursts.coerceAtLeast(0) +
                    (profile.preLoadBlocks.coerceAtLeast(0) * 2) +
                    (profile.attachmentAlerts.coerceAtLeast(0) * 2)

                profile.triggerChainCountsCsv.split(',').forEach { token ->
                    val separator = token.lastIndexOf('=')
                    if (separator > 0 && separator < token.lastIndex) {
                        val key = token.substring(0, separator).trim().take(48)
                        val count = token.substring(separator + 1).trim().toIntOrNull() ?: 0
                        if (key.isNotBlank() && count > 0) {
                            triggerCounts[key] = (triggerCounts[key] ?: 0) + count
                        }
                    }
                }
            }

            fun topHours(values: IntArray): List<Int> =
                values.indices
                    .filter { values[it] > 0 }
                    .sortedWith(compareByDescending<Int> { values[it] }.thenBy { it })
                    .take(3)

            val peakUsageHours = topHours(usageByHour)
            val peakFocusHours = topHours(focusByHour)
            val highRiskHours = topHours(riskByHour)
            val current = currentHour.coerceIn(0, 23)
            val continuous = continuousNonStudyMinutes.coerceAtLeast(0)
            val threshold = attachmentThresholdMinutes.coerceIn(5, 240)

            val posture = when {
                continuous >= threshold -> AdaptiveVigilancePosture.ATTACHMENT_ALERT
                riskByHour[current] >= 3 -> AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE
                current in peakFocusHours -> AdaptiveVigilancePosture.FOCUSED
                else -> AdaptiveVigilancePosture.CALM
            }

            val note = when (posture) {
                AdaptiveVigilancePosture.ATTACHMENT_ALERT ->
                    "Continuous non-study screen time has crossed your configured detachment threshold."
                AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE ->
                    "This hour has recurring local protection or distraction signals; pre-load safeguards remain active."
                AdaptiveVigilancePosture.FOCUSED ->
                    "This is one of your strongest locally observed focus hours."
                AdaptiveVigilancePosture.CALM ->
                    if (profiles.isEmpty()) {
                        "Learning your natural daily focus and vulnerability rhythm locally on this device."
                    } else {
                        "Local aggregate rhythm updated. No strong risk or focus signal is present for this hour."
                    }
            }

            return BehavioralRhythmSnapshot(
                posture = posture,
                peakUsageHours = peakUsageHours,
                peakFocusHours = peakFocusHours,
                highRiskHours = highRiskHours,
                topTriggerChains = triggerCounts.entries
                    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                    .take(4)
                    .map { it.key to it.value },
                continuousNonStudyMinutes = continuous,
                learningEnabled = true,
                summaryNote = note
            )
        }
    }
}
