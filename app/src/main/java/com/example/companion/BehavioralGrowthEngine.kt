package com.example.companion

import com.example.domain.DevotionalPillar
import com.example.domain.DevotionalVerse
import com.example.domain.KrishnaSmaranamCatalog
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Lightweight, event-driven Behavioral Awareness & Personal Growth Intelligence.
 *
 * Recognizes BOTH negative and positive patterns using privacy-safe abstract signals:
 *  - Rapid scrolling / doomscrolling bursts & repeated distraction pauses
 *  - Sustained devotional/study sessions & completed focus blocks
 *  - Reduced distractions compared to the user's own previous rolling baseline
 *  - Daily sadhana consistency (japa, scripture reading, sadhu-sanga)
 *
 * Produces compassionate, non-preachy, context-aware Krishna Smaranam guidance —
 * and actively chooses silence during quiet hours, active study concentration, or
 * low-battery / cooldown windows.
 */
class BehavioralGrowthEngine {

    data class DailyAggregateInput(
        val dateKey: String,
        val focusMinutes: Int,
        val completedSessions: Int,
        val distractionPauses: Int,
        val rapidScrollBursts: Int,
        val studyMinutes: Int,
        val sadhanaCompletedCount: Int,
        val sadhanaTotalCount: Int,
        val helpfulNudges: Int,
        val dismissedNudges: Int
    )

    data class FeedbackAffinity(
        val helpfulCount: Int = 0,
        val dismissedCount: Int = 0,
        val lastProactiveNudgeAtMs: Long = 0L
    ) {
        /**
         * If the user frequently dismisses nudges, automatically lengthen cooldowns
         * so Smaranam remains calm and never becomes intrusive.
         */
        fun effectiveMinCooldownMs(baseMinutes: Int): Long {
            val baseMs = baseMinutes.coerceIn(30, 360) * 60_000L
            return when {
                dismissedCount >= helpfulCount + 3 -> baseMs * 2L
                dismissedCount > helpfulCount -> (baseMs * 1.4).toLong()
                else -> baseMs
            }
        }
    }

    /**
     * Classifies a foreground package into a privacy-safe behavioral bucket without ever
     * persisting package history or personal identifiers.
     */
    fun classifyPackageBucket(packageName: String): AppBehaviorBucket {
        val pkg = packageName.lowercase()
        return when {
            pkg.contains("vedabase") || pkg.contains("gita") || pkg.contains("iskcon") ||
                pkg.contains("kindle") || pkg.contains("ebook") || pkg.contains("anki") ||
                pkg.contains("notion") || pkg.contains("obsidian") || pkg.contains("docs") ||
                pkg.contains("pdf") || pkg.contains("khan") || pkg.contains("coursera") ->
                AppBehaviorBucket.DEVOTIONAL_STUDY

            pkg.contains("chrome") || pkg.contains("firefox") || pkg.contains("brave") ||
                pkg.contains("opera") || pkg.contains("edge") || pkg.contains("duckduckgo") ||
                pkg.contains("browser") || pkg.contains("sbrowser") ->
                AppBehaviorBucket.BROWSER_GENERAL

            pkg.contains("youtube") || pkg.contains("morphe") || pkg.contains("newpipe") ||
                pkg.contains("libretube") || pkg.contains("vlc") || pkg.contains("mxtech") ||
                pkg.contains("vimeo") ->
                AppBehaviorBucket.VIDEO_MEDIA

            pkg.contains("instagram") || pkg.contains("tiktok") || pkg.contains("musically") ||
                pkg.contains("facebook") || pkg.contains("twitter") || pkg.contains("reddit") ||
                pkg.contains("snapchat") || pkg.contains("threads") || pkg.contains("pinterest") ||
                pkg.contains("telegram") ->
                AppBehaviorBucket.SOCIAL_FEED

            pkg.contains("calendar") || pkg.contains("clock") || pkg.contains("notes") ||
                pkg.contains("keep") || pkg.contains("calculator") || pkg.contains("office") ->
                AppBehaviorBucket.PRODUCTIVE_UTILITY

            else -> AppBehaviorBucket.OTHER
        }
    }

