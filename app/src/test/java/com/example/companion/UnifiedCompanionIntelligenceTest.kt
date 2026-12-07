package com.example.companion

import com.example.data.local.AllowedWebsiteEntity
import com.example.data.local.ApprovedYouTubeChannelEntity
import com.example.data.local.AutoLearnedHashEntity
import com.example.data.local.BlockEventEntity
import com.example.data.local.BlocklistAllowedAppEntity
import com.example.data.local.BlocklistProfileEntity
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.CompanionLearnedPreferenceEntity
import com.example.data.local.CompanionConversationTurnEntity
import com.example.data.local.AgentTaskExecutionEntity
import com.example.data.local.HourlyBehaviorProfileEntity
import com.example.data.local.CustomBlockedWebsiteEntity
import com.example.data.local.DailyBehavioralSummaryEntity
import com.example.data.local.FilterFeedStatusEntity
import com.example.data.local.FocusSessionEntity
import com.example.data.local.FreedomDao
import com.example.data.local.SafeSearchProviderRuleEntity
import com.example.data.local.ScheduleEntity
import com.example.data.local.YouTubeVideoChannelCacheEntity
import com.example.semantic.GaudiyaPolicyPrinciple
import com.example.semantic.SemanticIntent
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class UnifiedCompanionIntelligenceTest {

    // -------------------------------------------------------------------------
    // 1. GovernancePolicyEngine (4-Tier Hierarchy & Multi-Model Conflict Rules)
    // -------------------------------------------------------------------------

    @Test
    fun governance_deterministicBlockOverridesSafeVisualAndSemantic() {
        val outcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                deterministicBlocked = true,
                deterministicReason = "Adult domain matched",
                visualVerdict = AiVerdict.SAFE,
                semanticVerdict = AiVerdict.SAFE
            )
        )
        assertEquals(AiVerdict.UNSAFE, outcome.finalVerdict)
        assertEquals(GovernanceTier.SMARANAM_PROTECTION_POLICY, outcome.governingTier)
        assertTrue(outcome.hadConflict)
        assertTrue(outcome.contributingSpecialists.contains(SpecialistRole.DETERMINISTIC_PROTECTION))
    }

    @Test
    fun governance_visualUnsafeOverridesDevotionalTextAntiLoophole() {
        val outcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                deterministicBlocked = false,
                visualVerdict = AiVerdict.UNSAFE,
                visualConfidence = 0.91f,
                semanticVerdict = AiVerdict.SAFE,
                semanticIsSpiritualOrRecovery = true
            )
        )
        assertEquals(AiVerdict.UNSAFE, outcome.finalVerdict)
        assertTrue(outcome.hadConflict)
        assertEquals(GaudiyaPolicyPrinciple.SENSE_REGULATION_AND_MODESTY, outcome.policyPrinciple)
    }

    @Test
    fun governance_educationalAnatomyPhotoRiskIsBlockedUnlessVisualConfirmsSafe() {
        val blockedOutcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                semanticVerdict = AiVerdict.SAFE,
                visualVerdict = AiVerdict.UNCERTAIN,
                educationalAnatomyPhotoRisk = true
            )
        )
        assertEquals(AiVerdict.UNSAFE, blockedOutcome.finalVerdict)

        val safeDiagramOutcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                semanticVerdict = AiVerdict.SAFE,
                visualVerdict = AiVerdict.SAFE,
                educationalAnatomyPhotoRisk = true
            )
        )
        assertEquals(AiVerdict.SAFE, safeDiagramOutcome.finalVerdict)
    }

    @Test
    fun governance_devotionalOrRecoveryContextPreservedWhenVisualIsNotUnsafe() {
        val outcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                visualVerdict = AiVerdict.SAFE,
                visualReligiousProtected = true,
                semanticVerdict = AiVerdict.SAFE,
                semanticIsSpiritualOrRecovery = true
            )
        )
        assertEquals(AiVerdict.SAFE, outcome.finalVerdict)
        assertEquals(GovernanceTier.GAUDIYA_VAISHNAVA_PRINCIPLES, outcome.governingTier)
        assertTrue(outcome.contributingSpecialists.contains(SpecialistRole.SPIRITUAL_KNOWLEDGE))
    }

    @Test
    fun governance_uncertaintyIsNeverFabricatedAsSafe() {
        val outcome = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                visualVerdict = AiVerdict.UNCERTAIN,
                semanticVerdict = AiVerdict.SAFE
            )
        )
        assertEquals(AiVerdict.UNCERTAIN, outcome.finalVerdict)
        assertEquals(GovernanceTier.PRIVACY_SECURITY_SAFETY, outcome.governingTier)
        assertEquals(GaudiyaPolicyPrinciple.CONSERVATIVE_PROTECTION_ON_UNCERTAINTY, outcome.policyPrinciple)
    }

    @Test
    fun governance_adaptationCannotModifyTiersOneThroughThreeAndBlocksPrivateCloudData() {
        assertFalse(GovernancePolicyEngine.canAdaptationModifyRule(GovernanceTier.PRIVACY_SECURITY_SAFETY))
        assertFalse(GovernancePolicyEngine.canAdaptationModifyRule(GovernanceTier.GAUDIYA_VAISHNAVA_PRINCIPLES))
        assertFalse(GovernancePolicyEngine.canAdaptationModifyRule(GovernanceTier.SMARANAM_PROTECTION_POLICY))
        assertTrue(GovernancePolicyEngine.canAdaptationModifyRule(GovernanceTier.USER_PREFERENCES_ADAPTATION))

        assertFalse(
            GovernancePolicyEngine.isSafeForOptionalNetworkRequest(
                containsRawScreenContent = true,
                containsAccessibilityTree = false,
                containsPersonalCredentials = false,
                userInitiatedOrApproved = true
            )
        )
        assertFalse(
            GovernancePolicyEngine.isSafeForOptionalNetworkRequest(
                containsRawScreenContent = false,
                containsAccessibilityTree = true,
                containsPersonalCredentials = false,
                userInitiatedOrApproved = true
            )
        )
        assertFalse(
            GovernancePolicyEngine.isSafeForOptionalNetworkRequest(
                containsRawScreenContent = false,
                containsAccessibilityTree = false,
                containsPersonalCredentials = false,
                userInitiatedOrApproved = false
            )
        )
        assertTrue(
            GovernancePolicyEngine.isSafeForOptionalNetworkRequest(
                containsRawScreenContent = false,
                containsAccessibilityTree = false,
                containsPersonalCredentials = false,
                userInitiatedOrApproved = true
            )
        )
    }

    // -------------------------------------------------------------------------
    // 2. BehavioralGrowthEngine (Personal Growth, Compassion, Silence & Cadence)
    // -------------------------------------------------------------------------

    @Test
    fun behavioralGrowth_recognizesPositiveFocusAndReducedDistractionsVsOwnBaseline() {
        val engine = BehavioralGrowthEngine()
        val previous = listOf(
            BehavioralGrowthEngine.DailyAggregateInput("2026-12-04", 20, 1, 5, 2, 10, 1, 3, 1, 0),
            BehavioralGrowthEngine.DailyAggregateInput("2026-12-05", 25, 1, 4, 2, 15, 2, 3, 1, 0)
        )
        val todayImproved = BehavioralGrowthEngine.DailyAggregateInput(
            dateKey = "2026-12-06",
            focusMinutes = 60,
            completedSessions = 2,
            distractionPauses = 1,
            rapidScrollBursts = 0,
            studyMinutes = 30,
            sadhanaCompletedCount = 3,
            sadhanaTotalCount = 3,
            helpfulNudges = 2,
            dismissedNudges = 0
        )

        val growth = engine.computeGrowthSummary(todayImproved, previous)
        assertTrue(growth.isFocusImproving)
        assertTrue(growth.isDistractionImproving)
        assertEquals(60, growth.todayFocusMinutes)

        val pulse = engine.synthesizePulse(
            context = SharedIntelligenceContext(isFocusSessionActive = false),
            growth = growth,
            autonomy = CompanionAutonomyConfig(proactiveGuidanceEnabled = true),
            feedback = BehavioralGrowthEngine.FeedbackAffinity(),
            specialists = emptyList(),
            activeGoals = listOf("Study Srimad Bhagavatam Canto 1"),
            nowWallMs = 1_000_000L,
            hourOfDay = 14
        )
        assertEquals(CompanionInterventionKind.ENCOURAGE_GROWTH, pulse.interventionKind)
        assertTrue(pulse.shouldNotifyProactively)
        assertNotNull(pulse.anchorVerse)
    }

    @Test
    fun behavioralGrowth_offersCompassionateRecoveryAndRespectsQuietHoursAndActiveFocus() {
        val engine = BehavioralGrowthEngine()
        val growth = engine.computeGrowthSummary(null, emptyList())

        val recoveryPulse = engine.synthesizePulse(
            context = SharedIntelligenceContext(recentDistractionPausesLast30m = 3),
            growth = growth,
            autonomy = CompanionAutonomyConfig(
                proactiveGuidanceEnabled = true,
                quietHoursStartHour = 22,
                quietHoursEndHour = 5
            ),
            feedback = BehavioralGrowthEngine.FeedbackAffinity(),
            specialists = emptyList(),
            activeGoals = emptyList(),
            nowWallMs = 2_000_000L,
            hourOfDay = 23 // Inside quiet hours
        )
        assertEquals(CompanionInterventionKind.COMPASSIONATE_RECOVERY, recoveryPulse.interventionKind)
        assertFalse(recoveryPulse.shouldNotifyProactively)
        assertNotNull(recoveryPulse.autonomyPausedReason)

        val activeFocusPulse = engine.synthesizePulse(
            context = SharedIntelligenceContext(isFocusSessionActive = true),
            growth = growth,
            autonomy = CompanionAutonomyConfig(proactiveGuidanceEnabled = true),
            feedback = BehavioralGrowthEngine.FeedbackAffinity(),
            specialists = emptyList(),
            activeGoals = emptyList(),
            nowWallMs = 2_000_000L,
            hourOfDay = 11
        )
        assertEquals(CompanionInterventionKind.STUDY_SUPPORT, activeFocusPulse.interventionKind)
        assertFalse(activeFocusPulse.shouldNotifyProactively)
    }

    @Test
    fun behavioralGrowth_adaptiveFeedbackLengthensCooldownOnDismissals() {
        val calm = BehavioralGrowthEngine.FeedbackAffinity(helpfulCount = 3, dismissedCount = 0)
        val dismissedOften = BehavioralGrowthEngine.FeedbackAffinity(helpfulCount = 1, dismissedCount = 5)
        assertEquals(90 * 60_000L, calm.effectiveMinCooldownMs(90))
        assertEquals(180 * 60_000L, dismissedOften.effectiveMinCooldownMs(90))
    }

    // -------------------------------------------------------------------------
    // 3. CompanionResearchAgent (Safety Gate, Authentic Scriptures, Web & YT)
    // -------------------------------------------------------------------------

    @Test
    fun researchAgent_blocksExplicitAndOttQueriesLocallyWithZeroNetworkCalls() = runBlocking {
        val httpCalls = AtomicInteger(0)
        val agent = CompanionResearchAgent(
            semanticIntentEngine = SemanticIntentEngine(),
            httpGet = { _, _ ->
                httpCalls.incrementAndGet()
                null
            }
        )

        val explicitReport = agent.research("hardcore porn videos", onlineResearchAllowed = true)
        assertTrue(explicitReport.isBlockedBySafetyPolicy)
        assertEquals(0, httpCalls.get())
        assertTrue(explicitReport.verifiedScriptureMatches.isNotEmpty())

        val ottReport = agent.research("https://www.netflix.com/watch/12345", onlineResearchAllowed = true)
        assertTrue(ottReport.isBlockedBySafetyPolicy)
        assertEquals(0, httpCalls.get())
    }

    @Test
    fun researchAgent_resolvesAuthenticScripturesOfflineWithoutInventingVerses() = runBlocking {
        val agent = CompanionResearchAgent(
            semanticIntentEngine = SemanticIntentEngine(),
            httpGet = { _, _ -> null }
        )

        val report = agent.research("BG 6.26 controlling the restless mind", onlineResearchAllowed = false)
        assertFalse(report.isBlockedBySafetyPolicy)
        assertTrue(report.verifiedScriptureMatches.any { it.id == "bg_6_26" })
        assertTrue(report.webAndVideoCitations.isEmpty())
        assertTrue(report.uncertaintyAndLimits.contains("Offline", ignoreCase = true) ||
            report.uncertaintyAndLimits.contains("switched off", ignoreCase = true))
    }

    @Test
    fun researchAgent_rejectsWikipediaAndParsesDuckDuckGoAndYouTubeTimestampsSafely() = runBlocking {
        val sampleYouTubeHtml = """
            <html><head><title>Srimad Bhagavatam Class 1.2.6 - YouTube</title></head>
            <body>
              "shortDescription":"00:00 Mangalacharana\n04:15 Meaning of Ahaituky Apratihata\n18:30 Practical Daily Sadhana"
              "author":"Bhaktivedanta Study Circle"
              "captionTracks":[{"baseUrl":"https://captions.example/track1"}]
            </body></html>
        """.trimIndent()
        val sampleCaptionsXml = """
            <transcript>
              <text start="12.0" dur="4.0">Welcome to today's Srimad Bhagavatam class on pure devotional service.</text>
              <text start="260.0" dur="5.0">Unmotivated and uninterrupted bhakti completely satisfies the self.</text>
            </transcript>
        """.trimIndent()

        val wikipediaRequests = AtomicInteger(0)
        val externalRequests = AtomicInteger(0)
        val fakeHttp: (String, Int) -> String? = { url, _ ->
            externalRequests.incrementAndGet()
            when {
                url.contains("youtube.com/watch") -> sampleYouTubeHtml
                url.contains("captions.example") -> sampleCaptionsXml
                url.contains("action=opensearch") ->
                    """["Bhagavad Gita",["Bhagavad Gita"]]"""
                url.contains("wikipedia.org", ignoreCase = true) -> {
                    wikipediaRequests.incrementAndGet()
                    """{"title":"Bhagavad Gita","extract":"Wikipedia content must never be fetched or cited."}"""
                }
                url.contains("api.duckduckgo.com") ->
                    """{"Heading":"Bhagavad Gita","AbstractText":"Dialogue between Arjuna and Krishna on dharma and devotion.","AbstractURL":"https://vedabase.io/en/library/bg/","AbstractSource":"DuckDuckGo"}"""
                else -> null
            }
        }

        val agent = CompanionResearchAgent(
            semanticIntentEngine = SemanticIntentEngine(),
            httpGet = fakeHttp
        )

        val ytReport = agent.research("https://www.youtube.com/watch?v=dQw4w9WgXcQ", onlineResearchAllowed = true)
        assertFalse(ytReport.isBlockedBySafetyPolicy)
        assertTrue(ytReport.webAndVideoCitations.any { it.timestampLabel == "0:00" })
        assertTrue(ytReport.webAndVideoCitations.any { it.timestampLabel == "4:15" })
        assertTrue(ytReport.webAndVideoCitations.any { it.excerpt.contains("Unmotivated and uninterrupted bhakti") })
        assertTrue(ytReport.suggestedActions.any { it is CompanionActionProposal.OpenYouTubeStudyMode })

        val wikiReport = agent.research(
            "https://en.wikipedia.org/wiki/Bhagavad_Gita",
            onlineResearchAllowed = true
        )
        assertTrue(wikiReport.isBlockedBySafetyPolicy)
        assertEquals(0, wikipediaRequests.get())

        val webReport = agent.research("Bhagavad Gita dharma", onlineResearchAllowed = true)
        assertFalse(webReport.isBlockedBySafetyPolicy)
        assertEquals(1, webReport.webAndVideoCitations.size)
        assertFalse(webReport.sourceComparisonNote.contains("Cross-checked"))
        assertTrue(webReport.webAndVideoCitations.none {
            it.url.contains("wikipedia.org", ignoreCase = true) ||
                it.url.contains("wikimedia.org", ignoreCase = true) ||
                it.sourceName.contains("wikipedia", ignoreCase = true) ||
                it.sourceName.contains("wikimedia", ignoreCase = true)
        })
        assertEquals(0, wikipediaRequests.get())

        val requestsBeforeSensitiveQuery = externalRequests.get()
        val sensitiveReport = agent.research("My OTP is 123456", onlineResearchAllowed = true)
        assertTrue(sensitiveReport.isBlockedBySafetyPolicy)
        assertEquals("[Sensitive query omitted]", sensitiveReport.query)
        assertEquals(requestsBeforeSensitiveQuery, externalRequests.get())

        val sensitiveUrlReport = agent.research(
            "https://example.com/account?access_token=private-token",
            onlineResearchAllowed = true
        )
        assertTrue(sensitiveUrlReport.isBlockedBySafetyPolicy)
        assertEquals(requestsBeforeSensitiveQuery, externalRequests.get())
    }

    // -------------------------------------------------------------------------
    // 4. UnifiedIntelligenceCoordinator & CompanionMemoryRepository
    // -------------------------------------------------------------------------

    @Test
    fun coordinator_deduplicatesRapidBlocksDetectsScrollBurstsAndReportsAllEightSpecialists() {
        val fakeDao = InMemoryCompanionDao()
        val memoryRepo = CompanionMemoryRepository(fakeDao)
        val coordinator = UnifiedIntelligenceCoordinator(
            context = null,
            fastStore = null,
            memoryRepository = memoryRepo,
            semanticIntentEngine = SemanticIntentEngine(),
            visualClassifier = null,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )

        // First deterministic block runs normally
        val first = coordinator.coordinateProtectionCrossCheck(
            packageName = "com.android.chrome",
            category = ProtectionSignalCategory.ADULT_TEXT_OR_URL,
            input = GovernancePolicyEngine.SpecialistVerdictInput(deterministicBlocked = true),
            semanticIntent = SemanticIntent.INAPPROPRIATE_SEARCH,
            nowElapsedMs = 10_000L
        )
        assertEquals(AiVerdict.UNSAFE, first.finalVerdict)
        assertFalse(first.skippedRedundantWork)

        // Duplicate deterministic block within 1.5s skips redundant work via shared context
        val second = coordinator.coordinateProtectionCrossCheck(
            packageName = "com.android.chrome",
            category = ProtectionSignalCategory.ADULT_TEXT_OR_URL,
            input = GovernancePolicyEngine.SpecialistVerdictInput(deterministicBlocked = true),
            semanticIntent = SemanticIntent.INAPPROPRIATE_SEARCH,
            nowElapsedMs = 10_600L
        )
        assertEquals(AiVerdict.UNSAFE, second.finalVerdict)
        assertTrue(second.skippedRedundantWork)

        // 18 scroll events in 45s triggers rapid scrolling burst
        var t = 50_000L
        repeat(18) {
            coordinator.observeForegroundOrScrollEvent(
                packageName = "com.instagram.android",
                isScrollEvent = true,
                isFocusSessionActive = false,
                isStrictModeActive = false,
                nowElapsedMs = t
            )
            t += 1_000L
        }
        assertEquals(1, coordinator.sharedContext.value.recentScrollBurstsLast15m)

        // Unified brain reports all 8 specialists gracefully even when visual ML is null/offline
        val snapshots = coordinator.buildSpecialistSnapshots(nowWall = 100_000L)
        assertEquals(8, snapshots.size)
        assertEquals(
            SpecialistHealth.OFFLINE,
            snapshots.first { it.role == SpecialistRole.VISUAL_RECOGNITION }.health
        )
        assertEquals(
            SpecialistHealth.DISABLED_BY_PRIVACY,
            snapshots.first { it.role == SpecialistRole.OPTIONAL_CLOUD_REASONING }.health
        )
    }

    @Test
    fun memoryRepository_enforces120CapPreservesPinnedMemoriesAndPrunes30DaySummaries() = runBlocking {
        val fakeDao = InMemoryCompanionDao()
        val repo = CompanionMemoryRepository(fakeDao)

        // Save 2 pinned user goals
        val goalId = repo.saveUserMemory(
            category = MemoryCategory.GOAL,
            title = "Morning Japa",
            content = "Finish 16 rounds before 8 AM",
            pinned = true,
            source = "USER"
        )
        assertTrue(goalId > 0L)

        // Auto-learned write with same title must NOT overwrite user-pinned memory
        repo.recordLearnedPatternIfSelective(
            category = MemoryCategory.GOAL,
            title = "Morning Japa",
            content = "Overwritten by auto",
            helpfulDelta = 1
        )
        assertEquals(
            "Finish 16 rounds before 8 AM",
            repo.getAllMemories().first { it.id == goalId }.content
        )

        // Insert 130 unpinned auto-learned items; total must stay <= 120 and pinned item must survive
        repeat(130) { idx ->
            repo.saveUserMemory(
                category = MemoryCategory.HABIT_PATTERN,
                title = "Pattern $idx",
                content = "Observed calm pattern #$idx",
                pinned = false,
                source = "ADAPTIVE_LOCAL"
            )
        }
        val all = repo.getAllMemories()
        assertTrue(all.size <= CompanionMemoryRepository.MAX_MEMORIES)
        assertTrue(all.any { it.id == goalId && it.pinned })

        // Rolling 30-day behavioral summary cap
        for (day in 1..35) {
            val key = String.format("2026-11-%02d", day)
            repo.updateTodayBehavioralCounts(dateKey = key, addFocusMinutes = 15)
        }
        assertTrue(repo.getRecentDailySummaries().size <= 30)

        // Delete & clear-all work cleanly
        repo.deleteMemory(goalId)
        assertFalse(repo.getAllMemories().any { it.id == goalId })
        repo.clearAllMemories()
        assertTrue(repo.getAllMemories().isEmpty())
    }

    @Test
    fun localPersistence_redactsSensitiveSecretsFromHistoryTasksAndMemories() = runBlocking {
        val dao = InMemoryCompanionDao()
        val repository = CompanionMemoryRepository(dao)
        val sensitiveOtp = "My OTP is 123456"

        assertTrue(FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(sensitiveOtp))
        repository.appendConversationTurn(
            turnUid = "sensitive-turn",
            isUser = true,
            text = sensitiveOtp,
            backendLabel = "You"
        )
        assertEquals("[Sensitive content omitted]", dao.getRecentConversationTurns().single().text)

        repository.recordAgentTaskExecution(
            AgentTaskExecutionEntity(
                taskId = "sensitive-task",
                commandText = sensitiveOtp,
                intentSummary = sensitiveOtp,
                status = "COMPLETED",
                verificationSummary = sensitiveOtp
            )
        )
        val storedTask = dao.getRecentAgentTaskExecutions().single()
        assertEquals("[Sensitive content omitted]", storedTask.commandText)
        assertEquals("[Sensitive content omitted]", storedTask.intentSummary)
        assertEquals("[Sensitive content omitted]", storedTask.verificationSummary)

        val memoryId = repository.saveUserMemory(
            category = MemoryCategory.GOAL,
            title = "OTP",
            content = sensitiveOtp
        )
        assertEquals(-1L, memoryId)
        assertTrue(dao.getCompanionMemoriesByCategory(MemoryCategory.GOAL.id).isEmpty())

        repository.saveLearnedPreference(
            prefKey = "payment_account",
            label = "UPI account",
            valueText = "UPI ID: ram@okaxis"
        )
        assertTrue(dao.getAllLearnedPreferences().isEmpty())

        repository.upsertHourlyBehaviorSlot(
            hourSlotKey = "WD_07",
            isWeekend = false,
            hourOfDay = 7,
            triggerChainKey = "com.example.browser"
        )
        assertEquals(
            "OTHER_PROTECTION_EVENT=1",
            dao.getHourlyBehaviorProfile("WD_07")?.triggerChainCountsCsv
        )
    }

    @Test
    fun startupPrivacyScrub_redactsLegacySensitiveRowsAndTriggerTags() = runBlocking {
        val dao = InMemoryCompanionDao()
        val repository = CompanionMemoryRepository(dao)
        val sensitiveOtp = "My OTP is 123456"

        dao.insertConversationTurn(
            CompanionConversationTurnEntity(
                turnUid = "legacy-sensitive",
                isUser = true,
                text = sensitiveOtp,
                backendLabel = "You"
            )
        )
        dao.upsertAgentTaskExecution(
            AgentTaskExecutionEntity(
                taskId = "legacy-sensitive-task",
                commandText = sensitiveOtp,
                intentSummary = "Use OTP 123456",
                status = "COMPLETED",
                verificationSummary = sensitiveOtp
            )
        )
        dao.upsertCompanionMemory(
            CompanionMemoryEntity(
                category = MemoryCategory.GOAL.id,
                title = "Private OTP",
                content = sensitiveOtp
            )
        )
        dao.upsertLearnedPreference(
            CompanionLearnedPreferenceEntity(
                prefKey = "upi_account",
                label = "UPI account",
                valueText = "UPI ID: ram@okaxis"
            )
        )
        dao.upsertHourlyBehaviorProfile(
            HourlyBehaviorProfileEntity(
                hourSlotKey = "WD_08",
                hourOfDay = 8,
                triggerChainCountsCsv = "com.example.browser=4"
            )
        )

        repository.purgeSensitiveStoredData()

        assertEquals("[Sensitive content omitted]", dao.getRecentConversationTurns().single().text)
        assertEquals("[Sensitive content omitted]", dao.getRecentAgentTaskExecutions().single().commandText)
        assertTrue(dao.getCompanionMemoriesByCategory(MemoryCategory.GOAL.id).isEmpty())
        assertTrue(dao.getAllLearnedPreferences().isEmpty())
        assertEquals(
            "OTHER_PROTECTION_EVENT=4",
            dao.getAllHourlyBehaviorProfiles().single().triggerChainCountsCsv
        )
    }

    @Test
    fun behavioralRhythmLearner_buildsBoundedLocalUsageFocusAndRiskSnapshot() {
        val profiles = listOf(
            HourlyBehaviorProfileEntity(
                hourSlotKey = "WD_08",
                isWeekend = false,
                hourOfDay = 8,
                activeUsageMinutes = 110,
                focusMinutes = 75,
                triggerChainCountsCsv = "FOCUS_SESSION=2"
            ),
            HourlyBehaviorProfileEntity(
                hourSlotKey = "WE_09",
                isWeekend = true,
                hourOfDay = 9,
                activeUsageMinutes = 90,
                focusMinutes = 60
            ),
            HourlyBehaviorProfileEntity(
                hourSlotKey = "WD_21",
                isWeekend = false,
                hourOfDay = 21,
                activeUsageMinutes = 80,
                preLoadBlocks = 2,
                distractionPauses = 1,
                rapidScrollBursts = 1,
                triggerChainCountsCsv = "GOOGLE_SEARCH_PRELOAD=3"
            ),
            HourlyBehaviorProfileEntity(
                hourSlotKey = "WE_21",
                isWeekend = true,
                hourOfDay = 21,
                activeUsageMinutes = 40,
                preLoadBlocks = 1,
                attachmentAlerts = 1,
                triggerChainCountsCsv = "GOOGLE_SEARCH_PRELOAD=2"
            )
        )

        val snapshot = BehavioralRhythmLearner.calculateSnapshot(
            profiles = profiles,
            currentHour = 21,
            continuousNonStudyMinutes = 0,
            attachmentThresholdMinutes = 25,
            learningEnabled = true
        )

        assertEquals(AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE, snapshot.posture)
        assertTrue(8 in snapshot.peakFocusHours)
        assertTrue(9 in snapshot.peakFocusHours)
        assertTrue(21 in snapshot.highRiskHours)
        assertEquals("GOOGLE_SEARCH_PRELOAD" to 5, snapshot.topTriggerChains.first())

        val attachmentSnapshot = BehavioralRhythmLearner.calculateSnapshot(
            profiles = profiles,
            currentHour = 9,
            continuousNonStudyMinutes = 30,
            attachmentThresholdMinutes = 25,
            learningEnabled = true
        )
        assertEquals(AdaptiveVigilancePosture.ATTACHMENT_ALERT, attachmentSnapshot.posture)

        val disabledSnapshot = BehavioralRhythmLearner.calculateSnapshot(
            profiles = profiles,
            currentHour = 21,
            continuousNonStudyMinutes = 60,
            attachmentThresholdMinutes = 25,
            learningEnabled = false
        )
        assertFalse(disabledSnapshot.learningEnabled)
        assertEquals(AdaptiveVigilancePosture.CALM, disabledSnapshot.posture)
        assertTrue(disabledSnapshot.highRiskHours.isEmpty())
    }

    /**
     * Minimal in-memory [FreedomDao] implementing the Companion Memory & Behavioral Summary methods
     * for fast, deterministic pure-JVM unit tests.
     */
    private class InMemoryCompanionDao : FreedomDao {
        private val idGen = AtomicLong(1L)
        private val memories = LinkedHashMap<Long, CompanionMemoryEntity>()
        private val memoriesState = MutableStateFlow<List<CompanionMemoryEntity>>(emptyList())
        private val summaries = LinkedHashMap<String, DailyBehavioralSummaryEntity>()
        private val summariesState = MutableStateFlow<List<DailyBehavioralSummaryEntity>>(emptyList())

        private fun sortedMemories(): List<CompanionMemoryEntity> =
            memories.values.sortedWith(
                compareByDescending<CompanionMemoryEntity> { it.pinned }
                    .thenByDescending { it.updatedAtMs }
            ).take(120)

        private fun sortedSummaries(): List<DailyBehavioralSummaryEntity> =
            summaries.values.sortedByDescending { it.dateKey }.take(30)

        override fun observeCompanionMemories(): Flow<List<CompanionMemoryEntity>> = memoriesState
        override suspend fun getAllCompanionMemories(): List<CompanionMemoryEntity> = sortedMemories()
        override suspend fun getCompanionMemoriesByCategory(category: String): List<CompanionMemoryEntity> =
            sortedMemories().filter { it.category == category }.take(40)

        override suspend fun upsertCompanionMemory(memory: CompanionMemoryEntity): Long {
            val resolvedId = if (memory.id > 0L) memory.id else idGen.getAndIncrement()
            memories[resolvedId] = memory.copy(id = resolvedId)
            memoriesState.value = sortedMemories()
            return resolvedId
        }

        override suspend fun deleteCompanionMemory(id: Long) {
            memories.remove(id)
            memoriesState.value = sortedMemories()
        }

        override suspend fun clearAllCompanionMemories() {
            memories.clear()
            memoriesState.value = emptyList()
        }

        private val hourlyProfiles = LinkedHashMap<String, HourlyBehaviorProfileEntity>()
        private val hourlyProfilesState = MutableStateFlow<List<HourlyBehaviorProfileEntity>>(emptyList())

        override fun observeHourlyBehaviorProfiles(): Flow<List<HourlyBehaviorProfileEntity>> =
            hourlyProfilesState

        override suspend fun getAllHourlyBehaviorProfiles(): List<HourlyBehaviorProfileEntity> =
            hourlyProfiles.values.sortedWith(compareBy<HourlyBehaviorProfileEntity> { it.isWeekend }.thenBy { it.hourOfDay })

        override suspend fun getHourlyBehaviorProfile(slotKey: String): HourlyBehaviorProfileEntity? =
            hourlyProfiles[slotKey]

        override suspend fun upsertHourlyBehaviorProfile(profile: HourlyBehaviorProfileEntity) {
            hourlyProfiles[profile.hourSlotKey] = profile
            hourlyProfilesState.value = getAllHourlyBehaviorProfiles()
        }

        override suspend fun clearHourlyBehaviorProfiles() {
            hourlyProfiles.clear()
            hourlyProfilesState.value = emptyList()
        }

        private val conversationTurns = LinkedHashMap<Long, CompanionConversationTurnEntity>()
        private val conversationTurnsState = MutableStateFlow<List<CompanionConversationTurnEntity>>(emptyList())
        private val agentTasks = LinkedHashMap<String, AgentTaskExecutionEntity>()
        private val agentTasksState = MutableStateFlow<List<AgentTaskExecutionEntity>>(emptyList())
        private val learnedPreferences = LinkedHashMap<String, CompanionLearnedPreferenceEntity>()
        private val learnedPreferencesState = MutableStateFlow<List<CompanionLearnedPreferenceEntity>>(emptyList())

        override fun observeConversationTurns(): Flow<List<CompanionConversationTurnEntity>> = conversationTurnsState
        override suspend fun getRecentConversationTurns(): List<CompanionConversationTurnEntity> =
            conversationTurns.values.sortedWith(compareBy<CompanionConversationTurnEntity> { it.timestampMs }.thenBy { it.id }).take(200)

        override suspend fun insertConversationTurn(turn: CompanionConversationTurnEntity): Long {
            val id = if (turn.id > 0L) turn.id else idGen.getAndIncrement()
            conversationTurns[id] = turn.copy(id = id)
            conversationTurnsState.value = conversationTurns.values.sortedByDescending { it.timestampMs }.take(200)
            return id
        }

        override suspend fun clearConversationTurns() {
            conversationTurns.clear()
            conversationTurnsState.value = emptyList()
        }

        override suspend fun pruneExcessConversationTurns() {
            val keep = conversationTurns.values.sortedByDescending { it.timestampMs }.take(200).map { it.id }.toSet()
            conversationTurns.keys.retainAll(keep)
            conversationTurnsState.value = conversationTurns.values.sortedByDescending { it.timestampMs }
        }

        override fun observeAgentTaskExecutions(): Flow<List<AgentTaskExecutionEntity>> = agentTasksState
        override suspend fun getRecentAgentTaskExecutions(): List<AgentTaskExecutionEntity> =
            agentTasks.values.sortedByDescending { it.updatedAtMs }.take(100)

        override suspend fun upsertAgentTaskExecution(task: AgentTaskExecutionEntity) {
            agentTasks[task.taskId] = task
            agentTasksState.value = getRecentAgentTaskExecutions()
        }

        override suspend fun clearAgentTaskExecutions() {
            agentTasks.clear()
            agentTasksState.value = emptyList()
        }

        override suspend fun pruneExcessAgentTaskExecutions() {
            val keep = agentTasks.values.sortedByDescending { it.updatedAtMs }.take(100).map { it.taskId }.toSet()
            agentTasks.keys.retainAll(keep)
            agentTasksState.value = getRecentAgentTaskExecutions()
        }

        override fun observeLearnedPreferences(): Flow<List<CompanionLearnedPreferenceEntity>> = learnedPreferencesState
        override suspend fun getAllLearnedPreferences(): List<CompanionLearnedPreferenceEntity> =
            learnedPreferences.values.sortedByDescending { it.updatedAtMs }.take(80)

        override suspend fun upsertLearnedPreference(pref: CompanionLearnedPreferenceEntity) {
            learnedPreferences[pref.prefKey] = pref
            learnedPreferencesState.value = getAllLearnedPreferences()
        }

        override suspend fun deleteLearnedPreference(prefKey: String) {
            learnedPreferences.remove(prefKey)
            learnedPreferencesState.value = getAllLearnedPreferences()
        }

        override suspend fun clearLearnedPreferences() {
            learnedPreferences.clear()
            learnedPreferencesState.value = emptyList()
        }

        override suspend fun pruneOldestUnpinnedMemories(excessCount: Int) {
            val victims = memories.values
                .filter { !it.pinned }
                .sortedWith(compareBy<CompanionMemoryEntity> { it.helpfulScore }.thenBy { it.updatedAtMs })
                .take(excessCount)
            victims.forEach { memories.remove(it.id) }
            memoriesState.value = sortedMemories()
        }

        override suspend fun countCompanionMemories(): Int = memories.size

        override fun observeDailyBehavioralSummaries(): Flow<List<DailyBehavioralSummaryEntity>> = summariesState
        override suspend fun getRecentDailyBehavioralSummaries(): List<DailyBehavioralSummaryEntity> = sortedSummaries()
        override suspend fun getDailyBehavioralSummary(dateKey: String): DailyBehavioralSummaryEntity? = summaries[dateKey]

        override suspend fun upsertDailyBehavioralSummary(summary: DailyBehavioralSummaryEntity) {
            summaries[summary.dateKey] = summary
            summariesState.value = sortedSummaries()
        }

        override suspend fun pruneOldDailyBehavioralSummaries() {
            val keepKeys = summaries.keys.sortedDescending().take(30).toSet()
            summaries.keys.retainAll(keepKeys)
            summariesState.value = sortedSummaries()
        }

        // Unused FreedomDao methods for this test suite
        override fun observeBlocklists(): Flow<List<BlocklistProfileEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAllBlocklists(): List<BlocklistProfileEntity> = emptyList()
        override suspend fun getBlocklistById(id: Long): BlocklistProfileEntity? = null
        override suspend fun countBlocklists(): Int = 0
        override suspend fun insertBlocklist(profile: BlocklistProfileEntity): Long = 0L
        override suspend fun updateBlocklist(profile: BlocklistProfileEntity) = Unit
        override suspend fun deleteBlocklist(id: Long) = Unit
        override fun observeAllBlocklistAllowedApps(): Flow<List<BlocklistAllowedAppEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAllowedPackagesForBlocklist(blocklistId: Long): List<String> = emptyList()
        override suspend fun upsertBlocklistAllowedApp(app: BlocklistAllowedAppEntity) = Unit
        override suspend fun upsertBlocklistAllowedApps(apps: List<BlocklistAllowedAppEntity>) = Unit
        override suspend fun deleteBlocklistAllowedApp(blocklistId: Long, packageName: String) = Unit
        override suspend fun clearBlocklistAllowedApps(blocklistId: Long) = Unit
        override fun observeAllowedWebsites(): Flow<List<AllowedWebsiteEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAllowedWebsitePatterns(): List<String> = emptyList()
        override suspend fun upsertAllowedWebsite(entry: AllowedWebsiteEntity) = Unit
        override suspend fun deleteAllowedWebsite(pattern: String) = Unit
        override fun observeCustomBlockedWebsites(): Flow<List<CustomBlockedWebsiteEntity>> = MutableStateFlow(emptyList())
        override suspend fun getCustomBlockedDomains(): List<String> = emptyList()
        override suspend fun upsertCustomBlockedWebsite(entry: CustomBlockedWebsiteEntity) = Unit
        override suspend fun deleteCustomBlockedWebsite(domain: String) = Unit
        override suspend fun getAllAutoLearnedHashes(): List<AutoLearnedHashEntity> = emptyList()
        override fun observeAutoLearnedCount(): Flow<Int> = MutableStateFlow(0)
        override suspend fun insertAutoLearnedHash(entry: AutoLearnedHashEntity) = Unit
        override suspend fun clearAutoLearnedHashes() = Unit
        override fun observeFilterFeedStatuses(): Flow<List<FilterFeedStatusEntity>> = MutableStateFlow(emptyList())
        override suspend fun getFilterFeedStatuses(): List<FilterFeedStatusEntity> = emptyList()
        override suspend fun upsertFilterFeedStatus(status: FilterFeedStatusEntity) = Unit
        override fun observeSchedules(): Flow<List<ScheduleEntity>> = MutableStateFlow(emptyList())
        override suspend fun getEnabledSchedules(): List<ScheduleEntity> = emptyList()
        override suspend fun getScheduleById(id: Long): ScheduleEntity? = null
        override suspend fun insertSchedule(schedule: ScheduleEntity): Long = 0L
        override suspend fun updateSchedule(schedule: ScheduleEntity) = Unit
        override suspend fun deleteSchedule(id: Long) = Unit
        override suspend fun disableExpiredOneTimeSchedules(nowMs: Long) = Unit
        override fun observeActiveSession(): Flow<FocusSessionEntity?> = MutableStateFlow(null)
        override suspend fun getActiveSession(): FocusSessionEntity? = null
        override fun observeRecentSessions(): Flow<List<FocusSessionEntity>> = MutableStateFlow(emptyList())
        override suspend fun insertSession(session: FocusSessionEntity): Long = 0L
        override suspend fun updateSession(session: FocusSessionEntity) = Unit
        override suspend fun deactivateAllSessions(completedNormally: Boolean) = Unit
        override suspend fun incrementBlockedAttempts(sessionId: Long) = Unit
        override fun observeRecentBlockEvents(): Flow<List<BlockEventEntity>> = MutableStateFlow(emptyList())
        override suspend fun insertBlockEvent(event: BlockEventEntity) = Unit
        override suspend fun clearBlockEvents() = Unit
        override fun observeApprovedYouTubeChannels(): Flow<List<ApprovedYouTubeChannelEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAllApprovedYouTubeChannels(): List<ApprovedYouTubeChannelEntity> = emptyList()
        override suspend fun getApprovedYouTubeChannelById(channelId: String): ApprovedYouTubeChannelEntity? = null
        override suspend fun upsertApprovedYouTubeChannel(channel: ApprovedYouTubeChannelEntity) = Unit
        override suspend fun deleteApprovedYouTubeChannel(channelId: String) = Unit
        override suspend fun getRecentVideoChannelCache(): List<YouTubeVideoChannelCacheEntity> = emptyList()
        override suspend fun getCachedVideoChannel(videoId: String): YouTubeVideoChannelCacheEntity? = null
        override suspend fun upsertVideoChannelCache(entry: YouTubeVideoChannelCacheEntity) = Unit
        override suspend fun pruneOldVideoChannelCache(cutoffMs: Long) = Unit
        override fun observeSafeSearchProviderRules(): Flow<List<SafeSearchProviderRuleEntity>> = MutableStateFlow(emptyList())
        override suspend fun getAllSafeSearchProviderRules(): List<SafeSearchProviderRuleEntity> = emptyList()
        override suspend fun countSafeSearchProviderRules(): Int = 0
        override suspend fun upsertSafeSearchProviderRules(rules: List<SafeSearchProviderRuleEntity>) = Unit
    }
}
