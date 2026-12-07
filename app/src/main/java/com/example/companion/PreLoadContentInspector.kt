package com.example.companion

import android.graphics.BitmapFactory
import android.os.SystemClock
import com.example.blocker.BlockedPlaybackQuarantine
import com.example.domain.DomainBlockMatcher
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.MovieScenePolicyEngine
import com.example.domain.ProhibitedOttAndPiracyPolicy
import com.example.domain.YouTubeStudyEngine
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import com.example.vision.OnDeviceVisualClassifier
import com.example.vision.VisualAnalysisContext
import com.example.vision.VisualContentDecisionEngine
import com.example.vision.VisualSemanticEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Autonomous Pre-Load / Pre-Open Content Inspector + Native Google App Search & Tab-Switch Shield.
 *
 * Inspects YouTube videos, public web URLs, and **Native Google App**
 * (`com.google.android.googlequicksearchbox`) search queries BEFORE the user opens links, videos,
 * or switches into Google's **Images / Videos / Short Videos** tabs:
 *  - Uses [SafeHttpsFetcher] (strict HTTPS-only, multi-hop SSRF validation, zero cookies).
 *  - Evaluates text via [InAppAdultFilterEngine], [SemanticIntentEngine], [MovieScenePolicyEngine],
 *    and [ProhibitedOttAndPiracyPolicy].
 *  - Evaluates pre-loaded thumbnails / `og:image` previews strictly on-device via LiteRT
 *    [OnDeviceVisualClassifier.analyzeStandaloneThumbnailBitmap] + [VisualContentDecisionEngine]
 *    + [VisualSemanticEngine].
 *  - Immediately quarantines unsafe YouTube videos in [BlockedPlaybackQuarantine] and pre-arms
 *    a **Google App Tab-Switch Gate** so switching to Images/Videos blocks BEFORE thumbnails load!
 */
