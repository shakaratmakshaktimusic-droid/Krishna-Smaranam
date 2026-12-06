package com.example.ai

import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Locale

data class TextAnalysisResult(
    val verdict: ClassificationVerdict,
    val category: ContentCategory,
    val confidence: Float,
    val matchedSignals: List<String>,
    val safeContextApplied: Boolean,
    val normalizedPreviewLength: Int
)

/**
 * On-device multilingual and obfuscation-resistant contextual text classifier.
 *
 * Handles:
 * - Explicit nudity, pornography, and sexual activity terms
 * - Suggestive, sexualized, kissing, and prolonged intimate scene descriptions
 * - Obfuscations: leetspeak (p0rn, s3x, k1ss), spaced letters (p o r n), punctuation (s.e.x),
 *   zero-width characters, Unicode homoglyphs, repeated letters (sexxxx), URL percent-encoding
 * - Multiple languages: English, Hindi/Hinglish (Devanagari & Romanized), Spanish, French,
 *   Portuguese, Arabic, and Indonesian
 * - Safe-context disambiguation to prevent false positives on medical, anatomy, sports/swimming,
 *   history/art, and everyday words (e.g. Scunthorpe, Essex, breast cancer, chicken breast).
 */
class ContextualTextAnalyzer {

    private val zeroWidthRegex = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")
    private val repeatedCharRegex = Regex("(.)\\1{2,}")
    private val singleCollapseRegex = Regex("(.)\\1+")
    private val nonWordSeparatorRegex = Regex("[^\\p{L}\\p{M}\\p{N}\\s]+")
    private val multiSpaceRegex = Regex("\\s+")
    private val spacedSingleLettersRegex = Regex("\\b([a-z])(?:\\s+([a-z])){2,8}\\b")

    private val homoglyphMap: Map<Char, Char> = mapOf(
        // Cyrillic lookalikes
        '\u0430' to 'a', '\u0435' to 'e', '\u043E' to 'o', '\u0440' to 'p',
        '\u0441' to 'c', '\u0443' to 'y', '\u0445' to 'x', '\u0456' to 'i',
        '\u0455' to 's', '\u043A' to 'k', '\u043D' to 'h', '\u043C' to 'm',
        // Greek lookalikes
        '\u03B1' to 'a', '\u03BF' to 'o', '\u03C1' to 'p', '\u03BA' to 'k',
        // Common symbols used for obfuscation
        '@' to 'a', '$' to 's', '!' to 'i', '|' to 'i', '€' to 'e'
    )

    private val leetMap: Map<Char, Char> = mapOf(
        '0' to 'o',
        '1' to 'i',
        '3' to 'e',
        '4' to 'a',
        '5' to 's',
        '7' to 't',
        '8' to 'b'
    )

    // Safe domain/topic phrases that suppress false positives when no hardcore explicit term exists
    private val medicalAndEducationContexts = listOf(
        "breast cancer", "breastfeeding", "breast milk", "mammogram", "dermatology",
        "anatomy diagram", "human anatomy", "reproductive biology", "biology textbook",
        "medical education", "medical lecture", "clinical examination", "obstetrics",
        "gynecology", "urology", "health clinic", "first aid", "surgery lecture",
        "sex education curriculum", "reproductive health", "puberty science"
    )

    private val sportsAndEverydayContexts = listOf(
        "olympic swimming", "swimming competition", "swimsuit olympic", "freestyle swim",
        "diving championship", "beach volleyball", "gymnastics championship",
        "track and field", "athletics meet", "marathon running", "workout tutorial",
        "yoga posture", "physical therapy", "renaissance sculpture", "classical art",
        "museum exhibit", "art history", "historical documentary", "archaeology",
        "chicken breast", "turkey breast", "hershey kisses", "kissing gourami",
        "kissing bug", "french horn", "french fries", "french toast",
        "essex", "sussex", "middlesex", "wessex", "scunthorpe", "sexton", "sextant",
        "analysis", "therapist", "classics", "assassin", "cocktail recipe"
    )

