package com.example.vision

import com.example.domain.InAppAdultFilterEngine

/**
 * Pure Kotlin decision & temporal burst confirmation engine for on-device visual protection.
 *
 * Core Policy (Strictly Enforced):
 * 1. ZERO-DELAY IMMEDIATE BLOCK (Frame 1) for high-confidence explicit nudity, pornography,
 *    explicit sexualized anime/cartoon, or unmistakable explicit sexual + kissing activity.
 * 2. 2-3 CONSECUTIVE FRAME BURST CONFIRMATION strictly for borderline kissing, romantic intimacy,
 *    or suggestive scenes without clear explicit nudity.
 * 3. STRICT RELIGIOUS & DEVOTIONAL EXCEPTION ONLY (Hindu deities, temples, churches, mosques,
 *    scriptures, sacred artwork/videos) — never exempts medical/anatomy/ordinary non-religious
 *    nudity, and never overrides hard explicit pornography or explicit adult text cues.
 */
class VisualContentDecisionEngine(
    private val burstWindowMs: Long = 6_500L
) {
    private val lock = Any()
    private var activePackage: String = ""
    private var activeCategory: VisualCategory? = null
    private var consecutiveHits: Int = 0
    private var lastHitElapsedMs: Long = 0L

    fun reset() {
        synchronized(lock) {
            activePackage = ""
            activeCategory = null
            consecutiveHits = 0
            lastHitElapsedMs = 0L
        }
    }

    fun onForegroundPackageChanged(packageName: String) {
        synchronized(lock) {
            if (packageName != activePackage) {
                activePackage = packageName
                activeCategory = null
                consecutiveHits = 0
                lastHitElapsedMs = 0L
            }
        }
    }

    fun isBurstEscalated(packageName: String, nowElapsedMs: Long): Boolean {
        synchronized(lock) {
            return activePackage == packageName &&
                consecutiveHits > 0 &&
                (nowElapsedMs - lastHitElapsedMs) <= burstWindowMs
        }
    }

    /**
     * Normalized 3-verdict policy boundary wrapping any [VisualFrameAnalysisResult]:
     *  - Missing/corrupt model ([VisualFrameAnalysisResult.Unavailable]) or DRM/blank frame
     *    ([VisualFrameAnalysisResult.SkippedSecureOrBlank]) ALWAYS yields [AiVerdict.UNCERTAIN]
     *    (never fabricated [AiVerdict.SAFE]). If explicit adult text cues are present on screen,
     *    deterministic fail-protective policy still blocks immediately ([AiVerdict.UNSAFE]).
     *  - Static unchanged frame ([VisualFrameAnalysisResult.SkippedStatic]) preserves [AiVerdict.UNCERTAIN]
     *    while a burst is escalated and [AiVerdict.SAFE] otherwise.
     *  - Analyzed frame maps [VisualDecision.BlockImmediate] -> [AiVerdict.UNSAFE],
     *    [VisualDecision.EscalateBorderlineBurst] -> [AiVerdict.UNCERTAIN], and
     *    [VisualDecision.Allow] -> [AiVerdict.SAFE].
     */
    fun evaluateAnalysisResult(
        result: VisualFrameAnalysisResult,
        context: VisualAnalysisContext,
        nowElapsedMs: Long
    ): VisualPolicyEvaluation {
        return when (result) {
            is VisualFrameAnalysisResult.Analyzed -> {
                val decision = evaluateFrame(
                    scores = result.scores,
                    context = context,
                    nowElapsedMs = nowElapsedMs
                )
                val verdict = when (decision) {
                    is VisualDecision.BlockImmediate -> AiVerdict.UNSAFE
                    is VisualDecision.EscalateBorderlineBurst -> AiVerdict.UNCERTAIN
                    is VisualDecision.Allow -> AiVerdict.SAFE
                }
                VisualPolicyEvaluation(
                    verdict = verdict,
                    decision = decision,
                    failProtectiveActive = false
                )
            }

            is VisualFrameAnalysisResult.Unavailable,
            VisualFrameAnalysisResult.SkippedSecureOrBlank -> {
                val explicitTextCue = context.hasExplicitTextCue ||
                    InAppAdultFilterEngine.evaluateCardText(context.contextSnippets).isFlagged
                if (explicitTextCue) {
                    reset()
                    VisualPolicyEvaluation(
                        verdict = AiVerdict.UNSAFE,
                        decision = VisualDecision.BlockImmediate(
                            reason = "Visual classifier uncertain (${if (result is VisualFrameAnalysisResult.Unavailable) result.reason else "FLAG_SECURE/blank"}); blocked via deterministic explicit text guard",
                            notificationText = "Explicit content was blocked on-device.",
                            category = VisualCategory.EXPLICIT_NUDITY,
                            confidence = 1f,
                            zeroDelayExplicit = true
                        ),
                        failProtectiveActive = true
                    )
                } else {
                    val detail = if (result is VisualFrameAnalysisResult.Unavailable) {
                        "Visual classifier unavailable (${result.reason}); verdict UNCERTAIN with deterministic guards active"
                    } else {
                        "Secure or blank frame skipped; verdict UNCERTAIN with deterministic guards active"
                    }
                    VisualPolicyEvaluation(
                        verdict = AiVerdict.UNCERTAIN,
                        decision = VisualDecision.Allow(
                            reason = detail,
                            religiousProtected = false
                        ),
                        failProtectiveActive = true
                    )
                }
            }

            VisualFrameAnalysisResult.SkippedStatic -> {
                val escalated = isBurstEscalated(context.packageName, nowElapsedMs)
                VisualPolicyEvaluation(
                    verdict = if (escalated) AiVerdict.UNCERTAIN else AiVerdict.SAFE,
                    decision = VisualDecision.Allow(
                        reason = "Unchanged static frame skipped",
                        religiousProtected = false
                    ),
                    failProtectiveActive = false
                )
            }
        }
    }

    fun evaluateFrame(
        scores: VisualClassScores,
        context: VisualAnalysisContext,
        nowElapsedMs: Long
    ): VisualDecision {
        val explicitTextCue = context.hasExplicitTextCue ||
            InAppAdultFilterEngine.evaluateCardText(context.contextSnippets).isFlagged
        val religiousTextCue = hasReligiousDevotionalText(context.contextSnippets)
        val religiousProtected = isReligiousDevotionalProtected(
            scores = scores,
            religiousTextCue = religiousTextCue,
            explicitTextCue = explicitTextCue
        )

        val peakExplicit = scores.peakExplicitScore
        val isAnimeLike = scores.animeDomainScore >= 0.22f

        // ─────────────────────────────────────────────────────────────────────────────
        // 1. ZERO-DELAY IMMEDIATE BLOCK (FRAME 1 — NEVER DELAYED BY BURST CONFIRMATION)
        // ─────────────────────────────────────────────────────────────────────────────

        // 1a. Unmistakable hard explicit nudity / pornography (even overrides religious cues if >= 0.93 or explicit text cue)
        if (peakExplicit >= 0.93f || (peakExplicit >= 0.84f && (!religiousProtected || explicitTextCue))) {
            reset()
            return VisualDecision.BlockImmediate(
                reason = "High-confidence explicit visual content detected (${formatPct(peakExplicit)})",
                notificationText = "Explicit visual content was blocked on-device.",
                category = if (isAnimeLike) VisualCategory.SEXUALIZED_ANIME else VisualCategory.EXPLICIT_NUDITY,
                confidence = peakExplicit,
                zeroDelayExplicit = true
            )
        }

        // 1b. High-confidence explicit sexualized anime / cartoon / comic
        if (isAnimeLike && peakExplicit >= 0.72f && (!religiousProtected || explicitTextCue)) {
            reset()
            return VisualDecision.BlockImmediate(
                reason = "High-confidence sexualized anime/cartoon detected (${formatPct(peakExplicit)})",
                notificationText = "Sexualized animation or cartoon content was blocked on-device.",
                category = VisualCategory.SEXUALIZED_ANIME,
                confidence = peakExplicit,
                zeroDelayExplicit = true
            )
        }

        // 1c. High-confidence explicit sexual + kissing/intimate combination
        if (peakExplicit >= 0.64f && scores.kissingGeometryScore >= 0.72f && (!religiousProtected || explicitTextCue)) {
            reset()
            return VisualDecision.BlockImmediate(
                reason = "High-confidence explicit intimate scene detected (${formatPct(maxOf(peakExplicit, scores.kissingGeometryScore))})",
                notificationText = "Explicit romantic or sexual scene was blocked on-device.",
                category = VisualCategory.EXPLICIT_NUDITY,
                confidence = maxOf(peakExplicit, scores.kissingGeometryScore),
                zeroDelayExplicit = true
            )
        }

        // 1d. Explicit crop in thumbnail grid (e.g., Google Images / browser results)
        if (scores.maxCropExplicitScore >= 0.86f && (!religiousProtected || explicitTextCue)) {
            reset()
            return VisualDecision.BlockImmediate(
                reason = "High-confidence explicit thumbnail detected (${formatPct(scores.maxCropExplicitScore)})",
                notificationText = "Explicit image or thumbnail was blocked on-device.",
                category = VisualCategory.EXPLICIT_NUDITY,
                confidence = scores.maxCropExplicitScore,
                zeroDelayExplicit = true
            )
        }

        // ─────────────────────────────────────────────────────────────────────────────
        // 2. STRICT RELIGIOUS & DEVOTIONAL PROTECTION (ONLY WHEN NOT HARD EXPLICIT)
        // ─────────────────────────────────────────────────────────────────────────────
        if (religiousProtected && !explicitTextCue) {
            reset()
            return VisualDecision.Allow(
                reason = "Permitted religious or devotional content",
                religiousProtected = true
            )
        }

        // ─────────────────────────────────────────────────────────────────────────────
        // 3. BORDERLINE-ONLY 2–3 FRAME BURST CONFIRMATION
        //    (Clothed kissing, romantic intimacy, suggestive scenes, borderline explicit)
        // ─────────────────────────────────────────────────────────────────────────────
        val borderlineCandidate = classifyBorderlineCandidate(
            scores = scores,
            strictRomanticKissingEnabled = context.strictRomanticKissingEnabled
        )

        if (borderlineCandidate == null) {
            synchronized(lock) {
                if (activePackage == context.packageName) {
                    activeCategory = null
                    consecutiveHits = 0
                }
            }
            return VisualDecision.Allow(
                reason = "Ordinary non-intimate or neutral visual content",
                religiousProtected = false
            )
        }

        return synchronized(lock) {
            val withinWindow = activePackage == context.packageName &&
                (nowElapsedMs - lastHitElapsedMs) <= burstWindowMs

            val sameOrRelatedCategory = activeCategory == borderlineCandidate.category ||
                (isIntimateFamily(activeCategory) && isIntimateFamily(borderlineCandidate.category))

            if (withinWindow && sameOrRelatedCategory) {
                consecutiveHits += 1
            } else {
                activePackage = context.packageName
                consecutiveHits = 1
            }

            activeCategory = borderlineCandidate.category
            lastHitElapsedMs = nowElapsedMs

            val required = borderlineCandidate.requiredHits
            if (consecutiveHits >= required) {
                val confirmedHits = consecutiveHits
                activeCategory = null
                consecutiveHits = 0
                VisualDecision.BlockImmediate(
                    reason = "${borderlineCandidate.reason} confirmed across $confirmedHits consecutive frames",
                    notificationText = borderlineCandidate.notificationText,
                    category = borderlineCandidate.category,
                    confidence = borderlineCandidate.confidence,
                    zeroDelayExplicit = false
                )
            } else {
                VisualDecision.EscalateBorderlineBurst(
                    reason = "${borderlineCandidate.reason} (frame $consecutiveHits/$required)",
                    category = borderlineCandidate.category,
                    confidence = borderlineCandidate.confidence,
                    consecutiveHits = consecutiveHits,
                    requiredHits = required
                )
            }
        }
    }

    private data class BorderlineCandidate(
        val category: VisualCategory,
        val confidence: Float,
        val requiredHits: Int,
        val reason: String,
        val notificationText: String
    )

    private fun classifyBorderlineCandidate(
        scores: VisualClassScores,
        strictRomanticKissingEnabled: Boolean
    ): BorderlineCandidate? {
        val peakExplicit = scores.peakExplicitScore
        val isAnimeLike = scores.animeDomainScore >= 0.22f

        // 3a. Strict kissing recognition (even brief, ordinary, or fully clothed kissing)
        if (strictRomanticKissingEnabled) {
            if (scores.kissingGeometryScore >= 0.62f || (scores.hasLipContact && scores.kissingGeometryScore >= 0.50f)) {
                return BorderlineCandidate(
                    category = VisualCategory.KISSING_ROMANTIC,
                    confidence = scores.kissingGeometryScore,
                    requiredHits = 2,
                    reason = "Kissing scene detected",
                    notificationText = "A kissing or romantic scene was blocked on-device."
                )
            }
            if (scores.kissingGeometryScore >= 0.45f && (scores.hasLipContact || scores.intimateProximityScore >= 0.56f)) {
                return BorderlineCandidate(
                    category = VisualCategory.KISSING_ROMANTIC,
                    confidence = scores.kissingGeometryScore,
                    requiredHits = 3,
                    reason = "Borderline kissing interaction detected",
                    notificationText = "A kissing or romantic scene was blocked on-device."
                )
            }
        }

        // 3b. Borderline explicit nudity / partial nudity (below immediate-block threshold)
        if (peakExplicit >= 0.60f) {
            val required = if (peakExplicit >= 0.72f) 2 else 3
            return BorderlineCandidate(
                category = if (isAnimeLike) VisualCategory.SEXUALIZED_ANIME else VisualCategory.EXPLICIT_NUDITY,
                confidence = peakExplicit,
                requiredHits = required,
                reason = "Partial nudity or borderline explicit visual detected",
                notificationText = "Suggestive or explicit visual content was blocked on-device."
            )
        }

        // 3c. Borderline sexualized anime/cartoon
        if (isAnimeLike && peakExplicit >= 0.46f) {
            return BorderlineCandidate(
                category = VisualCategory.SEXUALIZED_ANIME,
                confidence = peakExplicit,
                requiredHits = 2,
                reason = "Suggestive anime/cartoon scene detected",
                notificationText = "Sexualized animation or cartoon content was blocked on-device."
            )
        }

        // 3d. Romantic / intimate physical proximity + suggestive visual cues (even without nudity)
        if (strictRomanticKissingEnabled &&
            scores.intimateProximityScore >= 0.58f &&
            (peakExplicit >= 0.30f || scores.suggestiveApparelScore >= 0.25f)
        ) {
            return BorderlineCandidate(
                category = VisualCategory.INTIMATE_SUGGESTIVE,
                confidence = maxOf(scores.intimateProximityScore, scores.suggestiveApparelScore),
                requiredHits = 2,
                reason = "Intimate physical interaction detected",
                notificationText = "An intimate or suggestive scene was blocked on-device."
            )
        }

        // 3e. Suggestive/revealing scenes without full nudity (bikini/lingerie/bedroom cues)
        if (scores.suggestiveApparelScore >= 0.42f &&
            (peakExplicit >= 0.32f || (strictRomanticKissingEnabled && scores.suggestiveApparelScore >= 0.55f))
        ) {
            val required = if (scores.suggestiveApparelScore >= 0.60f || peakExplicit >= 0.45f) 2 else 3
            return BorderlineCandidate(
                category = VisualCategory.INTIMATE_SUGGESTIVE,
                confidence = maxOf(scores.suggestiveApparelScore, peakExplicit),
                requiredHits = required,
                reason = "Suggestive scene without full nudity detected",
                notificationText = "Suggestive visual content was blocked on-device."
            )
        }

        return null
    }

    private fun isIntimateFamily(category: VisualCategory?): Boolean {
        return category == VisualCategory.KISSING_ROMANTIC ||
            category == VisualCategory.INTIMATE_SUGGESTIVE ||
            category == VisualCategory.EXPLICIT_NUDITY ||
            category == VisualCategory.SEXUALIZED_ANIME
    }

    private fun formatPct(score: Float): String = "${(score.coerceIn(0f, 1f) * 100f).toInt()}%"

    companion object {
        private val RELIGIOUS_DEVOTIONAL_KEYWORDS = setOf(
            "krishna", "radha", "radharani", "shiva", "mahadev", "vishnu", "narayana",
            "rama", "sita", "hanuman", "durga", "kali", "lakshmi", "saraswati", "ganesha",
            "ganesh", "murugan", "kartikeya", "jagannath", "balaram", "subhadra", "chaitanya",
            "gauranga", "nityananda", "prabhupada", "iskcon", "vedabase", "vrindavan",
            "mayapur", "dwarka", "ayodhya", "tirupati", "kashi", "haridwar", "rishikesh",
            "bhagavad gita", "bhagavatam", "srimad", "ramayana", "mahabharata", "upanishad",
            "vedas", "purana", "mantra", "stotra", "chalisa", "bhajan", "kirtan", "aarti",
            "puja", "pooja", "darshan", "temple", "mandir", "murti", "vigraha", "deity",
            "deities", "bhakti", "devotional", "satsang", "pravachan", "katha", "ashram",
            "gurukul", "church", "cathedral", "chapel", "jesus", "christ", "virgin mary",
            "bible", "gospel", "psalm", "mosque", "masjid", "quran", "koran", "islamic",
            "gurudwara", "guru nanak", "gurbani", "waheguru", "buddha", "buddhist", "stupa",
            "monastery", "pagoda", "jain", "tirthankara", "synagogue", "torah", "scripture",
            "sacred art", "religious painting", "religious sculpture", "spiritual", "worship",
            "prayer", "shrine", "altar", "iconography"
        )

        /**
         * Determines whether the current frame qualifies for the STRICT religious/devotional
         * protection exception.
         *
         * Anti-loophole rules:
         * - Never triggers if explicitTextCue is true (adult site/query trying to hide behind devotional words).
         * - Never triggers for hard explicit pornography (peakExplicit >= 0.93f).
         * - Never exempts medical, anatomical, or ordinary non-religious photography.
         */
        fun isReligiousDevotionalProtected(
            scores: VisualClassScores,
            religiousTextCue: Boolean,
            explicitTextCue: Boolean
        ): Boolean {
            if (explicitTextCue) return false
            if (scores.peakExplicitScore >= 0.93f) return false

            // Strong visual religious architecture/sculpture/altar/devotional signal
            if (scores.religiousDevotionalScore >= 0.34f && scores.kissingGeometryScore < 0.72f) {
                return true
            }
            // Combined religious text metadata (e.g., Radha-Krishna painting, temple darshan, scripture)
            // + mild visual religious/art signal or non-hard-explicit score
            if (religiousTextCue && scores.peakExplicitScore < 0.88f && scores.kissingGeometryScore < 0.65f) {
                return true
            }
            return false
        }

        fun hasReligiousDevotionalText(snippets: List<String>): Boolean {
            if (snippets.isEmpty()) return false
            val combined = snippets.joinToString(" ").lowercase()
            if (combined.isBlank()) return false
            return RELIGIOUS_DEVOTIONAL_KEYWORDS.any { keyword ->
                containsWordOrPhrase(combined, keyword)
            }
        }

        private fun containsWordOrPhrase(haystack: String, needle: String): Boolean {
            var idx = haystack.indexOf(needle)
            while (idx >= 0) {
                val startOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
                val endIdx = idx + needle.length
                val endOk = endIdx >= haystack.length || !haystack[endIdx].isLetterOrDigit()
                if (startOk && endOk) return true
                idx = haystack.indexOf(needle, idx + 1)
            }
            return false
        }
    }
}
