package com.example.agent

import com.example.companion.CompanionMemoryRepository
import com.example.data.local.AgentTaskExecutionEntity
import com.example.data.repository.InstalledAppsProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Full 7-Stage Android-Wide Agentic Orchestrator:
 *   1. [AgentNluEngine] (NLU + multi-turn anaphora + policy gate)
 *   2. [AgentPlanningEngine] (ordered multi-step plan)
 *   3. Risk & Confirmation Gate (auto-runs [ActionRiskLevel.SAFE_AUTO]; pauses at
 *      [ActionRiskLevel.REQUIRES_CONFIRMATION] for explicit user approval)
 *   4. [AgentActionExecutor] (real Android APIs & Pre-Load safety hooks)
 *   5. [AgentAccessibilityBridge] (scoped UI navigation)
 *   6. OS Post-Action Verification (never assumes success without checking state)
 *   7. Safe Recovery, Persistent History ([AgentTaskExecutionEntity]), & Context Memory
 */
class AgentOrchestrator(
    private val nluEngine: AgentNluEngine,
    private val planningEngine: AgentPlanningEngine,
    private val executor: AgentActionExecutor,
    private val installedAppsProvider: InstalledAppsProvider,
    private val memoryRepository: CompanionMemoryRepository,
    private val scope: CoroutineScope
) {
    private val _activePlan = MutableStateFlow<AgentTaskPlan?>(null)
    val activePlan: StateFlow<AgentTaskPlan?> = _activePlan.asStateFlow()

    @Volatile
    private var contextMemory = AgentContextMemory()

    @Volatile
    private var runningJob: Job? = null

    /**
     * Attempts to parse [commandText] as an Android-wide agentic command.
     * Returns null if [commandText] is purely conversational (so [LocalConversationalEngine] handles it).
     */
    suspend fun tryHandleCommand(commandText: String): AgentTaskPlan? {
        val apps = runCatching { installedAppsProvider.loadLaunchableApps() }.getOrDefault(emptyList())
        val intent = nluEngine.parseCommand(commandText, apps, contextMemory)
        if (intent is AgentIntent.NotAnAgentCommand) return null

        val plan = planningEngine.buildPlan(commandText, intent)
        _activePlan.value = plan

        when (plan.status) {
            AgentTaskStatus.NEEDS_CLARIFICATION,
            AgentTaskStatus.FAILED -> {
                persistTaskSummary(plan)
                return plan
            }
            else -> {
                updateContextFromIntent(intent)
                executeFromStepIndex(plan, startIndex = 0, userApprovedSensitive = false)
                return _activePlan.value ?: plan
            }
        }
    }

    /**
     * Called when the user taps "Approve & Continue" on a [ActionRiskLevel.REQUIRES_CONFIRMATION] step.
     */
    fun approveWaitingStep() {
        val current = _activePlan.value ?: return
        val waitingIndex = current.steps.indexOfFirst { it.status == AgentStepStatus.WAITING_CONFIRMATION }
        if (waitingIndex < 0) return
        runningJob?.cancel()
        runningJob = scope.launch {
            executeFromStepIndex(current, startIndex = waitingIndex, userApprovedSensitive = true)
        }
    }

    fun cancelActiveTask() {
        runningJob?.cancel()
        val current = _activePlan.value ?: return
        val updatedSteps = current.steps.map { step ->
            if (step.status == AgentStepStatus.PENDING ||
                step.status == AgentStepStatus.WAITING_CONFIRMATION ||
                step.status == AgentStepStatus.RUNNING
            ) {
                step.copy(status = AgentStepStatus.CANCELLED)
            } else {
                step
            }
        }
        val cancelled = current.copy(
            steps = updatedSteps,
            status = AgentTaskStatus.CANCELLED,
            finalSummary = "Cancelled by user."
        )
        _activePlan.value = cancelled
        scope.launch { persistTaskSummary(cancelled) }
    }

    fun retryFailedOrManualStep(stepId: String) {
        val current = _activePlan.value ?: return
        val idx = current.steps.indexOfFirst { it.stepId == stepId }
        if (idx < 0) return
        runningJob?.cancel()
        runningJob = scope.launch {
            executeFromStepIndex(current, startIndex = idx, userApprovedSensitive = true)
        }
    }

    fun openManualFallback(settingsAction: String): Boolean {
        return executor.openManualFallbackAction(settingsAction)
    }

    fun dismissCompletedPlan() {
        if (_activePlan.value?.status != AgentTaskStatus.EXECUTING) {
            _activePlan.value = null
        }
    }

    private suspend fun executeFromStepIndex(
        initialPlan: AgentTaskPlan,
        startIndex: Int,
        userApprovedSensitive: Boolean
    ) {
        val mutableSteps = initialPlan.steps.toMutableList()
        var currentPlan = initialPlan.copy(status = AgentTaskStatus.EXECUTING)
        _activePlan.value = currentPlan

        for (i in startIndex until mutableSteps.size) {
            val step = mutableSteps[i]
            // Stage 3 Risk Gate: pause before sensitive actions unless explicitly approved for this step
            if (step.riskLevel == ActionRiskLevel.REQUIRES_CONFIRMATION && !(userApprovedSensitive && i == startIndex)) {
                mutableSteps[i] = step.copy(
                    status = AgentStepStatus.WAITING_CONFIRMATION,
                    verificationNote = "Awaiting your explicit confirmation before changing device state."
                )
                val paused = currentPlan.copy(
                    steps = mutableSteps.toList(),
                    status = AgentTaskStatus.WAITING_CONFIRMATION,
                    finalSummary = "Paused before \"${step.title}\" — tap Approve to run or Cancel."
                )
                _activePlan.value = paused
                persistTaskSummary(paused)
                return
            }

            mutableSteps[i] = step.copy(status = AgentStepStatus.RUNNING)
            currentPlan = currentPlan.copy(steps = mutableSteps.toList(), status = AgentTaskStatus.EXECUTING)
            _activePlan.value = currentPlan

            val result = try {
                executor.executeAndVerify(step)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AgentActionExecutor.StepExecutionResult(
                    status = AgentStepStatus.FAILED,
                    verificationNote = e.localizedMessage ?: "Unexpected execution error"
                )
            }

            mutableSteps[i] = step.copy(
                status = result.status,
                verificationNote = result.verificationNote,
                manualFallbackLabel = result.manualFallbackLabel.ifBlank { step.manualFallbackLabel },
                manualFallbackAction = result.manualFallbackAction.ifBlank { step.manualFallbackAction }
            )
            currentPlan = currentPlan.copy(steps = mutableSteps.toList())
            _activePlan.value = currentPlan

            if (result.status == AgentStepStatus.FAILED) {
                val failedPlan = currentPlan.copy(
                    status = AgentTaskStatus.FAILED,
                    finalSummary = result.verificationNote
                )
                _activePlan.value = failedPlan
                persistTaskSummary(failedPlan)
                return
            }
        }

        val hasManualFallback = mutableSteps.any { it.status == AgentStepStatus.NEEDS_MANUAL_FALLBACK }
        val finalStatus = if (hasManualFallback) {
            AgentTaskStatus.PARTIAL_MANUAL_FALLBACK
        } else {
            AgentTaskStatus.COMPLETED
        }
        val summaryNote = mutableSteps.lastOrNull()?.verificationNote
            ?.takeIf { it.isNotBlank() }
            ?: "All ${mutableSteps.size} step(s) completed."

        val finished = currentPlan.copy(
            steps = mutableSteps.toList(),
            status = finalStatus,
            finalSummary = summaryNote
        )
        _activePlan.value = finished
        persistTaskSummary(finished)
    }

    private fun updateContextFromIntent(intent: AgentIntent) {
        when (intent) {
            is AgentIntent.Compound -> intent.subIntents.forEach(::updateContextFromIntent)
            is AgentIntent.LaunchApp -> contextMemory = contextMemory.copy(
                lastOpenedAppPackage = intent.resolvedPackage ?: contextMemory.lastOpenedAppPackage,
                lastOpenedAppLabel = intent.resolvedLabel ?: intent.appQuery
            )
            is AgentIntent.OpenSettingsPanel -> contextMemory = contextMemory.copy(
                lastSettingsAction = intent.settingsAction,
                lastSettingLabel = intent.displayLabel
            )
            is AgentIntent.ToggleSettingViaUi -> contextMemory = contextMemory.copy(
                lastSettingsAction = intent.settingsAction,
                lastSettingLabel = intent.settingLabel,
                lastBooleanSettingState = intent.desiredEnabled
            )
            is AgentIntent.SetDnd -> contextMemory = contextMemory.copy(
                lastSettingLabel = "Do Not Disturb",
                lastBooleanSettingState = intent.enabled
            )
            is AgentIntent.StartFocusOrSeva -> contextMemory = contextMemory.copy(
                lastFocusDurationMinutes = intent.durationMinutes
            )
            else -> Unit
        }
    }

    private suspend fun persistTaskSummary(plan: AgentTaskPlan) {
        runCatching {
            memoryRepository.recordAgentTaskExecution(
                AgentTaskExecutionEntity(
                    taskId = plan.taskId,
                    commandText = plan.originalCommand,
                    intentSummary = plan.intentSummary,
                    status = plan.status.name,
                    completedSteps = plan.completedStepsCount,
                    totalSteps = plan.steps.size,
                    riskLevel = plan.overallRisk.name,
                    verificationSummary = plan.finalSummary.ifBlank { plan.clarificationQuestion.orEmpty() },
                    backendLabel = "Local Android Agent",
                    createdAtMs = plan.createdAtMs,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }
}
