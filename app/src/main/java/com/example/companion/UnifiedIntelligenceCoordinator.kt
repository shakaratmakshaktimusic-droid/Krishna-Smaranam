package com.example.companion

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.DailyBehavioralSummaryEntity
import com.example.data.local.FastBlockStateStore
import com.example.semantic.SemanticIntent
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import com.example.vision.OnDeviceVisualClassifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Central Unified Multi-Model Intelligence Coordinator for Smaranam.
 *
 * Acts as ONE coherent brain coordinating all specialised models & subsystems:
 *  - Deterministic Shield (`BlockDecisionEngine`, `StrictModePolicy`, `YouTubeStudyEngine`)
 *  - Language & Semantic Specialist (`SemanticIntentEngine`)
 *  - Visual Recognition Specialist (`OnDeviceVisualClassifier`, `VisualContentDecisionEngine`)
 *  - Behavioral & Personal Growth Specialist (`BehavioralGrowthEngine`)
 *  - Authentic Gaudiya Vaishnava Scripture Corpus (`KrishnaSmaranamCatalog`, `VedabaseVerseService`)
 *  - Bounded Local Memory Specialist (`CompanionMemoryRepository`)
 *  - Autonomous Research Specialist (`CompanionResearchAgent`)
 *  - Optional Cloud Reasoning Specialist (`DisabledCloudSpecialist` until explicitly approved)
 *
 * Resource & Privacy Design (4 GB RAM minimum target):
 *  - Strictly event-driven — ZERO continuous polling loops, ZERO background wake-locks.
 *  - Shared RAM-only context blackboard avoids redundant cross-model inference.
 *  - Batches behavioral counters in memory and flushes to Room periodically or on session/screen-off.
 *  - Automatically degrades gracefully if any specialist is offline, low-memory, or unavailable.
 */
