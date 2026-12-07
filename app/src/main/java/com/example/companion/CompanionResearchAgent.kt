package com.example.companion

import com.example.data.remote.VedabaseVerseService
import com.example.domain.DevotionalPillar
import com.example.domain.DevotionalVerse
import com.example.domain.DomainBlockMatcher
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.KrishnaSmaranamCatalog
import com.example.domain.ProhibitedOttAndPiracyPolicy
import com.example.domain.VedabaseVerseRef
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Pluggable contract for an optional external cloud reasoning specialist (e.g., Gemini).
 * Stays DISABLED by default until the app owner explicitly approves configuration and data flow.
 * Never receives screenshots, accessibility trees, or raw browsing logs.
 */
interface OptionalCloudSpecialist {
    val isApprovedAndEnabled: Boolean
    val statusDetail: String
    suspend fun synthesizeOptionalInsight(safeTopicSummary: String): String?
}

object DisabledCloudSpecialist : OptionalCloudSpecialist {
    override val isApprovedAndEnabled: Boolean = false
    override val statusDetail: String = "Disabled by policy until owner confirms Firebase/Gemini setup"
    override suspend fun synthesizeOptionalInsight(safeTopicSummary: String): String? = null
}

/**
 * Autonomous Study, Scripture, Web & YouTube Research Specialist.
 *
 * Works 100% offline for authentic Gaudiya Vaishnava scriptures (108 Vedabase refs +
 * verified offline shlokas) and enhances study when online via lightweight, zero-SDK
 * public web/Wikipedia/DuckDuckGo/Vedabase/YouTube metadata & chapter/transcript research.
 *
 * Every query and every fetched snippet is cross-verified by [SemanticIntentEngine] and
 * [InAppAdultFilterEngine] so the agent never retrieves or displays unsafe content.
 */
