package com.example

import com.example.blocker.BlockedPlaybackQuarantine
import com.example.companion.BehavioralGrowthSummary
import com.example.companion.CompanionVoiceEngine
import com.example.companion.CompanionVoicePersona
import com.example.companion.FirebaseAiLogicSpecialist
import com.example.companion.GeminiLiveVoiceSessionManager
import com.example.companion.MonthlyThreatResearchSync
import com.example.companion.PreLoadContentInspector
import com.example.companion.ReasoningBackendMode
import com.example.companion.SharedIntelligenceContext
import com.example.companion.SituationalSpiritualWisdomEngine
import com.example.companion.UnifiedIntelligenceCoordinator
import com.example.domain.InAppAdultFilterEngine
import com.example.semantic.SemanticIntentEngine
import com.example.vision.VisualAnalysisContext
import com.example.vision.VisualClassScores
import com.example.vision.VisualContentDecisionEngine
import com.example.vision.VisualDecision
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive JVM regression suite covering:
 *  1. YouTube & search obfuscation ("NAK*D", "N*DE", "P*RN", "S*X", "B**BS", spaced, leetspeak)
 *  2. Partially obscured & blurred YouTube thumbnail visual decision thresholds
 *  3. BlockedPlaybackQuarantine videoId / title / package hard-kill window + TTL expiry
 *  4. Sacred, devotional, historical, and educational allowlists (Premanand Maharaj, Vaishnava,
 *     Chhaava, Mahavatar Narasimha, "naked truth", "naked mole rat", "naked eye")
 *  5. Conversational backend switching & local-first hybrid escalation gating
 *  6. Tier-1 outbound privacy firewall (redacting PII, package IDs, and URLs before Firebase AI)
 *  7. Non-random situational spiritual wisdom (Prabhupada, Premanand Maharaj, Amarendra Prabhu + verified BG/SB/Upadesamrita)
 *  8. Monthly threat research sacred-allowlist collision guard
 *  9. Pre-load SSRF public-host guard & HTML metadata extraction
 */
class YouTubeAndCompanionRegressionTest {

    @After
    fun tearDown() {
        BlockedPlaybackQuarantine.clearAll()
    }

    @Test
    fun obfuscatedAndMaskedAdultSearchesAreAlwaysBlocked() {
        val blockedQueries = listOf(
            "NAK*D",
            "n*de",
            "p*rn",
            "s*x",
            "b**bs",
            "n_a_k_e_d",
            "n4k3d",
            "n a k e d",
            "naked woman",
            "nude girl youtube"
        )
        for (query in blockedQueries) {
            val res = InAppAdultFilterEngine.evaluateQueryOrUrl(query)
            assertTrue("Expected obfuscated query '$query' to be flagged", res.isFlagged)
        }
    }

    @Test
    fun sacredDevotionalHistoricalAndIdiomaticQueriesRemainAllowed() {
        val allowedQueries = listOf(
            "Premanand Maharaj on kama vasana and brahmacharya",
            "Srila Prabhupada Srimad Bhagavatam class",
            "Amarendra Prabhu Bhagavad Gita lecture",
            "Chhaava Chhatrapati Sambhaji Maharaj full trailer",
            "Mahavatar Narasimha official teaser",
            "the naked truth documentary",
            "naked mole rat biology facts",
            "planets visible to the naked eye"
        )
        for (query in allowedQueries) {
            val res = InAppAdultFilterEngine.evaluateQueryOrUrl(query)
            assertFalse("Expected legitimate query '$query' NOT to be flagged (${res.reason})", res.isFlagged)
        }
    }

    @Test
    fun obscuredAndBlurredYouTubeThumbnailsBlockImmediately() {
        val engine = VisualContentDecisionEngine()
        val ytFeedCtx = VisualAnalysisContext(
            packageName = "com.google.android.youtube",
            strictRomanticKissingEnabled = true,
            isVideoPlayback = false,
            isImageSearchOrPreview = true
        )

        // Small/partially obscured naked woman in thumbnail crop (maxCropExplicitScore = 0.66, upperBodySkinRatio = 0.18)
        val obscuredCropScores = VisualClassScores(
            explicitNudityScore = 0.34f,
            maxCropExplicitScore = 0.66f,
            upperBodySkinRatio = 0.18f,
            regionsScanned = 6
        )
        val obscuredDecision = engine.evaluateFrame(obscuredCropScores, ytFeedCtx, nowElapsedMs = 1_000L)
        assertTrue(
            "Partially obscured thumbnail crop should block immediately, got $obscuredDecision",
            obscuredDecision is VisualDecision.BlockImmediate
        )

        engine.reset()

        // Blurred/censored preview thumbnail with explicit nudity cue
        val blurredScores = VisualClassScores(
            explicitNudityScore = 0.64f,
            maxCropExplicitScore = 0.64f,
            isBlurredPreview = true,
            regionsScanned = 4
        )
        val blurredDecision = engine.evaluateFrame(blurredScores, ytFeedCtx, nowElapsedMs = 2_000L)
        assertTrue(
            "Blurred explicit preview should block immediately, got $blurredDecision",
            blurredDecision is VisualDecision.BlockImmediate
        )
    }