class UnifiedIntelligenceCoordinator(
    private val context: Context?,
    private val fastStore: FastBlockStateStore?,
    private val memoryRepository: CompanionMemoryRepository,
    private val semanticIntentEngine: SemanticIntentEngine,
    private val visualClassifier: OnDeviceVisualClassifier?,
    private val behavioralGrowthEngine: BehavioralGrowthEngine = BehavioralGrowthEngine(),
    private val researchAgent: CompanionResearchAgent = CompanionResearchAgent(semanticIntentEngine),
    private val cloudSpecialist: OptionalCloudSpecialist = DisabledCloudSpecialist,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val stateLock = Any()

    // Controlled RAM-only shared context blackboard
    private val _sharedContext = MutableStateFlow(SharedIntelligenceContext())
    val sharedContext: StateFlow<SharedIntelligenceContext> = _sharedContext.asStateFlow()

    // Current proactive companion state observed by Today & Companion UI
    private val _companionPulse = MutableStateFlow(CompanionPulse())
    val companionPulse: StateFlow<CompanionPulse> = _companionPulse.asStateFlow()

    // Autonomy settings state
    private val _autonomyConfig = MutableStateFlow(
        fastStore?.readCompanionAutonomyConfig() ?: CompanionAutonomyConfig()
    )
    val autonomyConfig: StateFlow<CompanionAutonomyConfig> = _autonomyConfig.asStateFlow()

    // Rolling event timestamps in RAM (bounded, zero private content)
    private val scrollTimestampsElapsed = ArrayDeque<Long>(32)
    private val recentScrollBurstTimestamps = ArrayDeque<Long>(16)
    private val recentDistractionTimestamps = ArrayDeque<Long>(24)

    // Batched pending Room deltas (avoids SQLite writes on every accessibility event!)
    private val pendingDistractionDelta = AtomicInteger(0)
    private val pendingScrollBurstDelta = AtomicInteger(0)
    private val pendingStudySeconds = AtomicInteger(0)

    @Volatile
    private var lastForegroundBucket: AppBehaviorBucket = AppBehaviorBucket.OTHER

    @Volatile
    private var lastForegroundPackageHash: Int = 0

    @Volatile
    private var lastForegroundObservedElapsedMs: Long = 0L

    @Volatile
    private var lastDbFlushElapsedMs: Long = 0L

    @Volatile
    private var lastPulseRefreshWallMs: Long = 0L

    @Volatile
    private var lastScrollBurstRecordedElapsedMs: Long = 0L

    @Volatile
    private var cachedRecentSummaries: List<DailyBehavioralSummaryEntity> = emptyList()

    @Volatile
    private var cachedMemories: List<CompanionMemoryEntity> = emptyList()

    /**
     * Initializes local memory & behavioral baseline asynchronously on app start.
     */
    fun initializeAsync() {
        scope.launch {
            runCatching {
                cachedMemories = memoryRepository.getAllMemories()
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                refreshPowerState()
                rebuildPulse(force = true)
            }
        }
    }

    /**
     * O(1) event-driven hook called by [com.example.blocker.FreedomAccessibilityService] when
     * foreground window changes or user scrolls rapidly. Never runs heavy inference or Room IO
     * on the calling thread.
     */
    fun observeForegroundOrScrollEvent(
        packageName: String,
        isScrollEvent: Boolean,
        isFocusSessionActive: Boolean,
        isStrictModeActive: Boolean,
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ) {
        if (packageName.isBlank()) return
        val bucket = behavioralGrowthEngine.classifyPackageBucket(packageName)
        val pkgHash = packageName.hashCode()

        var scrollBurstTriggered = false
        synchronized(stateLock) {
            // Accumulate study time cleanly when transitioning from a study/devotional app
            if (lastForegroundObservedElapsedMs > 0L &&
                lastForegroundBucket == AppBehaviorBucket.DEVOTIONAL_STUDY
            ) {
                val deltaSec = ((nowElapsedMs - lastForegroundObservedElapsedMs) / 1000L)
                    .coerceIn(0L, 180L).toInt()
                if (deltaSec > 0) {
                    pendingStudySeconds.addAndGet(deltaSec)
                }
            }
            lastForegroundBucket = bucket
            lastForegroundPackageHash = pkgHash
            lastForegroundObservedElapsedMs = nowElapsedMs

            if (isScrollEvent && (bucket == AppBehaviorBucket.SOCIAL_FEED ||
                    bucket == AppBehaviorBucket.VIDEO_MEDIA ||
                    bucket == AppBehaviorBucket.BROWSER_GENERAL)
            ) {
                val windowCutoff = nowElapsedMs - 45_000L
                while (scrollTimestampsElapsed.isNotEmpty() && scrollTimestampsElapsed.first() < windowCutoff) {
                    scrollTimestampsElapsed.removeFirst()
                }
                if (scrollTimestampsElapsed.size >= 32) {
                    scrollTimestampsElapsed.removeFirst()
                }
                scrollTimestampsElapsed.addLast(nowElapsedMs)

                // 18+ scroll events within 45 seconds indicates restless rapid scrolling (doomscrolling)
                if (scrollTimestampsElapsed.size >= 18 &&
                    (lastScrollBurstRecordedElapsedMs == 0L ||
                        (nowElapsedMs - lastScrollBurstRecordedElapsedMs) >= 180_000L)
                ) {
                    lastScrollBurstRecordedElapsedMs = nowElapsedMs
                    scrollTimestampsElapsed.clear()
                    recentScrollBurstTimestamps.addLast(nowElapsedMs)
                    pendingScrollBurstDelta.incrementAndGet()
                    scrollBurstTriggered = true
                }
            }

            // Prune 15m/30m RAM windows
            val cutoff15m = nowElapsedMs - 15L * 60_000L
            while (recentScrollBurstTimestamps.isNotEmpty() && recentScrollBurstTimestamps.first() < cutoff15m) {
                recentScrollBurstTimestamps.removeFirst()
            }
            val cutoff30m = nowElapsedMs - 30L * 60_000L
            while (recentDistractionTimestamps.isNotEmpty() && recentDistractionTimestamps.first() < cutoff30m) {
                recentDistractionTimestamps.removeFirst()
            }

            _sharedContext.value = _sharedContext.value.copy(
                activeBucket = bucket,
                activePackageHash = pkgHash,
                recentScrollBurstsLast15m = recentScrollBurstTimestamps.size,
                recentDistractionPausesLast30m = recentDistractionTimestamps.size,
                continuousStudyMinutes = pendingStudySeconds.get() / 60,
                isFocusSessionActive = isFocusSessionActive,
                isStrictModeActive = isStrictModeActive
            )
        }

        if (scrollBurstTriggered || (nowElapsedMs - lastDbFlushElapsedMs) >= 120_000L) {
            flushPendingBehavioralDeltasAsync(nowElapsedMs)
        }
    }

    /**
     * Multi-Model Cross-Verification Gateway:
     * Combines findings from Deterministic Shield, Semantic Engine, and On-Device Visual ML,
     * resolves conflicts strictly through [GovernancePolicyEngine], caches abstract verdict state
     * in [SharedIntelligenceContext] to avoid redundant inference, and updates behavioral growth.
     */
    fun coordinateProtectionCrossCheck(
        packageName: String,
        category: ProtectionSignalCategory,
        input: GovernancePolicyEngine.SpecialistVerdictInput,
        semanticIntent: SemanticIntent = SemanticIntent.NEUTRAL_CONVERSATION,
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): CrossVerificationOutcome {
        val pkgHash = packageName.hashCode()
        val currentCtx = _sharedContext.value

        // Redundancy guard: if same package just produced an identical deterministic/visual UNSAFE
        // within 1.5s, return unified outcome immediately without redundant work.
        val isDuplicateRecentUnsafe = currentCtx.activePackageHash == pkgHash &&
            input.deterministicBlocked &&
            (nowElapsedMs - currentCtx.lastDeterministicBlockedAtMs) in 0L..1_500L

        val outcome = GovernancePolicyEngine.resolveProtectionConflict(input).copy(
            skippedRedundantWork = isDuplicateRecentUnsafe
        )

        synchronized(stateLock) {
            if (outcome.finalVerdict == AiVerdict.UNSAFE && !isDuplicateRecentUnsafe) {
                if (recentDistractionTimestamps.size >= 24) {
                    recentDistractionTimestamps.removeFirst()
                }
                recentDistractionTimestamps.addLast(nowElapsedMs)
                pendingDistractionDelta.incrementAndGet()
            }

            _sharedContext.value = _sharedContext.value.copy(
                activePackageHash = pkgHash,
                lastSemanticVerdict = input.semanticVerdict ?: _sharedContext.value.lastSemanticVerdict,
                lastSemanticIntent = if (input.semanticVerdict != null) semanticIntent else _sharedContext.value.lastSemanticIntent,
                lastSemanticConfidence = if (input.semanticVerdict != null) input.semanticConfidence else _sharedContext.value.lastSemanticConfidence,
                lastSemanticAtMs = if (input.semanticVerdict != null) nowElapsedMs else _sharedContext.value.lastSemanticAtMs,
                lastVisualVerdict = input.visualVerdict ?: _sharedContext.value.lastVisualVerdict,
                lastVisualConfidence = if (input.visualVerdict != null) input.visualConfidence else _sharedContext.value.lastVisualConfidence,
                lastVisualAtMs = if (input.visualVerdict != null) nowElapsedMs else _sharedContext.value.lastVisualAtMs,
                lastDeterministicBlockedAtMs = if (input.deterministicBlocked) nowElapsedMs else _sharedContext.value.lastDeterministicBlockedAtMs,
                recentDistractionPausesLast30m = recentDistractionTimestamps.size
            )
        }

        if (outcome.finalVerdict == AiVerdict.UNSAFE && !isDuplicateRecentUnsafe) {
            flushPendingBehavioralDeltasAsync(nowElapsedMs)
        }

        return outcome
    }

    /**
     * Records positive focus session completion to recognize and reinforce user growth.
     */
    fun onFocusSessionCompleted(durationMinutes: Int, strictMode: Boolean, blockedAttempts: Int) {
        if (durationMinutes <= 0) return
        _sharedContext.update { it.copy(isFocusSessionActive = false, isStrictModeActive = false) }
        scope.launch {
            runCatching {
                memoryRepository.updateTodayBehavioralCounts(
                    addFocusMinutes = durationMinutes,
                    addCompletedSessions = 1
                )
                if (durationMinutes >= 25) {
                    memoryRepository.recordLearnedPatternIfSelective(
                        category = MemoryCategory.HABIT_PATTERN,
                        title = "Steady focus rhythm",
                        content = "Completed a $durationMinutes-minute ${if (strictMode) "Locked " else ""}focus session with $blockedAttempts distraction pauses.",
                        helpfulDelta = 1
                    )
                }
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                cachedMemories = memoryRepository.getAllMemories()
                rebuildPulse(force = true)
            }
        }
    }

    /**
     * Records active session start/stop state so the companion stays quiet during concentration.
     */
    fun onFocusSessionStateChanged(active: Boolean, strictMode: Boolean) {
        _sharedContext.update { it.copy(isFocusSessionActive = active, isStrictModeActive = strictMode) }
        scope.launch { rebuildPulse(force = true) }
    }

    /**
     * Records daily sadhana progress (japa, scripture reading, sadhu-sanga) to appreciate consistency.
     */
    fun onSadhanaProgressChanged(completedCount: Int, totalCount: Int) {
        scope.launch {
            runCatching {
                memoryRepository.updateTodayBehavioralCounts(
                    setSadhanaCompleted = completedCount,
                    setSadhanaTotal = totalCount
                )
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                rebuildPulse(force = true)
            }
        }
    }

    /**
     * User feedback loop ("Helpful" vs "Quiet / Not now") — adapts intervention cadence and style
     * while NEVER weakening Tier 1–3 privacy, spiritual, or protection policies.
     */
    fun recordInterventionFeedback(helpful: Boolean, kind: CompanionInterventionKind) {
        val nowWall = System.currentTimeMillis()
        if (!helpful) {
            fastStore?.setLastCompanionNudgeAtMs(nowWall)
        }
        scope.launch {
            runCatching {
                memoryRepository.updateTodayBehavioralCounts(
                    addHelpfulNudges = if (helpful) 1 else 0,
                    addDismissedNudges = if (!helpful) 1 else 0
                )
                memoryRepository.recordLearnedPatternIfSelective(
                    category = MemoryCategory.INTERVENTION_FEEDBACK,
                    title = if (helpful) "Prefers ${kind.label}" else "Keep ${kind.label} quieter",
                    content = if (helpful) {
                        "User found ${kind.label.lowercase()} supportive."
                    } else {
                        "User asked for fewer interruptions during ${kind.label.lowercase()}; extending cooldown."
                    },
                    helpfulDelta = if (helpful) 1 else -1
                )
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                cachedMemories = memoryRepository.getAllMemories()
                rebuildPulse(force = true)
            }
        }
    }

    fun updateAutonomyConfig(transform: (CompanionAutonomyConfig) -> CompanionAutonomyConfig) {
        val updated = transform(_autonomyConfig.value)
        _autonomyConfig.value = updated
        fastStore?.writeCompanionAutonomyConfig(updated)
        scope.launch { rebuildPulse(force = true) }
    }

    suspend fun runAutonomousResearch(query: String): ResearchReport {
        val memories = runCatching { memoryRepository.getAllMemories() }.getOrDefault(cachedMemories)
        cachedMemories = memories
        val goalHints = memories
            .filter { it.category == MemoryCategory.GOAL.id || it.category == MemoryCategory.STUDY_INTEREST.id }
            .map { "${it.title}: ${it.content}" }
            .take(5)
        return researchAgent.research(
            rawQuery = query,
            onlineResearchAllowed = _autonomyConfig.value.onlineResearchEnabled,
            memoryHints = goalHints
        )
    }

    fun refreshPulseAsync(force: Boolean = false) {
        scope.launch {
            runCatching {
                cachedMemories = memoryRepository.getAllMemories()
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                refreshPowerState()
                rebuildPulse(force = force)
            }
        }
    }

    /**
     * Called on screen-off or OS memory trim to flush aggregated counts cleanly and free RAM.
     */
    fun onScreenOffOrMemoryPressure() {
        synchronized(stateLock) {
            scrollTimestampsElapsed.clear()
        }
        flushPendingBehavioralDeltasAsync(SystemClock.elapsedRealtime())
    }

    private fun flushPendingBehavioralDeltasAsync(nowElapsedMs: Long) {
        lastDbFlushElapsedMs = nowElapsedMs
        val distractions = pendingDistractionDelta.getAndSet(0)
        val scrolls = pendingScrollBurstDelta.getAndSet(0)
        val studyMins = pendingStudySeconds.get() / 60
        if (studyMins > 0) {
            pendingStudySeconds.addAndGet(-studyMins * 60)
        }
        if (distractions == 0 && scrolls == 0 && studyMins == 0) return

        scope.launch {
            runCatching {
                memoryRepository.updateTodayBehavioralCounts(
                    addDistractionPauses = distractions,
                    addRapidScrollBursts = scrolls,
                    addStudyMinutes = studyMins
                )
                cachedRecentSummaries = memoryRepository.getRecentDailySummaries()
                rebuildPulse(force = false)
            }
        }
    }

    private fun refreshPowerState() {
        val ctx = context ?: return
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = pm?.isPowerSaveMode == true
        val batteryIntent = runCatching {
            ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val lowBattery = isPowerSave || pct <= 20
        _sharedContext.update { it.copy(isLowBatteryMode = lowBattery) }
    }

    private fun rebuildPulse(force: Boolean) {
        val nowWall = System.currentTimeMillis()
        if (!force && (nowWall - lastPulseRefreshWallMs) < 15_000L) return
        lastPulseRefreshWallMs = nowWall

        val todayKey = CompanionMemoryRepository.todayIsoDateKey()
        val summaries = cachedRecentSummaries
        val todayEntity = summaries.firstOrNull { it.dateKey == todayKey }
        val prevEntities = summaries.filterNot { it.dateKey == todayKey }.take(14)

        val growth = behavioralGrowthEngine.computeGrowthSummary(
            today = todayEntity?.toAggregateInput(),
            previousDays = prevEntities.map { it.toAggregateInput() }
        )

        val totalHelpful = summaries.take(14).sumOf { it.helpfulNudges }
        val totalDismissed = summaries.take(14).sumOf { it.dismissedNudges }
        val feedback = BehavioralGrowthEngine.FeedbackAffinity(
            helpfulCount = totalHelpful,
            dismissedCount = totalDismissed,
            lastProactiveNudgeAtMs = fastStore?.getLastCompanionNudgeAtMs() ?: 0L
        )

        val activeGoals = cachedMemories
            .filter { it.category == MemoryCategory.GOAL.id || it.category == MemoryCategory.SPIRITUAL_PRACTICE.id }
            .map { it.title }
            .take(3)

        val specialists = buildSpecialistSnapshots(nowWall)
        val pulse = behavioralGrowthEngine.synthesizePulse(
            context = _sharedContext.value,
            growth = growth,
            autonomy = _autonomyConfig.value,
            feedback = feedback,
            specialists = specialists,
            activeGoals = activeGoals,
            nowWallMs = nowWall
        )
        _companionPulse.value = pulse
    }

    fun buildSpecialistSnapshots(nowWall: Long = System.currentTimeMillis()): List<SpecialistSnapshot> {
        val visualStats = visualClassifier?.stats?.value
        val visualHealth = when {
            visualStats == null -> SpecialistHealth.OFFLINE
            !visualStats.initError.isNullOrBlank() -> SpecialistHealth.DEGRADED
            !visualStats.degradedReason.isNullOrBlank() -> SpecialistHealth.DEGRADED
            else -> SpecialistHealth.READY
        }
        val visualDetail = when {
            visualStats == null -> "Offline visual engine not attached"
            !visualStats.initError.isNullOrBlank() -> "Fallback active: ${visualStats.initError}"
            !visualStats.degradedReason.isNullOrBlank() -> visualStats.degradedReason
            visualStats.framesAnalyzed > 0L -> "INT8 LiteRT · ${visualStats.framesAnalyzed} frames (~${visualStats.avgInferenceMs}ms)"
            else -> "INT8 LiteRT lazy-ready (nsfw, face, scene)"
        }

        val semTelemetry = semanticIntentEngine.telemetry.value
        val autonomy = _autonomyConfig.value

        return listOf(
            SpecialistSnapshot(
                role = SpecialistRole.DETERMINISTIC_PROTECTION,
                health = SpecialistHealth.READY,
                detail = "Authoritative URL, SafeSearch, OTT/Piracy & YouTube Study guard",
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.LANGUAGE_SEMANTIC,
                health = SpecialistHealth.READY,
                detail = "${semTelemetry.engineName} (${semTelemetry.totalEvaluations} evals)",
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.VISUAL_RECOGNITION,
                health = visualHealth,
                detail = visualDetail,
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.BEHAVIORAL_GROWTH,
                health = if (_sharedContext.value.isLowBatteryMode && autonomy.batteryAwareThrottling) {
                    SpecialistHealth.DEGRADED
                } else {
                    SpecialistHealth.READY
                },
                detail = if (_sharedContext.value.isLowBatteryMode) {
                    "Battery-saver mode · event-driven counts only"
                } else {
                    "Event-driven habit & personal growth baseline"
                },
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.SPIRITUAL_KNOWLEDGE,
                health = SpecialistHealth.READY,
                detail = "108 canonical Vedabase refs (BG, SB, CC, Upadesamrita)",
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.MEMORY_ADAPTATION,
                health = SpecialistHealth.READY,
                detail = "${cachedMemories.size}/${CompanionMemoryRepository.MAX_MEMORIES} local bounded memories",
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.RESEARCH_AGENT,
                health = if (autonomy.onlineResearchEnabled) SpecialistHealth.READY else SpecialistHealth.OFFLINE,
                detail = if (autonomy.onlineResearchEnabled) {
                    "Scripture + Wikipedia + Web + YouTube timestamp research"
                } else {
                    "Offline scripture-only research mode"
                },
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.OPTIONAL_CLOUD_REASONING,
                health = if (cloudSpecialist.isApprovedAndEnabled) SpecialistHealth.READY else SpecialistHealth.DISABLED_BY_PRIVACY,
                detail = cloudSpecialist.statusDetail,
                lastActiveMs = 0L
            )
        )
    }

    private fun DailyBehavioralSummaryEntity.toAggregateInput() = BehavioralGrowthEngine.DailyAggregateInput(
        dateKey = dateKey,
        focusMinutes = focusMinutes,
        completedSessions = completedSessions,
        distractionPauses = distractionPauses,
        rapidScrollBursts = rapidScrollBursts,
        studyMinutes = studyMinutes,
        sadhanaCompletedCount = sadhanaCompletedCount,
        sadhanaTotalCount = sadhanaTotalCount,
        helpfulNudges = helpfulNudges,
        dismissedNudges = dismissedNudges
    )
}
