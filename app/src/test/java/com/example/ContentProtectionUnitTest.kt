package com.example

import com.example.data.remote.YouTubeChannelResolver
import com.example.domain.ChannelLookupState
import com.example.domain.ChannelVerificationSource
import com.example.domain.ContentProtectionConfig
import com.example.domain.StrictModePolicy
import com.example.domain.YouTubeClientFamily
import com.example.domain.YouTubeClientRegistry
import com.example.domain.YouTubeClientSupportTier
import com.example.domain.YouTubeStudyEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentProtectionUnitTest {

    private val approvedSnapshot = YouTubeStudyEngine.ApprovedChannelSnapshot(
        channelIds = setOf("UCYO_jab_esuFRV4b17AJtAw", "UC4a-Gbdw7vOaccHmFo40b9g"),
        normalizedHandles = setOf("@3blue1brown", "@khanacademy"),
        normalizedTitles = setOf("3blue1brown", "khan academy"),
        videoToChannelIdCache = mapOf(
            "aircAruvnKk" to "UCYO_jab_esuFRV4b17AJtAw", // Approved
            "dQw4w9WgXcQ" to "UCuAXFkgsw1L7xaCfnd5JJOw"  // Unapproved
        )
    )

    private val studyConfig = ContentProtectionConfig(
        youtubeStudyModeEnabled = true,
        youtubeMaskFeedCards = true,
        youtubeAllowShortsFromApproved = false,
        youtubeAllowLiveFromApproved = false,
    )

    // -------------------------------------------------------------------------
    // 1. Regain-Style YouTube Study Mode (Allowlist, Feed Cards, Shorts/Live, Direct Links)
    // -------------------------------------------------------------------------

    @Test
    fun youtubeStudyMode_allowsApprovedChannel_andBlocksUnapprovedOrUnverifiedInStrictMode() {
        val allowed = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@3Blue1Brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(allowed is YouTubeStudyEngine.StudyDecision.Allow)

        val blockedOther = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@randomgaming",
            detectedChannelTitle = "Random Gaming",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(blockedOther is YouTubeStudyEngine.StudyDecision.BlockPlayback)

        // Fail-closed in Strict Mode when channel attribution cannot be read
        val blockedUnverified = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = null,
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(blockedUnverified is YouTubeStudyEngine.StudyDecision.BlockPlayback)
    }

    @Test
    fun youtubeStudyMode_feedCardsKeepApprovedVisibleAndMaskUnapproved() {
        val approvedCardMasked = YouTubeStudyEngine.shouldMaskFeedCard(
            cardTextCandidates = listOf("But what is a neural network? · 3Blue1Brown · 18M views · 6 years ago"),
            isShortCard = false,
            isLiveCard = false,
            approved = approvedSnapshot,
            config = studyConfig
        )
        assertFalse("Approved channel card must remain unobstructed in Home/Search", approvedCardMasked)

        val unapprovedCardMasked = YouTubeStudyEngine.shouldMaskFeedCard(
            cardTextCandidates = listOf("Top 10 Viral Pranks · DistractionTV · 4M views · 2 days ago"),
            isShortCard = false,
            isLiveCard = false,
            approved = approvedSnapshot,
            config = studyConfig
        )
        assertTrue("Unapproved channel card must be masked", unapprovedCardMasked)

        // Shorts from approved channel are still masked when Shorts are disallowed
        val approvedShortMasked = YouTubeStudyEngine.shouldMaskFeedCard(
            cardTextCandidates = listOf("Quick matrix trick · 3Blue1Brown"),
            isShortCard = true,
            isLiveCard = false,
            approved = approvedSnapshot,
            config = studyConfig
        )
        assertTrue("Shorts must be blocked unless explicitly allowed", approvedShortMasked)
    }

    @Test
    fun youtubeStudyMode_directVideoAndChannelLinksVerified() {
        // Cached approved video link -> Allow
        val okVideo = YouTubeStudyEngine.evaluateDirectYouTubeUrl(
            rawUrl = "https://www.youtube.com/watch?v=aircAruvnKk",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(okVideo is YouTubeStudyEngine.StudyDecision.Allow)

        // Cached unapproved video link -> Block
        val badVideo = YouTubeStudyEngine.evaluateDirectYouTubeUrl(
            rawUrl = "https://youtu.be/dQw4w9WgXcQ",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(badVideo is YouTubeStudyEngine.StudyDecision.BlockPlayback)

        // Uncached video link -> NeedsVideoChannelVerification (no blind allow!)
        val uncached = YouTubeStudyEngine.evaluateDirectYouTubeUrl(
            rawUrl = "https://m.youtube.com/watch?v=abcdefghijk",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(uncached is YouTubeStudyEngine.StudyDecision.NeedsVideoChannelVerification)

        // Direct Shorts link blocked by default
        val shorts = YouTubeStudyEngine.evaluateDirectYouTubeUrl(
            rawUrl = "https://www.youtube.com/shorts/aircAruvnKk",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(shorts is YouTubeStudyEngine.StudyDecision.BlockPlayback)
    }

    // -------------------------------------------------------------------------
    // 2. Multi-Client Registry (Official YouTube, Morphe YT, ReVanced, Third-Party)
    // -------------------------------------------------------------------------

    @Test
    fun clientRegistry_identifiesOfficialMorpheRevancedAndBlocksUnverifiableInStrictMode() {
        val official = YouTubeClientRegistry.identifyClient("com.google.android.youtube", "YouTube")
        assertNotNull(official)
        assertEquals(YouTubeClientFamily.OFFICIAL, official?.family)
        assertEquals(YouTubeClientSupportTier.FULL_STUDY_MODE, official?.supportTier)

        val morphe = YouTubeClientRegistry.identifyClient("app.morphe.android.youtube", "Morphe YT")
        assertNotNull(morphe)
        assertEquals(YouTubeClientFamily.MORPHE, morphe?.family)
        assertEquals(YouTubeClientSupportTier.FULL_STUDY_MODE, morphe?.supportTier)

        val customMorphe = YouTubeClientRegistry.identifyClient("org.custom.morphe.yt", "Morphe YT")
        assertNotNull(customMorphe)
        assertEquals(YouTubeClientFamily.MORPHE, customMorphe?.family)

        val revanced = YouTubeClientRegistry.identifyClient("app.revanced.android.youtube", "YouTube ReVanced")
        assertNotNull(revanced)
        assertEquals(YouTubeClientFamily.REVANCED, revanced?.family)

        val grayjay = YouTubeClientRegistry.identifyClient("com.futo.platformplayer", "Grayjay")
        assertNotNull(grayjay)
        assertEquals(YouTubeClientSupportTier.UNVERIFIABLE, grayjay?.supportTier)

        val strictDecision = YouTubeStudyEngine.evaluateClientCompatibility(grayjay!!, strictMode = true)
        assertTrue(strictDecision is YouTubeStudyEngine.StudyDecision.BlockPlayback)
    }

    // -------------------------------------------------------------------------
    // 3. Hybrid 3-Tier YouTube Channel ID Resolver
    // -------------------------------------------------------------------------

    @Test
    fun hybridChannelResolver_verifiesPublicHtml_fallsBackToApiV3_andSupportsManualRss() = runTest {
        val sampleChannelHtml = """
            <html><head>
            <link rel="canonical" href="https://www.youtube.com/channel/UCYO_jab_esuFRV4b17AJtAw">
            <meta property="og:title" content="3Blue1Brown">
            <meta property="og:image" content="https://yt3.googleusercontent.com/avatar.jpg">
            </head><body>"canonicalBaseUrl":"/@3blue1brown"</body></html>
        """.trimIndent()

        val tier1Resolver = YouTubeChannelResolver { url ->
            if (url.contains("@3blue1brown")) {
                YouTubeChannelResolver.HttpFetchResult(200, sampleChannelHtml)
            } else {
                YouTubeChannelResolver.HttpFetchResult(404)
            }
        }
        val t1Result = tier1Resolver.resolveInput("https://www.youtube.com/@3blue1brown", "")
        assertTrue(t1Result is ChannelLookupState.VerifiedCandidate)
        val verified1 = (t1Result as ChannelLookupState.VerifiedCandidate).channel
        assertEquals("UCYO_jab_esuFRV4b17AJtAw", verified1.channelId)
        assertEquals("@3blue1brown", verified1.handle)
        assertEquals("3Blue1Brown", verified1.title)
        assertEquals(ChannelVerificationSource.PUBLIC_METADATA, verified1.verifiedSource)

        // Tier 2 API v3 Fallback when public lookup returns 429 rate-limit
        val apiJson = """
            {"items":[{"id":"UC4a-Gbdw7vOaccHmFo40b9g","snippet":{"title":"Khan Academy","customUrl":"@khanacademy","thumbnails":{"medium":{"url":"https://yt3.ggpht.com/ka.jpg"}}},"statistics":{"subscriberCount":"8500000"}}]}
        """.trimIndent()
        val tier2Resolver = YouTubeChannelResolver { url ->
            when {
                url.contains("googleapis.com/youtube/v3/channels") -> YouTubeChannelResolver.HttpFetchResult(200, apiJson)
                else -> YouTubeChannelResolver.HttpFetchResult(429)
            }
        }
        val t2Result = tier2Resolver.resolveInput("https://www.youtube.com/@khanacademy", "TEST_USER_API_KEY")
        assertTrue(t2Result is ChannelLookupState.VerifiedCandidate)
        val verified2 = (t2Result as ChannelLookupState.VerifiedCandidate).channel
        assertEquals("UC4a-Gbdw7vOaccHmFo40b9g", verified2.channelId)
        assertEquals(ChannelVerificationSource.YOUTUBE_DATA_API_V3, verified2.verifiedSource)

        // Tier 3 Manual UC... Channel ID -> RSS verification when channel page fails
        val rssXml = "<feed><yt:channelId>UCYO_jab_esuFRV4b17AJtAw</yt:channelId><title>3Blue1Brown</title></feed>"
        val tier3Resolver = YouTubeChannelResolver { url ->
            if (url.contains("/feeds/videos.xml?channel_id=UCYO_jab_esuFRV4b17AJtAw")) {
                YouTubeChannelResolver.HttpFetchResult(200, rssXml)
            } else {
                YouTubeChannelResolver.HttpFetchResult(503)
            }
        }
        val t3Result = tier3Resolver.verifyByPermanentChannelId("UCYO_jab_esuFRV4b17AJtAw", "")
        assertTrue(t3Result is ChannelLookupState.VerifiedCandidate)
        assertEquals(
            ChannelVerificationSource.MANUAL_ID_RSS,
            (t3Result as ChannelLookupState.VerifiedCandidate).channel.verifiedSource
        )

        // Tier 1 Video URL -> oEmbed -> Channel permanent ID verification
        val oembedResolver = YouTubeChannelResolver { url ->
            when {
                url.contains("/oembed?") -> YouTubeChannelResolver.HttpFetchResult(
                    200,
                    """{"title":"Neural Networks","author_name":"3Blue1Brown","author_url":"https://www.youtube.com/@3blue1brown"}"""
                )
                url.contains("@3blue1brown") -> YouTubeChannelResolver.HttpFetchResult(200, sampleChannelHtml)
                else -> YouTubeChannelResolver.HttpFetchResult(404)
            }
        }
        val videoRes = oembedResolver.resolveInput("https://youtu.be/aircAruvnKk", "")
        assertTrue(videoRes is ChannelLookupState.VerifiedCandidate)
        assertEquals("UCYO_jab_esuFRV4b17AJtAw", (videoRes as ChannelLookupState.VerifiedCandidate).channel.channelId)

        // Malformed ID is strictly rejected (never approves unverified channel)
        val badId = tier3Resolver.verifyByPermanentChannelId("NOT_A_VALID_ID", "")
        assertTrue(badId is ChannelLookupState.Error)
    }

    // -------------------------------------------------------------------------
    // 4. Dedicated Universal SafeSearch Engine
    // -------------------------------------------------------------------------



    @Test
    fun youtubeStudyMode_nonPipInAppCutActionsForWatchMiniplayerAndShorts() {
        // Watch player from unapproved channel -> CLOSE_WATCH_AND_MINIPLAYER (never GLOBAL_ACTION_HOME)
        val blockedWatch = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@distraction",
            detectedChannelTitle = "Distraction TV",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(blockedWatch is YouTubeStudyEngine.StudyDecision.BlockPlayback)
        assertEquals(
            YouTubeStudyEngine.PlaybackCutAction.CLOSE_WATCH_AND_MINIPLAYER,
            (blockedWatch as YouTubeStudyEngine.StudyDecision.BlockPlayback).cutAction
        )
        assertFalse(blockedWatch.navigateHome)

        // Unapproved video lingering in bottom Miniplayer -> CLOSE_MINIPLAYER_ONLY
        val blockedMini = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.MINI_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = "Distraction TV",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = false,
            lastApprovedWatchActive = false
        )
        assertTrue(blockedMini is YouTubeStudyEngine.StudyDecision.BlockPlayback)
        assertEquals(
            YouTubeStudyEngine.PlaybackCutAction.CLOSE_MINIPLAYER_ONLY,
            (blockedMini as YouTubeStudyEngine.StudyDecision.BlockPlayback).cutAction
        )

        // Approved video minimized to bottom Miniplayer -> Allow
        val allowedMini = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.MINI_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = null,
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true,
            lastApprovedWatchActive = true
        )
        assertTrue(allowedMini is YouTubeStudyEngine.StudyDecision.Allow)

        // Shorts player -> EXIT_SHORTS_TO_HOME (never exits YouTube into PiP)
        val blockedShort = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.SHORTS_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@3Blue1Brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true
        )
        assertTrue(blockedShort is YouTubeStudyEngine.StudyDecision.BlockPlayback)
        assertEquals(
            YouTubeStudyEngine.PlaybackCutAction.EXIT_SHORTS_TO_HOME,
            (blockedShort as YouTubeStudyEngine.StudyDecision.BlockPlayback).cutAction
        )
    }


    @Test
    fun publicChannelSearch_usesSingleEncodedChannelFilterAndParsesDesktopAndMobileRenderers() = runTest {
        val requestedUrls = mutableListOf<String>()
        val desktopSearchHtml = """
            <html><body><script>var ytInitialData = {"contents":{"channelRenderer":{"channelId":"UCYO_jab_esuFRV4b17AJtAw","title":{"simpleText":"3Blue1Brown"},"canonicalBaseUrl":"/@3blue1brown","subscriberCountText":{"simpleText":"6.5M subscribers"},"thumbnail":{"thumbnails":[{"url":"//yt3.googleusercontent.com/3b1b.jpg"}]}}}};
            </script></body></html>
        """.trimIndent()

        val desktopResolver = YouTubeChannelResolver { url ->
            requestedUrls.add(url)
            YouTubeChannelResolver.HttpFetchResult(200, desktopSearchHtml)
        }
        val desktopResult = desktopResolver.resolveInput("3Blue1Brown", "")
        assertTrue(requestedUrls.first().contains("sp=EgIQAg%3D%3D"))
        assertFalse(requestedUrls.first().contains("%253D"))
        assertTrue(desktopResult is ChannelLookupState.SearchResults)
        val desktopChannels = (desktopResult as ChannelLookupState.SearchResults).candidates
        assertEquals(1, desktopChannels.size)
        assertEquals("UCYO_jab_esuFRV4b17AJtAw", desktopChannels[0].channelId)
        assertEquals("3Blue1Brown", desktopChannels[0].title)
        assertEquals("@3blue1brown", desktopChannels[0].handle)
        assertEquals("6.5M subscribers", desktopChannels[0].subscriberSummary)

        val mobileSearchHtml = """
            <html><body><script>var ytInitialData = {"compactChannelRenderer":{"channelId":"UC4a-Gbdw7vOaccHmFo40b9g","displayName":{"runs":[{"text":"ISKCON Desire Tree"}]},"canonicalBaseUrl":"/@iskcondesiretree","subscriberCountText":{"runs":[{"text":"2.1M subscribers"}]},"thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/idt.jpg"}]}}};
            </script></body></html>
        """.trimIndent()
        val mobileResolver = YouTubeChannelResolver {
            YouTubeChannelResolver.HttpFetchResult(200, mobileSearchHtml)
        }
        val mobileResult = mobileResolver.resolveInput("ISKCON Desire Tree", "")
        assertTrue(mobileResult is ChannelLookupState.SearchResults)
        val mobileChannels = (mobileResult as ChannelLookupState.SearchResults).candidates
        assertEquals(1, mobileChannels.size)
        assertEquals("UC4a-Gbdw7vOaccHmFo40b9g", mobileChannels[0].channelId)
        assertEquals("ISKCON Desire Tree", mobileChannels[0].title)
        assertEquals("@iskcondesiretree", mobileChannels[0].handle)
    }

    // -------------------------------------------------------------------------
    // 5. On-Device In-App Adult-Content Filtering (Spiritual-Only, Mature Media, Multilingual)
    // -------------------------------------------------------------------------



    @Test
    fun streamingAggregatorsAndRRatedPirateMovieSites_areBlockedEvenOnUnknownMirrors() {
        // 1. fmhy.net/video (stream aggregator directory)
        val fmhyScore = com.example.domain.MatureMediaCatalog.scorePiracyOrUnmoderatedMediaSite(
            host = "fmhy.net",
            fullUrl = "https://fmhy.net/video",
            visibleTextSnippets = listOf(
                "Stream Aggregators",
                "Sites that check and play streams within their own custom player exclusively",
                "Atlantic or fprime - 4K / Dual Audio / External Subs / Ad-Toggle"
            )
        )
        assertTrue("fmhy.net/video must be flagged as an unmoderated streaming aggregator", fmhyScore >= 6)

        // 2. Rotating unknown mirror of a stream aggregator
            host = "freshmirror99.pages.dev",
            fullUrl = "https://freshmirror99.pages.dev/video",
            visibleTextSnippets = listOf(
                "Stream Aggregators",
                "4K / Dual Audio / External Subs / Ad-Toggle"
            )
        )
        assertTrue("Unknown rotating stream aggregator mirror must be caught heuristically", unknownAggregatorScore >= 6)

        // 3. atlantic.bz/title/movie/1368337 (pirate movie streaming site with [R] rating badge)
            host = "atlantic.bz",
            fullUrl = "https://atlantic.bz/title/movie/1368337",
            visibleTextSnippets = listOf("THE ODYSSEY", "Resume", "2026 2h 53m", "R", "IMDb", "TMDB 8.0", "Join our Discord")
        )
        assertTrue("atlantic.bz must be flagged as an unmoderated streaming site", atlanticScore >= 6)

            host = "newstream77.bz",
            fullUrl = "https://newstream77.bz/title/movie/1368337",
            visibleTextSnippets = listOf("THE ODYSSEY", "Resume", "IMDb", "TMDB 8.0", "Join our Discord")
        )
        assertTrue("Unknown rotating movie mirror must be caught heuristically", unknownMovieMirrorScore >= 6)

    }





    @Test
    fun stage3_reliableYouTubeChannelIdentification_andAsyncVideoSwitchSafety() {
        // 1. Canonical ID extraction ONLY parses real YouTube URLs / canonical UC... IDs — NEVER guesses from names or @handles
        val (vidWatch, cidWatch) = com.example.blocker.YouTubeAccessibilityInspector.extractCanonicalIdsFromText(
            "https://www.youtube.com/watch?v=aircAruvnKk"
        )
        assertEquals("aircAruvnKk", vidWatch)
        assertEquals(null, cidWatch)

        val (vidLive, _) = com.example.blocker.YouTubeAccessibilityInspector.extractCanonicalIdsFromText(
            "https://www.youtube.com/live/LiveStrm123"
        )
        assertEquals("LiveStrm123", vidLive)

        val (_, cidDirect) = com.example.blocker.YouTubeAccessibilityInspector.extractCanonicalIdsFromText(
            "https://www.youtube.com/channel/UCYO_jab_esuFRV4b17AJtAw"
        )
        assertEquals("UCYO_jab_esuFRV4b17AJtAw", cidDirect)

        val (vidFromHandle, cidFromHandle) = com.example.blocker.YouTubeAccessibilityInspector.extractCanonicalIdsFromText("@3blue1brown")
        assertEquals("Handle must never be treated as a verified UC... channel ID", null, cidFromHandle)
        assertEquals(null, vidFromHandle)

        val (vidFromName, cidFromName) = com.example.blocker.YouTubeAccessibilityInspector.extractCanonicalIdsFromText("3Blue1Brown")
        assertEquals("Display name must never be guessed as a UC... channel ID", null, cidFromName)
        assertEquals(null, vidFromName)

        // 2. Spoofed display name / handle CANNOT override a VERIFIED unapproved permanent UC... ID
        val spoofedAttribution = YouTubeStudyEngine.ChannelAttribution(
            status = YouTubeStudyEngine.ChannelAttributionStatus.VERIFIED,
            channelId = "UCuAXFkgsw1L7xaCfnd5JJOw", // Unapproved permanent ID
            videoId = "dQw4w9WgXcQ",
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown"
        )
        val spoofDecision = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = spoofedAttribution.verifiedChannelId,
            detectedHandle = "@3blue1brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = false,
            attribution = spoofedAttribution
        )
        assertTrue(
            "Verified unapproved UC... ID must block even if display name/handle spoofs an approved channel",
            spoofDecision is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )

        // 3. PENDING and FAILED attribution NEVER silently become approved
        val pendingAttr = YouTubeStudyEngine.ChannelAttribution(
            status = YouTubeStudyEngine.ChannelAttributionStatus.PENDING,
            videoId = "NewVideo123",
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown"
        )
        val pendingNonStrict = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@3blue1brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = false,
            attribution = pendingAttr
        )
        assertTrue(
            "PENDING attribution must never silently become Allow",
            pendingNonStrict is YouTubeStudyEngine.StudyDecision.NeedsVideoChannelVerification
        )
        val pendingStrict = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@3blue1brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = true,
            attribution = pendingAttr
        )
        assertTrue(
            "PENDING attribution must fail closed in Strict Mode",
            pendingStrict is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )

        val failedAttr = YouTubeStudyEngine.ChannelAttribution(
            status = YouTubeStudyEngine.ChannelAttributionStatus.FAILED,
            videoId = "NewVideo123",
            failureReason = "Timeout"
        )
        val failedDecision = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@3blue1brown",
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = studyConfig,
            strictMode = false,
            attribution = failedAttr
        )
        assertTrue("FAILED attribution must block playback", failedDecision is YouTubeStudyEngine.StudyDecision.BlockPlayback)

        // 4. Video-ID-keyed tracker: dedup concurrent lookups, discard stale results after switching videos, bound cache & TTL
        val tracker = com.example.domain.YouTubeChannelVerificationTracker(
            maxCacheEntries = 2,
            verifiedTtlMs = 10_000L,
            failedTtlMs = 5_000L
        )
        val resA1 = tracker.evaluateCurrentPlayback(
            activeVideoId = "VideoA11111",
            extractedChannelId = null,
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown",
            observedVideoTitle = "Video A",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_000L
        )
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.PENDING, resA1.attribution.status)
        assertEquals("VideoA11111", resA1.shouldStartAsyncLookupForVideoId)
        assertTrue(tracker.isLookupInFlight("VideoA11111"))

        // Duplicate observation of same videoId while in flight must NOT start a duplicate lookup
        val resA2 = tracker.evaluateCurrentPlayback(
            activeVideoId = "VideoA11111",
            extractedChannelId = null,
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown",
            observedVideoTitle = "Video A",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_200L
        )
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.PENDING, resA2.attribution.status)
        assertEquals("Duplicate concurrent lookup must be prevented", null, resA2.shouldStartAsyncLookupForVideoId)

        // User switches rapidly to VideoB before VideoA finishes!
        val resB = tracker.evaluateCurrentPlayback(
            activeVideoId = "VideoB22222",
            extractedChannelId = null,
            observedHandle = null,
            observedDisplayTitle = "Other Channel",
            observedVideoTitle = "Video B",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_400L
        )
        assertTrue("Switching videos must set videoSwitched = true", resB.videoSwitched)
        assertEquals("VideoB22222", resB.shouldStartAsyncLookupForVideoId)

        // Stale VideoA lookup completes AFTER switching to VideoB -> must NOT apply to VideoB!
        val staleCompletion = tracker.completeAsyncLookup(
            videoId = "VideoA11111",
            resolvedChannelId = "UCYO_jab_esuFRV4b17AJtAw",
            nowMs = 1_600L
        )
        assertFalse(
            "Stale verification result for previous video must be discarded for active video",
            staleCompletion.appliedToCurrentVideo
        )
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.VERIFIED, staleCompletion.attribution.status)

        // Malformed channel ID from lookup -> FAILED (never verified)
        val malformedCompletion = tracker.completeAsyncLookup(
            videoId = "VideoB22222",
            resolvedChannelId = "@not_a_uc_id",
            nowMs = 1_700L
        )
        assertTrue(malformedCompletion.appliedToCurrentVideo)
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.FAILED, malformedCompletion.attribution.status)
        assertEquals(null, malformedCompletion.attribution.verifiedChannelId)

        // Bounded LRU cache eviction (maxCacheEntries = 2): adding 3rd video keeps size <= 2
        tracker.completeAsyncLookup("VideoC33333", "UC4a-Gbdw7vOaccHmFo40b9g", nowMs = 1_800L)
        assertTrue("Verification cache must stay strictly bounded", tracker.cachedSize() <= 2)

        // Expired TTL entry is invalidated cleanly instead of being treated as permanent proof
        val expiredCheck = tracker.evaluateCurrentPlayback(
            activeVideoId = "VideoC33333",
            extractedChannelId = null,
            observedHandle = null,
            observedDisplayTitle = null,
            observedVideoTitle = "Video C",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 50_000L
        )
        assertEquals(
            "Expired cached videoId must re-verify instead of trusting stale cache",
            YouTubeStudyEngine.ChannelAttributionStatus.PENDING,
            expiredCheck.attribution.status
        )
    }

    @Test
    fun stage4_youtubeLiveStreaming_approvedAllowed_unapprovedAndUnknownBlocked_miniplayerAndTransitions() {
        // 1. Default ContentProtectionConfig enables Live streams for verified approved channels
        val defaultStudyConfig = ContentProtectionConfig(youtubeStudyModeEnabled = true)
        assertTrue(
            "Default Study Mode config must allow Live streams from verified approved channels",
            defaultStudyConfig.youtubeAllowLiveFromApproved
        )

        val approvedVerifiedAttribution = YouTubeStudyEngine.ChannelAttribution(
            status = YouTubeStudyEngine.ChannelAttributionStatus.VERIFIED,
            channelId = "UCYO_jab_esuFRV4b17AJtAw",
            videoId = "LiveStrm123",
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown"
        )
        val unapprovedVerifiedAttribution = YouTubeStudyEngine.ChannelAttribution(
            status = YouTubeStudyEngine.ChannelAttributionStatus.VERIFIED,
            channelId = "UC_unapprovedChannelId12",
            videoId = "LiveUnap999",
            observedHandle = "@randomstreamer",
            observedDisplayTitle = "Random Streamer"
        )

        // 2. Normal uploaded VOD from verified approved channel -> Allow
        assertEquals(
            YouTubeStudyEngine.StudyDecision.Allow,
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
                detectedChannelId = approvedVerifiedAttribution.verifiedChannelId,
                detectedHandle = "@3blue1brown",
                detectedChannelTitle = "3Blue1Brown",
                approved = approvedSnapshot,
                config = defaultStudyConfig,
                strictMode = true,
                attribution = approvedVerifiedAttribution
            )
        )

        // 3. LIVE stream from that SAME verified approved channel -> Allow (normal & Strict Mode)
        assertEquals(
            "Verified approved channel Live stream must play just like normal videos",
            YouTubeStudyEngine.StudyDecision.Allow,
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
                detectedChannelId = approvedVerifiedAttribution.verifiedChannelId,
                detectedHandle = "@3blue1brown",
                detectedChannelTitle = "3Blue1Brown",
                approved = approvedSnapshot,
                config = defaultStudyConfig,
                strictMode = true,
                attribution = approvedVerifiedAttribution
            )
        )

        // 4. Direct /live/<videoId> URLs follow exact channel-approval policy
        val liveApprovedSnapshot = approvedSnapshot.copy(
            videoToChannelIdCache = approvedSnapshot.videoToChannelIdCache +
                ("LiveStrm123" to "UCYO_jab_esuFRV4b17AJtAw") +
                ("LiveUnap999" to "UC_unapprovedChannelId12")
        )
        assertEquals(
            "Cached verified approved /live/ URL must be allowed",
            YouTubeStudyEngine.StudyDecision.Allow,
            YouTubeStudyEngine.evaluateDirectYouTubeUrl(
                rawUrl = "https://www.youtube.com/live/LiveStrm123?feature=share",
                approved = liveApprovedSnapshot,
                config = defaultStudyConfig,
                strictMode = true
            )
        )
        assertTrue(
            "Cached unapproved /live/ URL must be blocked",
            YouTubeStudyEngine.evaluateDirectYouTubeUrl(
                rawUrl = "https://www.youtube.com/live/LiveUnap999",
                approved = liveApprovedSnapshot,
                config = defaultStudyConfig,
                strictMode = true
            ) is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )
        val uncachedLiveDecision = YouTubeStudyEngine.evaluateDirectYouTubeUrl(
            rawUrl = "https://www.youtube.com/live/LiveNew7777",
            approved = liveApprovedSnapshot,
            config = defaultStudyConfig,
            strictMode = false
        )
        assertTrue(
            "Uncached /live/ URL must require channel verification rather than blind allow",
            uncachedLiveDecision is YouTubeStudyEngine.StudyDecision.NeedsVideoChannelVerification &&
                uncachedLiveDecision.videoId == "LiveNew7777" &&
                uncachedLiveDecision.isLive
        )

        // 5. LIVE stream from an unapproved verified channel -> BlockPlayback
        val unapprovedLive = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
            detectedChannelId = unapprovedVerifiedAttribution.verifiedChannelId,
            detectedHandle = "@randomstreamer",
            detectedChannelTitle = "Random Streamer",
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = false,
            attribution = unapprovedVerifiedAttribution
        )
        assertTrue("Unapproved Live stream must remain blocked", unapprovedLive is YouTubeStudyEngine.StudyDecision.BlockPlayback)
        assertEquals(
            YouTubeStudyEngine.PlaybackCutAction.CLOSE_WATCH_AND_MINIPLAYER,
            (unapprovedLive as YouTubeStudyEngine.StudyDecision.BlockPlayback).cutAction
        )

        // 6. LIVE stream with unavailable / UNKNOWN channel metadata (NOT an active approved session) -> BLOCKED!
        val unknownEmptyLive = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = null,
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = false,
            lastApprovedWatchActive = false,
            attribution = YouTubeStudyEngine.ChannelAttribution(
                status = YouTubeStudyEngine.ChannelAttributionStatus.UNKNOWN
            )
        )
        assertTrue(
            "Unknown channel must NEVER automatically become approved simply because it is broadcasting live",
            unknownEmptyLive is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )

        // 7. LIVE stream with PENDING or FAILED attribution -> NEVER silently approved
        val pendingLiveStrict = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = null,
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = true,
            attribution = YouTubeStudyEngine.ChannelAttribution(
                status = YouTubeStudyEngine.ChannelAttributionStatus.PENDING,
                videoId = "LivePend111"
            )
        )
        assertTrue(pendingLiveStrict is YouTubeStudyEngine.StudyDecision.BlockPlayback)

        val pendingLiveNonStrict = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = null,
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = false,
            attribution = YouTubeStudyEngine.ChannelAttribution(
                status = YouTubeStudyEngine.ChannelAttributionStatus.PENDING,
                videoId = "LivePend111"
            )
        )
        assertTrue(
            pendingLiveNonStrict is YouTubeStudyEngine.StudyDecision.NeedsVideoChannelVerification &&
                pendingLiveNonStrict.isLive
        )

        val failedLive = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = "3Blue1Brown",
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = false,
            attribution = YouTubeStudyEngine.ChannelAttribution(
                status = YouTubeStudyEngine.ChannelAttributionStatus.FAILED,
                videoId = "LiveFail222",
                failureReason = "timeout"
            )
        )
        assertTrue(failedLive is YouTubeStudyEngine.StudyDecision.BlockPlayback)

        // 8. Approved Live stream with Live Chat temporarily covering channel header -> stays Allowed ONLY while same approved session is active
        assertEquals(
            "Already-verified approved Live session must not get killed when Live Chat hides channel header",
            YouTubeStudyEngine.StudyDecision.Allow,
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
                detectedChannelId = null,
                detectedHandle = null,
                detectedChannelTitle = null,
                approved = approvedSnapshot,
                config = defaultStudyConfig,
                strictMode = true,
                lastApprovedWatchActive = true,
                attribution = YouTubeStudyEngine.ChannelAttribution(
                    status = YouTubeStudyEngine.ChannelAttributionStatus.UNKNOWN
                )
            )
        )
        // But if an unapproved channel is observed on that player, it is IMMEDIATELY blocked even if lastApprovedWatchActive was true!
        assertTrue(
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
                detectedChannelId = null,
                detectedHandle = "@randomstreamer",
                detectedChannelTitle = "Random Streamer",
                approved = approvedSnapshot,
                config = defaultStudyConfig,
                strictMode = false,
                lastApprovedWatchActive = true
            ) is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )

        // 9. Explicit user opt-out (youtubeAllowLiveFromApproved = false) still blocks Live streams even for approved channels
        assertTrue(
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.LIVE_PLAYER,
                detectedChannelId = approvedVerifiedAttribution.verifiedChannelId,
                detectedHandle = "@3blue1brown",
                detectedChannelTitle = "3Blue1Brown",
                approved = approvedSnapshot,
                config = defaultStudyConfig.copy(youtubeAllowLiveFromApproved = false),
                strictMode = false,
                attribution = approvedVerifiedAttribution
            ) is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )

        // 10. YouTube In-App Miniplayer (distinct from Android PiP): approved Live stays allowed, unapproved Live closes miniplayer only
        assertEquals(
            YouTubeStudyEngine.StudyDecision.Allow,
            YouTubeStudyEngine.evaluateActivePlayback(
                screenMode = YouTubeStudyEngine.ScreenMode.MINI_PLAYER,
                detectedChannelId = null,
                detectedHandle = null,
                detectedChannelTitle = null,
                approved = approvedSnapshot,
                config = defaultStudyConfig,
                strictMode = true,
                lastApprovedWatchActive = true
            )
        )
        val unapprovedMiniLive = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.MINI_PLAYER,
            detectedChannelId = null,
            detectedHandle = "@randomstreamer",
            detectedChannelTitle = "Random Streamer",
            approved = approvedSnapshot,
            config = defaultStudyConfig,
            strictMode = false,
            lastApprovedWatchActive = true
        )
        assertTrue(unapprovedMiniLive is YouTubeStudyEngine.StudyDecision.BlockPlayback)
        assertEquals(
            YouTubeStudyEngine.PlaybackCutAction.CLOSE_MINIPLAYER_ONLY,
            (unapprovedMiniLive as YouTubeStudyEngine.StudyDecision.BlockPlayback).cutAction
        )

        // 11. Live <-> VOD transitions via YouTubeChannelVerificationTracker clear prior video attribution cleanly
        val tracker = com.example.domain.YouTubeChannelVerificationTracker()
        val liveStart = tracker.evaluateCurrentPlayback(
            activeVideoId = "LiveStrm123",
            extractedChannelId = "UCYO_jab_esuFRV4b17AJtAw",
            observedHandle = "@3blue1brown",
            observedDisplayTitle = "3Blue1Brown",
            observedVideoTitle = "Live Q&A",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_000L
        )
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.VERIFIED, liveStart.attribution.status)

        val switchToVod = tracker.evaluateCurrentPlayback(
            activeVideoId = "VodUnap4567",
            extractedChannelId = null,
            observedHandle = null,
            observedDisplayTitle = "Other Creator",
            observedVideoTitle = "Random VOD",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_500L
        )
        assertTrue("Switching from Live to VOD must trigger videoSwitched = true", switchToVod.videoSwitched)
        assertEquals(YouTubeStudyEngine.ChannelAttributionStatus.PENDING, switchToVod.attribution.status)
        assertEquals(null, switchToVod.attribution.verifiedChannelId)

        // 12. Live player indicator helper catches active Live Chat / viewer counts without matching Home feed "Live" chip
        assertTrue(com.example.blocker.YouTubeAccessibilityInspector.isLivePlayerIndicator("com.google.android.youtube:id/live_chat_container", "", ""))
        assertTrue(com.example.blocker.YouTubeAccessibilityInspector.isLivePlayerIndicator("", "Top chat", ""))
        assertTrue(com.example.blocker.YouTubeAccessibilityInspector.isLivePlayerIndicator("", "14K watching now", ""))
        assertFalse(
            "Plain Home feed 'Live' filter chip must NOT be misclassified as an active LIVE_PLAYER",
            com.example.blocker.YouTubeAccessibilityInspector.isLivePlayerIndicator("", "Live", "Live")
        )

        // 13. Resolver HTML extractor handles YouTube Live externalChannelId payloads
        assertEquals(
            "UCYO_jab_esuFRV4b17AJtAw",
            com.example.data.remote.YouTubeChannelResolver.extractChannelIdFromHtml(
                """{"videoDetails":{"externalChannelId":"UCYO_jab_esuFRV4b17AJtAw","isLive":true}}"""
            )
        )
    }

    @Test
    fun strictModePolicy_locksContentProtectionChanges() {
        assertTrue(
            StrictModePolicy.canDisableContentProtection("YouTube Study Mode", true) is StrictModePolicy.GuardResult.Denied
        )
        assertTrue(
            StrictModePolicy.canModifyApprovedYouTubeChannels(true) is StrictModePolicy.GuardResult.Denied
        )
        assertTrue(
            StrictModePolicy.canModifyApprovedYouTubeChannels(false) is StrictModePolicy.GuardResult.Permitted
        )
    }

    @Test
    fun takeoutCsvParser_handlesBomQuotedCommasHeadersDeduplicationAndMalformedRows() {
        val sampleCsv = "\uFEFFChannel Id,Channel Url,Channel Title\r\n" +
            "UCYO_jab_esuFRV4b17AJtAw,http://www.youtube.com/channel/UCYO_jab_esuFRV4b17AJtAw,3Blue1Brown\r\n" +
            "UC4a-Gbdw7vOaccHmFo40b9g,http://www.youtube.com/channel/UC4a-Gbdw7vOaccHmFo40b9g,\"Khan Academy, \"\"Math\"\" & Science\"\r\n" +
            "UCYO_jab_esuFRV4b17AJtAw,http://www.youtube.com/channel/UCYO_jab_esuFRV4b17AJtAw,3Blue1Brown Duplicate\r\n" +
            "BAD_ID,http://www.youtube.com/watch?v=invalid,Malformed Row\r\n" +
            ",https://www.youtube.com/channel/UC1234567890abcdefghijkl,Fallback From Url\r\n"

        val parsed = com.example.domain.YouTubeSubscriptionSyncEngine.parseTakeoutSubscriptionsCsv(sampleCsv)
        assertEquals(3, parsed.validRows.size)
        assertEquals(1, parsed.skippedMalformed)

        assertEquals("UCYO_jab_esuFRV4b17AJtAw", parsed.validRows[0].channelId)
        assertEquals("3Blue1Brown", parsed.validRows[0].title)

        assertEquals("UC4a-Gbdw7vOaccHmFo40b9g", parsed.validRows[1].channelId)
        assertEquals("Khan Academy, \"Math\" & Science", parsed.validRows[1].title)

        assertEquals("UC1234567890abcdefghijkl", parsed.validRows[2].channelId)
        assertEquals("Fallback From Url", parsed.validRows[2].title)
    }

    @Test
    fun subscriptionSyncEngine_pausesInLockedModeExtractsCleanRowsAndFiltersExisting() {
        // Hard anti-bypass guard: pauses automatically during Locked Mode
        assertFalse(com.example.domain.YouTubeSubscriptionSyncEngine.canAutoSyncSubscriptions(isStrictModeActive = true))
        assertTrue(com.example.domain.YouTubeSubscriptionSyncEngine.canAutoSyncSubscriptions(isStrictModeActive = false))

        // Extracts clean channel name + handle while ignoring UI chrome and subscriber counts
        val extracted = com.example.domain.YouTubeSubscriptionSyncEngine.extractSubscribedChannelFromRowText(
            listOf("Go to channel Veritasium · 16M subscribers", "@veritasium", "Subscribed", "All notifications")
        )
        assertNotNull(extracted)
        assertEquals("@veritasium", extracted?.handle)
        assertEquals("Veritasium", extracted?.title)

        // Pure UI controls produce null
        val uiChromeOnly = com.example.domain.YouTubeSubscriptionSyncEngine.extractSubscribedChannelFromRowText(
            listOf("All subscriptions", "Most relevant", "Manage", "Subscribed")
        )
        assertEquals(null, uiChromeOnly)

        // Filters out already-approved channels and deduplicates new candidates
        val filtered = com.example.domain.YouTubeSubscriptionSyncEngine.filterNewCandidates(
            candidates = listOf(
                com.example.domain.YouTubeSubscriptionSyncEngine.SubscriptionCaptureCandidate(
                    handle = "@3blue1brown",
                    title = "3Blue1Brown"
                ),
                com.example.domain.YouTubeSubscriptionSyncEngine.SubscriptionCaptureCandidate(
                    handle = "@veritasium",
                    title = "Veritasium"
                ),
                com.example.domain.YouTubeSubscriptionSyncEngine.SubscriptionCaptureCandidate(
                    handle = "@veritasium",
                    title = "Veritasium"
                )
            ),
            approved = approvedSnapshot
        )
        assertEquals(1, filtered.size)
        assertEquals("@veritasium", filtered.first().handle)
    }

    @Test
    fun approvedChannelLithoTitleNormalizationAndMultiCandidateMatching() {
        val devotionalApproved = YouTubeStudyEngine.ApprovedChannelSnapshot(
            channelIds = setOf("UC_ISKCON_DESIRE_TREE_01"),
            normalizedHandles = setOf("@iskcondesiretree"),
            normalizedTitles = setOf(
                YouTubeStudyEngine.normalizeChannelTitle("ISKCON Desire Tree"),
                YouTubeStudyEngine.normalizeChannelTitle("Srila Prabhupada")
            )
        )

        // Subscriber count suffixes, bullets, prefixes, and Latin diacritics normalize cleanly
        assertEquals(
            "iskcon desire tree",
            YouTubeStudyEngine.normalizeChannelTitle("ISKCON Desire Tree 1.24M subscribers")
        )
        assertEquals(
            "iskcon desire tree",
            YouTubeStudyEngine.normalizeChannelTitle("ISKCON Desire Tree • 450K")
        )
        assertEquals(
            "iskcon desire tree",
            YouTubeStudyEngine.normalizeChannelTitle("Unsubscribe from ISKCON Desire Tree.")
        )
        assertEquals(
            "srila prabhupada",
            YouTubeStudyEngine.normalizeChannelTitle("Go to channel Śrīla Prabhupāda")
        )
        assertTrue(YouTubeStudyEngine.isLikelyMetricOrTimestamp("1.24M"))
        assertTrue(YouTubeStudyEngine.isLikelyMetricOrTimestamp("450K subscribers"))
        assertTrue(YouTubeStudyEngine.isLikelyMetricOrTimestamp("12:34"))
        assertFalse(YouTubeStudyEngine.isLikelyMetricOrTimestamp("ISKCON Desire Tree"))

        // Multi-candidate attribution allows approved channel even if primary slot captured a noisy string
        val tracker = com.example.domain.YouTubeChannelVerificationTracker()
        val res = tracker.evaluateCurrentPlayback(
            activeVideoId = null,
            extractedChannelId = null,
            observedHandle = null,
            observedDisplayTitle = "1.24M",
            observedVideoTitle = "Bhagavad Gita Class",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 1_000L,
            observedCandidateHandles = emptyList(),
            observedCandidateTitles = listOf("1.24M", "ISKCON Desire Tree 1.24M subscribers")
        )
        val allowDecision = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = "1.24M",
            approved = devotionalApproved,
            config = studyConfig,
            strictMode = false,
            attribution = res.attribution
        )
        assertEquals(
            "Approved channel with Litho subscriber count must be ALLOWED",
            YouTubeStudyEngine.StudyDecision.Allow,
            allowDecision
        )

        // Unapproved channel still blocks strictly!
        val unapprovedRes = tracker.evaluateCurrentPlayback(
            activeVideoId = null,
            extractedChannelId = null,
            observedHandle = null,
            observedDisplayTitle = "Random Gaming Channel 900K",
            observedVideoTitle = "Random Game",
            persistedVideoToChannelMap = emptyMap(),
            nowMs = 2_000L,
            observedCandidateHandles = emptyList(),
            observedCandidateTitles = listOf("Random Gaming Channel 900K")
        )
        val blockDecision = YouTubeStudyEngine.evaluateActivePlayback(
            screenMode = YouTubeStudyEngine.ScreenMode.WATCH_PLAYER,
            detectedChannelId = null,
            detectedHandle = null,
            detectedChannelTitle = "Random Gaming Channel 900K",
            approved = devotionalApproved,
            config = studyConfig,
            strictMode = false,
            attribution = unapprovedRes.attribution
        )
        assertTrue(
            "Unapproved channel must remain BLOCKED",
            blockDecision is YouTubeStudyEngine.StudyDecision.BlockPlayback
        )
    }

    @Test
    fun subscriptionSyncEngine_stripsSpaceSeparatedSubscribersAndRejectsVideoCardNoise() {
        assertEquals(
            "ISKCON Desire Tree",
            com.example.domain.YouTubeSubscriptionSyncEngine.cleanCandidateTitle("ISKCON Desire Tree 1.24M subscribers")
        )
        assertEquals(
            "3Blue1Brown",
            com.example.domain.YouTubeSubscriptionSyncEngine.cleanCandidateTitle("Unsubscribe from 3Blue1Brown.")
        )
        assertEquals(
            null,
            com.example.domain.YouTubeSubscriptionSyncEngine.cleanCandidateTitle("Bhagavad Gita Class · 45K views · 2 days ago")
        )
        assertEquals(
            null,
            com.example.domain.YouTubeSubscriptionSyncEngine.cleanCandidateTitle("12:34")
        )
        assertEquals(
            null,
            com.example.domain.YouTubeSubscriptionSyncEngine.cleanCandidateTitle("1.2K watching now")
        )
    }

    @Test
    fun filterListSyncEngine_preservesExistingHashesOnPartialCategoryFailureOrNotModified() {
        // Incremental sync always preserves existing hashes
        assertTrue(
            com.example.data.sync.FilterListSyncEngine.shouldPreserveExistingHashesOnWrite(
                forceDownload = false,
                categoryHadFailure = false,
                categoryHadNotModified = false
            )
        )
        // Forced sync where every feed in the category succeeded can replace cleanly
        assertFalse(
            com.example.data.sync.FilterListSyncEngine.shouldPreserveExistingHashesOnWrite(
                forceDownload = true,
                categoryHadFailure = false,
                categoryHadNotModified = false
            )
        )
        // Forced sync where a sibling feed in the same category failed MUST preserve existing hashes
        assertTrue(
            com.example.data.sync.FilterListSyncEngine.shouldPreserveExistingHashesOnWrite(
                forceDownload = true,
                categoryHadFailure = true,
                categoryHadNotModified = false
            )
        )
        // Forced sync where a sibling feed returned 304 Not Modified MUST preserve existing hashes
        assertTrue(
            com.example.data.sync.FilterListSyncEngine.shouldPreserveExistingHashesOnWrite(
                forceDownload = true,
                categoryHadFailure = false,
                categoryHadNotModified = true
            )
        )
    }
}

