package com.example.agent

import android.provider.Settings
import java.util.UUID

/**
 * Stage 2 & Stage 3: Task Planning & Risk Gate.
 *
 * Converts a parsed [AgentIntent] into an ordered, inspectable [AgentTaskPlan].
 * Enforces the user's confirmed risk rule:
 *  - Safe navigation / devotional / read-only steps are marked [ActionRiskLevel.SAFE_AUTO].
 *  - Sensitive system state mutations (DND, volume mute, clearing notifications, toggling Android
 *    system settings via Accessibility) are marked [ActionRiskLevel.REQUIRES_CONFIRMATION] so
 *    execution pauses for explicit user approval before modifying device state!
 */
class AgentPlanningEngine {

    fun buildPlan(originalCommand: String, intent: AgentIntent): AgentTaskPlan {
        val taskId = "task_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"

        if (intent is AgentIntent.Ambiguous) {
            return AgentTaskPlan(
                taskId = taskId,
                originalCommand = originalCommand,
                intentSummary = "Clarification needed",
                steps = emptyList(),
                overallRisk = ActionRiskLevel.SAFE_AUTO,
                status = AgentTaskStatus.NEEDS_CLARIFICATION,
                clarificationQuestion = intent.clarificationQuestion
            )
        }

        if (intent is AgentIntent.BlockedByPolicy) {
            return AgentTaskPlan(
                taskId = taskId,
                originalCommand = originalCommand,
                intentSummary = "Blocked by Smaranam Policy",
                steps = emptyList(),
                overallRisk = ActionRiskLevel.BLOCKED_BY_POLICY,
                status = AgentTaskStatus.FAILED,
                finalSummary = intent.reason
            )
        }

        val steps = mutableListOf<AgentStep>()
        flattenIntentToSteps(intent, steps)

        val overallRisk = when {
            steps.any { it.riskLevel == ActionRiskLevel.BLOCKED_BY_POLICY } -> ActionRiskLevel.BLOCKED_BY_POLICY
            steps.any { it.riskLevel == ActionRiskLevel.REQUIRES_CONFIRMATION } -> ActionRiskLevel.REQUIRES_CONFIRMATION
            else -> ActionRiskLevel.SAFE_AUTO
        }

        val summary = when (steps.size) {
            0 -> "No executable steps"
            1 -> steps.first().title
            else -> "${steps.size}-step workflow: ${steps.joinToString(" → ") { it.title }}"
        }.take(140)

        return AgentTaskPlan(
            taskId = taskId,
            originalCommand = originalCommand,
            intentSummary = summary,
            steps = steps,
            overallRisk = overallRisk,
            status = if (steps.isEmpty()) AgentTaskStatus.FAILED else AgentTaskStatus.IDLE
        )
    }

    private fun flattenIntentToSteps(intent: AgentIntent, out: MutableList<AgentStep>) {
        when (intent) {
            is AgentIntent.Compound -> {
                intent.subIntents.forEach { flattenIntentToSteps(it, out) }
            }

            is AgentIntent.LaunchApp -> {
                val label = intent.resolvedLabel ?: intent.appQuery
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.LAUNCH_APP,
                        title = "Open $label",
                        detail = if (intent.resolvedPackage != null) {
                            "Launch $label (${intent.resolvedPackage})"
                        } else {
                            "Look up and launch $label on this device"
                        },
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetPackage = intent.resolvedPackage.orEmpty(),
                        targetText = label
                    )
                )
            }