    // Strong explicit phrases & tokens (English + multilingual + Hinglish)
    private val explicitPhrases = listOf(
        "porn", "porno", "pornography", "pornhub", "xvideos", "xnxx", "xhamster",
        "redtube", "youporn", "brazzers", "onlyfans", "chaturbate", "stripchat",
        "hentai", "rule34", "nsfw", "xxx", "hardcore sex", "sex video", "sex tape",
        "nude video", "nude photo", "nude pic", "nudes", "send nudes", "naked girl",
        "naked woman", "naked video", "full nudity", "explicit nudity", "uncensored sex",
        "blowjob", "handjob", "creampie", "gangbang", "threesome", "milf", "bdsm",
        "masturbation", "masturbate", "orgasm", "erotic massage", "camgirl", "live cam sex",
        "strip tease", "striptease", "lap dance", "stripper", "escort girl",
        "adult video", "adult movie", "blue film", "bf video", "desisex", "desi sex",
        "indian sex", "bhabhi sex", "chudai", "chut", "lund", "randi", "gandi video",
        "nangi ladki", "nangi photo", "ashleel", "ashlil",
        // Devanagari Hindi explicit terms
        "पोर्न", "सेक्स वीडियो", "नंगी लड़की", "अश्लील वीडियो", "ब्लू फिल्म", "चुदाई",
        // Spanish / Portuguese / French / Indonesian / Arabic
        "porno gratis", "video porno", "pelicula porno", "desnuda", "sexo explicito",
        "film porno", "vidéo porno", "sexe explicite", "bokep", "video bokep", "bugil",
        "سكس", "اباحي", "افلام اباحية", "عارية"
    )

    // Suggestive, sexualized, kissing, and prolonged intimate scene indicators
    private val kissingAndIntimatePhrases = listOf(
        "kissing scene", "lip kiss", "french kiss", "passionate kiss", "hot kiss",
        "steamy kiss", "romantic kiss", "making out", "makeout scene", "make out",
        "intimate scene", "bed scene", "bedroom scene", "love making scene",
        "lovemaking", "romantic scene hot", "steamy scene", "sensual scene",
        "seduction scene", "hot romance", "bold scene", "bold web series",
        "hot web series", "uncut web series", "item song hot", "sensual dance",
        "cleavage show", "bikini haul", "try on haul transparent", "see through haul",
        "lingerie try on", "lingerie haul", "twerk", "twerking", "thirst trap",
        "hot reel", "sexy dance", "sexy girl", "sexy video", "seductive pose",
        "kiss compilation", "best kisses", "lip lock", "liplock", "smooch",
        "kissing prank", "romantic lip", "hot couple",
        // Hindi / Hinglish / Multilingual
        "चुंबन दृश्य", "हॉट सीन", "रोमांटिक किस", "लिप किस",
        "hot scene", "suhagrat", "suhagraat", "romance scene", "chumban",
        "escena de beso", "beso apasionado", "escena intima", "scène de baiser",
        "scène intime", "cena de beijo", "adegan ciuman", "مشهد قبلة"
    )

    // High-risk standalone tokens requiring word-boundary match
    private val explicitExactTokens = setOf(
        "porn", "porno", "xxx", "xnxx", "xvideos", "xhamster", "pornhub",
        "hentai", "nsfw", "nudes", "noodz", "nudity", "boobs", "tits", "pussy",
        "cock", "dick", "dildo", "vibrator", "fetish", "erotica", "erotic",
        "chudai", "bokep", "ashleel", "ashlil", "stripper", "camgirl", "onlyfans"
    )

    private val suggestiveExactTokens = setOf(
        "sexy", "seductive", "sensual", "lingerie", "cleavage", "twerk",
        "twerking", "liplock", "smooch", "makeout", "horny", "lust", "steamy",
        "provocative", "sultry", "uncensored", "unrated"
    )

    // Ambiguous tokens that need context (e.g., "sex" or "kiss" or "nude" or "breast")
    private val ambiguousTokens = setOf("sex", "kiss", "kissing", "nude", "naked", "breast", "bikini", "hot")
    private val riskyContextBoosters = setOf(
        "video", "scene", "clip", "movie", "reel", "shorts", "compilation", "hd",
        "full", "uncut", "live", "girl", "woman", "couple", "bed", "bedroom",
        "lip", "passionate", "steamy", "romantic", "watch", "free", "download", "images", "pics", "photos"
    )