    /**
     * Compares today's rhythm against the user's own previous days (never external benchmarks).
     */
    fun computeGrowthSummary(
        today: DailyAggregateInput?,
        previousDays: List<DailyAggregateInput>
    ): BehavioralGrowthSummary {
        val todayFocus = today?.focusMinutes ?: 0
        val todayPauses = today?.distractionPauses ?: 0
        val todayScroll = today?.rapidScrollBursts ?: 0
        val sadhanaDone = today?.sadhanaCompletedCount ?: 0
        val sadhanaTotal = (today?.sadhanaTotalCount ?: 3).coerceAtLeast(1)

        val validHistory = previousDays.filter {
            it.focusMinutes > 0 || it.distractionPauses > 0 || it.sadhanaCompletedCount > 0 || it.studyMinutes > 0
        }
        val activeDays = validHistory.size + if (today != null && (todayFocus > 0 || todayPauses > 0 || sadhanaDone > 0)) 1 else 0
        val avgFocus = if (validHistory.isNotEmpty()) {
            validHistory.map { it.focusMinutes }.average().roundToInt()
        } else {
            0
        }
        val avgPauses = if (validHistory.isNotEmpty()) {
            validHistory.map { it.distractionPauses }.average().roundToInt()
        } else {
            0
        }

        val (headline, note) = when {
            activeDays >= 2 && todayFocus >= avgFocus + 15 && todayFocus >= 25 -> {
                "Steadier focus than your recent rhythm" to
                    "You have offered $todayFocus min of focused work today (recent average: $avgFocus min). Quiet consistency builds real inner strength."
            }
            activeDays >= 2 && avgPauses >= 2 && todayPauses < avgPauses -> {
                "Fewer distractions than usual today" to
                    "Only $todayPauses distraction pause${if (todayPauses == 1) "" else "s"} today compared with your recent average of $avgPauses. Acknowledge this quiet self-control."
            }
            sadhanaDone >= sadhanaTotal && sadhanaTotal > 0 -> {
                "Daily sadhana rhythm completed" to
                    "All $sadhanaDone of your daily spiritual practices are marked complete today. Carry that peaceful remembrance into your duties."
            }
            sadhanaDone > 0 -> {
                "Steady steps in daily sadhana" to
                    "$sadhanaDone of $sadhanaTotal spiritual practices completed today. Even small sincere remembrance is never lost."
            }
            todayFocus > 0 -> {
                "$todayFocus min of protected focus today" to
                    "Every focused block offered to Sri Krishna weakens old restless habits gradually."
            }
            else -> {
                "A fresh day for calm, purposeful use" to
                    "Smaranam observes your rhythm gently on-device and compares progress only with your own earlier days."
            }
        }

        return BehavioralGrowthSummary(
            todayFocusMinutes = todayFocus,
            baselineAvgFocusMinutes = avgFocus,
            todayDistractionPauses = todayPauses,
            baselineAvgDistractionPauses = avgPauses,
            todayScrollBursts = todayScroll,
            sadhanaCompletedToday = sadhanaDone,
            sadhanaTotalToday = sadhanaTotal,
            activeDaysTracked = activeDays,
            positiveTrendHeadline = headline,
            compassionateNote = note
        )
    }

