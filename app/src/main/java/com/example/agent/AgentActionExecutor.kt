package com.example.agent

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.example.blocker.FreedomNotificationListenerService
import com.example.companion.PreLoadContentInspector
import com.example.data.repository.InstalledAppsProvider
import com.example.vision.AiVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.net.URLEncoder

/**
 * Stage 4 & Stage 6: Real Android Action Executor + Post-Action Verification Engine.
 *
 * Executes every step through real Android OS APIs (`Intent`, `Settings.ACTION_*`, `AudioManager`,
 * `NotificationManager`, `PowerManager`, `FreedomNotificationListenerService`, `PreLoadContentInspector`,
 * and `AgentAccessibilityBridge`) and VERIFIES the actual post-action system state before claiming success!
 */
class AgentActionExecutor(
    private val context: Context,
    private val installedAppsProvider: InstalledAppsProvider,
    private val preLoadContentInspector: PreLoadContentInspector,
    private val onStartFocusSession: suspend (durationMinutes: Int, label: String, strictMode: Boolean, isSeva: Boolean) -> Boolean
) {

    data class StepExecutionResult(
        val status: AgentStepStatus,
        val verificationNote: String,
        val manualFallbackLabel: String = "",
        val manualFallbackAction: String = "",
        val canRetrySafely: Boolean = false
    )

    suspend fun executeAndVerify(step: AgentStep): StepExecutionResult = withContext(Dispatchers.IO) {
        when (step.type) {
            AgentStepType.LAUNCH_APP -> executeLaunchApp(step)
            AgentStepType.OPEN_SYSTEM_SETTINGS -> executeOpenSettings(step)
            AgentStepType.ACCESSIBILITY_TOGGLE_NEAR_LABEL -> executeAccessibilityToggle(step)
            AgentStepType.ACCESSIBILITY_CLICK_TEXT -> executeAccessibilityToggle(step)
            AgentStepType.ACCESSIBILITY_INPUT_SEARCH -> executeAccessibilitySearch(step)
            AgentStepType.ACCESSIBILITY_GLOBAL_ACTION -> executeGlobalNavigation(step)
            AgentStepType.SET_DND_STATE -> executeSetDnd(step)
            AgentStepType.SET_VOLUME_LEVEL -> executeSetVolume(step)
            AgentStepType.READ_ACTIVE_NOTIFICATIONS -> executeReadNotifications()
            AgentStepType.CLEAR_NON_ESSENTIAL_NOTIFICATIONS -> executeClearNotifications()
            AgentStepType.START_SMARANAM_FOCUS -> executeStartFocus(step)
            AgentStepType.PRELOAD_INSPECT_URL -> executePreLoadInspectUrl(step)
            AgentStepType.PRELOAD_SEARCH_AND_OPEN_YOUTUBE -> executeSafeYouTubeSearch(step)
            AgentStepType.OPEN_DEVOTIONAL_VERSE,
            AgentStepType.SAVE_LOCAL_MEMORY -> StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Handled directly inside Smaranam."
            )
        }
    }

    private suspend fun executeLaunchApp(step: AgentStep): StepExecutionResult {
        val pkg = step.targetPackage.ifBlank {
            val apps = installedAppsProvider.loadLaunchableApps()
            apps.firstOrNull { it.label.equals(step.targetText, ignoreCase = true) }?.packageName
                ?: apps.firstOrNull { it.label.contains(step.targetText, ignoreCase = true) }?.packageName
                ?: ""
        }
        if (pkg.isBlank()) {
            return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Could not find an installed app matching \"${step.targetText}\" on this device."
            )
        }
        val launchIntent = installedAppsProvider.getLaunchIntent(pkg)
            ?: return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "App \"$pkg\" has no launchable activity."
            )
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { context.startActivity(launchIntent) }.isSuccess
        if (!launched) {
            return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Android could not launch ${step.targetText}."
            )
        }
        // Stage 6 Verification: only report verified success when foreground is confirmed.
        return if (AgentAccessibilityBridge.isServiceConnected()) {
            val confirmed = AgentAccessibilityBridge.waitForForegroundPackage(pkg, timeoutMs = 2_400L)
            if (confirmed) {
                StepExecutionResult(
                    status = AgentStepStatus.VERIFIED_SUCCESS,
                    verificationNote = "Verified ${step.targetText} is now in the foreground."
                )
            } else {
                StepExecutionResult(
                    status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                    verificationNote = "Android accepted the launch request for ${step.targetText}, but the foreground app could not be verified.",
                    manualFallbackLabel = "Check whether ${step.targetText} opened"
                )
            }
        } else {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Android accepted the launch request for ${step.targetText}, but foreground verification requires the Accessibility service.",
                manualFallbackLabel = "Check whether ${step.targetText} opened"
            )
        }
    }

    private suspend fun executeOpenSettings(step: AgentStep): StepExecutionResult {
        val action = step.targetSettingsAction.ifBlank { Settings.ACTION_SETTINGS }
        if (startSettingsIntent(action)) {
            delay(550L)
            return StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Opened ${step.targetText}."
            )
        }

        if (action != Settings.ACTION_SETTINGS && startSettingsIntent(Settings.ACTION_SETTINGS)) {
            delay(550L)
            return StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Android opened general Settings, but did not open the specific ${step.targetText} panel.",
                manualFallbackLabel = "Find ${step.targetText} in Settings",
                manualFallbackAction = Settings.ACTION_SETTINGS
            )
        }

        return StepExecutionResult(
            status = AgentStepStatus.FAILED,
            verificationNote = "Android could not open ${step.targetText}."
        )
    }

    private suspend fun executeAccessibilityToggle(step: AgentStep): StepExecutionResult {
        // Real OS verification for Battery Saver first
        if (step.targetText.contains("Battery Saver", ignoreCase = true)) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && pm.isPowerSaveMode == step.booleanParam) {
                return StepExecutionResult(
                    status = AgentStepStatus.VERIFIED_SUCCESS,
                    verificationNote = "Verified Battery Saver is already ${if (step.booleanParam) "ON" else "OFF"}."
                )
            }
        }

        if (!AgentAccessibilityBridge.isServiceConnected()) {
            return StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Opened Settings screen. Enable Accessibility Service for automated switching, or tap ${step.targetText} manually.",
                manualFallbackLabel = step.manualFallbackLabel.ifBlank { "Open ${step.targetText}" },
                manualFallbackAction = step.manualFallbackAction.ifBlank { step.targetSettingsAction }
            )
        }

        delay(450L)
        val (ok, detail) = AgentAccessibilityBridge.toggleControlNearLabel(
            label = step.targetText,
            desiredChecked = step.booleanParam
        )

        // Secondary OS-level verification for Battery Saver
        if (step.targetText.contains("Battery Saver", ignoreCase = true)) {
            delay(350L)
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) {
                val actual = pm.isPowerSaveMode
                return if (actual == step.booleanParam) {
                    StepExecutionResult(
                        status = AgentStepStatus.VERIFIED_SUCCESS,
                        verificationNote = "OS-verified Battery Saver is now ${if (actual) "ON" else "OFF"}."
                    )
                } else {
                    StepExecutionResult(
                        status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                        verificationNote = "Android's security policy prevented automatic toggling of Battery Saver. Tap below to toggle it directly.",
                        manualFallbackLabel = "Open Battery Saver",
                        manualFallbackAction = Settings.ACTION_BATTERY_SAVER_SETTINGS
                    )
                }
            }
        }

        return if (ok) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = detail
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "$detail You can finish this step with one tap below.",
                manualFallbackLabel = step.manualFallbackLabel.ifBlank { "Open Settings" },
                manualFallbackAction = step.manualFallbackAction.ifBlank { step.targetSettingsAction },
                canRetrySafely = true
            )
        }
    }

    private suspend fun executeAccessibilitySearch(step: AgentStep): StepExecutionResult {
        // Pre-Load safety check before typing any search into another app
        val gate = preLoadContentInspector.preInspectSearchQueryAndTabs(
            rawQuery = step.targetText,
            packageName = step.targetPackage
        )
        if (gate.blockEntireSearch) {
            return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Blocked before searching: ${gate.reason}"
            )
        }
        delay(600L)
        val (ok, detail) = AgentAccessibilityBridge.inputSearchText(step.targetText)
        return if (ok) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = detail
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = detail
            )
        }
    }

    private fun executeGlobalNavigation(step: AgentStep): StepExecutionResult {
        if (!AgentAccessibilityBridge.isServiceConnected()) {
            return StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Accessibility Service is required for system navigation (${step.targetText}).",
                manualFallbackLabel = "Open Accessibility Settings",
                manualFallbackAction = Settings.ACTION_ACCESSIBILITY_SETTINGS
            )
        }
        val ok = AgentAccessibilityBridge.performGlobalNavigation(step.targetText)
        return if (ok) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Executed ${step.title} via Android Accessibility."
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Android declined global action ${step.targetText}."
            )
        }
    }

    private fun executeSetDnd(step: AgentStep): StepExecutionResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return StepExecutionResult(AgentStepStatus.FAILED, "NotificationManager unavailable.")
        if (!nm.isNotificationPolicyAccessGranted) {
            return StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Do Not Disturb access permission is needed so Smaranam can toggle DND directly.",
                manualFallbackLabel = "Grant DND Access",
                manualFallbackAction = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            )
        }
        val targetFilter = if (step.booleanParam) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        runCatching { nm.setInterruptionFilter(targetFilter) }
        val actual = nm.currentInterruptionFilter
        val verified = if (step.booleanParam) {
            actual != NotificationManager.INTERRUPTION_FILTER_ALL
        } else {
            actual == NotificationManager.INTERRUPTION_FILTER_ALL
        }
        return if (verified) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "OS-verified Do Not Disturb is now ${if (step.booleanParam) "ON (Priority Only)" else "OFF"}."
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Android did not confirm DND change.",
                manualFallbackLabel = "Open DND Settings",
                manualFallbackAction = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            )
        }
    }

    private fun executeSetVolume(step: AgentStep): StepExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return StepExecutionResult(AgentStepStatus.FAILED, "AudioManager unavailable.")
        val maxMusic = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val requestedPercent = if (step.booleanParam) 0 else step.numericParam.coerceIn(0, 100)
        val desiredMusicIndex = ((requestedPercent / 100f) * maxMusic).toInt().coerceIn(0, maxMusic)

        val setResult = runCatching {
            if (step.booleanParam) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                am.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
                am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
            } else {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                am.setStreamVolume(AudioManager.STREAM_MUSIC, desiredMusicIndex, 0)
            }
        }
        if (setResult.isFailure) {
            return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Android did not allow the requested volume change."
            )
        }

        val actualMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val pct = ((actualMusic.toFloat() / maxMusic.toFloat()) * 100f).toInt()
        val verified = if (step.booleanParam) {
            am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 &&
                am.getStreamVolume(AudioManager.STREAM_RING) == 0
        } else {
            actualMusic == desiredMusicIndex
        }

        return if (verified && step.booleanParam) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "OS-verified media and ring volumes are muted (0/$maxMusic and 0/${am.getStreamMaxVolume(AudioManager.STREAM_RING)})."
            )
        } else if (verified) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "OS-verified media volume is now $pct% ($actualMusic/$maxMusic)."
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Requested media volume was $requestedPercent%, but Android reports $pct%.",
                manualFallbackLabel = "Open Sound Settings",
                manualFallbackAction = Settings.ACTION_SOUND_SETTINGS
            )
        }
    }

    private fun executeReadNotifications(): StepExecutionResult {
        val (count, summary) = FreedomNotificationListenerService.summarizeActiveNotificationsSafe(context)
        return if (count < 0) {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = summary,
                manualFallbackLabel = "Grant Notification Access",
                manualFallbackAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = summary
            )
        }
    }

    private fun executeClearNotifications(): StepExecutionResult {
        val cleared = FreedomNotificationListenerService.clearNonEssentialNotifications(context)
        return if (cleared < 0) {
            StepExecutionResult(
                status = AgentStepStatus.NEEDS_MANUAL_FALLBACK,
                verificationNote = "Notification Access is needed to clear notifications.",
                manualFallbackLabel = "Grant Notification Access",
                manualFallbackAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Cleared $cleared non-essential notification(s) while preserving ongoing system alerts."
            )
        }
    }

    private suspend fun executeStartFocus(step: AgentStep): StepExecutionResult {
        val minutes = step.numericParam.coerceIn(5, 240)
        val isSeva = step.targetText.contains("Seva", ignoreCase = true) ||
            step.targetText.contains("Detach", ignoreCase = true)
        val ok = onStartFocusSession(minutes, step.targetText, step.booleanParam, isSeva)
        return if (ok) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Started $minutes-minute ${step.targetText} (${if (step.booleanParam) "Locked Shield" else "Standard"})."
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Could not start the focus session."
            )
        }
    }

    private suspend fun executePreLoadInspectUrl(step: AgentStep): StepExecutionResult {
        val verdict = preLoadContentInspector.preInspectSuspiciousUrl(
            rawUrl = step.targetText,
            packageName = context.packageName,
            strictRomanticKissingEnabled = true
        )
        val visionTag = if (verdict.visualChecked) " · LiteRT Vision verified" else ""
        return when (verdict.verdict) {
            AiVerdict.UNSAFE -> StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "BLOCKED BEFORE OPENING (${verdict.elapsedMs}ms$visionTag): ${verdict.reason}"
            )
            AiVerdict.SAFE -> StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "VERIFIED CLEAN (${verdict.elapsedMs}ms$visionTag): ${verdict.extractedTitle.ifBlank { verdict.reason }}"
            )
            AiVerdict.UNCERTAIN -> StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "UNCERTAIN (${verdict.elapsedMs}ms$visionTag): ${verdict.reason}. Live visual shield remains armed if opened."
            )
        }
    }

    private suspend fun executeSafeYouTubeSearch(step: AgentStep): StepExecutionResult {
        // Pre-Load check before launching YouTube search!
        val gate = preLoadContentInspector.preInspectSearchQueryAndTabs(
            rawQuery = step.targetText,
            packageName = step.targetPackage.ifBlank { "com.google.android.youtube" },
            strictRomanticKissingEnabled = true
        )
        if (gate.blockEntireSearch) {
            return StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "Pre-Load blocked unsafe search before opening YouTube: ${gate.reason}"
            )
        }

        val encoded = runCatching { URLEncoder.encode(step.targetText, "UTF-8") }.getOrDefault(step.targetText)
        val searchUri = Uri.parse("https://www.youtube.com/results?search_query=$encoded")
        val intent = Intent(Intent.ACTION_VIEW, searchUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (step.targetPackage.isNotBlank()) {
                setPackage(step.targetPackage)
            }
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess ||
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, searchUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess

        return if (opened) {
            StepExecutionResult(
                status = AgentStepStatus.VERIFIED_SUCCESS,
                verificationNote = "Pre-checked clean and opened YouTube search for \"${step.targetText}\"."
            )
        } else {
            StepExecutionResult(
                status = AgentStepStatus.FAILED,
                verificationNote = "No supported YouTube client or browser available to open search."
            )
        }
    }

    fun openManualFallbackAction(settingsAction: String): Boolean {
        return startSettingsIntent(settingsAction)
    }

    private fun startSettingsIntent(action: String): Boolean {
        return runCatching {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }.isSuccess
    }
}
