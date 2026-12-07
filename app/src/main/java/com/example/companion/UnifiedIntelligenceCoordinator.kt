package com.example.companion

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import com.example.blocker.BlockedPlaybackQuarantine
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.DailyBehavioralSummaryEntity
import com.example.data.local.FastBlockStateStore
import com.example.domain.InAppAdultFilterEngine
import com.example.semantic.SemanticIntent
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import com.example.vision.OnDeviceVisualClassifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Central Unified Multi-Model Intelligence Coordinator for Smaranam.
 *
 * Acts as ONE coherent brain coordinating all specialised models & subsystems:
 *  - Deterministic Shield (`BlockDecisionEngine`, `StrictModePolicy`, `YouTubeStudyEngine`)
 *  - Language & Semantic Specialist (`SemanticIntentEngine`)
 *  - Visual Recognition Specialist (`OnDeviceVisualClassifier`, `VisualContentDecisionEngine`)
 *  - Behavioral & Personal Growth Specialist (`BehavioralGrowthEngine`)
 *  - Authentic Gaudiya Vaishnava Scripture & Situational Wisdom (`SituationalSpiritualWisdomEngine`)
 *  - Bounded Local Memory Specialist (`CompanionMemoryRepository`)
 *  - Autonomous Research & Pre-Load Inspector (`CompanionResearchAgent`, `PreLoadContentInspector`)
 *  - Selective Hybrid Cloud Reasoning Specialist (`FirebaseAiLogicSpecialist`, switched conversationally)
 *
 * Resource & Privacy Design (4–8 GB RAM target):
 *  - Strictly event-driven — ZERO continuous polling loops, ZERO background wake-locks.
 *  - Shared RAM-only context blackboard avoids redundant cross-model inference.
 *  - Local AI runs first and escalates to Firebase AI Logic ONLY when genuinely required or requested.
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
    private val preLoadInspector: PreLoadContentInspector = PreLoadContentInspector(semanticIntentEngine, visualClassifier),
    private val localConversationalEngine: LocalConversationalEngine = LocalConversationalEngine(),
    private val behavioralRhythmLearner: BehavioralRhythmLearner? = null,
    private val devotionalVisualFetcher: DevotionalVisualFetcher? = null,
    private val optionalLocalLlmBridge: OptionalLocalLlmBridge? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val stateLock = Any()

    @Volatile
    var agentOrchestrator: com.example.agent.AgentOrchestrator? = null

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

    // Local-first conversational reasoning backend mode (100% LOCAL_ONLY by default — independent of Gemini)
    private val _reasoningMode = MutableStateFlow(
        fastStore?.getReasoningBackendMode() ?: ReasoningBackendMode.LOCAL_ONLY
    )
    val reasoningMode: StateFlow<ReasoningBackendMode> = _reasoningMode.asStateFlow()
    val optionalCloudAvailable: Boolean
        get() = cloudSpecialist.isApprovedAndEnabled

    // Selected natural voice persona for optional Gemini Live Audio
    private val _voicePersona = MutableStateFlow(
        fastStore?.getCompanionVoicePersona() ?: CompanionVoicePersona.CHARON
    )
    val voicePersona: StateFlow<CompanionVoicePersona> = _voicePersona.asStateFlow()

    // Persisted multi-turn conversation history shared across all 4 entry points
    private val _conversationTurns = MutableStateFlow<List<CompanionTurn>>(emptyList())
    val conversationTurns: StateFlow<List<CompanionTurn>> = _conversationTurns.asStateFlow()

    // Live spoken / reviewable caption state shared across Companion Presence, Quick Settings & Voice Sheet
    private val _liveCaption = MutableStateFlow(LiveCaptionState())
    val liveCaption: StateFlow<LiveCaptionState> = _liveCaption.asStateFlow()

    // Suppresses proactive notifications while an interactive conversation is actively underway
    private val _isConversationActive = MutableStateFlow(false)
    val isConversationActive: StateFlow<Boolean> = _isConversationActive.asStateFlow()

    // Current ISKCON / Gaudiya Vaishnava devotional visual card (offline bundled + optional LiteRT-verified online darshan)
    private val _currentDevotionalVisual = MutableStateFlow<DevotionalVisualCard?>(
        devotionalVisualFetcher?.selectCardForContext(
            Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            AdaptiveVigilancePosture.CALM
        )
    )
    val currentDevotionalVisual: StateFlow<DevotionalVisualCard?> = _currentDevotionalVisual.asStateFlow()

    // Non-random situational spiritual wisdom card synced to current activity & context
    private val _currentWisdomCard = MutableStateFlow(
        SituationalSpiritualWisdomEngine.buildCard(
            SituationalSpiritualWisdomEngine.SpiritualSituation.GENERAL_REMEMBRANCE
        )
    )
    val currentWisdomCard: StateFlow<SituationalSpiritualWisdomEngine.SituationalWisdomCard> =
        _currentWisdomCard.asStateFlow()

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
                val persistedTurns = memoryRepository.getRecentConversationTurns().takeLast(24)
                if (persistedTurns.isNotEmpty() && _conversationTurns.value.isEmpty()) {
                    _conversationTurns.value = persistedTurns.map { entity ->
                        CompanionTurn(
                            id = entity.id.toString(),
                            isUser = entity.isUser,
                            text = entity.text,
                            backendLabel = entity.backendLabel,
                            timestampMs = entity.timestampMs,
                            entryPoint = entity.entryPoint
                        )
                    }
                }
                val rhythm = behavioralRhythmLearner?.refreshSnapshot() ?: BehavioralRhythmSnapshot()
                devotionalVisualFetcher?.let { fetcher ->
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    _currentDevotionalVisual.value = fetcher.selectCardForContext(hour, rhythm.posture)
                }
                refreshPowerState()
                rebuildPulse(force = true)
            }
        }
    }

    suspend fun refreshDevotionalVisual(allowOnline: Boolean): DevotionalVisualCard? {
        val fetcher = devotionalVisualFetcher ?: return _currentDevotionalVisual.value
        val onlineCard = if (allowOnline) fetcher.fetchFreshVerifiedIskconDarshan(true) else null
        val resolved = onlineCard ?: run {
            val offline = fetcher.getOfflineBundledCards()
            val curId = _currentDevotionalVisual.value?.id
            val nextIdx = (offline.indexOfFirst { it.id == curId } + 1) % offline.size
            offline[nextIdx]
        }
        _currentDevotionalVisual.value = resolved
        return resolved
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

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val wisdomCard = SituationalSpiritualWisdomEngine.selectForContext(
            sharedContext = _sharedContext.value,
            growth = growth,
            hourOfDay = hour
        )
        _currentWisdomCard.value = wisdomCard

        val specialists = buildSpecialistSnapshots(nowWall)
        val rawPulse = behavioralGrowthEngine.synthesizePulse(
            context = _sharedContext.value,
            growth = growth,
            autonomy = _autonomyConfig.value,
            feedback = feedback,
            specialists = specialists,
            activeGoals = activeGoals,
            nowWallMs = nowWall
        )
        val suppressedByActiveChat = _isConversationActive.value
        _companionPulse.value = rawPulse.copy(
            situationalWisdom = wisdomCard,
            shouldNotifyProactively = rawPulse.shouldNotifyProactively && !suppressedByActiveChat,
            autonomyPausedReason = if (suppressedByActiveChat) {
                "Notifications paused while conversation is active"
            } else {
                rawPulse.autonomyPausedReason
            }
        )
    }

    // -------------------------------------------------------------------------
    // Unified Conversational Companion (JARVIS / Ultron Hybrid Intelligence)
    // -------------------------------------------------------------------------

    fun setConversationActive(active: Boolean) {
        _isConversationActive.value = active
        if (active) {
            _companionPulse.update { it.copy(shouldNotifyProactively = false) }
        }
    }

    fun setReasoningMode(mode: ReasoningBackendMode) {
        _reasoningMode.value = mode
        fastStore?.setReasoningBackendMode(mode)
        _liveCaption.update {
            it.copy(activeBackendLabel = mode.label, updatedAtMs = System.currentTimeMillis())
        }
        scope.launch { rebuildPulse(force = true) }
    }

    fun setVoicePersona(persona: CompanionVoicePersona) {
        _voicePersona.value = persona
        fastStore?.setCompanionVoicePersona(persona)
        _liveCaption.update {
            it.copy(
                voiceEngineLabel = "Gemini Natural Voice · ${persona.displayName}",
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun updateCaptionSpeaking(
        speaking: Boolean,
        captionText: String? = null,
        voiceEngineLabel: String? = null
    ) {
        _liveCaption.update { cur ->
            val nextText = captionText ?: cur.currentCaptionText
            val updatedTranscript = if (!captionText.isNullOrBlank() && cur.recentTranscript.lastOrNull() != captionText) {
                (cur.recentTranscript + captionText).takeLast(12)
            } else {
                cur.recentTranscript
            }
            cur.copy(
                isSpeaking = speaking,
                voiceEngineLabel = voiceEngineLabel ?: cur.voiceEngineLabel,
                currentCaptionText = nextText,
                recentTranscript = updatedTranscript,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun updateCaptionListening(listening: Boolean) {
        _liveCaption.update {
            it.copy(isListening = listening, updatedAtMs = System.currentTimeMillis())
        }
    }

    fun updateLiveVoiceState(
        active: Boolean,
        connecting: Boolean,
        voiceEngineLabel: String,
        captionText: String? = null,
        userTranscript: String? = null,
        isSpeaking: Boolean? = null
    ) {
        _liveCaption.update { cur ->
            val nextText = captionText ?: cur.currentCaptionText
            val updatedTranscript = if (!captionText.isNullOrBlank() && cur.recentTranscript.lastOrNull() != captionText) {
                (cur.recentTranscript + captionText).takeLast(12)
            } else {
                cur.recentTranscript
            }
            cur.copy(
                isLiveVoiceActive = active,
                isLiveConnecting = connecting,
                isSpeaking = isSpeaking ?: cur.isSpeaking,
                isListening = active && !(isSpeaking ?: cur.isSpeaking),
                activeBackendLabel = if (active || connecting) "Gemini Live Audio" else _reasoningMode.value.label,
                voiceEngineLabel = voiceEngineLabel,
                liveUserTranscript = userTranscript ?: if (!active) "" else cur.liveUserTranscript,
                currentCaptionText = nextText,
                recentTranscript = updatedTranscript,
                updatedAtMs = System.currentTimeMillis()
            )
        }
    }

    fun recordLiveVoiceTurn(isUser: Boolean, text: String, backendLabel: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        appendTurn(
            CompanionTurn(
                id = UUID.randomUUID().toString(),
                isUser = isUser,
                text = cleaned,
                backendLabel = backendLabel
            )
        )
    }

    fun clearConversation() {
        _conversationTurns.value = emptyList()
        _liveCaption.value = LiveCaptionState(
            activeBackendLabel = _reasoningMode.value.label,
            voiceEngineLabel = "Local Offline Voice"
        )
        scope.launch {
            runCatching { memoryRepository.clearConversationHistory() }
        }
    }

    /**
     * Unified multi-turn conversational & agentic entry point shared across all 4 gateways
     * (Companion Tab, Quick Settings Tile, Actionable Notification, Launcher Shortcuts).
     */
    suspend fun converse(
        userInput: String,
        onStreamingCaption: ((String) -> Unit)? = null,
        entryPoint: String = "COMPANION_TAB"
    ): CompanionTurn {
        val trimmed = userInput.trim()
        if (trimmed.isEmpty()) {
            val wisdom = _currentWisdomCard.value
            return CompanionTurn(
                id = UUID.randomUUID().toString(),
                isUser = false,
                text = wisdom.spokenMessage,
                backendLabel = "Local AI Core (Offline)",
                wisdomCard = wisdom,
                entryPoint = entryPoint
            )
        }

        val historyText = if (FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(trimmed)) {
            "[Sensitive content omitted]"
        } else {
            trimmed
        }
        val userTurn = CompanionTurn(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = historyText,
            backendLabel = "You",
            entryPoint = entryPoint
        )
        appendTurn(userTurn)
        persistTurnAsync(userTurn)
        _liveCaption.update {
            it.copy(
                isThinking = true,
                currentCaptionText = "Listening & reasoning locally…",
                updatedAtMs = System.currentTimeMillis()
            )
        }

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val growth = _companionPulse.value.growthSummary

        // 1. Conversational backend switch
        val requestedMode = parseBackendSwitchCommand(trimmed)
        if (requestedMode != null) {
            setReasoningMode(requestedMode)
            val replyText = when (requestedMode) {
                ReasoningBackendMode.FIREBASE_AI_PREFERRED ->
                    if (cloudSpecialist.isApprovedAndEnabled) {
                        "Switched to optional Firebase AI Logic for complex conversations. Screenshots, accessibility data, personal secrets, and all protection shields remain 100% local on your device."
                    } else {
                        "Preference saved for optional Firebase AI Logic, though cloud reasoning is currently offline; Local AI Core will assist seamlessly."
                    }
                ReasoningBackendMode.LOCAL_ONLY ->
                    "Switched to Local AI Core (100% Offline). Everything runs privately on your device with zero cloud calls."
                ReasoningBackendMode.HYBRID_LOCAL_DECIDES ->
                    "Switched to Hybrid mode. Local AI Core handles everyday, agentic, and spiritual guidance offline and only calls optional cloud AI when deeper open-ended reasoning is needed."
            }
            return finalizeAssistantTurn(replyText, "Local AI Core · Backend Switch", null, onStreamingCaption, entryPoint)
        }

        // 1b. Conversational voice persona switch
        val requestedPersona = parseVoicePersonaCommand(trimmed)
        if (requestedPersona != null) {
            setVoicePersona(requestedPersona)
            val replyText = "Switched optional Live Audio persona to ${requestedPersona.displayName} (${requestedPersona.styleHint})."
            return finalizeAssistantTurn(replyText, "Voice · ${requestedPersona.displayName}", null, onStreamingCaption, entryPoint)
        }

        // 2. Tier-1 Safety Guard (strictly local, before any agentic action or cloud call)
        val adultCheck = InAppAdultFilterEngine.evaluateQueryOrUrl(trimmed)
        val semCheck = semanticIntentEngine.evaluate(utterance = trimmed, recordInContext = false)
        if (adultCheck.isFlagged || semCheck.verdict == AiVerdict.UNSAFE) {
            val recoveryCard = SituationalSpiritualWisdomEngine.buildCard(
                SituationalSpiritualWisdomEngine.SpiritualSituation.URGE_OR_BLOCK_RECOVERY
            )
            _currentWisdomCard.value = recoveryCard
            scope.launch {
                runCatching { behavioralRhythmLearner?.onRiskOrShieldEvent("COMPANION_QUERY_BLOCK") }
            }
            val replyText = "I cannot help open or search for that content because Smaranam protects your clarity and purity. ${recoveryCard.spokenMessage}"
            return finalizeAssistantTurn(replyText, "Local AI Shield", recoveryCard, onStreamingCaption, entryPoint)
        }

        // 2b. Full 7-Stage Android-Wide Agentic Command Execution (local NLU + real Android APIs)
        val agentPlan = agentOrchestrator?.tryHandleCommand(trimmed)
        if (agentPlan != null) {
            val agentReply = when (agentPlan.status) {
                com.example.agent.AgentTaskStatus.WAITING_CONFIRMATION -> {
                    val waitingStep = agentPlan.steps.firstOrNull {
                        it.status == com.example.agent.AgentStepStatus.WAITING_CONFIRMATION
                    }
                    "I prepared your action plan (${agentPlan.steps.size} steps). Please tap Approve to confirm: ${waitingStep?.detail ?: agentPlan.finalSummary}"
                }
                com.example.agent.AgentTaskStatus.NEEDS_CLARIFICATION ->
                    agentPlan.clarificationQuestion.orEmpty().ifBlank { agentPlan.finalSummary }
                com.example.agent.AgentTaskStatus.COMPLETED ->
                    agentPlan.finalSummary.ifBlank { "Done — all requested Android actions were verified." }
                com.example.agent.AgentTaskStatus.PARTIAL_MANUAL_FALLBACK ->
                    agentPlan.finalSummary.ifBlank { "I opened the right Android settings screen so you can finish the protected step manually." }
                com.example.agent.AgentTaskStatus.FAILED ->
                    agentPlan.finalSummary.ifBlank { "That command could not be completed safely on this device." }
                else -> agentPlan.finalSummary.ifBlank { "Working on your request." }
            }
            return finalizeAssistantTurn(agentReply, "Local Android Agent", null, onStreamingCaption, entryPoint)
        }

        // 3. Explicit URL / YouTube pre-load safety inspection BEFORE opening
        val extractedUrl = extractFirstUrl(trimmed)
        if (extractedUrl != null && isInspectOrPreloadIntent(trimmed)) {
            val verdict = preLoadInspector.preInspectSuspiciousUrl(
                rawUrl = extractedUrl,
                packageName = "companion.preload",
                strictRomanticKissingEnabled = true
            )
            val replyText = when (verdict.verdict) {
                AiVerdict.UNSAFE ->
                    "Pre-load check blocked this before opening: ${verdict.reason}. It has been quarantined so playback or loading will be stopped automatically."
                AiVerdict.SAFE ->
                    "Pre-load check finished${if (verdict.extractedTitle.isNotBlank()) " for \"${verdict.extractedTitle}\"" else ""}: ${verdict.reason}."
                AiVerdict.UNCERTAIN ->
                    "Pre-load check could not fully verify this link (${verdict.reason}). Smaranam's live on-screen and visual shields will stay armed if you open it."
            }
            return finalizeAssistantTurn(replyText, "Local Pre-Load Inspector", null, onStreamingCaption, entryPoint)
        }

        // 4. Monthly threat-intelligence refresh command
        val lower = trimmed.lowercase()
        if ((lower.contains("update") || lower.contains("sync") || lower.contains("refresh")) &&
            (lower.contains("threat") || lower.contains("filter") || lower.contains("blocklist") || lower.contains("protection"))
        ) {
            val status = runMonthlyThreatResearchNow()
            val replyText = status?.summary
                ?: "Local verified evasion patterns are active (${InAppAdultFilterEngine.getMonthlyThreatPatternCount()} signatures)."
            return finalizeAssistantTurn(replyText, "Monthly Threat Research", null, onStreamingCaption, entryPoint)
        }

        // 5. Situational spiritual wisdom / teacher guidance (100% local, zero latency)
        val situationalCard = SituationalSpiritualWisdomEngine.selectForContext(
            sharedContext = _sharedContext.value,
            growth = growth,
            hourOfDay = hour,
            userPrompt = trimmed
        )

        // 6. Selective Opt-In Cloud Escalation (ONLY if user explicitly switched off LOCAL_ONLY)
        val mode = _reasoningMode.value
        val escalateToCloud = shouldEscalateToFirebaseAi(trimmed, mode)
        if (escalateToCloud && cloudSpecialist.isApprovedAndEnabled) {
            // Tier-1 Outbound Privacy Firewall: HARD-BLOCK OTPs, bank/card, UPI, PAN, Aadhaar, passwords, API keys!
            if (FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(trimmed)) {
                fastStore?.recordOutboundTelemetry(
                    todayKey = CompanionMemoryRepository.todayIsoDateKey(),
                    addFirewallBlocked = 1
                )
                val localSafeReply = "Privacy Firewall blocked cloud escalation because your message looks like it contains sensitive credentials or financial/ID numbers. I answered strictly offline on your device instead. Never share OTPs, cards, or passwords with cloud services."
                return finalizeAssistantTurn(localSafeReply, "Local Privacy Firewall (Offline)", situationalCard, onStreamingCaption, entryPoint)
            }

            val goalHints = cachedMemories
                .filter { it.category == MemoryCategory.GOAL.id || it.category == MemoryCategory.SPIRITUAL_PRACTICE.id }
                .map { "${it.title}: ${it.content}" }
                .take(3)

            val firebaseSpecialist = cloudSpecialist as? FirebaseAiLogicSpecialist
            val cloudResult: Result<String> = if (firebaseSpecialist != null) {
                firebaseSpecialist.generateConversationalReply(
                    sanitizedUserPrompt = trimmed,
                    recentTurns = _conversationTurns.value.dropLast(1),
                    abstractGoalHints = goalHints,
                    onStreamingDelta = { partial ->
                        _liveCaption.update {
                            it.copy(
                                isThinking = false,
                                activeBackendLabel = "Optional Cloud AI",
                                currentCaptionText = partial,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        }
                        onStreamingCaption?.invoke(partial)
                    }
                )
            } else {
                val simple = cloudSpecialist.synthesizeOptionalInsight(
                    FirebaseAiLogicSpecialist.sanitizeOutboundText(trimmed)
                )
                if (!simple.isNullOrBlank()) Result.success(simple)
                else Result.failure(IllegalStateException("Cloud specialist returned no response"))
            }

            if (cloudResult.isSuccess) {
                val reply = cloudResult.getOrNull().orEmpty()
                if (reply.isNotBlank()) {
                    fastStore?.recordOutboundTelemetry(
                        todayKey = CompanionMemoryRepository.todayIsoDateKey(),
                        addCloudAi = 1
                    )
                    return finalizeAssistantTurn(reply, "Optional Cloud AI", situationalCard, onStreamingCaption, entryPoint)
                }
            }
        }

        // 7. Primary 100% Local Offline Conversational Engine (<50ms, BM25 scripture + memory + rhythm + detachment)
        val currentMemories = runCatching { memoryRepository.getAllMemories() }.getOrDefault(cachedMemories)
        cachedMemories = currentMemories
        val learnedPrefs = runCatching { memoryRepository.getAllLearnedPreferences() }.getOrDefault(emptyList())
        val rhythmSnapshot = behavioralRhythmLearner?.snapshot?.value ?: BehavioralRhythmSnapshot()

        val localResult = localConversationalEngine.respond(
            userText = trimmed,
            recentTurns = _conversationTurns.value.dropLast(1),
            memories = currentMemories,
            preferences = learnedPrefs,
            sharedContext = _sharedContext.value,
            growthSummary = growth,
            rhythmSnapshot = rhythmSnapshot,
            hourOfDay = hour
        )

        // Optional imported LiteRT-LM is a local phrasing layer only. It cannot execute agent
        // actions, replace verified verse retrieval, or receive sensitive credentials.
        val localLlmBridge = optionalLocalLlmBridge
        val optionalLocalResponse = if (
            localLlmBridge != null &&
            localResult.memoryToSave == null &&
            localResult.requestedActionProposal == null &&
            localResult.matchedVerse == null &&
            !FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(trimmed)
        ) {
            val prompt = buildString {
                appendLine("User request: $trimmed")
                appendLine("Trusted local answer: ${localResult.spokenAndDisplayedText}")
                appendLine("Rephrase the trusted local answer without adding facts, advice, quotations, or new scripture references.")
            }
            runCatching { localLlmBridge.generateIfAvailable(prompt) }
                .onFailure { error -> if (error is CancellationException) throw error }
                .getOrNull()
                ?.takeIf { generated ->
                    generated.isNotBlank() &&
                        !FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(generated) &&
                        !InAppAdultFilterEngine.evaluateQueryOrUrl(generated).isFlagged
                }
        } else {
            null
        }
        localResult.memoryToSave?.let { (title, content) ->
            scope.launch {
                runCatching {
                    memoryRepository.saveUserMemory(
                        id = 0L,
                        category = MemoryCategory.GOAL,
                        title = title,
                        content = content,
                        pinned = true,
                        source = "COMPANION_LOCAL"
                    )
                    cachedMemories = memoryRepository.getAllMemories()
                }
            }
        }
        if (localResult.prefersDevotionalVisual) {
            scope.launch {
                runCatching {
                    refreshDevotionalVisual(allowOnline = fastStore?.isDevotionalVisualsOnlineEnabled() ?: true)
                }
            }
        }
        val finalWisdom = localResult.wisdomCard ?: situationalCard
        _currentWisdomCard.value = finalWisdom
        val backendTag = when {
            optionalLocalResponse != null -> "Optional LiteRT-LM (On-Device)"
            escalateToCloud && mode != ReasoningBackendMode.LOCAL_ONLY -> "Local AI Core (Offline Fallback)"
            else -> localResult.backendLabel
        }
        return finalizeAssistantTurn(
            optionalLocalResponse ?: localResult.spokenAndDisplayedText,
            backendTag,
            finalWisdom,
            onStreamingCaption,
            entryPoint
        )
    }

    suspend fun inspectLinkOrVideoBeforeOpening(
        rawUrlOrVideoId: String,
        packageName: String = "companion.preload"
    ): PreLoadContentInspector.PreLoadVerdict {
        val clean = rawUrlOrVideoId.trim()
        return if (clean.length == 11 && clean.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            preLoadInspector.preInspectYouTubeVideo(clean, packageName)
        } else {
            preLoadInspector.preInspectSuspiciousUrl(clean, packageName)
        }
    }

    suspend fun runMonthlyThreatResearchNow(): MonthlyThreatResearchSync.ThreatSyncStatus? {
        val ctx = context ?: return null
        return MonthlyThreatResearchSync.runVerifiedResearchSync(ctx)
    }

    fun buildSystemIntegrityDiagnostics(): SystemIntegrityDiagnostics {
        val visualStats = visualClassifier?.stats?.value
        val visualReady = visualStats != null && visualStats.initError.isNullOrBlank()
        val monthlyStatus = context?.let { MonthlyThreatResearchSync.readStatus(it) }
        return SystemIntegrityDiagnostics(
            reasoningMode = _reasoningMode.value,
            localProtectionReady = true,
            visualClassifierReady = visualReady,
            firebaseAiReady = cloudSpecialist.isApprovedAndEnabled,
            quarantinedVideosCount = BlockedPlaybackQuarantine.activeQuarantineCount(),
            monthlyPatternsCount = InAppAdultFilterEngine.getMonthlyThreatPatternCount(),
            lastMonthlyResearchWallMs = monthlyStatus?.lastSyncEpochMs ?: 0L,
            honestLimitsNote = "Essential blocking, obfuscation detection, and LiteRT vision run offline. Pre-load inspection requires internet for remote metadata/thumbnails; DRM-protected frames or encrypted third-party streams cannot be inspected visually."
        )
    }

    private suspend fun buildLocalIntelligentReply(
        original: String,
        lower: String,
        growth: BehavioralGrowthSummary,
        wisdomCard: SituationalSpiritualWisdomEngine.SituationalWisdomCard
    ): String {
        return when {
            lower.contains("status") || lower.contains("how am i doing") || lower.contains("progress") ||
                lower.contains("focus") || lower.contains("summary") -> {
                "Today you have ${growth.todayFocusMinutes} focused minutes, ${growth.sadhanaCompletedToday}/${growth.sadhanaTotalToday} sadhana items completed, and ${growth.todayDistractionPauses} distraction pauses guarded. ${growth.positiveTrendHeadline}."
            }
            lower.contains("research") || lower.contains("explain") || lower.contains("what is") || lower.contains("who is") -> {
                val report = runAutonomousResearch(original)
                if (report.isBlockedBySafetyPolicy) {
                    report.safetyReason ?: "That topic is restricted under Smaranam's safety policy."
                } else {
                    report.executiveSummary.ifBlank { wisdomCard.spokenMessage }
                }
            }
            lower.contains("hello") || lower.contains("hi") || lower.contains("hare krishna") || lower.contains("radhe") -> {
                "Hare Krishna. I am right here with you in ${_reasoningMode.value.label} mode. Ask me to check a link before opening, share situational Bhagavatam wisdom, or switch between Local AI and Firebase AI anytime."
            }
            else -> {
                "${wisdomCard.headline}: ${wisdomCard.teacherGuidanceSummary} (Reference: ${wisdomCard.scriptureCitation}). Say \"switch to Firebase AI\" anytime if you want deeper server-side reasoning on this question."
            }
        }
    }

    private fun finalizeAssistantTurn(
        replyText: String,
        backendLabel: String,
        wisdomCard: SituationalSpiritualWisdomEngine.SituationalWisdomCard?,
        onStreamingCaption: ((String) -> Unit)?,
        entryPoint: String = "COMPANION_TAB"
    ): CompanionTurn {
        val turn = CompanionTurn(
            id = UUID.randomUUID().toString(),
            isUser = false,
            text = replyText,
            backendLabel = backendLabel,
            wisdomCard = wisdomCard,
            entryPoint = entryPoint
        )
        appendTurn(turn)
        persistTurnAsync(turn)
        _liveCaption.update { cur ->
            cur.copy(
                isThinking = false,
                activeBackendLabel = backendLabel,
                currentCaptionText = replyText,
                recentTranscript = (cur.recentTranscript + replyText).takeLast(12),
                updatedAtMs = System.currentTimeMillis()
            )
        }
        onStreamingCaption?.invoke(replyText)
        return turn
    }

    private fun appendTurn(turn: CompanionTurn) {
        _conversationTurns.update { current -> (current + turn).takeLast(24) }
    }

    private fun persistTurnAsync(turn: CompanionTurn) {
        scope.launch {
            runCatching {
                memoryRepository.appendConversationTurn(
                    turnUid = turn.id,
                    isUser = turn.isUser,
                    text = turn.text,
                    backendLabel = turn.backendLabel,
                    entryPoint = turn.entryPoint,
                    timestampMs = turn.timestampMs
                )
            }
        }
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
            else -> "INT8 LiteRT lazy-ready (nsfw, face, scene + obscured crop zoom)"
        }

        val semTelemetry = semanticIntentEngine.telemetry.value
        val autonomy = _autonomyConfig.value
        val mode = _reasoningMode.value

        return listOf(
            SpecialistSnapshot(
                role = SpecialistRole.DETERMINISTIC_PROTECTION,
                health = SpecialistHealth.READY,
                detail = "Obfuscated search, SafeSearch, OTT/Piracy, Quarantine & Pre-Load Shield",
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
                detail = "Situational BG/SB/CC/Upadesamrita + Prabhupada, Premanand Maharaj & Amarendra Prabhu",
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
                    "Pre-load link/video inspector + Monthly threat sync (${InAppAdultFilterEngine.getMonthlyThreatPatternCount()} patterns)"
                } else {
                    "Offline scripture-only research mode"
                },
                lastActiveMs = nowWall
            ),
            SpecialistSnapshot(
                role = SpecialistRole.OPTIONAL_CLOUD_REASONING,
                health = when {
                    !cloudSpecialist.isApprovedAndEnabled -> SpecialistHealth.DISABLED_BY_PRIVACY
                    mode == ReasoningBackendMode.LOCAL_ONLY -> SpecialistHealth.OFFLINE
                    else -> SpecialistHealth.READY
                },
                detail = "${mode.label} · ${cloudSpecialist.statusDetail}",
                lastActiveMs = nowWall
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

    companion object {
        private val URL_EXTRACT_REGEX = Regex("https?://\\S+|(?:www\\.|youtu\\.be/|youtube\\.com/)\\S+", RegexOption.IGNORE_CASE)

        /**
         * Parses natural spoken/typed backend-switching instructions without needing a manual UI toggle.
         */
        fun parseBackendSwitchCommand(rawText: String): ReasoningBackendMode? {
            val lower = rawText.lowercase().trim()
            val hasSwitchIntent = lower.contains("switch") ||
                lower.contains("use ") ||
                lower.contains("change to") ||
                lower.contains("move to") ||
                lower.contains("go back to") ||
                lower.contains("stay on") ||
                lower.contains("enable ") ||
                lower.startsWith("firebase") ||
                lower.startsWith("local ai") ||
                lower.startsWith("hybrid")
            if (!hasSwitchIntent) return null

            return when {
                lower.contains("hybrid") || lower.contains("auto decide") || lower.contains("local decides") ->
                    ReasoningBackendMode.HYBRID_LOCAL_DECIDES

                lower.contains("firebase") || lower.contains("server-side") || lower.contains("server side") ||
                    lower.contains("server-sided") || lower.contains("server sided") || lower.contains("cloud ai") ||
                    lower.contains("gemini") ->
                    ReasoningBackendMode.FIREBASE_AI_PREFERRED

                lower.contains("local ai") || lower.contains("on-device") || lower.contains("on device") ||
                    lower.contains("offline ai") || lower.contains("offline mode") || lower.contains("local only") ->
                    ReasoningBackendMode.LOCAL_ONLY

                else -> null
            }
        }

        /**
         * Parses natural spoken/typed voice-persona switching requests (e.g. "use Aoede voice",
         * "switch voice to Charon", "change voice to Kore").
         */
        fun parseVoicePersonaCommand(rawText: String): CompanionVoicePersona? {
            val lower = rawText.lowercase().trim()
            val mentionsVoiceIntent = lower.contains("voice") ||
                lower.contains("speak as") ||
                lower.contains("sound like") ||
                lower.contains("switch to") ||
                lower.contains("use ")
            if (!mentionsVoiceIntent) return null
            return CompanionVoicePersona.entries.firstOrNull { persona ->
                lower.contains(persona.voiceId.lowercase())
            }
        }

        /**
         * Local AI Core gating function: decides whether a prompt genuinely requires
         * Firebase AI Logic or should stay 100% fast & lightweight on-device.
         */
        fun shouldEscalateToFirebaseAi(userInput: String, mode: ReasoningBackendMode): Boolean {
            if (mode == ReasoningBackendMode.LOCAL_ONLY) return false
            val lower = userInput.lowercase().trim()
            if (lower.isEmpty()) return false
            if (parseBackendSwitchCommand(lower) != null) return false
            if (isDirectSpiritualOrWisdomRequest(lower)) return false

            // Simple local commands never waste cloud calls
            val simpleLocal = lower.length <= 18 && (
                lower in setOf("hi", "hello", "hare krishna", "radhe radhe", "status", "help", "thanks", "thank you")
            )
            if (simpleLocal) return false

            if (mode == ReasoningBackendMode.FIREBASE_AI_PREFERRED) return true

            // HYBRID_LOCAL_DECIDES: escalate ONLY for genuinely multi-step / analytical / open-ended dialogue
            val wordCount = lower.split(Regex("\\s+")).count { it.isNotBlank() }
            val analyticalCue = lower.contains("how should") ||
                lower.contains("why ") ||
                lower.contains("compare") ||
                lower.contains("plan ") ||
                lower.contains("schedule") ||
                lower.contains("explain") ||
                lower.contains("help me") ||
                lower.contains("advice") ||
                lower.contains("strategy") ||
                lower.contains("summarize") ||
                lower.contains("analyze") ||
                lower.contains("analyse") ||
                lower.contains("?")
            return wordCount >= 7 || analyticalCue
        }

        private fun isDirectSpiritualOrWisdomRequest(lower: String): Boolean {
            val mentionsTeacherOrScripture = lower.contains("prabhupada") ||
                lower.contains("premanand") ||
                lower.contains("amarendra") ||
                lower.contains("bhagavatam") ||
                lower.contains("upadesamrita") ||
                lower.contains("chaitanya charitamrita") ||
                lower.contains("shloka") ||
                lower.contains("verse") ||
                lower.contains("quote") ||
                lower.contains("encourage") ||
                lower.contains("tempt") ||
                lower.contains("urge") ||
                lower.contains("lust") ||
                lower.contains("scrolling too much")
            // If user asks a very long multi-part analytical question (>22 words), let hybrid escalate if needed
            val words = lower.split(Regex("\\s+")).count { it.isNotBlank() }
            return mentionsTeacherOrScripture && words <= 22
        }

        private fun isInspectOrPreloadIntent(text: String): Boolean {
            val lower = text.lowercase()
            return lower.contains("check") ||
                lower.contains("preload") ||
                lower.contains("pre-load") ||
                lower.contains("inspect") ||
                lower.contains("safe") ||
                lower.contains("verify") ||
                lower.contains("open") ||
                text.trim().startsWith("http", ignoreCase = true)
        }

        private fun extractFirstUrl(text: String): String? =
            URL_EXTRACT_REGEX.find(text)?.value?.trimEnd('.', ',', ')', ']')
    }
}