    /**
     * Synthesizes a compassionate, context-aware [CompanionPulse] deciding whether to
     * encourage, redirect, support recovery, offer Krishna Smaranam, or stay silent.
     */
    fun synthesizePulse(
        context: SharedIntelligenceContext,
        growth: BehavioralGrowthSummary,
        autonomy: CompanionAutonomyConfig,
        feedback: FeedbackAffinity,
        specialists: List<SpecialistSnapshot>,
        activeGoals: List<String>,
        nowWallMs: Long = System.currentTimeMillis(),
        hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): CompanionPulse {
        val inQuietHours = isInQuietHours(hourOfDay, autonomy.quietHoursStartHour, autonomy.quietHoursEndHour)
        val cooldownMs = feedback.effectiveMinCooldownMs(autonomy.minNudgeIntervalMinutes)
        val cooldownActive = feedback.lastProactiveNudgeAtMs > 0L &&
            (nowWallMs - feedback.lastProactiveNudgeAtMs) < cooldownMs
        val batteryThrottled = autonomy.batteryAwareThrottling && context.isLowBatteryMode

        val canNotifyProactively = autonomy.proactiveGuidanceEnabled &&
            !inQuietHours &&
            !cooldownActive &&
            !batteryThrottled &&
            !context.isFocusSessionActive

        val pausedReason = when {
            !autonomy.proactiveGuidanceEnabled -> "Proactive nudges paused by your preference"
            inQuietHours -> "Quiet hours active (${autonomy.quietHoursStartHour}:00–${autonomy.quietHoursEndHour}:00)"
            batteryThrottled -> "Battery-saver throttling active (essential protection remains 100% on)"
            else -> null
        }

        val goalHint = activeGoals.firstOrNull()?.take(48)

        // 1. Compassionate recovery after repeated distraction pauses (never shaming)
        if (context.recentDistractionPausesLast30m >= 3) {
            val verse = pickAuthenticVerse(DevotionalPillar.STEADY_MIND, "bg_6_26")
            return CompanionPulse(
                interventionKind = CompanionInterventionKind.COMPASSIONATE_RECOVERY,
                headline = "Pause gently — the mind can always return",
                body = "A few distracting pulls surfaced recently. Do not feel discouraged: take one slow breath, chant one Hare Krishna, and reset with a short protected block.",
                epistemicKind = EpistemicKind.INTERPRETATION,
                anchorVerse = verse,
                suggestedAction = CompanionActionProposal.StartFocusSession(
                    suggestedLabel = "Calm Reset",
                    durationMinutes = 25,
                    strictMode = false
                ),
                growthSummary = growth,
                specialists = specialists,
                shouldNotifyProactively = canNotifyProactively,
                autonomyPausedReason = pausedReason,
                updatedAtMs = nowWallMs
            )
        }

        // 2. Excessive rapid scrolling / restless feed habit
        if (context.recentScrollBurstsLast15m >= 2 && !context.isFocusSessionActive) {
            val verse = pickAuthenticVerse(DevotionalPillar.ACTIVE_SERVICE, "bg_9_27")
            val goalSuffix = if (goalHint != null) " Returning to \"$goalHint\" may feel much lighter." else ""
            return CompanionPulse(
                interventionKind = CompanionInterventionKind.GENTLE_REDIRECT,
                headline = "Notice the scroll — reclaim your attention",
                body = "Fast scrolling tends to tire the mind without satisfying it.$goalSuffix Would you like to shift into a brief focused session or read a verse?",
                epistemicKind = EpistemicKind.BEHAVIORAL_OBSERVATION,
                anchorVerse = verse,
                suggestedAction = CompanionActionProposal.StartFocusSession(
                    suggestedLabel = goalHint ?: "Purposeful Study",
                    durationMinutes = 30,
                    strictMode = false
                ),
                growthSummary = growth,
                specialists = specialists,
                shouldNotifyProactively = canNotifyProactively,
                autonomyPausedReason = pausedReason,
                updatedAtMs = nowWallMs
            )
        }

        // 3. Active focus / study concentration — encourage quietly without interrupting
        if (context.isFocusSessionActive || context.continuousStudyMinutes >= 20) {
            val verse = pickAuthenticVerse(DevotionalPillar.ACTIVE_SERVICE, "bg_8_7")
            return CompanionPulse(
                interventionKind = CompanionInterventionKind.STUDY_SUPPORT,
                headline = "Steady focus in progress",
                body = "Your attention is protected right now. Offer this concentration calmly to Sri Krishna — Smaranam will stay quiet in the background.",
                epistemicKind = EpistemicKind.BEHAVIORAL_OBSERVATION,
                anchorVerse = verse,
                suggestedAction = CompanionActionProposal.ReflectOnVerse(verse.id, verse.citation),
                growthSummary = growth,
                specialists = specialists,
                shouldNotifyProactively = false, // Never interrupt active deep concentration!
                autonomyPausedReason = pausedReason,
                updatedAtMs = nowWallMs
            )
        }

        // 4. Positive personal growth recognition (improved focus or fewer distractions vs own baseline)
        if (growth.isFocusImproving || growth.isDistractionImproving ||
            (growth.sadhanaCompletedToday >= growth.sadhanaTotalToday && growth.sadhanaTotalToday > 0)
        ) {
            val verse = pickAuthenticVerse(DevotionalPillar.KRISHNA_SMARANAM, "cc_madhya_22_113")
            return CompanionPulse(
                interventionKind = CompanionInterventionKind.ENCOURAGE_GROWTH,
                headline = growth.positiveTrendHeadline,
                body = growth.compassionateNote,
                epistemicKind = EpistemicKind.BEHAVIORAL_OBSERVATION,
                anchorVerse = verse,
                suggestedAction = if (goalHint != null) {
                    CompanionActionProposal.OpenResearchTopic(goalHint)
                } else {
                    CompanionActionProposal.ReflectOnVerse(verse.id, verse.citation)
                },
                growthSummary = growth,
                specialists = specialists,
                shouldNotifyProactively = canNotifyProactively,
                autonomyPausedReason = pausedReason,
                updatedAtMs = nowWallMs
            )
        }

        // 5. Natural time-of-day Krishna Smaranam remembrance
        val (title, message, preferredVerseId, pillar) = when {
            hourOfDay in 4..8 -> Quad(
                "Morning remembrance sets the tone",
                "Even a few attentive minutes of chanting or reading Bhagavad-gita anchors the rest of the day in clarity.",
                "sb_2_2_36",
                DevotionalPillar.KRISHNA_SMARANAM
            )
            hourOfDay in 9..16 -> Quad(
                "Offer your study & work with steadiness",
                if (goalHint != null) {
                    "Keeping \"$goalHint\" in view — practical duty done with remembrance of Krishna becomes devotional service."
                } else {
                    "Use technology deliberately today. Start a calm study block or research a topic with curated sources."
                },
                "bg_9_27",
                DevotionalPillar.ACTIVE_SERVICE
            )
            hourOfDay in 17..20 -> Quad(
                "Evening reflection & sadhu-sanga",
                "As the day winds down, step away from restless feeds and nourish the heart with kirtan, Bhagavatam, or good association.",
                "sb_3_25_25",
                DevotionalPillar.SADHU_SANGA
            )
            else -> Quad(
                "Quiet night, guarded mind",
                "Rest well and leave distracting screens behind. Protection remains silently active offline.",
                "bg_9_22",
                DevotionalPillar.KRISHNA_SMARANAM
            )
        }

        val verse = pickAuthenticVerse(pillar, preferredVerseId)
        val suggested = if (hourOfDay in 9..18) {
            CompanionActionProposal.StartFocusSession(
                suggestedLabel = goalHint ?: "Study & Seva",
                durationMinutes = 45,
                strictMode = false
            )
        } else {
            CompanionActionProposal.ReflectOnVerse(verse.id, verse.citation)
        }

        return CompanionPulse(
            interventionKind = CompanionInterventionKind.KRISHNA_SMARANAM,
            headline = title,
            body = message,
            epistemicKind = EpistemicKind.INTERPRETATION,
            anchorVerse = verse,
            suggestedAction = suggested,
            growthSummary = growth,
            specialists = specialists,
            shouldNotifyProactively = false,
            autonomyPausedReason = pausedReason,
            updatedAtMs = nowWallMs
        )
    }

    fun isInQuietHours(hourOfDay: Int, startHour: Int, endHour: Int): Boolean {
        val h = hourOfDay.coerceIn(0, 23)
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        return if (s == e) {
            false
        } else if (s < e) {
            h in s until e
        } else {
            h >= s || h < e
        }
    }

    private fun pickAuthenticVerse(pillar: DevotionalPillar, preferredId: String): DevotionalVerse {
        return KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.firstOrNull { it.id == preferredId }
            ?: KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.firstOrNull { it.pillar == pillar }
            ?: KrishnaSmaranamCatalog.VERIFIED_OFFLINE_VERSES.first()
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