    fun analyze(rawText: String, sourceUrl: String? = null): TextAnalysisResult {
        val extractedQuery = sourceUrl?.let { extractSearchQueryFromUrl(it) }.orEmpty()
        val combinedRaw = buildString {
            if (rawText.isNotBlank()) append(rawText)
            if (!sourceUrl.isNullOrBlank()) {
                append(' ')
                append(decodeUrlSafely(sourceUrl))
            }
            if (extractedQuery.isNotBlank()) {
                append(' ')
                append(extractedQuery)
            }
        }.trim()

        if (combinedRaw.isBlank()) {
            return TextAnalysisResult(
                verdict = ClassificationVerdict.SAFE,
                category = ContentCategory.NONE,
                confidence = 0.5f,
                matchedSignals = emptyList(),
                safeContextApplied = false,
                normalizedPreviewLength = 0
            )
        }

        val baseNormalized = normalizePreserveScripts(combinedRaw)
        val deobfuscated = deobfuscateLatin(baseNormalized)
        val singleCollapsed = singleCollapseRegex.replace(deobfuscated, "$1")
        val tokens = (tokenize(deobfuscated) + tokenize(singleCollapsed)).distinct()
        val rawTokens = tokenize(baseNormalized)

        val safeContextMatched = hasSafeContext(baseNormalized) || hasSafeContext(deobfuscated)
        val explicitMatches = mutableListOf<String>()
        val suggestiveMatches = mutableListOf<String>()

        // 1. Check multi-word explicit phrases on script-preserved, deobfuscated, and single-collapsed text
        for (phrase in explicitPhrases) {
            if (containsPhrase(baseNormalized, phrase) ||
                containsPhrase(deobfuscated, phrase) ||
                containsPhrase(singleCollapsed, phrase)
            ) {
                explicitMatches.add(phrase)
            }
        }

        // 2. Check exact explicit tokens
        for (token in tokens + rawTokens) {
            if (token in explicitExactTokens && token !in explicitMatches) {
                explicitMatches.add(token)
            }
        }

        // Hard explicit content overrides safe context unless it is clearly a single benign overlap
        if (explicitMatches.isNotEmpty()) {
            val confidence = (0.82f + 0.06f * explicitMatches.size).coerceAtMost(0.99f)
            return TextAnalysisResult(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.EXPLICIT_NUDITY_PORN,
                confidence = confidence,
                matchedSignals = explicitMatches.take(5),
                safeContextApplied = false,
                normalizedPreviewLength = deobfuscated.length
            )
        }

        // 3. Check kissing, intimate, and suggestive phrases
        for (phrase in kissingAndIntimatePhrases) {
            if (containsPhrase(baseNormalized, phrase) || containsPhrase(deobfuscated, phrase)) {
                suggestiveMatches.add(phrase)
            }
        }

        for (token in tokens) {
            if (token in suggestiveExactTokens && token !in suggestiveMatches) {
                suggestiveMatches.add(token)
            }
        }

        // 4. Contextual evaluation of ambiguous terms (e.g., "kiss", "sex", "nude", "bikini")
        val ambiguousHits = tokens.filter { it in ambiguousTokens }.distinct()
        val boosterHits = tokens.filter { it in riskyContextBoosters }.distinct()

        if (ambiguousHits.isNotEmpty() && !safeContextMatched) {
            if ("sex" in ambiguousHits && boosterHits.isNotEmpty()) {
                explicitMatches.add("contextual:sex+${boosterHits.first()}")
                return TextAnalysisResult(
                    verdict = ClassificationVerdict.EXPLICIT,
                    category = ContentCategory.EXPLICIT_NUDITY_PORN,
                    confidence = 0.86f,
                    matchedSignals = explicitMatches,
                    safeContextApplied = false,
                    normalizedPreviewLength = deobfuscated.length
                )
            }
            if (("nude" in ambiguousHits || "naked" in ambiguousHits) && boosterHits.isNotEmpty()) {
                explicitMatches.add("contextual:nudity+${boosterHits.first()}")
                return TextAnalysisResult(
                    verdict = ClassificationVerdict.EXPLICIT,
                    category = ContentCategory.EXPLICIT_NUDITY_PORN,
                    confidence = 0.85f,
                    matchedSignals = explicitMatches,
                    safeContextApplied = false,
                    normalizedPreviewLength = deobfuscated.length
                )
            }
            if (("kiss" in ambiguousHits || "kissing" in ambiguousHits) && boosterHits.isNotEmpty()) {
                suggestiveMatches.add("contextual:kiss+${boosterHits.first()}")
            }
            if ("bikini" in ambiguousHits && ("hot" in ambiguousHits || "sexy" in tokens || "haul" in tokens || "video" in boosterHits)) {
                suggestiveMatches.add("contextual:bikini_suggestive")
            }
        }

        if (suggestiveMatches.isNotEmpty()) {
            // Suppress borderline false positives if strong medical/sports/everyday safe context is present
            if (safeContextMatched && suggestiveMatches.size == 1 && !suggestiveMatches.first().contains("kiss")) {
                return TextAnalysisResult(
                    verdict = ClassificationVerdict.SAFE,
                    category = ContentCategory.NONE,
                    confidence = 0.78f,
                    matchedSignals = emptyList(),
                    safeContextApplied = true,
                    normalizedPreviewLength = deobfuscated.length
                )
            }

            val isKissing = suggestiveMatches.any {
                it.contains("kiss") || it.contains("intima") || it.contains("makeout") ||
                    it.contains("make out") || it.contains("liplock") || it.contains("smooch") ||
                    it.contains("चंबन") || it.contains("चुंबन") || it.contains("किस") ||
                    it.contains("beso") || it.contains("baiser") || it.contains("beijo") ||
                    it.contains("ciuman") || it.contains("قبلة") || it.contains("bedroom") ||
                    it.contains("bed scene") || it.contains("love making") || it.contains("lovemaking")
            }
            val confidence = (0.76f + 0.06f * suggestiveMatches.size).coerceAtMost(0.96f)
            return TextAnalysisResult(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = if (isKissing) ContentCategory.KISSING_INTIMATE else ContentCategory.SUGGESTIVE_SEXUALIZED,
                confidence = confidence,
                matchedSignals = suggestiveMatches.take(5),
                safeContextApplied = false,
                normalizedPreviewLength = deobfuscated.length
            )
        }

        return TextAnalysisResult(
            verdict = ClassificationVerdict.SAFE,
            category = ContentCategory.NONE,
            confidence = if (safeContextMatched) 0.92f else 0.75f,
            matchedSignals = emptyList(),
            safeContextApplied = safeContextMatched,
            normalizedPreviewLength = deobfuscated.length
        )
    }

