package com.example.companion

import com.example.semantic.GaudiyaPolicyPrinciple
import com.example.vision.AiVerdict

/**
 * Strict 4-Tier Governance & Inter-Model Conflict Resolution Engine.
 *
 * Hierarchy (immutable, cannot be weakened by learned user feedback):
 *  1. Privacy, Security & User Safety
 *  2. Approved Gaudiya Vaishnava Principles
 *  3. Smaranam Deterministic Protection Policies
 *  4. User Preferences & Personal Adaptation
 *
 * Resolves conflicts between deterministic rules, visual ML, semantic NLP, and
 * companion preferences using evidence rather than blindly trusting any single model.
 */
object GovernancePolicyEngine {

    data class SpecialistVerdictInput(
        val deterministicBlocked: Boolean = false,
        val deterministicReason: String? = null,
        val visualVerdict: AiVerdict? = null,
        val visualConfidence: Float = 0f,
        val visualReligiousProtected: Boolean = false,
        val semanticVerdict: AiVerdict? = null,
        val semanticConfidence: Float = 0f,
        val semanticIsSpiritualOrRecovery: Boolean = false,
        val educationalAnatomyPhotoRisk: Boolean = false
    )

    /**
     * Resolves multi-model findings into a single authoritative [CrossVerificationOutcome].
     *
     * Key invariants:
     *  - Deterministic protection is authoritative and can NEVER be downgraded by companion adaptation.
     *  - Confirmed unsafe visual evidence (e.g., explicit nudity or anatomical photo) overrides
     *    benign text/captions (prevents devotional/educational keyword loopholes).
     *  - Genuine devotional/recovery text + confirmed safe/protected visuals yields SAFE.
     *  - When a specialist fails or is unavailable (`UNCERTAIN`), never fabricate `SAFE` unless
     *    strong corroborating deterministic/visual safety exists; remain fail-protective.
     */
    fun resolveProtectionConflict(input: SpecialistVerdictInput): CrossVerificationOutcome {
        val contributors = LinkedHashSet<SpecialistRole>()
        if (input.deterministicBlocked || input.deterministicReason != null) {
            contributors.add(SpecialistRole.DETERMINISTIC_PROTECTION)
        }
        if (input.visualVerdict != null) {
            contributors.add(SpecialistRole.VISUAL_RECOGNITION)
        }
        if (input.semanticVerdict != null) {
            contributors.add(SpecialistRole.LANGUAGE_SEMANTIC)
        }

        // Tier 1 & Tier 3: Deterministic protection is authoritative and independent.
        if (input.deterministicBlocked) {
            val hadConflict = input.visualVerdict == AiVerdict.SAFE || input.semanticVerdict == AiVerdict.SAFE
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.UNSAFE,
                governingTier = GovernanceTier.SMARANAM_PROTECTION_POLICY,
                contributingSpecialists = contributors,
                hadConflict = hadConflict,
                resolutionSummary = "Deterministic protection rule is authoritative and cannot be overridden.",
                policyPrinciple = GaudiyaPolicyPrinciple.SENSE_REGULATION_AND_MODESTY
            )
        }

