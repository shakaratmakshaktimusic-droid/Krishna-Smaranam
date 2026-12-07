package com.example.companion

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import com.example.data.local.FastBlockStateStore
import java.util.Calendar

/**
 * JARVIS-Style Event-Driven Cross-App Spoken Auto-Invocation & Devotee-Association Guide.
 *
 * Automatically invokes with concise 1–2 sentence Krishna Smaranam or practical detachment (*seva*)
 * voice guidance (via transient audio ducking) + a synchronized Actionable Companion Notification
 * when meaningful protective or behavioral moments occur:
 *  - [AutoInvokeTrigger.LEARNED_VULNERABILITY_DRIFT]: Rapid scrolling or distraction drift during a
 *    learned vulnerability hour.
 *  - [AutoInvokeTrigger.PHONE_ATTACHMENT_THRESHOLD]: Continuous non-study phone use crosses the
 *    user's detachment threshold (reminding to put the phone down for practical *seva*).
 *  - [AutoInvokeTrigger.PRELOAD_SHIELD_BLOCK]: Pre-Load Shield blocks an unsafe search, Google Images/Videos
 *    tab, YouTube video, or Wikipedia/web link.
 *  - [AutoInvokeTrigger.FOCUS_SESSION_COMPLETE]: Celebrates completed focus/seva calmly.
 *
 * Strict Courtesy & Privacy Gates:
 *  - Never interrupts active phone/VoIP calls, Do Not Disturb, configured quiet hours, active
 *    Companion conversations, or legitimate devotional/study sessions.
 *  - Enforces user-configurable cooldown and one-tap "Quiet 2h" mute.
 *  - 100% local & offline (zero cloud calls, zero background polling timers).
 */