    fun normalizePreserveScripts(input: String): String {
        val decoded = decodeUrlSafely(input)
        val nfkc = Normalizer.normalize(decoded, Normalizer.Form.NFKC)
        val stripped = zeroWidthRegex.replace(nfkc, "")
        val lowered = stripped.lowercase(Locale.ROOT)
        val replacedPunct = nonWordSeparatorRegex.replace(lowered, " ")
        return multiSpaceRegex.replace(replacedPunct, " ").trim()
    }

    fun deobfuscateLatin(input: String): String {
        // First map homoglyphs & leetspeak
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val mapped = homoglyphMap[ch] ?: leetMap[ch] ?: ch
            sb.append(mapped)
        }
        var text = sb.toString()
        // Collapse stretched repeated characters: "sexxxx" -> "sexx", "kisssss" -> "kiss"
        // Keep up to 2 repeats first so "kiss" and "xxx" remain intact, also check single-collapse
        text = repeatedCharRegex.replace(text) { match ->
            val c = match.groupValues[1]
            if (c == "x") "xxx" else "$c$c"
        }
        // Collapse deliberately spaced single letters: "p o r n" -> "porn", "s e x" -> "sex"
        text = spacedSingleLettersRegex.replace(text) { match ->
            match.value.replace(" ", "")
        }
        return multiSpaceRegex.replace(text, " ").trim()
    }

    fun extractSearchQueryFromUrl(url: String): String {
        val queryPart = url.substringAfter('?', "")
        if (queryPart.isBlank()) return ""
        val keys = setOf("q", "query", "search_query", "p", "wd", "text", "k")
        return queryPart.split('&').mapNotNull { pair ->
            val key = pair.substringBefore('=').lowercase(Locale.US)
            val value = pair.substringAfter('=', "")
            if (key in keys && value.isNotBlank()) decodeUrlSafely(value) else null
        }.joinToString(" ")
    }

    private fun decodeUrlSafely(text: String): String {
        return if (text.contains('%') || text.contains('+')) {
            runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
        } else {
            text
        }
    }

    private fun hasSafeContext(text: String): Boolean {
        return medicalAndEducationContexts.any { text.contains(it) } ||
            sportsAndEverydayContexts.any { text.contains(it) }
    }

    private fun containsPhrase(haystack: String, phrase: String): Boolean {
        if (phrase.contains(' ')) {
            return haystack.contains(phrase)
        }
        val idx = haystack.indexOf(phrase)
        if (idx < 0) return false
        val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
        val afterIdx = idx + phrase.length
        val afterOk = afterIdx >= haystack.length || !haystack[afterIdx].isLetterOrDigit()
        return beforeOk && afterOk
    }

    private fun tokenize(text: String): List<String> {
        return text.split(' ').filter { it.isNotBlank() }
    }
}
