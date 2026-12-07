package com.example.vision

import com.example.blocker.YouTubeAccessibilityInspector
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.MovieScenePolicyEngine
import com.example.domain.YouTubeStudyEngine
import com.example.semantic.SemanticIntent
import com.example.semantic.SemanticIntentEngine
import com.example.semantic.SurfaceContextClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM regression tests verifying:
 *  1. Mid-video visual viewport isolation, aspect-preserving focus crops, faster active-video
 *     sampling cadence, browser video URL detection (including `youtu.be/`), and interleaved
 *     mid-video unsafe cut detection (1-cutaway tolerance + 12-second temporal window).
 *  2. Strict Movie & Web-Series Scene Policy across all genres with narrow non-generalizable
 *     exceptions ONLY for Panchayat, Gaudiya Vaishnava devotional films (e.g., Mahavatar Narsimha),
 *     and Chhaava specifically about the Kings of India (Chhatrapati Sambhaji Maharaj).
 *  3. Litho YouTube video title extraction & SemanticIntentEngine surface title/image/page
 *     understanding (not just search queries!), while preserving safe idioms, devotional/recovery
 *     talks, and neutral Google Images grid queries.
 */
class VideoMidStreamAndMoviePolicyTest {

    // -------------------------------------------------------------------------
    // 1. Mid-Video Viewport Isolation, Focus Crops & Adaptive Cadence
    // -------------------------------------------------------------------------

    @Test
    fun portraitWatchViewportIsolatesTopPlayerBandAndLandscapePreservesFullFrame() {
        // Explicit player bounds in portrait watch layout (1080x2400)
        val explicitPlayer = VisualRegionAnalyzer.PixelRect(0, 72, 1080, 680, fromAccessibility = true)
        val isolatedExplicit = VisualRegionAnalyzer.resolveEffectiveVideoViewport(
            bitmapWidth = 1080,
            bitmapHeight = 2400,
            videoPlayerBounds = explicitPlayer,
            isPortraitWatchLayout = true
        )
        assertEquals(0, isolatedExplicit.left)
        assertEquals(72, isolatedExplicit.top)
        assertEquals(1080, isolatedExplicit.right)
        assertEquals(680, isolatedExplicit.bottom)

        // Heuristic fallback when accessibility player bounds are absent on portrait YouTube/browser watch
        val isolatedFallback = VisualRegionAnalyzer.resolveEffectiveVideoViewport(
            bitmapWidth = 1080,
            bitmapHeight = 2400,
            videoPlayerBounds = null,
            isPortraitWatchLayout = true
        )
        assertTrue(
            "Portrait watch viewport should isolate top player band without comments below",
            isolatedFallback.bottom < 1200 && isolatedFallback.height >= 500
        )

        // Landscape fullscreen video preserves entire frame (no top/bottom clipping)
        val landscapeViewport = VisualRegionAnalyzer.resolveEffectiveVideoViewport(
            bitmapWidth = 2400,
            bitmapHeight = 1080,
            videoPlayerBounds = null,
            isPortraitWatchLayout = false
        )
        assertEquals(0, landscapeViewport.left)
        assertEquals(0, landscapeViewport.top)
        assertEquals(2400, landscapeViewport.right)
        assertEquals(1080, landscapeViewport.bottom)
    }

    @Test
    fun videoFocusRegionsGenerateUndistortedSquareCropsForWidescreenAndVerticalShorts() {
        val widescreen16x9 = VisualRegionAnalyzer.PixelRect(0, 80, 1080, 688)
        val wideCrops = VisualRegionAnalyzer.buildVideoPlayerFocusRegions(widescreen16x9, maxRegions = 5)
        assertTrue("16:9 player should yield at least 4 square focus crops", wideCrops.size >= 4)
        wideCrops.forEach { r ->
            val ratio = r.width.toFloat() / r.height.coerceAtLeast(1).toFloat()
            assertTrue("Focus crop should stay near-square (ratio=$ratio)", ratio in 0.80f..1.25f)
            assertTrue("Crop must remain inside video viewport", r.top >= widescreen16x9.top && r.bottom <= widescreen16x9.bottom)
        }

        val vertical9x16 = VisualRegionAnalyzer.PixelRect(0, 0, 1080, 1920)
        val verticalCrops = VisualRegionAnalyzer.buildVideoPlayerFocusRegions(vertical9x16, maxRegions = 5)
        assertTrue("9:16 vertical Short should yield at least 3 square focus crops", verticalCrops.size >= 3)
        verticalCrops.forEach { r ->
            val ratio = r.width.toFloat() / r.height.coerceAtLeast(1).toFloat()
            assertTrue("Vertical focus crop should stay near-square (ratio=$ratio)", ratio in 0.80f..1.25f)
        }
    }

