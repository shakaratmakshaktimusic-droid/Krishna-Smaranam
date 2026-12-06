package com.example

import com.example.ai.StrictDecisionEngine
import com.example.ai.TextAnalysisResult
import com.example.ai.VisualInferenceResult
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.DomainCategory
import com.example.data.EnforcementActionStep
import com.example.data.EnforcementStepResult
import com.example.data.GuardSettings
import com.example.data.ModelReadiness
import com.example.enforcement.EnforcementOrchestrator
import com.example.enforcement.EnforcementSystemBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrictDecisionAndEnforcementTest {

    private class RecordingBridge(
        private val adminActive: Boolean = true,
        private val ownerActive: Boolean = false
    ) : EnforcementSystemBridge {
        val executedOrder = mutableListOf<EnforcementActionStep>()

        override fun blockVisibleContent(): EnforcementStepResult {
            executedOrder.add(EnforcementActionStep.BLOCK_CONTENT)
            return EnforcementStepResult(EnforcementActionStep.BLOCK_CONTENT, true, "TestAccessibility")
        }

        override fun stopMediaPlayback(): EnforcementStepResult {
            executedOrder.add(EnforcementActionStep.STOP_PLAYBACK)
            return EnforcementStepResult(EnforcementActionStep.STOP_PLAYBACK, true, "TestMediaSession")
        }

        override fun closeOrRestrictApp(packageName: String): EnforcementStepResult {
            executedOrder.add(EnforcementActionStep.CLOSE_OR_RESTRICT_APP)
            return EnforcementStepResult(
                EnforcementActionStep.CLOSE_OR_RESTRICT_APP,
                true,
                if (ownerActive) "DeviceOwner.setPackagesSuspended" else "Fallback(HOME+killBackground)"
            )
        }

        override fun lockDeviceScreen(): EnforcementStepResult {
            executedOrder.add(EnforcementActionStep.LOCK_DEVICE)
            return EnforcementStepResult(
                EnforcementActionStep.LOCK_DEVICE,
                adminActive,
                if (adminActive) "DevicePolicyManager.lockNow()" else "LockUnavailable",
                if (adminActive) null else "Device Admin revoked"
            )
        }

        override fun isDeviceAdminActive(): Boolean = adminActive
        override fun isDeviceOwnerActive(): Boolean = ownerActive
    }

    private val decisionEngine = StrictDecisionEngine()

    @Test
    fun explicitContentExecutesExactFourStepOrderAndLocksDevice() {
        val bridge = RecordingBridge(adminActive = true, ownerActive = true)
        val orchestrator = EnforcementOrchestrator(bridge)
        val decision = decisionEngine.combineSignals(
            textResult = TextAnalysisResult(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.EXPLICIT_NUDITY_PORN,
                confidence = 0.95f,
                matchedSignals = listOf("porn"),
                safeContextApplied = false,
                normalizedPreviewLength = 20
            ),
            visualResult = null,
            temporalDecision = null,
            settings = GuardSettings()
        )

        val outcome = orchestrator.enforce("com.android.chrome", decision, bypassDebounce = true)
        assertNotNull(outcome)
        assertTrue(outcome!!.triggeredLock)
        assertEquals(
            listOf(
                EnforcementActionStep.BLOCK_CONTENT,
                EnforcementActionStep.STOP_PLAYBACK,
                EnforcementActionStep.CLOSE_OR_RESTRICT_APP,
                EnforcementActionStep.LOCK_DEVICE
            ),
            bridge.executedOrder
        )
    }

    @Test
    fun suggestiveKissingContentBlocksStopsClosesAndLocks() {
        val bridge = RecordingBridge(adminActive = true)
        val orchestrator = EnforcementOrchestrator(bridge)
        val decision = decisionEngine.combineSignals(
            textResult = TextAnalysisResult(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = ContentCategory.KISSING_INTIMATE,
                confidence = 0.88f,
                matchedSignals = listOf("kissing scene"),
                safeContextApplied = false,
                normalizedPreviewLength = 20
            ),
            visualResult = null,
            temporalDecision = null,
            settings = GuardSettings(lockOnSuggestive = true)
        )

        val outcome = orchestrator.enforce("com.google.android.youtube", decision, bypassDebounce = true)
        assertNotNull(outcome)
        assertTrue(outcome!!.triggeredLock)
        assertEquals(4, bridge.executedOrder.size)
        assertEquals(EnforcementActionStep.LOCK_DEVICE, bridge.executedOrder.last())
    }

    @Test
    fun uncertainMissingModelFailsClosedWithoutBlindlyLockingDevice() {
        val bridge = RecordingBridge(adminActive = true)
        val orchestrator = EnforcementOrchestrator(bridge)

        val missingModelResult = VisualInferenceResult(
            verdict = ClassificationVerdict.UNCERTAIN,
            category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
            explicitScore = 0f,
            suggestiveScore = 0f,
            safeScore = 0f,
            stageUsed = "NONE",
            readiness = ModelReadiness.MISSING_WEIGHTS,
            latencyMs = 2L,
            detail = "Stage 1 weights not installed"
        )

        val decision = decisionEngine.combineSignals(
            textResult = null,
            visualResult = missingModelResult,
            temporalDecision = null,
            settings = GuardSettings(strictFailClosedOnUncertain = true)
        )

        assertEquals(ClassificationVerdict.UNCERTAIN, decision.verdict)
        assertTrue("Fail-closed must restrict unverified content", decision.shouldBlockContent)
        assertTrue("Fail-closed must pause playback", decision.shouldStopPlayback)
        assertFalse("Must NOT lock device purely because of missing model / technical uncertainty", decision.shouldLockDevice)

        val outcome = orchestrator.enforce("com.google.android.youtube", decision, bypassDebounce = true)
        assertNotNull(outcome)
        assertFalse(outcome!!.triggeredLock)
        assertEquals(
            listOf(EnforcementActionStep.BLOCK_CONTENT, EnforcementActionStep.STOP_PLAYBACK),
            bridge.executedOrder
        )
    }

    @Test
    fun revokedDeviceAdminReportsHonestFailureWithoutCrashing() {
        val bridge = RecordingBridge(adminActive = false)
        val orchestrator = EnforcementOrchestrator(bridge)
        val decision = decisionEngine.decideForBlockedDomain(DomainCategory.PIRACY_FMHY, GuardSettings())

        val outcome = orchestrator.enforce("com.android.chrome", decision, bypassDebounce = true)
        assertNotNull(outcome)
        assertFalse(outcome!!.triggeredLock)
        val lockStep = outcome.steps.first { it.step == EnforcementActionStep.LOCK_DEVICE }
        assertFalse(lockStep.succeeded)
        assertNotNull(lockStep.limitationNote)
    }
}