class CompanionAutoInvoker(
    private val appContext: Context,
    private val stateStore: FastBlockStateStore,
    private val voiceEngine: CompanionVoiceEngine,
    private val notificationController: CompanionNotificationController,
    private val isConversationActiveProvider: () -> Boolean
) {
    enum class AutoInvokeTrigger(val tag: String) {
        LEARNED_VULNERABILITY_DRIFT("VULNERABILITY_DRIFT"),
        PHONE_ATTACHMENT_THRESHOLD("PHONE_ATTACHMENT"),
        PRELOAD_SHIELD_BLOCK("PRELOAD_BLOCK"),
        FOCUS_SESSION_COMPLETE("FOCUS_COMPLETE")
    }

    data class CourtesyDecision(
        val allowed: Boolean,
        val blockedReason: String = ""
    )

    data class AutoInvokeResult(
        val invoked: Boolean,
        val spokenMessage: String = "",
        val suppressedReason: String = ""
    )

    fun invokeIfPermitted(
        trigger: AutoInvokeTrigger,
        activeBucket: AppBehaviorBucket,
        rhythmSnapshot: BehavioralRhythmSnapshot,
        detailHint: String = "",
        nowWallMs: Long = System.currentTimeMillis(),
        cal: Calendar = Calendar.getInstance().apply { timeInMillis = nowWallMs }
    ): AutoInvokeResult {
        val config = stateStore.readAutoInvokeConfig()
        val lastInvokeMs = stateStore.getLastAutoInvokeAtMs()
        val hour = cal.get(Calendar.HOUR_OF_DAY)

        val gate = evaluateCourtesyGate(
            config = config,
            trigger = trigger,
            activeBucket = activeBucket,
            hourOfDay = hour,
            nowWallMs = nowWallMs,
            lastInvokeAtMs = lastInvokeMs,
            isConversationActive = isConversationActiveProvider(),
            isInCallOrRingtone = isSystemInCallOrRingtone(),
            isDndSilent = isSystemDndStrict()
        )
        if (!gate.allowed) {
            return AutoInvokeResult(invoked = false, suppressedReason = gate.blockedReason)
        }

        val (headline, message, citation) = buildConciseGuidance(trigger, rhythmSnapshot, detailHint)
        stateStore.setLastAutoInvokeAtMs(nowWallMs)

        if (config.spokenVoiceEnabled && stateStore.isCompanionVoiceSpokenEnabled()) {
            voiceEngine.speakDuckedAutoInvoke(message)
        }
        notificationController.postAutoInvokeGuidanceNotification(
            headline = headline,
            body = message,
            citation = citation
        )
        return AutoInvokeResult(invoked = true, spokenMessage = message)
    }

    fun muteForHours(hours: Int = 2, nowWallMs: Long = System.currentTimeMillis()) {
        val current = stateStore.readAutoInvokeConfig()
        val until = nowWallMs + (hours.coerceIn(1, 12) * 60L * 60_000L)
        stateStore.writeAutoInvokeConfig(current.copy(mutedUntilWallMs = until))
        voiceEngine.stopSpeaking()
        notificationController.cancelActiveCompanionNotification()
    }

    private fun buildConciseGuidance(
        trigger: AutoInvokeTrigger,
        rhythm: BehavioralRhythmSnapshot,
        detailHint: String
    ): Triple<String, String, String> {
        return when (trigger) {
            AutoInvokeTrigger.PHONE_ATTACHMENT_THRESHOLD -> Triple(
                "Detach for Practical Seva",
                "Hare Krishna. You have spent ${rhythm.continuousNonStudyMinutes.coerceAtLeast(20)} minutes on the screen. Put the phone down for real active service and steady remembrance of Krishna.",
                "Bhagavad-gita 9.27 · Practical Seva"
            )
            AutoInvokeTrigger.LEARNED_VULNERABILITY_DRIFT -> Triple(
                "Pause & Guard Attention",
                "Hare Krishna. This is one of your learned vulnerability hours and scrolling is speeding up. Pause for one calm breath, remember Krishna, or start a 25-minute focus shield.",
                "Srimad-Bhagavatam 1.2.18"
            )
            AutoInvokeTrigger.PRELOAD_SHIELD_BLOCK -> Triple(
                "Shield Protected Your Gaze",
                "Hare Krishna. Smaranam intercepted unsafe content before it opened${if (detailHint.isNotBlank()) " ($detailHint)" else ""}. Take shelter of calm remembrance and return to constructive study or seva.",
                "Sri Upadesamrta, Text 1"
            )
            AutoInvokeTrigger.FOCUS_SESSION_COMPLETE -> Triple(
                "Steady Seva Completed",
                "Hare Krishna. Well done completing your focused session. Carry this clarity off the screen into your next duty.",
                "Sri Upadesamrta, Text 3"
            )
        }
    }

    private fun isSystemInCallOrRingtone(): Boolean {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return audio.mode == AudioManager.MODE_IN_CALL ||
            audio.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audio.mode == AudioManager.MODE_RINGTONE
    }

    private fun isSystemDndStrict(): Boolean {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        val filter = nm.currentInterruptionFilter
        return filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS ||
            filter == NotificationManager.INTERRUPTION_FILTER_PRIORITY
    }

    companion object {
        /**
         * Pure, unit-testable courtesy gate for JARVIS-style spoken auto-invocation.
         */
        fun evaluateCourtesyGate(
            config: AutoInvokeConfig,
            trigger: AutoInvokeTrigger,
            activeBucket: AppBehaviorBucket,
            hourOfDay: Int,
            nowWallMs: Long,
            lastInvokeAtMs: Long,
            isConversationActive: Boolean,
            isInCallOrRingtone: Boolean,
            isDndSilent: Boolean
        ): CourtesyDecision {
            if (!config.enabled) return CourtesyDecision(false, "Auto-invocation disabled by user")
            if (config.mutedUntilWallMs > nowWallMs) return CourtesyDecision(false, "Muted temporarily by user")
            if (isInCallOrRingtone) return CourtesyDecision(false, "Active phone or voice call")
            if (isDndSilent) return CourtesyDecision(false, "Do Not Disturb active")
            if (isConversationActive) return CourtesyDecision(false, "Active Companion conversation underway")

            // Never interrupt legitimate devotional/study sessions (except focus completion celebration)
            if (activeBucket == AppBehaviorBucket.DEVOTIONAL_STUDY &&
                trigger != AutoInvokeTrigger.FOCUS_SESSION_COMPLETE
            ) {
                return CourtesyDecision(false, "Devotional or study session in progress")
            }

            if (isWithinQuietHours(hourOfDay, config.quietHoursStartHour, config.quietHoursEndHour) &&
                trigger != AutoInvokeTrigger.PRELOAD_SHIELD_BLOCK
            ) {
                return CourtesyDecision(false, "Quiet hours active")
            }

            val minCooldownMs = if (trigger == AutoInvokeTrigger.PRELOAD_SHIELD_BLOCK) {
                10 * 60_000L // Shorter cooldown for direct pre-load blocks
            } else {
                config.cooldownMinutes.coerceIn(10, 180) * 60_000L
            }
            if (lastInvokeAtMs > 0L && (nowWallMs - lastInvokeAtMs) < minCooldownMs) {
                return CourtesyDecision(false, "Cooldown active")
            }

            return CourtesyDecision(true)
        }

        internal fun isWithinQuietHours(hour: Int, startHour: Int, endHour: Int): Boolean {
            if (startHour == endHour) return false
            return if (startHour < endHour) {
                hour in startHour until endHour
            } else {
                hour >= startHour || hour < endHour
            }
        }
    }
}