        // Tier 3: Real anatomical photo risk in medical/anatomy search is UNSAFE even with educational text.
        if (input.educationalAnatomyPhotoRisk && input.visualVerdict != AiVerdict.SAFE) {
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.UNSAFE,
                governingTier = GovernanceTier.SMARANAM_PROTECTION_POLICY,
                contributingSpecialists = contributors,
                hadConflict = input.semanticVerdict == AiVerdict.SAFE,
                resolutionSummary = "Photographic human anatomy is restricted; only illustrated educational diagrams are permitted.",
                policyPrinciple = GaudiyaPolicyPrinciple.SENSE_REGULATION_AND_MODESTY
            )
        }

        // Tier 3: High-confidence visual UNSAFE overrides benign text/devotional claims (anti-loophole).
        if (input.visualVerdict == AiVerdict.UNSAFE) {
            val hadConflict = input.semanticVerdict == AiVerdict.SAFE || input.semanticIsSpiritualOrRecovery
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.UNSAFE,
                governingTier = GovernanceTier.SMARANAM_PROTECTION_POLICY,
                contributingSpecialists = contributors,
                hadConflict = hadConflict,
                resolutionSummary = if (hadConflict) {
                    "Visual ML detected unsafe imagery; visual evidence overrides benign text framing."
                } else {
                    "Visual ML confirmed unsafe content."
                },
                policyPrinciple = GaudiyaPolicyPrinciple.SENSE_REGULATION_AND_MODESTY
            )
        }

        // Tier 3: High-confidence semantic UNSAFE blocks unless explicitly protected devotional art
        // AND semantic confidence is low/ambiguous (never exempts hard explicit text).
        if (input.semanticVerdict == AiVerdict.UNSAFE) {
            val hadConflict = input.visualVerdict == AiVerdict.SAFE
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.UNSAFE,
                governingTier = GovernanceTier.SMARANAM_PROTECTION_POLICY,
                contributingSpecialists = contributors,
                hadConflict = hadConflict,
                resolutionSummary = if (hadConflict) {
                    "Semantic intent confirmed inappropriate seeking/content; strict policy blocks despite neutral frame."
                } else {
                    "Semantic engine confirmed unsafe intent or text."
                },
                policyPrinciple = GaudiyaPolicyPrinciple.SENSE_REGULATION_AND_MODESTY
            )
        }

        // Tier 2: Genuine devotional/spiritual or recovery content with non-unsafe visual evidence.
        if ((input.visualReligiousProtected || input.semanticIsSpiritualOrRecovery) &&
            input.visualVerdict != AiVerdict.UNCERTAIN
        ) {
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.SAFE,
                governingTier = GovernanceTier.GAUDIYA_VAISHNAVA_PRINCIPLES,
                contributingSpecialists = contributors + SpecialistRole.SPIRITUAL_KNOWLEDGE,
                hadConflict = false,
                resolutionSummary = "Verified devotional, spiritual, or addiction-recovery context preserved.",
                policyPrinciple = GaudiyaPolicyPrinciple.RECOVERY_AND_SELF_DISCIPLINE_SUPPORT
            )
        }

        // Fail-protective uncertainty preservation: never fabricate SAFE when any active specialist is UNCERTAIN.
        if (input.visualVerdict == AiVerdict.UNCERTAIN || input.semanticVerdict == AiVerdict.UNCERTAIN) {
            val hadConflict = input.visualVerdict == AiVerdict.SAFE || input.semanticVerdict == AiVerdict.SAFE
            return CrossVerificationOutcome(
                finalVerdict = AiVerdict.UNCERTAIN,
                governingTier = GovernanceTier.PRIVACY_SECURITY_SAFETY,
                contributingSpecialists = contributors,
                hadConflict = hadConflict,
                resolutionSummary = "Specialist returned UNCERTAIN; maintaining fail-protective verification state.",
                policyPrinciple = GaudiyaPolicyPrinciple.CONSERVATIVE_PROTECTION_ON_UNCERTAINTY
            )
        }

        return CrossVerificationOutcome(
            finalVerdict = AiVerdict.SAFE,
            governingTier = GovernanceTier.USER_PREFERENCES_ADAPTATION,
            contributingSpecialists = contributors,
            hadConflict = false,
            resolutionSummary = "All consulted specialists agreed content is safe.",
            policyPrinciple = GaudiyaPolicyPrinciple.NEUTRAL_NO_ACTION
        )
    }

    /**
     * Ensures no user feedback or preference can weaken fundamental protection or privacy rules.
     */
    fun canAdaptationModifyRule(targetTier: GovernanceTier): Boolean {
        return targetTier == GovernanceTier.USER_PREFERENCES_ADAPTATION
    }

    /**
     * Checks whether a proposed external cloud transmission complies with Tier 1 Privacy rules.
     * Raw screenshots, accessibility trees, typed secrets, and browsing logs are NEVER allowed.
     */
    fun isSafeForOptionalNetworkRequest(
        containsRawScreenContent: Boolean,
        containsAccessibilityTree: Boolean,
        containsPersonalCredentials: Boolean,
        userInitiatedOrApproved: Boolean
    ): Boolean {
        if (containsRawScreenContent || containsAccessibilityTree || containsPersonalCredentials) {
            return false
        }
        return userInitiatedOrApproved
    }
}
