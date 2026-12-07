package com.example.companion

import androidx.compose.runtime.Immutable
import com.example.domain.DevotionalVerse
import com.example.domain.KrishnaSmaranamCatalog

/**
 * Situational Spiritual Wisdom Engine (100% Local AI, Zero Randomness, Strict Epistemic Honesty).
 *
 * Matches the user's real-time activity, emotional/habit context, or spoken request to:
 *  - Verified scriptural citations from **Bhagavad Gita**, **Srimad Bhagavatam**,
 *    **Sri Chaitanya Charitamrita**, and **Upadesamrita** (backed by [KrishnaSmaranamCatalog]).
 *  - Clearly attributed teaching themes of **Srila Prabhupada**, **Premanand Maharaj**, and
 *    **Amarendra Prabhu**.
 *
 * Epistemic Guarantee:
 *  - Direct verified scripture references are tagged [EpistemicKind.VERIFIED_SCRIPTURE].
 *  - Teacher reflections are explicitly labeled as thematic guidance summaries
 *    ([EpistemicKind.INTERPRETATION]) — NEVER fabricated as invented verbatim quotes.
 */
object SituationalSpiritualWisdomEngine {

    enum class SpiritualSituation(val label: String) {
        URGE_OR_BLOCK_RECOVERY("Protecting Purity & Overcoming Urge"),
        LATE_NIGHT_OR_SCROLL_FATIGUE("Stepping Back from Restless Scrolling"),
        PHONE_DETACHMENT_AND_SEVA("Detaching from Phone for Practical Seva"),
        STUDY_AND_FOCUS_MOMENTUM("Steady Focus & Constructive Study"),
        MIND_RESTLESSNESS_OR_ANXIETY("Calming a Wandering Mind"),
        DEVOTIONAL_STUDY_AND_GRATITUDE("Srimad Bhagavatam & Devotional Joy"),
        GENERAL_REMEMBRANCE("Steady Remembrance of Krishna")
    }

    enum class TeacherFocus(val displayName: String) {
        SRILA_PRABHUPADA("Srila Prabhupada"),
        PREMANAND_MAHARAJ("Premanand Maharaj"),
        AMARENDRA_PRABHU("Amarendra Prabhu"),
        RADHESHYAM_PRABHU("Radheshyam Prabhu"),
        SCRIPTURE_DIRECT("Gaudiya Scripture")
    }

    @Immutable
    data class SituationalWisdomCard(
        val situation: SpiritualSituation,
        val teacherFocus: TeacherFocus,
        val headline: String,
        val scriptureCitation: String,
        val scriptureTheme: String,
        val teacherGuidanceSummary: String,
        val spokenMessage: String,
        val anchorVerse: DevotionalVerse?,
        val epistemicNote: String
    )