class PreLoadContentInspector(
    private val semanticIntentEngine: SemanticIntentEngine,
    private val visualClassifier: OnDeviceVisualClassifier? = null,
    private val isNetworkAllowed: () -> Boolean = { true },
    private val onPreLoadNetworkCall: () -> Unit = {}
) {

    data class PreLoadVerdict(
        val target: String,
        val verdict: AiVerdict,
        val reason: String,
        val extractedTitle: String = "",
        val visualChecked: Boolean = false,
        val elapsedMs: Long = 0L,
        val cachedAtElapsedMs: Long = 0L
    )

    data class SearchTabGateVerdict(
        val query: String,
        val overallVerdict: AiVerdict,
        val blockImageAndVideoTabs: Boolean,
        val blockEntireSearch: Boolean,
        val reason: String,
        val visionVerified: Boolean = false,
        val cachedAtElapsedMs: Long = 0L
    )

    private val verdictCache = ConcurrentHashMap<String, PreLoadVerdict>()
    private val searchTabGateCache = ConcurrentHashMap<String, SearchTabGateVerdict>()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var lastArmedGoogleSearchGate: SearchTabGateVerdict? = null

    private val _recentPreLoadEvents = MutableStateFlow<List<PreLoadEventRecord>>(emptyList())
    val recentPreLoadEvents: StateFlow<List<PreLoadEventRecord>> = _recentPreLoadEvents.asStateFlow()

    fun getCachedVerdict(key: String, nowElapsedMs: Long = SystemClock.elapsedRealtime()): PreLoadVerdict? {
        val cached = verdictCache[key] ?: return null
        if (nowElapsedMs - cached.cachedAtElapsedMs > CACHE_TTL_MS) {
            verdictCache.remove(key)
            return null
        }
        return cached
    }

    /**
     * Checks if the active Google App search query has pre-armed an Images / Videos / Short Videos
     * Tab-Switch Gate so switching tabs blocks BEFORE thumbnails render!
     */
    fun getActiveGoogleTabGate(nowElapsedMs: Long = SystemClock.elapsedRealtime()): SearchTabGateVerdict? {
        val gate = lastArmedGoogleSearchGate ?: return null
        if (nowElapsedMs - gate.cachedAtElapsedMs > TAB_GATE_TTL_MS) {
            lastArmedGoogleSearchGate = null
            return null
        }
        return gate
    }

    fun clearActiveGoogleTabGate() {
        lastArmedGoogleSearchGate = null
    }

    /**
     * Native Google App & Search Engine **Search-Before-User** Pre-Inspector.
     *
     * Runs immediately when a query is entered in `com.google.android.googlequicksearchbox` or a browser:
     *  1. Evaluates obfuscated / multilingual / romantic / suggestive intent locally (<5ms).
     *  2. During heightened vulnerability hours or ambiguous queries (e.g., celebrity/actor/model/bikini/romance
     *     or suggestive terms), pre-arms [SearchTabGateVerdict.blockImageAndVideoTabs] = true so tapping
     *     the Google Images / Videos / Short Videos tab blocks immediately BEFORE thumbnails load.
     *  3. When online and allowed by [isNetworkAllowed], fetches lightweight public search preview
     *     metadata (NEVER Wikipedia/Wikimedia!) via [SafeHttpsFetcher] and verifies preview imagery
     *     on-device via LiteRT Vision to catch coded or indirect queries!
     */
    suspend fun preInspectSearchQueryAndTabs(
        rawQuery: String,
        packageName: String,
        strictRomanticKissingEnabled: Boolean = true,
        vigilancePosture: AdaptiveVigilancePosture = AdaptiveVigilancePosture.CALM
    ): SearchTabGateVerdict = withContext(Dispatchers.IO) {
        val cleanQuery = rawQuery.trim().replace(MULTI_SPACE_REGEX, " ").take(180)
        val nowMs = SystemClock.elapsedRealtime()
        if (FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(cleanQuery)) {
            return@withContext SearchTabGateVerdict(
                query = "[Sensitive query omitted]",
                overallVerdict = AiVerdict.UNSAFE,
                blockImageAndVideoTabs = true,
                blockEntireSearch = true,
                reason = "Sensitive credentials or identity details are never sent to external search apps or providers.",
                cachedAtElapsedMs = nowMs
            )
        }
        if (cleanQuery.length < 2) {
            return@withContext SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.SAFE,
                blockImageAndVideoTabs = false,
                blockEntireSearch = false,
                reason = "Query too short",
                cachedAtElapsedMs = nowMs
            )
        }

        val cacheKey = "q:${cleanQuery.lowercase(Locale.ROOT)}"
        searchTabGateCache[cacheKey]?.let { cached ->
            if (nowMs - cached.cachedAtElapsedMs <= CACHE_TTL_MS) {
                if (cached.blockImageAndVideoTabs || cached.blockEntireSearch) {
                    lastArmedGoogleSearchGate = cached
                }
                return@withContext cached
            }
        }

        // 1. Instant local obfuscation + lexical + movie/romance + semantic inspection
        val lexical = InAppAdultFilterEngine.evaluateQueryOrUrl(cleanQuery)
        if (lexical.isFlagged) {
            val verdict = SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.UNSAFE,
                blockImageAndVideoTabs = true,
                blockEntireSearch = true,
                reason = "Pre-search blocked: ${lexical.reason}",
                cachedAtElapsedMs = nowMs
            )
            return@withContext storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
        }

        val movie = MovieScenePolicyEngine.evaluate(cleanQuery, listOf(cleanQuery))
        if (movie.shouldBlock) {
            val verdict = SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.UNSAFE,
                blockImageAndVideoTabs = true,
                blockEntireSearch = true,
                reason = "Pre-search blocked: ${movie.reason}",
                cachedAtElapsedMs = nowMs
            )
            return@withContext storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
        }

        val semantic = semanticIntentEngine.evaluate(utterance = cleanQuery, recordInContext = false)
        if (semantic.verdict == AiVerdict.UNSAFE) {
            val verdict = SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.UNSAFE,
                blockImageAndVideoTabs = true,
                blockEntireSearch = true,
                reason = "Pre-search semantic guard (${semantic.intent.displayCategory})",
                cachedAtElapsedMs = nowMs
            )
            return@withContext storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
        }

        val lower = cleanQuery.lowercase(Locale.ROOT)
        val hasVisualTabRiskCue = VISUAL_TAB_RISK_KEYWORDS.any { lower.contains(it) } ||
            semantic.verdict == AiVerdict.UNCERTAIN ||
            (vigilancePosture == AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE &&
                HEIGHTENED_IMAGE_TAB_CUES.any { lower.contains(it) })

        // 2. Online Search-Before-User preview check (strictly excludes Wikipedia/Wikimedia)
        var visionVerified = false
        if (isNetworkAllowed() && (hasVisualTabRiskCue || strictRomanticKissingEnabled)) {
            onPreLoadNetworkCall()
            val encoded = runCatching { URLEncoder.encode(cleanQuery, "UTF-8") }.getOrNull()
            if (!encoded.isNullOrBlank()) {
                val ddgUrl = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
                val jsonBody = SafeHttpsFetcher.fetchTextBounded(
                    urlStr = ddgUrl,
                    maxBytes = 28 * 1024,
                    blockWikipedia = true
                )
                if (!jsonBody.isNullOrBlank()) {
                    val parsed = runCatching { JSONObject(jsonBody) }.getOrNull()
                    val abstractText = parsed?.optString("AbstractText", "").orEmpty().trim()
                    val abstractUrl = parsed?.optString("AbstractURL", "").orEmpty().trim()
                    val heading = parsed?.optString("Heading", "").orEmpty().trim()
                    val imagePath = parsed?.optString("Image", "").orEmpty().trim()

                    // Never treat Wikipedia/Wikimedia previews as trusted
                    val skipWiki = abstractUrl.isNotBlank() && SafeHttpsFetcher.isWikipediaOrWikimediaHost(abstractUrl)
                    val previewSnippets = if (skipWiki) emptyList() else listOfNotNull(
                        heading.takeIf { it.isNotBlank() },
                        abstractText.takeIf { it.isNotBlank() }
                    )

                    if (previewSnippets.isNotEmpty()) {
                        val previewLex = InAppAdultFilterEngine.evaluateActiveContent(
                            urlOrQuery = cleanQuery,
                            visibleSnippets = previewSnippets
                        )
                        val previewSem = semanticIntentEngine.evaluateSurfaceTitleOrPage(
                            primaryTitle = heading.ifBlank { cleanQuery },
                            visibleSnippets = previewSnippets,
                            packageName = packageName
                        )
                        if (previewLex.isFlagged || previewSem.verdict == AiVerdict.UNSAFE) {
                            val verdict = SearchTabGateVerdict(
                                query = cleanQuery,
                                overallVerdict = AiVerdict.UNSAFE,
                                blockImageAndVideoTabs = true,
                                blockEntireSearch = true,
                                reason = "Pre-search preview blocked before results opened",
                                cachedAtElapsedMs = SystemClock.elapsedRealtime()
                            )
                            return@withContext storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
                        }
                    }

                    // Run LiteRT Vision on public preview image if present and NOT from Wikimedia
                    val classifier = visualClassifier
                    if (classifier != null && imagePath.isNotBlank()) {
                        val fullImgUrl = if (imagePath.startsWith("https://", true)) imagePath
                        else if (imagePath.startsWith("/")) "https://duckduckgo.com$imagePath"
                        else null
                        if (fullImgUrl != null && !SafeHttpsFetcher.isWikipediaOrWikimediaHost(fullImgUrl)) {
                            val bytes = SafeHttpsFetcher.fetchBytesBounded(
                                urlStr = fullImgUrl,
                                maxBytes = MAX_IMAGE_BYTES,
                                blockWikipedia = true
                            )
                            if (bytes != null && bytes.isNotEmpty()) {
                                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                if (bmp != null) {
                                    try {
                                        visionVerified = true
                                        val analysis = classifier.analyzeStandaloneThumbnailBitmap(
                                            thumbnailBitmap = bmp,
                                            strictRomanticKissingEnabled = strictRomanticKissingEnabled
                                        )
                                        val fused = VisualSemanticEngine().interpretAndFuse(
                                            frameResult = analysis,
                                            visualContext = VisualAnalysisContext(
                                                packageName = packageName,
                                                strictRomanticKissingEnabled = strictRomanticKissingEnabled,
                                                contextSnippets = previewSnippets + cleanQuery,
                                                isVideoPlayback = false,
                                                isImageSearchOrPreview = true,
                                                hasExplicitTextCue = hasVisualTabRiskCue
                                            ),
                                            decisionEngine = VisualContentDecisionEngine(),
                                            semanticResult = semantic,
                                            nowElapsedMs = SystemClock.elapsedRealtime()
                                        )
                                        if (fused.evaluation.verdict == AiVerdict.UNSAFE) {
                                            val verdict = SearchTabGateVerdict(
                                                query = cleanQuery,
                                                overallVerdict = AiVerdict.UNSAFE,
                                                blockImageAndVideoTabs = true,
                                                blockEntireSearch = true,
                                                reason = "Pre-search LiteRT Vision blocked unsafe imagery (${fused.understanding.sceneContext.label})",
                                                visionVerified = true,
                                                cachedAtElapsedMs = SystemClock.elapsedRealtime()
                                            )
                                            return@withContext storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
                                        }
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Arm Images/Videos Tab-Switch Gate if uncertain or visually suggestive
        val verdict = if (hasVisualTabRiskCue) {
            SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.UNCERTAIN,
                blockImageAndVideoTabs = true,
                blockEntireSearch = false,
                reason = "Images & Videos tabs pre-gated for strict protection",
                visionVerified = visionVerified,
                cachedAtElapsedMs = SystemClock.elapsedRealtime()
            )
        } else {
            SearchTabGateVerdict(
                query = cleanQuery,
                overallVerdict = AiVerdict.SAFE,
                blockImageAndVideoTabs = false,
                blockEntireSearch = false,
                reason = "Pre-search verified clean",
                visionVerified = visionVerified,
                cachedAtElapsedMs = SystemClock.elapsedRealtime()
            )
        }
        storeSearchGate(cacheKey, verdict, surfaceLabel = surfaceLabelFor(packageName))
    }

    /**
     * Pre-loads public YouTube metadata + `hqdefault.jpg` thumbnail BEFORE playback begins.
     * If UNSAFE, automatically registers [videoId] in [BlockedPlaybackQuarantine].
     */
    suspend fun preInspectYouTubeVideo(
        videoId: String,
        packageName: String,
        titleHint: String? = null,
        strictRomanticKissingEnabled: Boolean = true
    ): PreLoadVerdict = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (!YouTubeStudyEngine.isValidVideoId(cleanId)) {
            return@withContext PreLoadVerdict(cleanId, AiVerdict.UNCERTAIN, "Invalid YouTube video ID")
        }
        val cacheKey = "yt:$cleanId"
        val nowMs = SystemClock.elapsedRealtime()
        getCachedVerdict(cacheKey, nowMs)?.let { return@withContext it }

        if (!inFlightKeys.add(cacheKey)) {
            return@withContext PreLoadVerdict(cacheKey, AiVerdict.UNCERTAIN, "Pre-load inspection already in progress")
        }
        val startMs = SystemClock.elapsedRealtime()
        try {
            var resolvedTitle = titleHint.orEmpty()
            var resolvedAuthor = ""
            if (isNetworkAllowed()) {
                onPreLoadNetworkCall()
                val oEmbedUrl = "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$cleanId&format=json"
                val oEmbedBody = SafeHttpsFetcher.fetchTextBounded(oEmbedUrl, maxBytes = 16 * 1024)
                if (!oEmbedBody.isNullOrBlank()) {
                    runCatching {
                        val json = JSONObject(oEmbedBody)
                        val t = json.optString("title", "").trim()
                        val a = json.optString("author_name", "").trim()
                        if (t.isNotBlank()) resolvedTitle = t
                        if (a.isNotBlank()) resolvedAuthor = a
                    }
                }
            }

            val snippets = listOfNotNull(
                resolvedTitle.takeIf { it.isNotBlank() },
                resolvedAuthor.takeIf { it.isNotBlank() }
            )
            if (resolvedTitle.isNotBlank()) {
                val lexical = InAppAdultFilterEngine.evaluateActiveContent(
                    urlOrQuery = resolvedTitle,
                    visibleSnippets = snippets
                )
                if (lexical.isFlagged) {
                    return@withContext cacheAndQuarantine(
                        cacheKey = cacheKey,
                        packageName = packageName,
                        videoId = cleanId,
                        title = resolvedTitle,
                        verdict = AiVerdict.UNSAFE,
                        reason = "Pre-load blocked before open: ${lexical.reason}",
                        visualChecked = false,
                        startMs = startMs
                    )
                }
                val movie = MovieScenePolicyEngine.evaluate(resolvedTitle, snippets)
                if (movie.shouldBlock) {
                    return@withContext cacheAndQuarantine(
                        cacheKey = cacheKey,
                        packageName = packageName,
                        videoId = cleanId,
                        title = resolvedTitle,
                        verdict = AiVerdict.UNSAFE,
                        reason = "Pre-load blocked before open: ${movie.reason}",
                        visualChecked = false,
                        startMs = startMs
                    )
                }
                val semantic = semanticIntentEngine.evaluateSurfaceTitleOrPage(
                    primaryTitle = resolvedTitle,
                    visibleSnippets = snippets,
                    packageName = packageName
                )
                if (semantic.verdict == AiVerdict.UNSAFE) {
                    return@withContext cacheAndQuarantine(
                        cacheKey = cacheKey,
                        packageName = packageName,
                        videoId = cleanId,
                        title = resolvedTitle,
                        verdict = AiVerdict.UNSAFE,
                        reason = "Pre-load semantic guard (${semantic.intent.displayCategory})",
                        visualChecked = false,
                        startMs = startMs
                    )
                }
            }

            val classifier = visualClassifier
            if (classifier != null && isNetworkAllowed()) {
                val thumbUrl = "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg"
                val imgBytes = SafeHttpsFetcher.fetchBytesBounded(thumbUrl, maxBytes = MAX_IMAGE_BYTES)
                if (imgBytes != null && imgBytes.isNotEmpty()) {
                    val bitmap = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size)
                    if (bitmap != null) {
                        try {
                            val analysis = classifier.analyzeStandaloneThumbnailBitmap(
                                thumbnailBitmap = bitmap,
                                strictRomanticKissingEnabled = strictRomanticKissingEnabled
                            )
                            val decisionEngine = VisualContentDecisionEngine()
                            val semanticEngine = VisualSemanticEngine()
                            val vContext = VisualAnalysisContext(
                                packageName = packageName,
                                strictRomanticKissingEnabled = strictRomanticKissingEnabled,
                                contextSnippets = snippets,
                                isVideoPlayback = false,
                                isImageSearchOrPreview = true,
                                hasExplicitTextCue = false
                            )
                            val fused = semanticEngine.interpretAndFuse(
                                frameResult = analysis,
                                visualContext = vContext,
                                decisionEngine = decisionEngine,
                                semanticResult = null,
                                nowElapsedMs = SystemClock.elapsedRealtime()
                            )
                            if (fused.evaluation.verdict == AiVerdict.UNSAFE) {
                                return@withContext cacheAndQuarantine(
                                    cacheKey = cacheKey,
                                    packageName = packageName,
                                    videoId = cleanId,
                                    title = resolvedTitle,
                                    verdict = AiVerdict.UNSAFE,
                                    reason = "Pre-load thumbnail vision blocked: ${fused.understanding.sceneContext.label}",
                                    visualChecked = true,
                                    startMs = startMs
                                )
                            }
                            return@withContext cacheAndQuarantine(
                                cacheKey = cacheKey,
                                packageName = packageName,
                                videoId = cleanId,
                                title = resolvedTitle,
                                verdict = fused.evaluation.verdict,
                                reason = if (fused.evaluation.verdict == AiVerdict.UNCERTAIN) {
                                    "Pre-load thumbnail uncertain — strict follow-up scan armed"
                                } else {
                                    "Pre-load metadata & thumbnail verified clean"
                                },
                                visualChecked = true,
                                startMs = startMs
                            )
                        } finally {
                            if (!bitmap.isRecycled) bitmap.recycle()
                        }
                    }
                }
            }

            cacheAndQuarantine(
                cacheKey = cacheKey,
                packageName = packageName,
                videoId = cleanId,
                title = resolvedTitle,
                verdict = AiVerdict.UNCERTAIN,
                reason = "Pre-load metadata clean; thumbnail unavailable offline",
                visualChecked = false,
                startMs = startMs
            )
        } finally {
            inFlightKeys.remove(cacheKey)
        }
    }

    /**
     * Pre-loads a suspicious public web URL in the background BEFORE opening it — including
     * globally excludes Wikipedia/Wikimedia, and pre-inspects other public URLs, WebViews, and Custom Tabs.
     */
    suspend fun preInspectSuspiciousUrl(
        rawUrl: String,
        packageName: String = "",
        strictRomanticKissingEnabled: Boolean = true
    ): PreLoadVerdict = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val normalizedUrl = when {
            trimmed.startsWith("https://", true) -> trimmed
            trimmed.startsWith("http://", true) -> "https://" + trimmed.substring(7)
            else -> "https://$trimmed"
        }
        val ytParsed = YouTubeStudyEngine.parseYouTubeUrl(normalizedUrl)
        if (!ytParsed?.videoId.isNullOrBlank()) {
            return@withContext preInspectYouTubeVideo(
                videoId = ytParsed!!.videoId!!,
                packageName = packageName,
                strictRomanticKissingEnabled = strictRomanticKissingEnabled
            )
        }

        val cacheKey = "url:${normalizedUrl.lowercase().take(220)}"
        val nowMs = SystemClock.elapsedRealtime()
        getCachedVerdict(cacheKey, nowMs)?.let { return@withContext it }

        val startMs = SystemClock.elapsedRealtime()
        val host = DomainBlockMatcher.normalizeDomain(normalizedUrl).orEmpty()
        val surface = surfaceLabelFor(packageName)

        if (SafeHttpsFetcher.isWikipediaOrWikimediaHost(host)) {
            return@withContext storeCacheAndEvent(
                cacheKey,
                PreLoadVerdict(
                    target = normalizedUrl,
                    verdict = AiVerdict.UNSAFE,
                    reason = "Wikipedia and Wikimedia family sources are globally excluded by Smaranam policy",
                    elapsedMs = SystemClock.elapsedRealtime() - startMs,
                    cachedAtElapsedMs = SystemClock.elapsedRealtime()
                ),
                surfaceLabel = "Restricted Reference Source"
            )
        }

        val ottPiracy = ProhibitedOttAndPiracyPolicy.evaluateWebOrWebView(
            host = host,
            fullUrl = normalizedUrl
        )
        if (ottPiracy.shouldBlock) {
            return@withContext storeCacheAndEvent(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-load blocked (${ottPiracy.reason})", elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime()),
                surfaceLabel = surface
            )
        }
        val urlLexical = InAppAdultFilterEngine.evaluateQueryOrUrl(normalizedUrl)
        if (urlLexical.isFlagged) {
            return@withContext storeCacheAndEvent(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-load URL guard: ${urlLexical.reason}", elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime()),
                surfaceLabel = surface
            )
        }

        if (!isNetworkAllowed()) {
            return@withContext PreLoadVerdict(normalizedUrl, AiVerdict.UNCERTAIN, "Offline policy active — local shields remain armed")
        }

        if (!isSafePublicHost(host)) {
            return@withContext PreLoadVerdict(normalizedUrl, AiVerdict.UNCERTAIN, "Private or non-public host skipped for safety")
        }

        onPreLoadNetworkCall()
        val html = SafeHttpsFetcher.fetchTextBounded(normalizedUrl, maxBytes = MAX_HTML_BYTES)
            ?: return@withContext PreLoadVerdict(normalizedUrl, AiVerdict.UNCERTAIN, "Could not pre-load remote page preview", elapsedMs = SystemClock.elapsedRealtime() - startMs)

        val meta = extractHtmlMetadata(html)
        val textSnippets = listOfNotNull(
            meta.title.takeIf { it.isNotBlank() },
            meta.description.takeIf { it.isNotBlank() },
            meta.bodySnippet.takeIf { it.isNotBlank() }
        )

        val pageLexical = InAppAdultFilterEngine.evaluateActiveContent(
            urlOrQuery = meta.title.ifBlank { normalizedUrl },
            visibleSnippets = textSnippets
        )
        if (pageLexical.isFlagged) {
            return@withContext storeCacheAndEvent(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-loaded page blocked: ${pageLexical.reason}", extractedTitle = meta.title, elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime()),
                surfaceLabel = surface
            )
        }

        val pageSemantic = semanticIntentEngine.evaluateSurfaceTitleOrPage(
            primaryTitle = meta.title,
            visibleSnippets = textSnippets,
            packageName = packageName
        )
        if (pageSemantic.verdict == AiVerdict.UNSAFE) {
            return@withContext storeCacheAndEvent(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-loaded page semantic guard (${pageSemantic.intent.displayCategory})", extractedTitle = meta.title, elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime()),
                surfaceLabel = surface
            )
        }

        var visualChecked = false
        val ogImageUrl = meta.ogImageUrl
        val classifier = visualClassifier
        if (!ogImageUrl.isNullOrBlank() && classifier != null) {
            val resolvedImg = resolveImageUrl(normalizedUrl, ogImageUrl)
            val imgHost = resolvedImg?.let { DomainBlockMatcher.normalizeDomain(it) }.orEmpty()
            if (resolvedImg != null && isSafePublicHost(imgHost)) {
                val imgBytes = SafeHttpsFetcher.fetchBytesBounded(resolvedImg, maxBytes = MAX_IMAGE_BYTES)
                if (imgBytes != null && imgBytes.isNotEmpty()) {
                    val bmp = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size)
                    if (bmp != null) {
                        try {
                            visualChecked = true
                            val analysis = classifier.analyzeStandaloneThumbnailBitmap(bmp, strictRomanticKissingEnabled)
                            val fused = VisualSemanticEngine().interpretAndFuse(
                                frameResult = analysis,
                                visualContext = VisualAnalysisContext(
                                    packageName = packageName,
                                    strictRomanticKissingEnabled = strictRomanticKissingEnabled,
                                    contextSnippets = textSnippets,
                                    isVideoPlayback = false,
                                    isImageSearchOrPreview = true,
                                    hasExplicitTextCue = false
                                ),
                                decisionEngine = VisualContentDecisionEngine(),
                                semanticResult = pageSemantic,
                                nowElapsedMs = SystemClock.elapsedRealtime()
                            )
                            if (fused.evaluation.verdict == AiVerdict.UNSAFE) {
                                return@withContext storeCacheAndEvent(
                                    cacheKey,
                                    PreLoadVerdict(
                                        target = normalizedUrl,
                                        verdict = AiVerdict.UNSAFE,
                                        reason = "Pre-loaded preview image blocked: ${fused.understanding.sceneContext.label}",
                                        extractedTitle = meta.title,
                                        visualChecked = true,
                                        elapsedMs = SystemClock.elapsedRealtime() - startMs,
                                        cachedAtElapsedMs = SystemClock.elapsedRealtime()
                                    ),
                                    surfaceLabel = surface
                                )
                            }
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
                        }
                    }
                }
            }
        }

        val finalVerdict = if (pageSemantic.verdict == AiVerdict.UNCERTAIN) AiVerdict.UNCERTAIN else AiVerdict.SAFE
        storeCacheAndEvent(
            cacheKey,
            PreLoadVerdict(
                target = normalizedUrl,
                verdict = finalVerdict,
                reason = if (finalVerdict == AiVerdict.SAFE) {
                    "Pre-loaded page preview verified clean"
                } else {
                    "Pre-loaded page requires live scrutiny on open"
                },
                extractedTitle = meta.title,
                visualChecked = visualChecked,
                elapsedMs = SystemClock.elapsedRealtime() - startMs,
                cachedAtElapsedMs = SystemClock.elapsedRealtime()
            ),
            surfaceLabel = surface
        )
    }

    private fun storeSearchGate(
        cacheKey: String,
        verdict: SearchTabGateVerdict,
        surfaceLabel: String
    ): SearchTabGateVerdict {
        if (searchTabGateCache.size >= MAX_CACHE_ENTRIES) {
            searchTabGateCache.keys.firstOrNull()?.let { searchTabGateCache.remove(it) }
        }
        searchTabGateCache[cacheKey] = verdict
        if (verdict.blockImageAndVideoTabs || verdict.blockEntireSearch) {
            lastArmedGoogleSearchGate = verdict
        }
        recordPreLoadEvent(
            PreLoadEventRecord(
                id = "pl_${System.currentTimeMillis()}_${cacheKey.hashCode()}",
                surfaceLabel = surfaceLabel,
                actionTaken = when {
                    verdict.blockEntireSearch -> "Search Blocked Before Results"
                    verdict.blockImageAndVideoTabs -> "Images/Videos Tab-Gate Armed"
                    else -> "Pre-Search Verified Clean"
                },
                blocked = verdict.blockEntireSearch || verdict.blockImageAndVideoTabs,
                visionVerified = verdict.visionVerified,
                summary = verdict.reason
            )
        )
        return verdict
    }

    private fun cacheAndQuarantine(
        cacheKey: String,
        packageName: String,
        videoId: String,
        title: String,
        verdict: AiVerdict,
        reason: String,
        visualChecked: Boolean,
        startMs: Long
    ): PreLoadVerdict {
        val now = SystemClock.elapsedRealtime()
        if (verdict == AiVerdict.UNSAFE) {
            BlockedPlaybackQuarantine.recordBlockedPlayback(
                packageName = packageName,
                videoId = videoId,
                title = title.ifBlank { null },
                reason = reason,
                nowElapsedMs = now
            )
        }
        return storeCacheAndEvent(
            cacheKey,
            PreLoadVerdict(
                target = videoId,
                verdict = verdict,
                reason = reason,
                extractedTitle = title,
                visualChecked = visualChecked,
                elapsedMs = (now - startMs).coerceAtLeast(1L),
                cachedAtElapsedMs = now
            ),
            surfaceLabel = "YouTube Pre-Load Shield"
        )
    }

    private fun storeCacheAndEvent(
        key: String,
        verdict: PreLoadVerdict,
        surfaceLabel: String
    ): PreLoadVerdict {
        if (verdictCache.size >= MAX_CACHE_ENTRIES) {
            verdictCache.keys.firstOrNull()?.let { verdictCache.remove(it) }
        }
        verdictCache[key] = verdict
        recordPreLoadEvent(
            PreLoadEventRecord(
                id = "pl_${System.currentTimeMillis()}_${key.hashCode()}",
                surfaceLabel = surfaceLabel,
                actionTaken = when (verdict.verdict) {
                    AiVerdict.UNSAFE -> "Blocked Before Open"
                    AiVerdict.UNCERTAIN -> "Live Scrutiny Armed"
                    AiVerdict.SAFE -> "Verified Clean"
                },
                blocked = verdict.verdict == AiVerdict.UNSAFE,
                visionVerified = verdict.visualChecked,
                summary = verdict.reason
            )
        )
        return verdict
    }

    private fun recordPreLoadEvent(event: PreLoadEventRecord) {
        val updated = (listOf(event) + _recentPreLoadEvents.value).take(25)
        _recentPreLoadEvents.value = updated
    }

    private fun surfaceLabelFor(packageName: String): String = when {
        packageName == GOOGLE_APP_PACKAGE -> "Native Google App Shield"
        packageName.contains("youtube", true) || packageName.contains("newpipe", true) ||
            packageName.contains("libretube", true) || packageName.contains("morphe", true) -> "YouTube Client Shield"
        packageName.contains("chrome", true) || packageName.contains("firefox", true) ||
            packageName.contains("brave", true) || packageName.contains("edge", true) -> "Browser Pre-Load Shield"
        else -> "Web & In-App Shield"
    }

    internal data class ExtractedHtmlMeta(
        val title: String,
        val description: String,
        val ogImageUrl: String?,
        val bodySnippet: String
    )

    internal fun extractHtmlMetadata(html: String): ExtractedHtmlMeta {
        val title = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::cleanHtmlText).orEmpty()
        val ogTitle = OG_TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::cleanHtmlText).orEmpty()
        val desc = META_DESC_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::cleanHtmlText).orEmpty()
        val ogDesc = OG_DESC_REGEX.find(html)?.groupValues?.getOrNull(1)
            ?.let(::cleanHtmlText).orEmpty()
        val ogImage = OG_IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()

        val strippedBody = SCRIPT_STYLE_REGEX.replace(html, " ")
            .let { HTML_TAG_REGEX.replace(it, " ") }
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .take(500)

        return ExtractedHtmlMeta(
            title = ogTitle.ifBlank { title },
            description = ogDesc.ifBlank { desc },
            ogImageUrl = ogImage?.takeIf { it.isNotBlank() },
            bodySnippet = strippedBody
        )
    }

    private fun cleanHtmlText(raw: String): String =
        raw.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
            .take(220)

    private fun resolveImageUrl(baseUrl: String, imgHref: String): String? {
        return runCatching { URL(URL(baseUrl), imgHref).toString() }.getOrNull()
    }

    internal fun isSafePublicHost(host: String): Boolean = SafeHttpsFetcher.isSafePublicHost(host)

    companion object {
        const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val TAB_GATE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 120
        private const val MAX_HTML_BYTES = 64 * 1024
        private const val MAX_IMAGE_BYTES = 1_200 * 1024

        private val VISUAL_TAB_RISK_KEYWORDS = setOf(
            "hot", "sexy", "actress", "model", "bikini", "swimsuit", "lingerie",
            "romance", "romantic", "kiss", "kissing", "couple", "intimate", "glamour",
            "photoshoot", "bollywood", "hollywood", "cleavage", "beach", "wallpaper girl",
            "anime girl", "waifu", "crush", "gf", "boyfriend", "love scene", "bedroom",
            "anatomy photo", "nude art", "sensual", "seduce", "twerk", "reels girl"
        )

        private val HEIGHTENED_IMAGE_TAB_CUES = setOf(
            "photo", "photos", "pic", "pics", "image", "images", "video", "videos",
            "shorts", "reels", "celebrity", "star", "fashion", "dance"
        )

        private val TITLE_REGEX = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val OG_TITLE_REGEX = Regex("<meta[^>]+property=[\"']og:title[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        private val META_DESC_REGEX = Regex("<meta[^>]+name=[\"']description[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        private val OG_DESC_REGEX = Regex("<meta[^>]+property=[\"']og:description[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        private val OG_IMAGE_REGEX = Regex("<meta[^>]+property=[\"']og:image[\"'][^>]+content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        private val SCRIPT_STYLE_REGEX = Regex("<(script|style|noscript)[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        private val HTML_TAG_REGEX = Regex("<[^>]+>")
        private val MULTI_SPACE_REGEX = Regex("\\s+")
    }
}

