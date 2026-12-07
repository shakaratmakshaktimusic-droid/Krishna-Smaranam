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
import com.example.vision.VisualFrameAnalysisResult
import com.example.vision.VisualSemanticEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Autonomous Pre-Load / Pre-Open Content Inspector.
 *
 * Inspects suspicious or uncertain YouTube videos and public web URLs in the background BEFORE
 * the user views or plays them:
 *  - Fetches ONLY public metadata / thumbnails / HTML `<head>` snippets (zero cookies, zero login
 *    credentials, strict SSRF private-IP rejection, strict 64 KB HTML & 1.2 MB image caps).
 *  - Evaluates text via [InAppAdultFilterEngine], [SemanticIntentEngine], [MovieScenePolicyEngine],
 *    and [ProhibitedOttAndPiracyPolicy].
 *  - Evaluates pre-loaded thumbnails / `og:image` previews strictly on-device via LiteRT
 *    [OnDeviceVisualClassifier.analyzeStandaloneThumbnailBitmap] + [VisualContentDecisionEngine]
 *    + [VisualSemanticEngine].
 *  - Immediately quarantines unsafe YouTube videos in [BlockedPlaybackQuarantine] so playback is
 *    stopped before opening/rendering!
 */
class PreLoadContentInspector(
    private val semanticIntentEngine: SemanticIntentEngine,
    private val visualClassifier: OnDeviceVisualClassifier? = null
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

    private val verdictCache = ConcurrentHashMap<String, PreLoadVerdict>()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<String>()

    fun getCachedVerdict(key: String, nowElapsedMs: Long = SystemClock.elapsedRealtime()): PreLoadVerdict? {
        val cached = verdictCache[key] ?: return null
        if (nowElapsedMs - cached.cachedAtElapsedMs > CACHE_TTL_MS) {
            verdictCache.remove(key)
            return null
        }
        return cached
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
            // 1. Fetch public oEmbed metadata (title + channel author)
            var resolvedTitle = titleHint.orEmpty()
            var resolvedAuthor = ""
            val oEmbedUrl = "https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$cleanId&format=json"
            val oEmbedBody = fetchPublicTextBounded(oEmbedUrl, maxBytes = 16 * 1024)
            if (!oEmbedBody.isNullOrBlank()) {
                runCatching {
                    val json = JSONObject(oEmbedBody)
                    val t = json.optString("title", "").trim()
                    val a = json.optString("author_name", "").trim()
                    if (t.isNotBlank()) resolvedTitle = t
                    if (a.isNotBlank()) resolvedAuthor = a
                }
            }

            // 2. Deterministic + Semantic + Movie Policy evaluation on pre-loaded metadata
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

            // 3. Pre-load public high-resolution YouTube thumbnail & run multi-scale LiteRT vision!
            val classifier = visualClassifier
            if (classifier != null) {
                val thumbUrl = "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg"
                val imgBytes = fetchPublicBytesBounded(thumbUrl, maxBytes = MAX_IMAGE_BYTES)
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
     * Pre-loads a suspicious public web URL in the background BEFORE opening it:
     * inspects host/OTT/piracy rules, HTML title/meta/OG description, and (when uncertain)
     * downloads `og:image` for on-device LiteRT visual verification.
     */
    suspend fun preInspectSuspiciousUrl(
        rawUrl: String,
        packageName: String = "",
        strictRomanticKissingEnabled: Boolean = true
    ): PreLoadVerdict = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val normalizedUrl = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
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

        // 1. Instant local URL / OTT / Piracy / Adult check (zero network needed)
        val ottPiracy = ProhibitedOttAndPiracyPolicy.evaluateWebOrWebView(
            host = host,
            fullUrl = normalizedUrl
        )
        if (ottPiracy.shouldBlock) {
            return@withContext storeCache(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-load blocked (${ottPiracy.reason})", elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime())
            )
        }
        val urlLexical = InAppAdultFilterEngine.evaluateQueryOrUrl(normalizedUrl)
        if (urlLexical.isFlagged) {
            return@withContext storeCache(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-load URL guard: ${urlLexical.reason}", elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime())
            )
        }

        // 2. SSRF safety guard: only fetch public internet hosts (never loopback/LAN/private IPs)
        if (!isSafePublicHost(host)) {
            return@withContext PreLoadVerdict(normalizedUrl, AiVerdict.UNCERTAIN, "Private or non-public host skipped for safety")
        }

        // 3. Background pre-load of bounded HTML metadata (max 64 KB, no cookies)
        val html = fetchPublicTextBounded(normalizedUrl, maxBytes = MAX_HTML_BYTES)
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
            return@withContext storeCache(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-loaded page blocked: ${pageLexical.reason}", extractedTitle = meta.title, elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime())
            )
        }

        val pageSemantic = semanticIntentEngine.evaluateSurfaceTitleOrPage(
            primaryTitle = meta.title,
            visibleSnippets = textSnippets,
            packageName = packageName
        )
        if (pageSemantic.verdict == AiVerdict.UNSAFE) {
            return@withContext storeCache(
                cacheKey,
                PreLoadVerdict(normalizedUrl, AiVerdict.UNSAFE, "Pre-loaded page semantic guard (${pageSemantic.intent.displayCategory})", extractedTitle = meta.title, elapsedMs = SystemClock.elapsedRealtime() - startMs, cachedAtElapsedMs = SystemClock.elapsedRealtime())
            )
        }

        // 4. Optional on-device visual verification of pre-loaded `og:image` preview
        var visualChecked = false
        val ogImageUrl = meta.ogImageUrl
        val classifier = visualClassifier
        if (!ogImageUrl.isNullOrBlank() && classifier != null) {
            val resolvedImg = resolveImageUrl(normalizedUrl, ogImageUrl)
            val imgHost = resolvedImg?.let { DomainBlockMatcher.normalizeDomain(it) }.orEmpty()
            if (resolvedImg != null && isSafePublicHost(imgHost)) {
                val imgBytes = fetchPublicBytesBounded(resolvedImg, maxBytes = MAX_IMAGE_BYTES)
                if (imgBytes != null && imgBytes.isNotEmpty()) {
                    val bmp = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size)
                    if (bmp != null) {
                        try {
                            visualChecked = true
                            val analysis = classifier.analyzeStandaloneThumbnailBitmap(bmp, strictRomanticKissingEnabled)
                            val decisionEngine = VisualContentDecisionEngine()
                            val semanticEngine = VisualSemanticEngine()
                            val fused = semanticEngine.interpretAndFuse(
                                frameResult = analysis,
                                visualContext = VisualAnalysisContext(
                                    packageName = packageName,
                                    strictRomanticKissingEnabled = strictRomanticKissingEnabled,
                                    contextSnippets = textSnippets,
                                    isVideoPlayback = false,
                                    isImageSearchOrPreview = true,
                                    hasExplicitTextCue = false
                                ),
                                decisionEngine = decisionEngine,
                                semanticResult = pageSemantic,
                                nowElapsedMs = SystemClock.elapsedRealtime()
                            )
                            if (fused.evaluation.verdict == AiVerdict.UNSAFE) {
                                return@withContext storeCache(
                                    cacheKey,
                                    PreLoadVerdict(
                                        target = normalizedUrl,
                                        verdict = AiVerdict.UNSAFE,
                                        reason = "Pre-loaded preview image blocked: ${fused.understanding.sceneContext.label}",
                                        extractedTitle = meta.title,
                                        visualChecked = true,
                                        elapsedMs = SystemClock.elapsedRealtime() - startMs,
                                        cachedAtElapsedMs = SystemClock.elapsedRealtime()
                                    )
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
        storeCache(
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
            )
        )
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
        return storeCache(
            cacheKey,
            PreLoadVerdict(
                target = videoId,
                verdict = verdict,
                reason = reason,
                extractedTitle = title,
                visualChecked = visualChecked,
                elapsedMs = (now - startMs).coerceAtLeast(1L),
                cachedAtElapsedMs = now
            )
        )
    }

    private fun storeCache(key: String, verdict: PreLoadVerdict): PreLoadVerdict {
        if (verdictCache.size >= MAX_CACHE_ENTRIES) {
            verdictCache.keys.firstOrNull()?.let { verdictCache.remove(it) }
        }
        verdictCache[key] = verdict
        return verdict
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

    internal fun isSafePublicHost(host: String): Boolean {
        if (host.isBlank() || !host.contains('.')) return false
        val lower = host.lowercase()
        if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".internal")) return false
        return runCatching {
            val addr = InetAddress.getByName(lower)
            !addr.isLoopbackAddress &&
                !addr.isSiteLocalAddress &&
                !addr.isLinkLocalAddress &&
                !addr.isAnyLocalAddress &&
                !addr.isMulticastAddress
        }.getOrDefault(false)
    }

    private fun fetchPublicTextBounded(urlStr: String, maxBytes: Int): String? {
        val bytes = fetchPublicBytesBounded(urlStr, maxBytes) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    private fun fetchPublicBytesBounded(urlStr: String, maxBytes: Int): ByteArray? {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4_000
                readTimeout = 4_500
                instanceFollowRedirects = true
                useCaches = true
                setRequestProperty("User-Agent", "KrishnaSmaranam-PreInspect/2.2")
                setRequestProperty("Accept", "text/html,application/json,image/*;q=0.8")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        val allowed = minOf(read, maxBytes - total)
                        if (allowed > 0) {
                            out.write(buf, 0, allowed)
                            total += allowed
                        }
                        if (total >= maxBytes) break
                    }
                    out.toByteArray()
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 120
        private const val MAX_HTML_BYTES = 64 * 1024
        private const val MAX_IMAGE_BYTES = 1_200 * 1024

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