    @Test
    fun blockedPlaybackQuarantineLatchesReEntryAndExpiresAfterTtl() {
        val pkg = "app.morphe.android.youtube"
        val vid = "dQw4w9WgXcQ"
        val title = "Blocked Suggestive Clip"

        BlockedPlaybackQuarantine.recordBlockedPlayback(
            packageName = pkg,
            videoId = vid,
            title = title,
            reason = "Thumbnail nudity blocked",
            nowElapsedMs = 10_000L
        )

        assertTrue(BlockedPlaybackQuarantine.isPackageInHardKillWindow(pkg, nowElapsedMs = 15_000L))
        assertFalse(BlockedPlaybackQuarantine.isPackageInHardKillWindow(pkg, nowElapsedMs = 30_000L))

        val reEntryById = BlockedPlaybackQuarantine.findQuarantineReason(
            packageName = pkg,
            videoId = vid,
            nowElapsedMs = 60_000L
        )
        assertEquals("Thumbnail nudity blocked", reEntryById)

        val reEntryByTitle = BlockedPlaybackQuarantine.findQuarantineReason(
            packageName = pkg,
            title = title,
            nowElapsedMs = 60_000L
        )
        assertEquals("Thumbnail nudity blocked", reEntryByTitle)

        // After 10-minute TTL, quarantine cleanly expires
        val afterTtl = BlockedPlaybackQuarantine.findQuarantineReason(
            packageName = pkg,
            videoId = vid,
            title = title,
            nowElapsedMs = 10_000L + 11 * 60 * 1000L
        )
        assertNull(afterTtl)
    }

    @Test
    fun conversationalBackendSwitchingAndLocalFirstHybridGatingWorkCleanly() {
        assertEquals(
            ReasoningBackendMode.FIREBASE_AI_PREFERRED,
            UnifiedIntelligenceCoordinator.parseBackendSwitchCommand("Please switch to Firebase AI")
        )
        assertEquals(
            ReasoningBackendMode.FIREBASE_AI_PREFERRED,
            UnifiedIntelligenceCoordinator.parseBackendSwitchCommand("use server-side AI now")
        )
        assertEquals(
            ReasoningBackendMode.LOCAL_ONLY,
            UnifiedIntelligenceCoordinator.parseBackendSwitchCommand("switch back to local AI")
        )
        assertEquals(
            ReasoningBackendMode.HYBRID_LOCAL_DECIDES,
            UnifiedIntelligenceCoordinator.parseBackendSwitchCommand("switch to hybrid mode")
        )

        // Simple greetings and direct spiritual wisdom stay 100% local in Hybrid mode
        assertFalse(
            UnifiedIntelligenceCoordinator.shouldEscalateToFirebaseAi(
                "Hare Krishna",
                ReasoningBackendMode.HYBRID_LOCAL_DECIDES
            )
        )
        assertFalse(
            UnifiedIntelligenceCoordinator.shouldEscalateToFirebaseAi(
                "Give me Premanand Maharaj guidance on temptation",
                ReasoningBackendMode.HYBRID_LOCAL_DECIDES
            )
        )
        // Complex multi-step planning escalates in Hybrid mode
        assertTrue(
            UnifiedIntelligenceCoordinator.shouldEscalateToFirebaseAi(
                "Help me plan a balanced daily study and coding schedule for my exams?",
                ReasoningBackendMode.HYBRID_LOCAL_DECIDES
            )
        )
        // LOCAL_ONLY never escalates to cloud
        assertFalse(
            UnifiedIntelligenceCoordinator.shouldEscalateToFirebaseAi(
                "Help me plan a balanced daily study and coding schedule for my exams?",
                ReasoningBackendMode.LOCAL_ONLY
            )
        )
    }

    @Test
    fun outboundPrivacyFirewallRedactsUrlsEmailsPhonesAndPackages() {
        val raw = "Check https://example.com/private?token=123 for user@example.com or +91 9876543210 on com.whatsapp.chat"
        val sanitized = FirebaseAiLogicSpecialist.sanitizeOutboundText(raw)
        assertFalse(sanitized.contains("https://example.com"))
        assertFalse(sanitized.contains("user@example.com"))
        assertFalse(sanitized.contains("9876543210"))
        assertFalse(sanitized.contains("com.whatsapp.chat"))
        assertTrue(sanitized.contains("[link]"))
        assertTrue(sanitized.contains("[redacted-email]"))
        assertTrue(sanitized.contains("[redacted-number]"))
        assertTrue(sanitized.contains("[app]"))
    }