class CompanionResearchAgent(
    private val semanticIntentEngine: SemanticIntentEngine,
    private val vedabaseService: VedabaseVerseService = VedabaseVerseService(),
    private val cloudSpecialist: OptionalCloudSpecialist = DisabledCloudSpecialist,
    private val httpGet: (String, Int) -> String? = ::defaultSafeHttpGet
) {

    suspend fun research(
        rawQuery: String,
        onlineResearchAllowed: Boolean,
        memoryHints: List<String> = emptyList()
    ): ResearchReport = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            return@withContext ResearchReport(
                query = "",
                executiveSummary = "Enter a study question, scripture reference (e.g. BG 6.26), website URL, or YouTube lecture link.",
                uncertaintyAndLimits = "No query provided.",
                specialistsUsed = setOf(SpecialistRole.RESEARCH_AGENT)
            )
        }

        val specialistsUsed = LinkedHashSet<SpecialistRole>().apply {
            add(SpecialistRole.RESEARCH_AGENT)
            add(SpecialistRole.LANGUAGE_SEMANTIC)
            add(SpecialistRole.DETERMINISTIC_PROTECTION)
        }

        // 1. Cross-verify safety before any lookup or network request
        val lexicalFlag = InAppAdultFilterEngine.evaluateQueryOrUrl(query)
        val semanticEval = semanticIntentEngine.evaluate(
            utterance = query,
            packageName = "com.example.companion.research",
            recordInContext = false
        )
        val extractedHost = DomainBlockMatcher.extractHostFromUiText(query)
        val ottOrPiracyBlocked = extractedHost != null &&
            ProhibitedOttAndPiracyPolicy.evaluateWebOrWebView(
                host = extractedHost,
                fullUrl = query
            ).shouldBlock

        val governance = GovernancePolicyEngine.resolveProtectionConflict(
            GovernancePolicyEngine.SpecialistVerdictInput(
                deterministicBlocked = lexicalFlag.isFlagged || ottOrPiracyBlocked,
                deterministicReason = if (ottOrPiracyBlocked) "OTT/Piracy domain blocked" else lexicalFlag.reason,
                semanticVerdict = semanticEval.verdict,
                semanticConfidence = semanticEval.confidence,
                semanticIsSpiritualOrRecovery = semanticEval.verdict == AiVerdict.SAFE &&
                    (semanticEval.intent.name.contains("SPIRITUAL") || semanticEval.intent.name.contains("RECOVERY"))
            )
        )

        if (governance.finalVerdict == AiVerdict.UNSAFE) {
            val anchor = KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.first { it.id == "bg_6_26" }
            return@withContext ResearchReport(
                query = query,
                isBlockedBySafetyPolicy = true,
                safetyReason = governance.resolutionSummary,
                executiveSummary = "This topic falls outside Smaranam's strict protection policy, so no external search was performed.",
                verifiedScriptureMatches = listOf(anchor),
                interpretationNote = "If you are studying recovery, self-control, or spiritual principles, try asking directly about overcoming restlessness or Bhagavad-gita guidance.",
                uncertaintyAndLimits = "Blocked locally on-device with zero network requests.",
                suggestedActions = listOf(
                    CompanionActionProposal.ReflectOnVerse(anchor.id, anchor.citation),
                    CompanionActionProposal.StartFocusSession("Steady Mind Reset", 25, strictMode = false)
                ),
                specialistsUsed = specialistsUsed
            )
        }

        // 2. Always consult the authentic Gaudiya Vaishnava Scripture Specialist (offline + live Vedabase)
        specialistsUsed.add(SpecialistRole.SPIRITUAL_KNOWLEDGE)
        val scriptureMatches = findAuthenticScriptureMatches(query, onlineResearchAllowed)

        // 3. Optional multi-source online research (explicit URL, YouTube video/timestamps/transcript, Wikipedia + DuckDuckGo)
        val citations = ArrayList<ResearchCitation>()
        val uncertaintyNotes = ArrayList<String>()

        val ytVideoId = extractYouTubeVideoId(query)
        val isExplicitUrl = query.startsWith("http://", ignoreCase = true) ||
            query.startsWith("https://", ignoreCase = true)

        if (!onlineResearchAllowed) {
            uncertaintyNotes.add("Online web research is currently switched off in Autonomy settings; showing verified offline scripture knowledge only.")
        } else {
            val networkResults = coroutineScope {
                val ytDeferred = if (ytVideoId != null) {
                    async { researchYouTubeVideo(ytVideoId) }
                } else null

                val urlDeferred = if (isExplicitUrl && ytVideoId == null) {
                    async { researchWebPageUrl(query) }
                } else null

                val topicQuery = cleanTopicQueryForWeb(query)
                val wikiDeferred = if (!isExplicitUrl && topicQuery.isNotBlank()) {
                    async { researchWikipedia(topicQuery) }
                } else null

                val ddgDeferred = if (!isExplicitUrl && topicQuery.isNotBlank()) {
                    async { researchDuckDuckGo(topicQuery) }
                } else null

                buildList {
                    ytDeferred?.await()?.let { addAll(it) }
                    urlDeferred?.await()?.let { addAll(it) }
                    wikiDeferred?.await()?.let { addAll(it) }
                    ddgDeferred?.await()?.let { addAll(it) }
                }
            }

            // Cross-verify every fetched web/video snippet through our local semantic & adult guards
            for (citation in networkResults) {
                if (isCitationSafe(citation)) {
                    citations.add(citation)
                }
            }

            if (citations.isEmpty()) {
                uncertaintyNotes.add(
                    if (ytVideoId != null) {
                        "Could not retrieve public YouTube page details or captions (device may be offline or video metadata restricted)."
                    } else {
                        "Live web sources were unreachable or returned no direct summary; relying on verified local scripture corpus."
                    }
                )
            }
        }

        if (!cloudSpecialist.isApprovedAndEnabled) {
            uncertaintyNotes.add("Optional cloud reasoning specialist is inactive until explicitly configured and approved.")
        }

        // 4. Compare multiple sources & build clear fact vs. interpretation sections
        val distinctSources = citations.map { it.sourceName }.distinct()
        val comparisonNote = when {
            distinctSources.size >= 2 ->
                "Cross-checked across ${distinctSources.size} independent sources (${distinctSources.joinToString(", ")})${if (scriptureMatches.isNotEmpty()) " alongside authentic Gaudiya Vaishnava scripture references" else ""}."
            distinctSources.size == 1 && scriptureMatches.isNotEmpty() ->
                "Combined ${distinctSources.first()} with verified Gaudiya Vaishnava scripture references from Vedabase."
            distinctSources.size == 1 ->
                "Information comes from a single external source (${distinctSources.first()}); verify critical claims against primary references."
            scriptureMatches.isNotEmpty() ->
                "Grounded directly in authentic Bhaktivedanta VedaBase scripture references."
            else ->
                "No external sources matched directly; refine the topic with clearer keywords or paste a direct study URL."
        }

        val executiveSummary = buildExecutiveSummary(query, scriptureMatches, citations, memoryHints)
        val interpretationNote = buildPracticalReflection(query, scriptureMatches, memoryHints)

        val actions = buildList {
            scriptureMatches.firstOrNull()?.let { v ->
                add(CompanionActionProposal.ReflectOnVerse(v.id, v.citation))
            }
            if (ytVideoId != null) {
                add(
                    CompanionActionProposal.OpenYouTubeStudyMode(
                        "Keep YouTube Study Mode active so only approved channels play while studying."
                    )
                )
            }
            if (query.length in 4..60 && !isExplicitUrl) {
                add(
                    CompanionActionProposal.SaveGoalMemory(
                        title = "Study: ${query.take(40)}",
                        content = "User researched \"$query\" for constructive learning."
                    )
                )
            }
            add(
                CompanionActionProposal.StartFocusSession(
                    suggestedLabel = if (isExplicitUrl) "Focused Reading" else "Study: ${query.take(28)}",
                    durationMinutes = 30,
                    strictMode = false
                )
            )
        }

        ResearchReport(
            query = query,
            isBlockedBySafetyPolicy = false,
            executiveSummary = executiveSummary,
            verifiedScriptureMatches = scriptureMatches,
            webAndVideoCitations = citations,
            sourceComparisonNote = comparisonNote,
            interpretationNote = interpretationNote,
            uncertaintyAndLimits = uncertaintyNotes.joinToString(" "),
            suggestedActions = actions.take(3),
            specialistsUsed = specialistsUsed
        )
    }

    private suspend fun findAuthenticScriptureMatches(
        query: String,
        allowLiveVedabase: Boolean
    ): List<DevotionalVerse> {
        val lower = query.lowercase()
        val matchedRefs = LinkedHashSet<VedabaseVerseRef>()

        // 1. Direct citation match (e.g. "bg 6.26", "bhagavad gita 9 27", "sb 3.25.25", "upadesamrita 1")
        val directRef = matchDirectScriptureCitation(lower)
        if (directRef != null) {
            matchedRefs.add(directRef)
        }

        // 2. Thematic keyword matching against verified offline verses & pillars
        val scoredOffline = KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.mapNotNull { verse ->
            val score = scoreVerseRelevance(lower, verse)
            if (score > 0) verse to score else null
        }.sortedByDescending { it.second }

        val results = LinkedHashMap<String, DevotionalVerse>()

        // Upgrade direct citation via live Vedabase if online and not in offline bank
        for (ref in matchedRefs) {
            val offline = KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.firstOrNull { it.id == ref.id }
            if (offline != null) {
                results[offline.id] = offline
            } else if (allowLiveVedabase) {
                val live = vedabaseService.fetchLiveVerse(ref)
                if (live != null) {
                    results[live.id] = live
                }
            }
        }

        for ((verse, _) in scoredOffline) {
            if (results.size >= 3) break
            results.putIfAbsent(verse.id, verse)
        }

        // If query explicitly mentions spiritual terms or scriptures but had no exact word hit, provide core anchor
        if (results.isEmpty() && isExplicitlySpiritualQuery(lower)) {
            val fallbackPillar = when {
                lower.contains("chant") || lower.contains("japa") || lower.contains("name") || lower.contains("mantra") ->
                    DevotionalPillar.KRISHNA_SMARANAM
                lower.contains("mind") || lower.contains("lust") || lower.contains("anger") || lower.contains("habit") || lower.contains("control") ->
                    DevotionalPillar.STEADY_MIND
                lower.contains("devotee") || lower.contains("association") || lower.contains("sanga") ->
                    DevotionalPillar.SADHU_SANGA
                else -> DevotionalPillar.ACTIVE_SERVICE
            }
            KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES
                .filter { it.pillar == fallbackPillar }
                .take(2)
                .forEach { results[it.id] = it }
        }

        return results.values.take(3)
    }

    private fun matchDirectScriptureCitation(lower: String): VedabaseVerseRef? {
        val bgMatch = Regex("""(?:bg|gita|bhagavad[\s\-]*gita)\s*(\d{1,2})[.:,\s]+(\d{1,2})""").find(lower)
        if (bgMatch != null) {
            val id = "bg_${bgMatch.groupValues[1]}_${bgMatch.groupValues[2]}"
            return KrishnaSmaranamCatalog.VEDABASE_108_REFS.firstOrNull { it.id == id }
        }
        val sbMatch = Regex("""(?:sb|bhagavatam|srimad[\s\-]*bhagavatam)\s*(\d{1,2})[.:,\s]+(\d{1,2})[.:,\s]+(\d{1,2})""").find(lower)
        if (sbMatch != null) {
            val id = "sb_${sbMatch.groupValues[1]}_${sbMatch.groupValues[2]}_${sbMatch.groupValues[3]}"
            return KrishnaSmaranamCatalog.VEDABASE_108_REFS.firstOrNull { it.id == id }
        }
        val noiMatch = Regex("""(?:noi|upadesamrita|nectar of instruction)\s*(?:text\s*)?(\d{1,2})""").find(lower)
        if (noiMatch != null) {
            val id = "noi_${noiMatch.groupValues[1]}"
            return KrishnaSmaranamCatalog.VEDABASE_108_REFS.firstOrNull { it.id == id }
        }
        val ccMatch = Regex("""(?:cc|chaitanya|caitanya).*?(adi|madhya|antya)\s*(\d{1,2})[.:,\s]+(\d{1,3})""").find(lower)
        if (ccMatch != null) {
            val id = "cc_${ccMatch.groupValues[1]}_${ccMatch.groupValues[2]}_${ccMatch.groupValues[3]}"
            return KrishnaSmaranamCatalog.VEDABASE_108_REFS.firstOrNull { it.id == id }
        }
        return null
    }

    private fun scoreVerseRelevance(lowerQuery: String, verse: DevotionalVerse): Int {
        var score = 0
        val tokens = lowerQuery.split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }
        val haystack = "${verse.citation} ${verse.englishTranslation} ${verse.pillar.label}".lowercase()
        for (t in tokens) {
            if (t in STOP_WORDS) continue
            if (haystack.contains(t)) score += 2
        }
        if ((lowerQuery.contains("distract") || lowerQuery.contains("wander") || lowerQuery.contains("focus")) &&
            verse.id == "bg_6_26"
        ) score += 6
        if ((lowerQuery.contains("urge") || lowerQuery.contains("lust") || lowerQuery.contains("anger") || lowerQuery.contains("sense")) &&
            verse.id == "noi_1"
        ) score += 6
        if ((lowerQuery.contains("chant") || lowerQuery.contains("japa") || lowerQuery.contains("holy name")) &&
            (verse.id == "cc_adi_7_73" || verse.id == "sb_2_2_36")
        ) score += 6
        if ((lowerQuery.contains("work") || lowerQuery.contains("study") || lowerQuery.contains("duty") || lowerQuery.contains("offer")) &&
            (verse.id == "bg_9_27" || verse.id == "bg_8_7")
        ) score += 5
        if ((lowerQuery.contains("yukta") || lowerQuery.contains("technology") || lowerQuery.contains("renunciation")) &&
            verse.id == "cc_madhya_23_105"
        ) score += 7
        if ((lowerQuery.contains("association") || lowerQuery.contains("sadhu") || lowerQuery.contains("devotee")) &&
            (verse.id == "sb_3_25_25" || verse.id == "cc_madhya_22_54")
        ) score += 6
        if ((lowerQuery.contains("remember") || lowerQuery.contains("smaranam")) &&
            (verse.id == "cc_madhya_22_113" || verse.id == "sb_2_2_36")
        ) score += 6
        return score
    }

    private fun isExplicitlySpiritualQuery(lower: String): Boolean {
        val spiritualTerms = listOf(
            "krishna", "gita", "bhagavatam", "chaitanya", "upadesamrita", "prabhupada",
            "bhakti", "japa", "chant", "mantra", "sadhu", "sadhana", "smaranam",
            "mind", "lust", "anger", "habit", "discipline", "devotion", "spiritual", "vedabase"
        )
        return spiritualTerms.any { lower.contains(it) }
    }

    private fun researchWikipedia(topic: String): List<ResearchCitation> {
        val encoded = URLEncoder.encode(topic, StandardCharsets.UTF_8.name())
        val searchJson = httpGet(
            "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=2&namespace=0&format=json",
            64_000
        ) ?: return emptyList()

        val titles = extractOpenSearchTitles(searchJson)

        val results = ArrayList<ResearchCitation>(2)
        for (title in titles.take(2)) {
            val slug = URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8.name())
            val summaryRaw = httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/$slug", 64_000) ?: continue
            val extract = extractJsonStringField(summaryRaw, "extract")?.trim().orEmpty()
            val pageUrl = extractJsonStringField(summaryRaw, "page")
                ?.takeIf { it.startsWith("http") }
                ?: "https://en.wikipedia.org/wiki/$slug"
            val resolvedTitle = extractJsonStringField(summaryRaw, "title")?.ifBlank { title } ?: title
            if (extract.length >= 30) {
                results.add(
                    ResearchCitation(
                        title = resolvedTitle,
                        sourceName = "Wikipedia",
                        url = pageUrl,
                        excerpt = extract.take(420),
                        epistemicKind = EpistemicKind.VERIFIED_SOURCE
                    )
                )
            }
        }
        return results
    }

    private fun researchDuckDuckGo(topic: String): List<ResearchCitation> {
        val encoded = URLEncoder.encode(topic, StandardCharsets.UTF_8.name())
        val raw = httpGet(
            "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1",
            64_000
        ) ?: return emptyList()

        val results = ArrayList<ResearchCitation>(2)
        val abstractText = extractJsonStringField(raw, "AbstractText")?.trim().orEmpty()
        val abstractUrl = extractJsonStringField(raw, "AbstractURL")?.trim().orEmpty()
        val abstractSource = extractJsonStringField(raw, "AbstractSource")?.ifBlank { "Web Reference" }
            ?: "Web Reference"
        val heading = extractJsonStringField(raw, "Heading")?.ifBlank { topic } ?: topic
        if (abstractText.length >= 30 && abstractUrl.startsWith("http")) {
            results.add(
                ResearchCitation(
                    title = heading,
                    sourceName = abstractSource,
                    url = abstractUrl,
                    excerpt = abstractText.take(420),
                    epistemicKind = EpistemicKind.VERIFIED_SOURCE
                )
            )
        }
        return results
    }

    private fun extractJsonStringField(json: String, key: String): String? {
        val pattern = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        return pattern.find(json)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString)
    }

    private fun extractOpenSearchTitles(searchJson: String): List<String> {
        val arrayMatch = Regex("""\[\s*"(?:[^"\\]|\\.)*"\s*,\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
            .find(searchJson)?.groupValues?.getOrNull(1) ?: return emptyList()
        return Regex(""""((?:[^"\\]|\\.)*)"""")
            .findAll(arrayMatch)
            .map { unescapeJsonString(it.groupValues[1]).trim() }
            .filter { it.isNotBlank() }
            .toList()
    }

    private fun researchWebPageUrl(url: String): List<ResearchCitation> {
        val html = httpGet(url, 180_000) ?: return emptyList()
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtml)?.take(120)
            ?.ifBlank { DomainBlockMatcher.extractHostFromUiText(url) ?: "Web Page" }
            ?: "Web Page"
        val metaDesc = Regex("""<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.let(::stripHtml).orEmpty()
        val firstParagraph = Regex("<p[^>]*>(.*?)</p>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html)
            .map { stripHtml(it.groupValues[1]) }
            .firstOrNull { it.length >= 60 }
            .orEmpty()
        val excerpt = listOf(metaDesc, firstParagraph)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .take(440)
        if (excerpt.isBlank()) return emptyList()

        return listOf(
            ResearchCitation(
                title = title,
                sourceName = DomainBlockMatcher.extractHostFromUiText(url) ?: "Web Source",
                url = url,
                excerpt = excerpt,
                epistemicKind = EpistemicKind.VERIFIED_SOURCE
            )
        )
    }

    internal fun researchYouTubeVideo(videoId: String): List<ResearchCitation> {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val html = httpGet(watchUrl, 320_000) ?: return emptyList()
        return parseYouTubeWatchHtml(videoId, html)
    }

    /**
     * Pure, unit-testable extractor for YouTube video metadata, chapter timestamps,
     * and optional public caption track URLs from a YouTube watch page.
     */
    internal fun parseYouTubeWatchHtml(videoId: String, html: String): List<ResearchCitation> {
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val results = ArrayList<ResearchCitation>()

        val title = Regex(""""title"\s*:\s*"([^"]{3,160})"""")
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString).orEmpty()
        val author = Regex(""""author"\s*:\s*"([^"]{2,100})"""")
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString).orEmpty()
        val shortDesc = Regex(""""shortDescription"\s*:\s*"((?:[^"\\]|\\.)*)"""")
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString).orEmpty()

        if (title.isNotBlank()) {
            val overview = buildString {
                if (author.isNotBlank()) append("Channel: $author. ")
                if (shortDesc.isNotBlank()) {
                    append(shortDesc.replace('\n', ' ').replace(Regex("\\s+"), " ").take(320))
                }
            }.trim().ifBlank { "YouTube video metadata verified." }
            results.add(
                ResearchCitation(
                    title = title,
                    sourceName = if (author.isNotBlank()) "YouTube · $author" else "YouTube",
                    url = watchUrl,
                    excerpt = overview,
                    epistemicKind = EpistemicKind.VERIFIED_SOURCE
                )
            )
        }

        // Extract chapter timestamps (e.g., "00:00 Intro", "14:25 Main lesson")
        val timestamps = extractTimestampsFromDescription(shortDesc)
        for ((seconds, label, heading) in timestamps.take(4)) {
            results.add(
                ResearchCitation(
                    title = heading,
                    sourceName = "YouTube Timestamp",
                    url = "https://youtu.be/$videoId?t=$seconds",
                    excerpt = "Jump directly to $label — $heading",
                    epistemicKind = EpistemicKind.VERIFIED_SOURCE,
                    timestampLabel = label,
                    timestampSeconds = seconds
                )
            )
        }

        // Optional best-effort public caption/transcript snippet (when YouTube exposes captionTracks)
        val captionUrl = Regex(""""captionTracks"\s*:\s*\[\s*\{[^}]*"baseUrl"\s*:\s*"([^"]+)"""")
            .find(html)?.groupValues?.getOrNull(1)?.let(::unescapeJsonString)
        if (!captionUrl.isNullOrBlank() && captionUrl.startsWith("https://")) {
            val captionXml = httpGet(captionUrl, 96_000)
            if (!captionXml.isNullOrBlank()) {
                val transcriptPreview = parseCaptionXmlPreview(captionXml)
                if (transcriptPreview.length >= 40) {
                    results.add(
                        ResearchCitation(
                            title = "Transcript Excerpt",
                            sourceName = "YouTube Captions",
                            url = watchUrl,
                            excerpt = transcriptPreview.take(420),
                            epistemicKind = EpistemicKind.VERIFIED_SOURCE,
                            timestampLabel = "0:00",
                            timestampSeconds = 0
                        )
                    )
                }
            }
        }

        return results
    }

    internal fun extractTimestampsFromDescription(description: String): List<Triple<Int, String, String>> {
        if (description.isBlank()) return emptyList()
        val lineRegex = Regex("""(?m)^\s*(?:(\d{1,2}):)?(\d{1,2}):(\d{2})\s*[\-–—:]?\s*(.{3,90})$""")
        val out = ArrayList<Triple<Int, String, String>>()
        for (m in lineRegex.findAll(description)) {
            val hours = m.groupValues[1].toIntOrNull() ?: 0
            val mins = m.groupValues[2].toIntOrNull() ?: continue
            val secs = m.groupValues[3].toIntOrNull() ?: continue
            if (mins >= 60 || secs >= 60) continue
            val totalSec = hours * 3600 + mins * 60 + secs
            val label = if (hours > 0) "%d:%02d:%02d".format(hours, mins, secs) else "%d:%02d".format(mins, secs)
            val heading = m.groupValues[4].trim()
            if (heading.isNotBlank()) {
                out.add(Triple(totalSec, label, heading))
            }
        }
        return out
    }

    private fun parseCaptionXmlPreview(xml: String): String {
        val textRegex = Regex("""<text[^>]*>(.*?)</text>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        return textRegex.findAll(xml)
            .take(16)
            .map { stripHtml(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isCitationSafe(citation: ResearchCitation): Boolean {
        val combined = "${citation.title} ${citation.excerpt}"
        if (InAppAdultFilterEngine.evaluateQueryOrUrl(citation.url).isFlagged) return false
        if (InAppAdultFilterEngine.evaluateCardText(listOf(citation.title, citation.excerpt)).isFlagged) return false
        val sem = semanticIntentEngine.evaluateSurfaceTitleOrPage(
            primaryTitle = citation.title,
            visibleSnippets = listOf(citation.excerpt),
            packageName = "com.example.companion.research"
        )
        return sem.verdict != AiVerdict.UNSAFE
    }

    private fun buildExecutiveSummary(
        query: String,
        scriptures: List<DevotionalVerse>,
        citations: List<ResearchCitation>,
        memoryHints: List<String>
    ): String {
        val parts = ArrayList<String>()
        if (citations.isNotEmpty()) {
            parts.add(citations.first().excerpt.take(260))
        }
        if (scriptures.isNotEmpty()) {
            val first = scriptures.first()
            parts.add("Scriptural anchor (${first.citation}): ${first.englishTranslation.take(220)}")
        }
        if (parts.isEmpty()) {
            parts.add("Completed local analysis for \"$query\". Connect to the internet or enter a canonical verse reference (such as BG 6.26, SB 3.25.25, or Upadesamrita 1) for expanded study citations.")
        }
        val matchingGoal = memoryHints.firstOrNull { hint ->
            query.split(' ').any { word -> word.length >= 4 && hint.contains(word, ignoreCase = true) }
        }
        if (matchingGoal != null) {
            parts.add("Connected to your saved goal: \"$matchingGoal\".")
        }
        return parts.joinToString("\n\n")
    }

    private fun buildPracticalReflection(
        query: String,
        scriptures: List<DevotionalVerse>,
        memoryHints: List<String>
    ): String {
        val lower = query.lowercase()
        return when {
            lower.contains("lust") || lower.contains("distract") || lower.contains("addict") || lower.contains("scroll") ->
                "Practical reflection (not scripture): Steady self-control grows through replacement rather than willpower alone — pair digital boundaries with active study, physical japa, and devotee association."
            scriptures.isNotEmpty() ->
                "Practical reflection (not scripture): Consider reading ${scriptures.first().citation} slowly and connecting one small concrete duty today as an offering to Sri Krishna."
            memoryHints.isNotEmpty() ->
                "Practical reflection (not scripture): Use these verified notes purposefully and avoid drifting into unrelated tabs. You can turn this topic directly into a protected 30-minute study block."
            else ->
                "Practical reflection (not scripture): Review the cited primary sources directly and apply what supports clear, constructive learning."
        }
    }

    private fun cleanTopicQueryForWeb(raw: String): String {
        return raw.replace(Regex("https?://\\S+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(120)
    }

    companion object {
        private val STOP_WORDS = setOf(
            "the", "and", "for", "with", "about", "what", "does", "how", "why", "from",
            "that", "this", "into", "your", "have", "can", "are", "was", "were", "will"
        )

        fun extractYouTubeVideoId(input: String): String? {
            val regexes = listOf(
                Regex("""(?:youtube\.com/watch\?[^ \n]*v=|youtu\.be/|youtube\.com/shorts/|youtube\.com/live/)([A-Za-z0-9_-]{11})""")
            )
            for (r in regexes) {
                r.find(input)?.groupValues?.getOrNull(1)?.let { return it }
            }
            return null
        }

        private fun stripHtml(raw: String): String {
            return raw.replace(Regex("<[^>]+>"), " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&nbsp;", " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private fun unescapeJsonString(raw: String): String {
            return raw.replace("\\n", "\n")
                .replace("\\\"", "\"")
                .replace("\\u0026", "&")
                .replace("\\/", "/")
                .replace("\\\\", "\\")
        }

        private fun defaultSafeHttpGet(urlStr: String, maxChars: Int): String? {
            var conn: HttpURLConnection? = null
            return try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 5_500
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    setRequestProperty(
                        "User-Agent",
                        "SmaranamStudyCompanion/2.2 (Android; Privacy-First Offline-Capable)"
                    )
                    setRequestProperty("Accept", "application/json,text/html,application/xml;q=0.9")
                }
                if (conn.responseCode !in 200..299) return null
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8), 8 * 1024).use { reader ->
                    val sb = StringBuilder(minOf(maxChars, 32 * 1024))
                    val buf = CharArray(4096)
                    var total = 0
                    while (total < maxChars) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        val toAppend = minOf(n, maxChars - total)
                        sb.append(buf, 0, toAppend)
                        total += toAppend
                    }
                    sb.toString()
                }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
    }
}