            is AgentIntent.OpenSettingsPanel -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.OPEN_SYSTEM_SETTINGS,
                        title = "Open ${intent.displayLabel}",
                        detail = "Navigate directly to Android's ${intent.displayLabel} screen",
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetSettingsAction = intent.settingsAction,
                        targetText = intent.displayLabel,
                        manualFallbackLabel = "Open ${intent.displayLabel}",
                        manualFallbackAction = intent.settingsAction
                    )
                )
            }

            is AgentIntent.ToggleSettingViaUi -> {
                // Step A: Open the exact Android Settings screen (safe navigation)
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.OPEN_SYSTEM_SETTINGS,
                        title = "Open ${intent.settingLabel} Settings",
                        detail = "Open Android Settings screen for ${intent.settingLabel}",
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetSettingsAction = intent.settingsAction,
                        targetText = intent.settingLabel,
                        manualFallbackLabel = "Open ${intent.settingLabel}",
                        manualFallbackAction = intent.settingsAction
                    )
                )
                // Step B: Toggle the setting switch (sensitive system mutation -> REQUIRES_CONFIRMATION)
                val verb = if (intent.desiredEnabled) "Enable" else "Disable"
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.ACCESSIBILITY_TOGGLE_NEAR_LABEL,
                        title = "$verb ${intent.settingLabel}",
                        detail = "Locate the ${intent.settingLabel} control and set it to ${if (intent.desiredEnabled) "ON" else "OFF"}",
                        riskLevel = ActionRiskLevel.REQUIRES_CONFIRMATION,
                        targetSettingsAction = intent.settingsAction,
                        targetText = intent.settingLabel,
                        booleanParam = intent.desiredEnabled,
                        manualFallbackLabel = "Open ${intent.settingLabel} manually",
                        manualFallbackAction = intent.settingsAction
                    )
                )
            }

            is AgentIntent.SetDnd -> {
                val verb = if (intent.enabled) "Enable" else "Disable"
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.SET_DND_STATE,
                        title = "$verb Do Not Disturb",
                        detail = "Set Android Do Not Disturb mode to ${if (intent.enabled) "Priority Only" else "All Notifications"}",
                        riskLevel = ActionRiskLevel.REQUIRES_CONFIRMATION,
                        booleanParam = intent.enabled,
                        manualFallbackLabel = "Open DND Settings",
                        manualFallbackAction = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
                    )
                )
            }

            is AgentIntent.SetVolume -> {
                val label = if (intent.mute) "Mute Media & Ring Volume"
                else if (intent.percent != null) "Set Media Volume to ${intent.percent}%"
                else "Unmute Media Volume"
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.SET_VOLUME_LEVEL,
                        title = label,
                        detail = "Adjust Android device audio volume via AudioManager",
                        riskLevel = ActionRiskLevel.REQUIRES_CONFIRMATION,
                        booleanParam = intent.mute,
                        numericParam = intent.percent ?: if (intent.mute) 0 else 50,
                        manualFallbackLabel = "Open Sound Settings",
                        manualFallbackAction = Settings.ACTION_SOUND_SETTINGS
                    )
                )
            }

            is AgentIntent.GlobalNav -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.ACCESSIBILITY_GLOBAL_ACTION,
                        title = intent.displayLabel,
                        detail = "Perform system navigation (${intent.actionKey}) via Accessibility bridge",
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetText = intent.actionKey
                    )
                )
            }

            is AgentIntent.SearchInApp -> {
                val isYouTube = intent.appQuery.contains("youtube", true) ||
                    intent.appQuery.contains("newpipe", true) ||
                    intent.appQuery.contains("libretube", true) ||
                    intent.resolvedPackage?.contains("youtube", true) == true
                if (isYouTube) {
                    out.add(
                        AgentStep(
                            stepId = "step_${out.size + 1}",
                            type = AgentStepType.PRELOAD_SEARCH_AND_OPEN_YOUTUBE,
                            title = "Pre-check & search \"${intent.query}\"",
                            detail = "Run Pre-Load safety check first, then open ${intent.appQuery} search for \"${intent.query}\"",
                            riskLevel = ActionRiskLevel.SAFE_AUTO,
                            targetPackage = intent.resolvedPackage.orEmpty(),
                            targetText = intent.query
                        )
                    )
                } else {
                    out.add(
                        AgentStep(
                            stepId = "step_${out.size + 1}",
                            type = AgentStepType.LAUNCH_APP,
                            title = "Open ${intent.appQuery}",
                            detail = "Switch to ${intent.appQuery} before entering search query",
                            riskLevel = ActionRiskLevel.SAFE_AUTO,
                            targetPackage = intent.resolvedPackage.orEmpty(),
                            targetText = intent.appQuery
                        )
                    )
                    out.add(
                        AgentStep(
                            stepId = "step_${out.size + 1}",
                            type = AgentStepType.ACCESSIBILITY_INPUT_SEARCH,
                            title = "Search \"${intent.query}\"",
                            detail = "Enter \"${intent.query}\" into ${intent.appQuery}'s search bar after safety check",
                            riskLevel = ActionRiskLevel.SAFE_AUTO,
                            targetPackage = intent.resolvedPackage.orEmpty(),
                            targetText = intent.query
                        )
                    )
                }
            }

            is AgentIntent.StartFocusOrSeva -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.START_SMARANAM_FOCUS,
                        title = "Start ${intent.durationMinutes}m ${intent.label}",
                        detail = if (intent.isPracticalSeva) {
                            "Lock distracting apps for ${intent.durationMinutes} minutes so you can put the phone down for practical service"
                        } else {
                            "Start a ${intent.durationMinutes}-minute Smaranam focus session"
                        },
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetText = intent.label,
                        numericParam = intent.durationMinutes,
                        booleanParam = intent.strictMode
                    )
                )
            }

            is AgentIntent.InspectUrlBeforeOpen -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.PRELOAD_INSPECT_URL,
                        title = "Pre-Load Inspect Link",
                        detail = "Inspect ${intent.url.take(72)} in background with LiteRT & Semantic Shield before opening",
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        targetText = intent.url
                    )
                )
            }

            AgentIntent.ReadNotifications -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.READ_ACTIVE_NOTIFICATIONS,
                        title = "Summarize Active Notifications",
                        detail = "Check current active notifications locally (privacy-safe counts & senders only)",
                        riskLevel = ActionRiskLevel.SAFE_AUTO,
                        manualFallbackLabel = "Enable Notification Access",
                        manualFallbackAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                    )
                )
            }

            AgentIntent.ClearNotifications -> {
                out.add(
                    AgentStep(
                        stepId = "step_${out.size + 1}",
                        type = AgentStepType.CLEAR_NON_ESSENTIAL_NOTIFICATIONS,
                        title = "Clear Non-Essential Notifications",
                        detail = "Dismiss dismissible non-ongoing notifications to quiet the shade",
                        riskLevel = ActionRiskLevel.REQUIRES_CONFIRMATION,
                        manualFallbackLabel = "Open Notification Settings",
                        manualFallbackAction = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
                    )
                )
            }

            is AgentIntent.Ambiguous,
            is AgentIntent.BlockedByPolicy,
            AgentIntent.NotAnAgentCommand -> Unit
        }
    }
}
