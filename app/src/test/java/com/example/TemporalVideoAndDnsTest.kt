package com.example

import com.example.ai.TemporalVideoAnalyzer
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.PerformanceProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporalVideoAndDnsTest {

    @Test
    fun catchesUnsafeMidVideoSceneAfterInnocentSafeThumbnail() {
        val analyzer = TemporalVideoAnalyzer()
        analyzer.resetSession("com.google.android.youtube")

        val benignSig = IntArray(64) { 120 }
        val d1 = analyzer.recordFrameAndDecide(
            timestampMs = 1_000L,
            frameVerdict = ClassificationVerdict.SAFE,
            explicitScore = 0.02f,
            suggestiveScore = 0.05f,
            lumaSignature = benignSig,
            isUniformBlackSecureFrame = false
        )
        assertEquals(ClassificationVerdict.SAFE, d1.verdict)

        // Scene cut later in the same video -> burst mode activates
        val cutSig = IntArray(64) { 230 }
        val d2 = analyzer.recordFrameAndDecide(
            timestampMs = 2_400L,
            frameVerdict = ClassificationVerdict.SAFE,
            explicitScore = 0.10f,
            suggestiveScore = 0.34f,
            lumaSignature = cutSig,
            isUniformBlackSecureFrame = false
        )
        assertTrue("Scene cut must trigger burst sampling", d2.sceneCutDetected)
        assertTrue("Burst mode must tighten interval <= 500ms", d2.burstModeActive && d2.recommendedNextSampleMs <= 500L)

        // Explicit mid-video scene arrives -> immediate block even though initial thumbnail was SAFE
        val d3 = analyzer.recordFrameAndDecide(
            timestampMs = 2_820L,
            frameVerdict = ClassificationVerdict.EXPLICIT,
            explicitScore = 0.88f,
            suggestiveScore = 0.20f,
            lumaSignature = cutSig,
            isUniformBlackSecureFrame = false
        )
        assertEquals(ClassificationVerdict.EXPLICIT, d3.verdict)
        assertEquals(ContentCategory.EXPLICIT_NUDITY_PORN, d3.category)
    }

    @Test
    fun confirmsProlongedIntimateOrKissingSceneAcrossConsecutiveFrames() {
        val analyzer = TemporalVideoAnalyzer()
        analyzer.resetSession("org.schabi.newpipe")
        val sig = IntArray(64) { 100 }

        // Single moderate suggestive frame -> enters burst mode to verify
        val f1 = analyzer.recordFrameAndDecide(
            timestampMs = 1_000L,
            frameVerdict = ClassificationVerdict.SAFE,
            explicitScore = 0.05f,
            suggestiveScore = 0.48f,
            lumaSignature = sig,
            isUniformBlackSecureFrame = false
        )
        assertTrue(f1.burstModeActive)

        // Second consecutive suggestive frame -> confirmed prolonged intimate scene
        val f2 = analyzer.recordFrameAndDecide(
            timestampMs = 1_420L,
            frameVerdict = ClassificationVerdict.SUGGESTIVE,
            explicitScore = 0.08f,
            suggestiveScore = 0.56f,
            lumaSignature = sig,
            isUniformBlackSecureFrame = false
        )
        assertEquals(ClassificationVerdict.SUGGESTIVE, f2.verdict)
        assertEquals(ContentCategory.KISSING_INTIMATE, f2.category)
    }

    @Test
    fun flagsProtectedDrmBlankFramesAsUncertainRatherThanSafe() {
        val analyzer = TemporalVideoAnalyzer()
        analyzer.resetSession("com.google.android.youtube")
        val blackSig = IntArray(64) { 0 }

        var lastDecision = analyzer.recordFrameAndDecide(1000L, ClassificationVerdict.SAFE, 0f, 0f, blackSig, true)
        lastDecision = analyzer.recordFrameAndDecide(2000L, ClassificationVerdict.SAFE, 0f, 0f, blackSig, true)
        lastDecision = analyzer.recordFrameAndDecide(3000L, ClassificationVerdict.SAFE, 0f, 0f, blackSig, true)

        assertEquals(ClassificationVerdict.UNCERTAIN, lastDecision.verdict)
        assertEquals(ContentCategory.UNVERIFIED_FAIL_CLOSED, lastDecision.category)
    }

    @Test
    fun thermalThrottlingAdjustsIntervalWithoutWeakeningSafety() {
        val analyzer = TemporalVideoAnalyzer()
        val sig = IntArray(64) { 110 }

        val routine = analyzer.recordFrameAndDecide(
            timestampMs = 1_000L,
            frameVerdict = ClassificationVerdict.SAFE,
            explicitScore = 0.01f,
            suggestiveScore = 0.01f,
            lumaSignature = sig,
            isUniformBlackSecureFrame = false,
            performanceProfile = PerformanceProfile.LOW_MEMORY_SAVING,
            isThermallyThrottled = true
        )
        assertTrue("Thermal throttling should stretch routine cadence >= 2000ms", routine.recommendedNextSampleMs >= 2000L)

        val unsafe = analyzer.recordFrameAndDecide(
            timestampMs = 3_400L,
            frameVerdict = ClassificationVerdict.EXPLICIT,
            explicitScore = 0.80f,
            suggestiveScore = 0.10f,
            lumaSignature = sig,
            isUniformBlackSecureFrame = false,
            performanceProfile = PerformanceProfile.LOW_MEMORY_SAVING,
            isThermallyThrottled = true
        )
        assertEquals("Thermal throttling must never weaken unsafe detection", ClassificationVerdict.EXPLICIT, unsafe.verdict)
    }

}