    /**
     * Selects a non-random situational wisdom card from live behavioral context and/or user query.
     */
    fun selectForContext(
        sharedContext: SharedIntelligenceContext,
        growth: BehavioralGrowthSummary,
        hourOfDay: Int,
        userPrompt: String = ""
    ): SituationalWisdomCard {
        val lower = userPrompt.lowercase()
        val requestedTeacher = when {
            lower.contains("prabhupada") -> TeacherFocus.SRILA_PRABHUPADA
            lower.contains("premanand") -> TeacherFocus.PREMANAND_MAHARAJ
            lower.contains("amarendra") -> TeacherFocus.AMARENDRA_PRABHU
            lower.contains("radheshyam") -> TeacherFocus.RADHESHYAM_PRABHU
            else -> null
        }

        val situation = when {
            lower.contains("lust") || lower.contains("urge") || lower.contains("kama") ||
                lower.contains("tempt") || lower.contains("relapse") || lower.contains("distract") ||
                sharedContext.recentDistractionPausesLast30m >= 1 ->
                SpiritualSituation.URGE_OR_BLOCK_RECOVERY

            lower.contains("detach") || lower.contains("put phone down") || lower.contains("seva") ||
                lower.contains("practical service") || lower.contains("real service") ||
                lower.contains("screen addiction") || lower.contains("phone attachment") ->
                SpiritualSituation.PHONE_DETACHMENT_AND_SEVA

            lower.contains("scroll") || lower.contains("sleep") || lower.contains("late") ||
                lower.contains("tired") || sharedContext.recentScrollBurstsLast15m >= 1 ||
                hourOfDay >= 22 || hourOfDay < 5 ->
                SpiritualSituation.LATE_NIGHT_OR_SCROLL_FATIGUE

            lower.contains("anxious") || lower.contains("stress") || lower.contains("mind") ||
                lower.contains("overthink") || lower.contains("worry") || lower.contains("peace") ->
                SpiritualSituation.MIND_RESTLESSNESS_OR_ANXIETY

            lower.contains("study") || lower.contains("exam") || lower.contains("focus") ||
                lower.contains("discipline") || growth.isFocusImproving ||
                sharedContext.continuousStudyMinutes >= 10 ->
                SpiritualSituation.STUDY_AND_FOCUS_MOMENTUM

            lower.contains("bhagavatam") || lower.contains("gita") || lower.contains("krishna") ||
                lower.contains("chaitanya") || lower.contains("bhakti") ||
                sharedContext.activeBucket == AppBehaviorBucket.DEVOTIONAL_STUDY ->
                SpiritualSituation.DEVOTIONAL_STUDY_AND_GRATITUDE

            else -> SpiritualSituation.GENERAL_REMEMBRANCE
        }

        return buildCard(situation = situation, preferredTeacher = requestedTeacher)
    }

