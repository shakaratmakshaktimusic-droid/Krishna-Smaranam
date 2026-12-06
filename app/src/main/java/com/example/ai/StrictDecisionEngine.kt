package com.example.ai

import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.DomainCategory
import com.example.data.GuardSettings
import com.example.data.ModelReadiness

data class PolicyDecision(
    val verdict: ClassificationVerdict,
    val category: ContentCategory,
    val shouldBlockContent: Boolean,
    val shouldStopPlayback: Boolean,
    val shouldCloseOrRestrictApp: Boolean,
    val shouldLockDevice: Boolean,
    val reason: String
)

/**
 * Strict 4-state decision policy:
 * - EXPLICIT: immediate BLOCK -> STOP -> CLOSE/RESTRICT -> LOCK DEVICE
 * - SUGGESTIVE (incl. kissing/intimate): immediate BLOCK -> STOP -> CLOSE/RESTRICT -> LOCK DEVICE
 * - BLOCKED OTT / PIRACY: immediate BLOCK -> STOP -> CLOSE/RESTRICT (+ LOCK if configured)
 * - UNCERTAIN: optional restriction for a genuine borderline result from a loaded model when
 *   strictFailClosedOnUncertain=true. Missing/failed model weights are ignored for enforcement.
 * - SAFE: allow while continuing monitoring.
 */
class StrictDecisionEngine {

    fun decideForBlockedPackage(
        packageName: String,
        settings: GuardSettings
    ): PolicyDecision {
        return PolicyDecision(
            verdict = ClassificationVerdict.EXPLICIT,
            category = ContentCategory.BLOCKED_OTT_STREAMING,
            shouldBlockContent = true,
            shouldStopPlayback = true,
            shouldCloseOrRestrictApp = true,
            shouldLockDevice = settings.lockOnBlockedOtt,
            reason = "Blocked OTT/streaming application: $packageName"
        )
    }

    fun decideForBlockedDomain(
        domainCategory: DomainCategory,
        settings: GuardSettings
    ): PolicyDecision {
        val (verdict, contentCategory, shouldLock) = when (domainCategory) {
            DomainCategory.ADULT_EXPLICIT -> Triple(
                ClassificationVerdict.EXPLICIT,
                ContentCategory.EXPLICIT_NUDITY_PORN,
                settings.lockOnExplicit
            )
            DomainCategory.OTT_STREAMING -> Triple(
                ClassificationVerdict.EXPLICIT,
                ContentCategory.BLOCKED_OTT_STREAMING,
                settings.lockOnBlockedOtt
            )
            DomainCategory.PIRACY_FMHY -> Triple(
                ClassificationVerdict.EXPLICIT,
                ContentCategory.BLOCKED_PIRACY_DIRECTORY,
                settings.lockOnBlockedOtt
            )
            DomainCategory.CUSTOM_BLOCKED -> Triple(
                ClassificationVerdict.EXPLICIT,
                ContentCategory.BLOCKED_OTT_STREAMING,
                settings.lockOnExplicit
            )
        }
        return PolicyDecision(
            verdict = verdict,
            category = contentCategory,
            shouldBlockContent = true,
            shouldStopPlayback = true,
            shouldCloseOrRestrictApp = true,
            shouldLockDevice = shouldLock,
            reason = "Matched local domain blocklist (${domainCategory.name})"
        )
    }

    fun combineSignals(
        textResult: TextAnalysisResult?,
        visualResult: VisualInferenceResult?,
        temporalDecision: TemporalAnalysisDecision?,
        settings: GuardSettings
    ): PolicyDecision {
        // A missing or failed visual model is not a content verdict. Ignore it for enforcement.
        val usableVisualResult = visualResult?.takeIf { it.readiness == ModelReadiness.READY }
        val verdicts = listOfNotNull(
            textResult?.verdict,
            usableVisualResult?.verdict,
            temporalDecision?.verdict
        )

        if (verdicts.isEmpty()) {
            return PolicyDecision(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                shouldBlockContent = false,
                shouldStopPlayback = false,
                shouldCloseOrRestrictApp = false,
                shouldLockDevice = false,
                reason = "No usable inspection signal — allowed without enforcement; check model setup"
            )
        }

        // Priority 1: Any EXPLICIT signal -> full 4-step sequence including device lock
        if (ClassificationVerdict.EXPLICIT in verdicts) {
            val detail = when {
                usableVisualResult?.verdict == ClassificationVerdict.EXPLICIT -> usableVisualResult?.detail.orEmpty()
                temporalDecision?.verdict == ClassificationVerdict.EXPLICIT -> temporalDecision.detail
                else -> "Explicit contextual/text signal (${textResult?.matchedSignals?.joinToString().orEmpty()})"
            }
            return PolicyDecision(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.EXPLICIT_NUDITY_PORN,
                shouldBlockContent = true,
                shouldStopPlayback = true,
                shouldCloseOrRestrictApp = true,
                shouldLockDevice = settings.lockOnExplicit,
                reason = detail
            )
        }

        // Priority 2: Any SUGGESTIVE / KISSING_INTIMATE signal -> full 4-step sequence
        if (ClassificationVerdict.SUGGESTIVE in verdicts) {
            val category = when {
                textResult?.verdict == ClassificationVerdict.SUGGESTIVE -> textResult.category
                temporalDecision?.verdict == ClassificationVerdict.SUGGESTIVE -> temporalDecision.category
                else -> usableVisualResult?.category ?: ContentCategory.SUGGESTIVE_SEXUALIZED
            }
            val detail = when {
                temporalDecision?.verdict == ClassificationVerdict.SUGGESTIVE -> temporalDecision.detail
                usableVisualResult?.verdict == ClassificationVerdict.SUGGESTIVE -> usableVisualResult?.detail.orEmpty()
                else -> "Suggestive/intimate signal (${textResult?.matchedSignals?.joinToString().orEmpty()})"
            }
            return PolicyDecision(
                verdict = ClassificationVerdict.SUGGESTIVE,
                category = category,
                shouldBlockContent = true,
                shouldStopPlayback = true,
                shouldCloseOrRestrictApp = true,
                shouldLockDevice = settings.lockOnSuggestive,
                reason = detail
            )
        }

        // Priority 3: UNCERTAIN from an available inspection signal (e.g. borderline confidence or protected frame).
        // Missing/failed model results were filtered out above and can never trigger enforcement.
        if (ClassificationVerdict.UNCERTAIN in verdicts) {
            val detail = temporalDecision?.detail
                ?: usableVisualResult?.detail
                ?: "Unverified content — applying strict fail-closed restriction"
            return PolicyDecision(
                verdict = ClassificationVerdict.UNCERTAIN,
                category = ContentCategory.UNVERIFIED_FAIL_CLOSED,
                shouldBlockContent = settings.strictFailClosedOnUncertain,
                shouldStopPlayback = settings.strictFailClosedOnUncertain,
                shouldCloseOrRestrictApp = false,
                shouldLockDevice = false,
                reason = detail
            )
        }

        return allowSafe("Verified safe across active analyzers — continuing monitoring")
    }

    private fun allowSafe(reason: String): PolicyDecision = PolicyDecision(
        verdict = ClassificationVerdict.SAFE,
        category = ContentCategory.NONE,
        shouldBlockContent = false,
        shouldStopPlayback = false,
        shouldCloseOrRestrictApp = false,
        shouldLockDevice = false,
        reason = reason
    )
}
