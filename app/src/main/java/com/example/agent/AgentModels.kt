package com.example.agent

import androidx.compose.runtime.Immutable

/**
 * Risk classification governing Android-wide agentic execution.
 * - [SAFE_AUTO]: Navigational, read-only, devotional, or protective actions auto-run cleanly.
 * - [REQUIRES_CONFIRMATION]: Sensitive system state changes (DND, volume mute, clearing notifications,
 *   accessibility UI toggles in Settings) pause for explicit user approval before running.
 * - [BLOCKED_BY_POLICY]: Prohibited content, OTT/piracy, or safety-bypass requests are rejected.
 */
enum class ActionRiskLevel(val label: String) {
    SAFE_AUTO("Safe · Auto-Run"),
    REQUIRES_CONFIRMATION("Sensitive · Confirm First"),
    BLOCKED_BY_POLICY("Blocked by Protection Policy")
}

enum class AgentStepType(val label: String) {
    LAUNCH_APP("Launch App"),
    OPEN_SYSTEM_SETTINGS("Open Android Settings"),
    ACCESSIBILITY_CLICK_TEXT("Tap Screen Control"),
    ACCESSIBILITY_TOGGLE_NEAR_LABEL("Toggle Setting Switch"),
    ACCESSIBILITY_INPUT_SEARCH("Enter Search Query"),
    ACCESSIBILITY_GLOBAL_ACTION("System Navigation"),
    SET_DND_STATE("Change Do Not Disturb"),
    SET_VOLUME_LEVEL("Adjust Device Volume"),
    READ_ACTIVE_NOTIFICATIONS("Inspect Active Notifications"),
    CLEAR_NON_ESSENTIAL_NOTIFICATIONS("Clear Distracting Notifications"),
    START_SMARANAM_FOCUS("Start Smaranam Focus / Seva"),
    PRELOAD_INSPECT_URL("Pre-Load Safety Check"),
    PRELOAD_SEARCH_AND_OPEN_YOUTUBE("Safe YouTube Study Search"),
    OPEN_DEVOTIONAL_VERSE("Open Verified Scripture"),
    SAVE_LOCAL_MEMORY("Save Local Memory")
}

enum class AgentStepStatus(val label: String) {
    PENDING("Pending"),
    WAITING_CONFIRMATION("Awaiting Approval"),
    RUNNING("Running"),
    VERIFIED_SUCCESS("Verified"),
    NEEDS_MANUAL_FALLBACK("Manual Step Ready"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

enum class AgentTaskStatus(val label: String) {
    IDLE("Ready"),
    NEEDS_CLARIFICATION("Needs Clarification"),
    WAITING_CONFIRMATION("Awaiting Your Approval"),
    EXECUTING("Executing"),
    COMPLETED("Completed & Verified"),
    PARTIAL_MANUAL_FALLBACK("Completed with Manual Step"),
    FAILED("Could Not Complete"),
    CANCELLED("Cancelled")
}

@Immutable
data class AgentStep(
    val stepId: String,
    val type: AgentStepType,
    val title: String,
    val detail: String,
    val riskLevel: ActionRiskLevel,
    val targetPackage: String = "",
    val targetSettingsAction: String = "",
    val targetText: String = "",
    val numericParam: Int = 0,
    val booleanParam: Boolean = false,
    val status: AgentStepStatus = AgentStepStatus.PENDING,
    val verificationNote: String = "",
    val manualFallbackLabel: String = "",
    val manualFallbackAction: String = ""
)

@Immutable
data class AgentTaskPlan(
    val taskId: String,
    val originalCommand: String,
    val intentSummary: String,
    val steps: List<AgentStep>,
    val overallRisk: ActionRiskLevel,
    val status: AgentTaskStatus = AgentTaskStatus.IDLE,
    val clarificationQuestion: String? = null,
    val finalSummary: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val completedStepsCount: Int
        get() = steps.count { it.status == AgentStepStatus.VERIFIED_SUCCESS }

    val requiresApprovalNow: Boolean
        get() = status == AgentTaskStatus.WAITING_CONFIRMATION ||
            steps.any { it.status == AgentStepStatus.WAITING_CONFIRMATION }
}

sealed interface AgentIntent {
    data class Compound(val subIntents: List<AgentIntent>) : AgentIntent
    data class LaunchApp(val appQuery: String, val resolvedPackage: String?, val resolvedLabel: String?) : AgentIntent
    data class OpenSettingsPanel(val panelKey: String, val settingsAction: String, val displayLabel: String) : AgentIntent
    data class ToggleSettingViaUi(val settingLabel: String, val settingsAction: String, val desiredEnabled: Boolean) : AgentIntent
    data class SetDnd(val enabled: Boolean) : AgentIntent
    data class SetVolume(val mute: Boolean, val percent: Int?) : AgentIntent
    data class GlobalNav(val actionKey: String, val displayLabel: String) : AgentIntent
    data class SearchInApp(val appQuery: String, val resolvedPackage: String?, val query: String) : AgentIntent
    data class StartFocusOrSeva(val durationMinutes: Int, val label: String, val strictMode: Boolean, val isPracticalSeva: Boolean) : AgentIntent
    data class InspectUrlBeforeOpen(val url: String) : AgentIntent
    data object ReadNotifications : AgentIntent
    data object ClearNotifications : AgentIntent
    data class Ambiguous(val clarificationQuestion: String) : AgentIntent
    data class BlockedByPolicy(val reason: String) : AgentIntent
    data object NotAnAgentCommand : AgentIntent
}

data class AgentVerificationResult(
    val verified: Boolean,
    val note: String,
    val canRetrySafely: Boolean = false
)

data class AgentContextMemory(
    val lastOpenedAppPackage: String? = null,
    val lastOpenedAppLabel: String? = null,
    val lastSettingsAction: String? = null,
    val lastSettingLabel: String? = null,
    val lastBooleanSettingState: Boolean? = null,
    val lastFocusDurationMinutes: Int = 30
)