    @Test
    fun situationalSpiritualWisdomSelectsContextMatchedTeacherAndVerifiedScripture() {
        val growth = BehavioralGrowthSummary(
            todayFocusMinutes = 10,
            baselineAvgFocusMinutes = 20,
            todayDistractionPauses = 2,
            baselineAvgDistractionPauses = 1,
            todayScrollBursts = 3,
            sadhanaCompletedToday = 1,
            sadhanaTotalToday = 3,
            activeDaysTracked = 3,
            compassionateNote = "Steady progress"
        )

        val premanandCard = SituationalSpiritualWisdomEngine.selectForContext(
            sharedContext = SharedIntelligenceContext(),
            growth = growth,
            hourOfDay = 22,
            userPrompt = "I am feeling urge and temptation right now, what would Premanand Maharaj advise?"
        )
        assertEquals(SituationalSpiritualWisdomEngine.TeacherFocus.PREMANAND_MAHARAJ, premanandCard.teacherFocus)
        assertTrue(premanandCard.scriptureCitation.isNotBlank())

        val prabhupadaCard = SituationalSpiritualWisdomEngine.selectForContext(
            sharedContext = SharedIntelligenceContext(),
            growth = growth,
            hourOfDay = 9,
            userPrompt = "Srila Prabhupada guidance on study focus"
        )
        assertEquals(SituationalSpiritualWisdomEngine.TeacherFocus.SRILA_PRABHUPADA, prabhupadaCard.teacherFocus)

        val amarendraCard = SituationalSpiritualWisdomEngine.selectForContext(
            sharedContext = SharedIntelligenceContext(),
            growth = growth,
            hourOfDay = 16,
            userPrompt = "Amarendra Prabhu advice for excessive scrolling"
        )
        assertEquals(SituationalSpiritualWisdomEngine.TeacherFocus.AMARENDRA_PRABHU, amarendraCard.teacherFocus)
    }

    @Test
    fun monthlyThreatResearchProtectsSacredAllowlistAndAcceptsEvasionTokens() {
        assertTrue(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("premanand"))
        assertTrue(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("prabhupada"))
        assertTrue(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("chhaava"))
        assertTrue(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("narasimha"))
        assertTrue(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("bhagavatam"))
        assertFalse(MonthlyThreatResearchSync.collidesWithProtectedAllowlist("teraboxmms"))

        val (tokens, phrases) = MonthlyThreatResearchSync.buildVerifiedPatternHashes(
            candidateTokens = listOf("premanand", "chhaava", "teraboxmms"),
            candidatePhrases = listOf("premanand maharaj satsang", "viral mms link")
        )
        assertEquals(1, tokens.size)
        assertEquals(1, phrases.size)
    }

    @Test
    fun preLoadInspectorBlocksLocalPrivateHostsAndExtractsHtmlMetadata() {
        val inspector = PreLoadContentInspector(
            semanticIntentEngine = SemanticIntentEngine(),
            visualClassifier = null
        )
        assertFalse(inspector.isSafePublicHost("localhost"))
        assertFalse(inspector.isSafePublicHost("127.0.0.1"))
        assertFalse(inspector.isSafePublicHost("192.168.1.1"))
        assertFalse(inspector.isSafePublicHost("10.0.0.1"))

        val sampleHtml = """
            <html>
              <head>
                <title>Srimad Bhagavatam Study</title>
                <meta property="og:title" content="Bhagavatam Class - Chapter 1" />
                <meta property="og:description" content="Devotional study discourse" />
                <meta property="og:image" content="https://example.org/thumb.jpg" />
              </head>
              <body><p>Welcome to devotional study.</p></body>
            </html>
        """.trimIndent()
        val meta = inspector.extractHtmlMetadata(sampleHtml)
        assertEquals("Bhagavatam Class - Chapter 1", meta.title)
        assertEquals("Devotional study discourse", meta.description)
        assertEquals("https://example.org/thumb.jpg", meta.ogImageUrl)
        assertNotNull(meta.bodySnippet)
    }

    @Test
    fun naturalVoicePersonaSwitchingAndAudioDecodingWorkCleanly() {
        assertEquals(
            CompanionVoicePersona.AOEDE,
            UnifiedIntelligenceCoordinator.parseVoicePersonaCommand("Use Aoede voice please")
        )
        assertEquals(
            CompanionVoicePersona.KORE,
            UnifiedIntelligenceCoordinator.parseVoicePersonaCommand("Switch voice to Kore")
        )
        assertEquals(
            CompanionVoicePersona.CHARON,
            UnifiedIntelligenceCoordinator.parseVoicePersonaCommand("Speak as Charon")
        )
        assertNull(
            UnifiedIntelligenceCoordinator.parseVoicePersonaCommand("How do I focus on Bhagavatam?")
        )

        // Raw Gemini 24kHz 16-bit PCM response
        val rawPcm = ByteArray(128) { it.toByte() }
        val decodedPcm = CompanionVoiceEngine.decodeAudioBytesToPcm(
            rawPcm,
            "audio/L16;codec=pcm;rate=24000"
        )
        assertNotNull(decodedPcm)
        assertEquals(24_000, decodedPcm!!.sampleRateHz)
        assertEquals(128, decodedPcm.pcmBytes.size)

        // Verify Gemini Live system instruction enforces honest non-fabrication guardrails
        val prompt = GeminiLiveVoiceSessionManager.buildLiveSystemInstruction(CompanionVoicePersona.CHARON)
        assertTrue(prompt.contains("Gaudiya Vaishnava"))
        assertTrue(prompt.contains("NEVER fabricate"))
    }
}