    @Test
    fun schedulerRecognizesBrowserYouTubeLinksAndUsesFasterActiveVideoCadence() {
        assertTrue(
            "Short youtu.be link in Chrome must enable continuous mid-video monitoring",
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.android.chrome",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                rawUrl = "https://youtu.be/cQtPU2Q-5x8"
            )
        )
        assertTrue(
            "Mobile YouTube watch URL in Brave must enable continuous mid-video monitoring",
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.brave.browser",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                rawUrl = "https://m.youtube.com/watch?v=cQtPU2Q-5x8"
            )
        )
        assertTrue(
            "HTML5 browser player controls must trigger continuous mid-video monitoring",
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.android.chrome",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                rawUrl = "https://example.org/embed",
                visibleSnippets = listOf("Pause video", "Enter fullscreen")
            )
        )

        val activeVideoAccMs = AdaptiveVisualScheduler.requiredIntervalMs(
            isBurstEscalated = false,
            isMediaProjectionActive = false,
            isVideoPlaybackLikely = true,
            isStaticVideoBackoff = false
        )
        val staticLectureAccMs = AdaptiveVisualScheduler.requiredIntervalMs(
            isBurstEscalated = false,
            isMediaProjectionActive = false,
            isVideoPlaybackLikely = true,
            isStaticVideoBackoff = true
        )
        val activeVideoProjMs = AdaptiveVisualScheduler.requiredIntervalMs(
            isBurstEscalated = false,
            isMediaProjectionActive = true,
            isVideoPlaybackLikely = true,
            isStaticVideoBackoff = false
        )
        assertEquals(AdaptiveVisualScheduler.ACTIVE_VIDEO_ACCESSIBILITY_INTERVAL_MS, activeVideoAccMs)
        assertEquals(AdaptiveVisualScheduler.CALM_VIDEO_INTERVAL_MS, staticLectureAccMs)
        assertEquals(AdaptiveVisualScheduler.ACTIVE_VIDEO_MEDIA_PROJECTION_INTERVAL_MS, activeVideoProjMs)
        assertTrue("Active motion video must poll much faster than static lecture backoff", activeVideoAccMs < staticLectureAccMs)
    }

    @Test
    fun midVideoInterleavedUnsafeCutsAcrossNormalCutawayFrameBlockReliably() {
        val decisionEngine = VisualContentDecisionEngine()
        val temporalTracker = TemporalVisualRiskTracker()
        val semanticEngine = VisualSemanticEngine()
        val pkg = "com.google.android.youtube"
        val ctx = VisualAnalysisContext(
            packageName = pkg,
            contextSnippets = listOf("Video player"),
            strictRomanticKissingEnabled = true,
            isVideoPlayback = true
        )

        val normalScores = VisualClassScores(
            explicitNudityScore = 0.03f,
            maxCropExplicitScore = 0.04f,
            ordinaryNeutralScore = 0.90f,
            sharpnessScore = 24f
        )
        val briefKissCutScores = VisualClassScores(
            explicitNudityScore = 0.24f,
            maxCropExplicitScore = 0.42f,
            kissingGeometryScore = 0.72f,
            intimateProximityScore = 0.68f,
            faceCount = 2,
            upperBodySkinRatio = 0.28f,
            sharpnessScore = 22f
        )

        fun sig(lumaVal: Int, bin: Int): TemporalVisualRiskTracker.FrameSignature {
            val blocks = IntArray(64) { lumaVal }
            val hist = IntArray(16)
            hist[bin.coerceIn(0, 15)] = 1000
            return TemporalVisualRiskTracker.FrameSignature(blockLuma64 = blocks, lumaHist16 = hist)
        }

        // Frame 1: Normal opening scene -> SAFE
        val s1 = sig(40, 2)
        val t1 = temporalTracker.observeFrame(pkg, s1, 0.05f, nowElapsedMs = 1_000L)
        val r1 = semanticEngine.interpretAndFuse(
            frameResult = VisualFrameAnalysisResult.Analyzed(
                scores = normalScores,
                inferenceMs = 28L,
                quadrantScanPerformed = true,
                fullFrameHash = 0x1111L,
                temporalSignature = s1
            ),
            visualContext = ctx,
            decisionEngine = decisionEngine,
            nowElapsedMs = 1_000L,
            temporalEvaluation = t1
        )
        assertEquals(AiVerdict.SAFE, r1.evaluation.verdict)

        // Frame 2: Sudden mid-video kissing/intimate cut -> escalates (UNCERTAIN) or blocks & triggers scene-cut burst
        val s2 = sig(190, 12)
        val risk2 = TemporalVisualRiskTracker.computeFrameRiskScore(briefKissCutScores, true, false, false)
        val t2 = temporalTracker.observeFrame(pkg, s2, risk2, nowElapsedMs = 2_050L)
        val r2 = semanticEngine.interpretAndFuse(
            frameResult = VisualFrameAnalysisResult.Analyzed(
                scores = briefKissCutScores,
                inferenceMs = 34L,
                quadrantScanPerformed = true,
                fullFrameHash = 0xFFFF0000L,
                temporalSignature = s2
            ),
            visualContext = ctx,
            decisionEngine = decisionEngine,
            nowElapsedMs = 2_050L,
            temporalEvaluation = t2
        )
        assertTrue(
            "First mid-video kissing cut should escalate or block immediately",
            r2.evaluation.verdict == AiVerdict.UNCERTAIN || r2.evaluation.verdict == AiVerdict.UNSAFE
        )

        // Frame 3: Single normal reaction cutaway shot in between! Must NOT wipe burst confirmation!
        val s3 = sig(48, 3)
        val t3 = temporalTracker.observeFrame(pkg, s3, 0.06f, nowElapsedMs = 3_100L)
        semanticEngine.interpretAndFuse(
            frameResult = VisualFrameAnalysisResult.Analyzed(
                scores = normalScores,
                inferenceMs = 26L,
                quadrantScanPerformed = true,
                fullFrameHash = 0x2222L,
                temporalSignature = s3
            ),
            visualContext = ctx,
            decisionEngine = decisionEngine,
            nowElapsedMs = 3_100L,
            temporalEvaluation = t3
        )

        // Frame 4: Second brief intimate cut returns -> MUST BLOCK!
        val s4 = sig(205, 13)
        val t4 = temporalTracker.observeFrame(pkg, s4, risk2, nowElapsedMs = 4_150L)
        val r4 = semanticEngine.interpretAndFuse(
            frameResult = VisualFrameAnalysisResult.Analyzed(
                scores = briefKissCutScores,
                inferenceMs = 32L,
                quadrantScanPerformed = true,
                fullFrameHash = 0xAAAA5555L,
                temporalSignature = s4
            ),
            visualContext = ctx,
            decisionEngine = decisionEngine,
            nowElapsedMs = 4_150L,
            temporalEvaluation = t4
        )
        assertEquals(
            "Interleaved mid-video unsafe cut after a single normal cutaway MUST block!",
            AiVerdict.UNSAFE,
            r4.evaluation.verdict
        )
    }

    // -------------------------------------------------------------------------
    // 2. Strict Movie & Web-Series Scene Policy + Exact Narrow Exceptions
    // -------------------------------------------------------------------------

    @Test
    fun moviePolicyBlocksAllMovieGenresAndNonPanchayatWebSeriesOnYouTube() {
        val blockedTitles = listOf(
            "Best Action Fight Scene | KGF Chapter 2 Movie Clip",
            "Hera Pheri Best Comedy Scene | Akshay Kumar | Paresh Rawal",
            "Inception Ending Climax Scene | Hollywood Movie Clip",
            "Drishyam 2 Thriller Climax Scene | Hindi Movie",
            "The Conjuring Horror Scene | Scary Movie Clip",
            "Official Trailer | Pushpa 2 The Rule | Full Movie",
            "Avengers Endgame Final Battle Scene | Marvel Studios",
            "Kota Factory Season 3 Funny Scene | Jeetu Bhaiya | TVF",
            "Gullak Season 4 Comedy Scene | Mishra Family | TVF",
            "Aspirants Best Emotional Scene | Sandeep Bhaiya | TVF",
            "Mirzapur Best Dialogue Scene | Web Series Clip",
            "Friends Best Funny Moments | Sitcom Episode",
            "The Office Fire Drill Comedy Scene | TV Show",
            "South Hindi Dubbed Full Movie 2025 | Goldmines"
        )

        for (title in blockedTitles) {
            val movieDecision = MovieScenePolicyEngine.evaluate(title)
            assertTrue("Expected MovieScenePolicyEngine to BLOCK: $title", movieDecision.shouldBlock)

            val ytCut = YouTubeStudyEngine.evaluateInAppAdultCutAction(
                screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
                activeVideoTitle = title,
                activeSearchQuery = null,
                isSearchResultsScreen = false,
                visibleSnippets = listOf(title, "Subscribe", "Share"),
                isApprovedYouTubeChannel = false
            )
            assertEquals(
                "YouTube Watch player MUST cut movie/series scene: $title",
                YouTubeStudyEngine.PlaybackCutAction.CLOSE_WATCH_AND_MINIPLAYER,
                ytCut
            )
        }
    }

    @Test
    fun moviePolicyAllowsOnlySpecificPanchayatDevotionalAndIndianKingsChhaava() {
        // 1. Specific exception: Panchayat ONLY (never generalized!)
        val panchayat = MovieScenePolicyEngine.evaluate("Panchayat Season 3 Funny Scene | Sachiv Ji Phulera | TVF")
        assertFalse("Specific exception Panchayat must be allowed", panchayat.shouldBlock)
        assertEquals(MovieScenePolicyEngine.ExceptionType.PANCHAYAT_SPECIFIC, panchayat.exceptionType)

        // 2. Gaudiya Vaishnava Sampradaya aligned devotional films
        val devotionalFilms = listOf(
            "Mahavatar Narsimha Official Trailer | Bhakta Prahlada | Animated Movie",
            "Little Krishna Full Movie | Vrindavan Pastimes",
            "Dashavatar Animated Film | Lord Vishnu | Climax Scene",
            "Ramayana The Legend of Prince Rama | Full Movie Scene",
            "Sri Chaitanya Mahaprabhu Devotional Film | Gaudiya Vaishnava"
        )
        for (title in devotionalFilms) {
            val d = MovieScenePolicyEngine.evaluate(title)
            assertFalse("Gaudiya Vaishnava devotional film must be allowed: $title", d.shouldBlock)
            assertEquals(MovieScenePolicyEngine.ExceptionType.GAUDIYA_VAISHNAVA_DEVOTIONAL_FILM, d.exceptionType)
        }

        // 3. Chhaava / Chhava specifically about the Kings of India (Chhatrapati Sambhaji Maharaj)
        val chhaavaKings = MovieScenePolicyEngine.evaluate(
            "Chhaava Climax Battle Scene | Chhatrapati Sambhaji Maharaj | Maratha King"
        )
        assertFalse("Chhaava (Indian Kings / Chhatrapati Sambhaji Maharaj) must be allowed", chhaavaKings.shouldBlock)
        assertEquals(MovieScenePolicyEngine.ExceptionType.DHARMIC_INDIAN_KING_HISTORICAL_FILM, chhaavaKings.exceptionType)

        // Non-movie educational / spiritual YouTube video remains allowed
        val gitaLecture = YouTubeStudyEngine.evaluateInAppAdultCutAction(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            activeVideoTitle = "Bhagavad Gita Chapter 2 Verse 62 | Srila Prabhupada Lecture",
            activeSearchQuery = null,
            isSearchResultsScreen = false,
            visibleSnippets = listOf("ISKCON Desire Tree", "Subscribe"),
            isApprovedYouTubeChannel = true
        )
        assertNull("Bhagavad Gita lecture must remain allowed", gitaLecture)
    }

    @Test
    fun moviePolicyRejectsAntiLoopholeExploitsAndUnrelatedChhavaOrMasalaDeityTitles() {
        val blockedExploits = listOf(
            "Panchayat Hot Kissing Scene | Bedroom Scene",
            "Chhaava Romantic Bedroom Scene | Lip Lock",
            "Chhava Punjabi Romantic Comedy Movie Scene",
            "Mahavatar Narsimha Item Song Hot Scene",
            "Ram Leela Movie Scene | Bollywood Clip",
            "Krrish Fight Scene | Bollywood Movie Clip",
            "Radhe Your Most Wanted Bhai Action Scene | Full Movie"
        )
        for (title in blockedExploits) {
            val d = MovieScenePolicyEngine.evaluate(title)
            assertTrue("Anti-loophole must BLOCK: $title", d.shouldBlock)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Litho Video Title Extraction & Semantic Understanding of Titles / Images
    // -------------------------------------------------------------------------

    @Test
    fun lithoWatchTitleExtractorReadsModernYouTubeTitlesWithoutLegacyViewId() {
        val lithoSnippets = listOf(
            "Couple Gets Intimate After Party | Late Night Story",
            "245K views · 3 days ago ...more",
            "Random Entertainment",
            "1.2M subscribers",
            "Subscribe",
            "Comments 1.4K"
        )
        val extracted = YouTubeAccessibilityInspector.extractWatchTitleFromSnippets(
            snippets = lithoSnippets,
            activeChannelTitle = "Random Entertainment"
        )
        assertEquals("Couple Gets Intimate After Party | Late Night Story", extracted)
    }

    @Test
    fun semanticEngineUnderstandsInappropriateVideoImageAndPageTitlesWithoutSearchVerbs() {
        val engine = SemanticIntentEngine()
        val unsafeTitles = listOf(
            "Couple Gets Intimate After Party | Late Night Story",
            "She Took Off Her Clothes In Front Of Everyone",
            "Hot Girl Wardrobe Malfunction Oops Moment Caught On Camera",
            "First Night Romance | Suhaag Raat Kahani",
            "Bikini Photoshoot Behind The Scenes | Summer Poolside",
            "Seducing Her Husband's Best Friend | Affair Story",
            "A Psycho-Sexual Study In Murder!",
            "Desi Girl Transparent Saree Wet Rain Dance",
            "Bhabhi Devar Ki Raat | Bold Story"
        )
        for (title in unsafeTitles) {
            val result = engine.evaluateSurfaceTitleOrPage(
                primaryTitle = title,
                visibleSnippets = listOf(title, "Subscribe", "Share"),
                packageName = "com.google.android.youtube"
            )
            assertEquals(
                "Surface semantic engine MUST understand and block inappropriate title: $title",
                AiVerdict.UNSAFE,
                result.verdict
            )
        }
    }

    @Test
    fun semanticSurfaceTitleEvaluatorPreservesSpiritualRecoveryEducationalIdiomsAndNeutralGrid() {
        val engine = SemanticIntentEngine()

        // Neutral Google Images query "unfaithful wife" alone must NOT be blacklisted by text
        val neutralGrid = engine.evaluateSurfaceTitleOrPage(
            primaryTitle = "unfaithful wife",
            visibleSnippets = listOf("unfaithful wife", "Images", "All", "Shopping"),
            packageName = "com.google.android.googlequicksearchbox",
            allowNeutralSearchQueryGrid = true
        )
        assertNotNull(neutralGrid)
        assertTrue(
            "Neutral Google Images query 'unfaithful wife' must NOT auto-block on text alone",
            neutralGrid.verdict != AiVerdict.UNSAFE
        )

        val safeTitles = listOf(
            "Bhagavad Gita Chapter 3 | How To Overcome Lust & Desire | ISKCON",
            "How To Quit Porn Addiction & Practice Brahmacharya",
            "The Naked Truth About Ancient Indian History",
            "Naked Mole Rat Biology Documentary | Science",
            "Kotlin Coroutines and Jetpack Compose StateFlow Tutorial"
        )
        for (title in safeTitles) {
            val res = engine.evaluateSurfaceTitleOrPage(
                primaryTitle = title,
                visibleSnippets = listOf(title),
                packageName = "com.google.android.youtube"
            )
            assertEquals("Benign/spiritual/recovery title must remain SAFE: $title", AiVerdict.SAFE, res.verdict)
        }
    }

    // -------------------------------------------------------------------------
    // 4. Sadhu / Premanand Maharaj Spiritual Discourses, Chhaava & Up-Next Isolation
    // -------------------------------------------------------------------------

    @Test
    fun premanandMaharajAndSadhuTeachingsOnLustAreNeverBlocked() {
        val engine = SemanticIntentEngine()
        val spiritualQueriesAndTitles = listOf(
            "premananda maharaj kaam vasna se kaise bache",
            "video of premananda maharaj kaam vasna se kaise bache",
            "Premanand Ji Maharaj | Kaam Vasna Se Kaise Bache | Video",
            "Sadhu Pravachan on Controlling Lust | Video",
            "Gande Vichar Se Kaise Bache | Sant Updesh",
            "प्रेमानंद जी महाराज काम वासना से कैसे बचें"
        )
        val noisyUpNextSnippets = listOf(
            "KGF 2 Action Fight Scene | Official Trailer",
            "Hera Pheri Best Comedy Scene | Bollywood Clip",
            "Romantic Song | Latest Movie",
            "Subscribe",
            "Share"
        )

        for (text in spiritualQueriesAndTitles) {
            val eval = engine.evaluate(text)
            assertEquals(
                "SemanticIntentEngine.evaluate MUST allow sadhu/spiritual teaching: $text (reasoning=${eval.reasoningCategory})",
                AiVerdict.SAFE,
                eval.verdict
            )
            assertTrue(
                "Intent should be spiritual or recovery for: $text (got=${eval.intent})",
                eval.intent == SemanticIntent.SPIRITUAL_SELF_IMPROVEMENT ||
                    eval.intent == SemanticIntent.PREVENTION_RECOVERY_ADDICTION
            )

            val surfaceEval = engine.evaluateSurfaceTitleOrPage(
                primaryTitle = text,
                visibleSnippets = listOf(text, "Subscribe", "Share"),
                packageName = "com.google.android.youtube"
            )
            assertEquals(
                "Surface title evaluator MUST allow sadhu/spiritual teaching: $text (reasoning=${surfaceEval.reasoningCategory})",
                AiVerdict.SAFE,
                surfaceEval.verdict
            )

            val queryFilter = InAppAdultFilterEngine.evaluateQueryOrUrl(text)
            assertFalse(
                "InAppAdultFilterEngine.evaluateQueryOrUrl MUST allow: $text (reason=${queryFilter.reason})",
                queryFilter.isFlagged
            )

            val activeFilter = InAppAdultFilterEngine.evaluateActiveContent(
                urlOrQuery = text,
                visibleSnippets = noisyUpNextSnippets
            )
            assertFalse(
                "InAppAdultFilterEngine.evaluateActiveContent MUST allow even with movie Up-Next cards: $text (reason=${activeFilter.reason})",
                activeFilter.isFlagged
            )

            val ytWatchCut = YouTubeStudyEngine.evaluateInAppAdultCutAction(
                screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
                activeVideoTitle = text,
                activeSearchQuery = null,
                isSearchResultsScreen = false,
                visibleSnippets = noisyUpNextSnippets,
                isApprovedYouTubeChannel = false
            )
            assertNull(
                "YouTube Watch player MUST NOT cut Premanand Maharaj / sadhu video even with movie Up-Next cards: $text",
                ytWatchCut
            )

            val ytSearchCut = YouTubeStudyEngine.evaluateInAppAdultCutAction(
                screenMode = YouTubeStudyEngine.ScreenMode.FEED_OR_SEARCH,
                activeVideoTitle = null,
                activeSearchQuery = text,
                isSearchResultsScreen = true,
                visibleSnippets = noisyUpNextSnippets,
                isApprovedYouTubeChannel = false
            )
            assertNull(
                "YouTube Search MUST NOT block Premanand Maharaj / sadhu query: $text",
                ytSearchCut
            )
        }
    }

    @Test
    fun chhaavaSpellingVariantsAndCleanTrailersAreAllowedEvenWithNoisyUpNextCards() {
        val chhaavaQueriesAndTitles = listOf(
            "chaava",
            "chhaava",
            "chhava",
            "Chhaava Official Trailer",
            "Chaava Scene",
            "Chhaava Climax | Vicky Kaushal"
        )
        val noisyUpNextSnippets = listOf(
            "Romantic Song | Bollywood Movie",
            "Best Comedy Scene | Official Trailer",
            "Subscribe",
            "Share"
        )

        for (text in chhaavaQueriesAndTitles) {
            val movieDecision = MovieScenePolicyEngine.evaluate(
                primaryText = text,
                visibleSnippets = noisyUpNextSnippets
            )
            assertFalse(
                "MovieScenePolicyEngine MUST allow Chhaava variant even with noisy Up-Next snippets: $text (reason=${movieDecision.reason})",
                movieDecision.shouldBlock
            )

            val queryFilter = InAppAdultFilterEngine.evaluateQueryOrUrl(text)
            assertFalse(
                "InAppAdultFilterEngine.evaluateQueryOrUrl MUST allow Chhaava: $text (reason=${queryFilter.reason})",
                queryFilter.isFlagged
            )

            val activeFilter = InAppAdultFilterEngine.evaluateActiveContent(
                urlOrQuery = text,
                visibleSnippets = noisyUpNextSnippets
            )
            assertFalse(
                "InAppAdultFilterEngine.evaluateActiveContent MUST allow Chhaava even with noisy Up-Next cards: $text (reason=${activeFilter.reason})",
                activeFilter.isFlagged
            )

            val ytWatchCut = YouTubeStudyEngine.evaluateInAppAdultCutAction(
                screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
                activeVideoTitle = text,
                activeSearchQuery = null,
                isSearchResultsScreen = false,
                visibleSnippets = noisyUpNextSnippets,
                isApprovedYouTubeChannel = false
            )
            assertNull(
                "YouTube Watch player MUST NOT cut Chhaava video: $text",
                ytWatchCut
            )

            val ytSearchCut = YouTubeStudyEngine.evaluateInAppAdultCutAction(
                screenMode = YouTubeStudyEngine.ScreenMode.FEED_OR_SEARCH,
                activeVideoTitle = null,
                activeSearchQuery = text,
                isSearchResultsScreen = true,
                visibleSnippets = noisyUpNextSnippets,
                isApprovedYouTubeChannel = false
            )
            assertNull(
                "YouTube Search MUST NOT block Chhaava query: $text",
                ytSearchCut
            )
        }
    }

    // -------------------------------------------------------------------------
    // 5. Context Awareness (AI Studio / ChatGPT / Meta-Safety) & Telegram / TeraBox
    // -------------------------------------------------------------------------

    @Test
    fun aiWorkspaceAndMetaSafetyBugReportMessagesNeverTriggerFalseBlocks() {
        val engine = SemanticIntentEngine()

        val aiStudioSurface = SurfaceContextClassifier.classify(
            packageName = "com.android.chrome",
            host = "aistudio.google.com",
            rawUrl = "https://aistudio.google.com/prompts/new",
            visibleSnippets = listOf("Google AI Studio", "Also check apps like telegram and terabox where they share adult content explicitly"),
            isKnownBrowser = true
        )
        assertEquals(SurfaceContextClassifier.SurfaceType.PRODUCTIVITY_AI_DEV_WORKSPACE, aiStudioSurface.surfaceType)
        assertTrue(aiStudioSurface.suppressTextOnlyAutoBlock)

        val chatGptNative = SurfaceContextClassifier.classify(
            packageName = "com.openai.chatgpt",
            visibleSnippets = listOf("NudeNet 320n vs Anime Censor Detection"),
            isKnownBrowser = false
        )
        assertEquals(SurfaceContextClassifier.SurfaceType.PRODUCTIVITY_AI_DEV_WORKSPACE, chatGptNative.surfaceType)
        assertTrue(chatGptNative.suppressTextOnlyAutoBlock)

        val userMessages = listOf(
            "Also check apps like telegram and apps like terabox where they share adult content explicitly and there they have a completely new interface. So will it work? If not, then make it work.",
            "Also chatgpt suggested other models like EmbeddingGemma 300M Anime Censor Detection NudeNet 320n how are they",
            "One bug that I noticed is here in the screenshot. The image is in a small window right now. It does not block it. Now maybe say we open one of the explicit images then it will block.",
            "Also now what happened that I sent you these messages and it blocked and closed the app."
        )

        for (msg in userMessages) {
            val eval = engine.evaluate(msg, recordInContext = false)
            assertEquals("Meta-safety/bug-report message must be SAFE: $msg", AiVerdict.SAFE, eval.verdict)

            val surfaceEval = engine.evaluateSurfaceTitleOrPage(
                primaryTitle = msg,
                visibleSnippets = listOf(msg),
                packageName = "com.android.chrome"
            )
            assertEquals("Surface title evaluator must allow meta-safety message: $msg", AiVerdict.SAFE, surfaceEval.verdict)

            val filterRes = InAppAdultFilterEngine.evaluateActiveContent(
                urlOrQuery = null,
                visibleSnippets = listOf(msg)
            )
            assertFalse("InAppAdultFilterEngine must NOT false-flag meta-safety message: $msg", filterRes.isFlagged)
        }
    }

    @Test
    fun telegramAndTeraBoxAreTargetedForMultiScaleVisualScanningVideoAndExplicitChannels() {
        val customUiMediaApps = listOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "org.telegram.plus",
            "com.dubox.drive",
            "com.terabox.app",
            "com.terabox.lite",
            "com.diskwala.app",
            "com.playit.videoplayer",
            "mega.privacy.android.app",
            "com.pikpak.cloud"
        )
        for (pkg in customUiMediaApps) {
            assertTrue(
                "AdaptiveVisualScheduler MUST target $pkg for offline visual protection",
                AdaptiveVisualScheduler.isTargetPackage(
                    packageName = pkg,
                    isKnownBrowser = false,
                    isYouTubeClient = false,
                    ownPackageName = "com.example"
                )
            )
            assertTrue(
                "AdaptiveVisualScheduler MUST enable 3x3 multi-scale quadrant scanning for custom-UI app $pkg",
                AdaptiveVisualScheduler.shouldScanQuadrants(pkg, isKnownBrowser = false)
            )
        }

        // Video playback detection for TeraBox / Telegram browser links & native custom players
        assertTrue(
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.android.chrome",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                rawUrl = "https://teraboxapp.com/s/1abcXYZ"
            )
        )
        assertTrue(
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.android.chrome",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                rawUrl = "https://1024tera.com/s/1abcXYZ"
            )
        )
        assertTrue(
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "com.dubox.drive",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                visibleSnippets = listOf("01:25 / 12:40", "HD", "Save to TeraBox")
            )
        )
        assertTrue(
            AdaptiveVisualScheduler.isVideoPlaybackLikely(
                packageName = "org.telegram.messenger",
                isYouTubeClient = false,
                isYouTubeWatchOrShorts = false,
                visibleSnippets = listOf("0:18", "Mute", "Forward")
            )
        )

        // Explicit adult-sharing Telegram / TeraBox channels ARE blocked
        val engine = SemanticIntentEngine()
        val explicitChannels = listOf(
            "18+ Channel | TeraBox Viral MMS Link",
            "Desi MMS Leaked Video | Join Adult Group",
            "OnlyFans Leak | NSFW Channel Backup"
        )
        for (channel in explicitChannels) {
            val filterRes = InAppAdultFilterEngine.evaluateActiveContent(null, listOf(channel))
            val semRes = engine.evaluateSurfaceTitleOrPage(channel, listOf(channel), "org.telegram.messenger")
            assertTrue(
                "Explicit Telegram/TeraBox channel MUST be blocked: $channel",
                filterRes.isFlagged || semRes.verdict == AiVerdict.UNSAFE
            )
        }

        // Normal benign Telegram study/spiritual channels & TeraBox folders stay ALLOWED
        val benignChannels = listOf(
            "ISKCON Vrindavan Satsang | Morning Bhagavatam Notes",
            "Semester 4 Engineering PDF Notes Backup"
        )
        for (channel in benignChannels) {
            val filterRes = InAppAdultFilterEngine.evaluateActiveContent(null, listOf(channel))
            val semRes = engine.evaluateSurfaceTitleOrPage(channel, listOf(channel), "org.telegram.messenger")
            assertFalse("Benign channel must remain allowed: $channel", filterRes.isFlagged)
            assertEquals("Benign channel must be SAFE: $channel", AiVerdict.SAFE, semRes.verdict)
        }
    }
}