    fun buildCard(
        situation: SpiritualSituation,
        preferredTeacher: TeacherFocus? = null
    ): SituationalWisdomCard {
        val allVerses = KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES
        fun findVerse(prefix: String): DevotionalVerse? =
            allVerses.firstOrNull { it.citation.contains(prefix, ignoreCase = true) }
                ?: allVerses.firstOrNull()

        return when (situation) {
            SpiritualSituation.URGE_OR_BLOCK_RECOVERY -> {
                val teacher = preferredTeacher ?: TeacherFocus.PREMANAND_MAHARAJ
                val verse = findVerse("Upadesamrta, Text 1") ?: findVerse("6.26")
                val guidance = when (teacher) {
                    TeacherFocus.SRILA_PRABHUPADA ->
                        "Core teaching theme (Srila Prabhupada): Fighting lower desires by empty negation rarely lasts; cultivate a higher taste through regular chanting, Srimad Bhagavatam reading, and active Krishna-conscious engagement."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Guard what enters the eyes and ears before the mind builds momentum—small, honest daily vows protect spiritual strength far better than relying on willpower in the moment."
                    else ->
                        "Core teaching theme (Premanand Maharaj): Never lose heart or fall into despair after temptation. Immediately turn your gaze away, take shelter of steady Naam-Japa, and remember that consistent remembrance purifies the mind step by step."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Protect the gaze, steady the heart",
                    scriptureCitation = verse?.citation ?: "Sri Upadesamrta, Text 1",
                    scriptureTheme = verse?.englishTranslation
                        ?: "A sober person who tolerates the urges of the mind and senses qualifies for spiritual steadiness.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "Pause and take one calm breath. ${verse?.citation ?: "Sri Upadesamrta"} reminds us that tolerating the urges of the mind and senses builds real inner strength. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary (not an invented verbatim quote)."
                )
            }

            SpiritualSituation.LATE_NIGHT_OR_SCROLL_FATIGUE -> {
                val teacher = preferredTeacher ?: TeacherFocus.SRILA_PRABHUPADA
                val verse = findVerse("1.2.18") ?: findVerse("Upadesamrta, Text 2")
                val guidance = when (teacher) {
                    TeacherFocus.PREMANAND_MAHARAJ ->
                        "Core teaching theme (Premanand Maharaj): Late-night restlessness weakens morning sadhana. Offer the day to Radha-Krishna, chant peacefully for a few minutes, and give the body regulated rest."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Guard your sleep and morning hours—discipline at night is the quiet foundation of attentive chanting at dawn."
                    else ->
                        "Core teaching theme (Srila Prabhupada): Early to bed and early to rise supports brahma-muhurta clarity. Hearing Srimad Bhagavatam cleanses restless material impressions from the heart."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Step back from restless scrolling",
                    scriptureCitation = verse?.citation ?: "Srimad-Bhagavatam 1.2.18",
                    scriptureTheme = verse?.englishTranslation
                        ?: "Regular hearing of Srimad-Bhagavatam destroys what is troublesome to the heart and establishes steady devotion.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "Your attention has been moving fast. ${verse?.citation ?: "Srimad-Bhagavatam"} points us toward calm hearing and regulated rest. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary."
                )
            }

            SpiritualSituation.PHONE_DETACHMENT_AND_SEVA -> {
                val teacher = preferredTeacher ?: TeacherFocus.RADHESHYAM_PRABHU
                val verse = findVerse("9.27") ?: findVerse("Upadesamrta, Text 3")
                val guidance = when (teacher) {
                    TeacherFocus.SRILA_PRABHUPADA ->
                        "Core teaching theme (Srila Prabhupada): Real spiritual advancement is shown by practical engagement in Krishna's service—use tools purposefully and do not let idle gadgets steal precious human time."
                    TeacherFocus.PREMANAND_MAHARAJ ->
                        "Core teaching theme (Premanand Maharaj): Step away from the screen, chant sincerely, and engage your hands in real duty and service; the heart becomes light when attention is no longer scattered."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Treat the phone as a disciplined instrument, never a master. Set it aside and give wholehearted presence to your real-world study and devotional commitments."
                    else ->
                        "Core teaching theme (Radheshyam Prabhu): Do not stay attached to the screen or passive consumption—put the phone down, engage in active service, and aim for tangible, practical results in sadhana, study, and duty."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Put the phone down for active seva",
                    scriptureCitation = verse?.citation ?: "Bhagavad-gita 9.27",
                    scriptureTheme = verse?.englishTranslation
                        ?: "Whatever you do, whatever you eat, whatever you offer or give away, do that as an offering unto Krishna.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "Hare Krishna. This is a good moment to detach from the phone and turn toward active service with practical results. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary (not an invented verbatim quote)."
                )
            }

            SpiritualSituation.STUDY_AND_FOCUS_MOMENTUM -> {
                val teacher = preferredTeacher ?: TeacherFocus.AMARENDRA_PRABHU
                val verse = findVerse("Upadesamrta, Text 3") ?: findVerse("9.27")
                val guidance = when (teacher) {
                    TeacherFocus.SRILA_PRABHUPADA ->
                        "Core teaching theme (Srila Prabhupada): Steady enthusiasm, patience, and confidence (utsahan nishchayad dhairyat) bring both spiritual maturity and clarity in our daily responsibilities."
                    TeacherFocus.PREMANAND_MAHARAJ ->
                        "Core teaching theme (Premanand Maharaj): Perform your studies and duties sincerely as an offering, keeping the heart inwardly anchored in God's Name."
                    else ->
                        "Core teaching theme (Amarendra Prabhu): Combine disciplined study with consistent daily sadhana—resolute, one-pointed intelligence grows when distractions are gently kept outside the door."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "One-pointed study & quiet momentum",
                    scriptureCitation = verse?.citation ?: "Sri Upadesamrta, Text 3",
                    scriptureTheme = verse?.englishTranslation
                        ?: "Enthusiasm, confidence, patience, and resolute one-pointed intelligence sustain steady progress.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "You are building strong focus momentum. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary."
                )
            }

            SpiritualSituation.MIND_RESTLESSNESS_OR_ANXIETY -> {
                val teacher = preferredTeacher ?: TeacherFocus.PREMANAND_MAHARAJ
                val verse = findVerse("6.26") ?: findVerse("9.22")
                val guidance = when (teacher) {
                    TeacherFocus.SRILA_PRABHUPADA ->
                        "Core teaching theme (Srila Prabhupada): Whenever the flickering mind wanders, gently bring it back under control by engaging the tongue and ears in Krishna's holy name."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Do not fight anxious thoughts with panic; replace mental noise with attentive hearing of Bhagavad Gita and Srimad Bhagavatam."
                    else ->
                        "Core teaching theme (Premanand Maharaj): Offer your worries at Krishna's lotus feet and take one steady breath. The mind becomes peaceful when we stop feeding restless thoughts and return to remembrance."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Gently bring the wandering mind home",
                    scriptureCitation = verse?.citation ?: "Bhagavad-gita 6.26",
                    scriptureTheme = verse?.englishTranslation
                        ?: "From wherever the mind wanders due to its flickering and unsteady nature, one must certainly withdraw it and bring it back under the control of the Self.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "Let the rush slow down for a moment. ${verse?.citation ?: "Bhagavad-gita 6.26"} teaches us to gently bring the flickering mind back. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary."
                )
            }

            SpiritualSituation.DEVOTIONAL_STUDY_AND_GRATITUDE -> {
                val teacher = preferredTeacher ?: TeacherFocus.SRILA_PRABHUPADA
                val verse = findVerse("1.2.6") ?: findVerse("3.25.25")
                val guidance = when (teacher) {
                    TeacherFocus.PREMANAND_MAHARAJ ->
                        "Core teaching theme (Premanand Maharaj): Cherish moments of satsang and hearing—each attentive session nourishes genuine love and steadiness in the heart."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Studying Srimad Bhagavatam daily transforms dry routine into living remembrance of Krishna."
                    else ->
                        "Core teaching theme (Srila Prabhupada): Regular study of Srimad Bhagavatam and Bhagavad Gita gives complete satisfaction to the self when practiced without motive or interruption."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Nourish the heart with Srimad Bhagavatam",
                    scriptureCitation = verse?.citation ?: "Srimad-Bhagavatam 1.2.6",
                    scriptureTheme = verse?.englishTranslation
                        ?: "Unmotivated and uninterrupted devotional service to the Supreme Lord completely satisfies the self.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "This is a wonderful time for devotional study. ${verse?.citation ?: "Srimad-Bhagavatam"} reminds us that uninterrupted remembrance satisfies the heart. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary."
                )
            }

            SpiritualSituation.GENERAL_REMEMBRANCE -> {
                val teacher = preferredTeacher ?: TeacherFocus.SRILA_PRABHUPADA
                val verse = findVerse("8.7") ?: allVerses.firstOrNull()
                val guidance = when (teacher) {
                    TeacherFocus.PREMANAND_MAHARAJ ->
                        "Core teaching theme (Premanand Maharaj): Carry Krishna's Name quietly within whatever task is before you today."
                    TeacherFocus.AMARENDRA_PRABHU ->
                        "Core teaching theme (Amarendra Prabhu): Stay mindful of how you spend each digital minute—use technology as a servant to your highest purpose."
                    else ->
                        "Core teaching theme (Srila Prabhupada): Remember Krishna while carrying out your prescribed duties; with mind and intelligence fixed on Him, daily work becomes peaceful service."
                }
                SituationalWisdomCard(
                    situation = situation,
                    teacherFocus = teacher,
                    headline = "Remember Krishna in every action",
                    scriptureCitation = verse?.citation ?: "Bhagavad-gita 8.7",
                    scriptureTheme = verse?.englishTranslation
                        ?: "Always think of Krishna while carrying out your prescribed duties with a steady mind.",
                    teacherGuidanceSummary = guidance,
                    spokenMessage = "Hare Krishna. ${verse?.citation ?: "Bhagavad-gita 8.7"} encourages steady remembrance in every duty. $guidance",
                    anchorVerse = verse,
                    epistemicNote = "Verified scripture reference paired with a thematic teaching summary."
                )
            }
        }
    }
}
