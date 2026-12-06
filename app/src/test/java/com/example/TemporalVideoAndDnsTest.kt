package com.example

import com.example.ai.TemporalVideoAnalyzer
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.PerformanceProfile
import com.example.service.DnsPacketFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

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

    @Test
    fun parsesIpv4UdpDnsQueryAndBuildsValidLocalNxDomainPacket() {
        val rawQuery = buildSyntheticIpv4UdpDnsQuery("fmhy.net")
        val parsed = DnsPacketFilter.parseIpv4UdpDnsQuery(rawQuery, rawQuery.size)
        assertNotNull(parsed)
        assertEquals("fmhy.net", parsed!!.queryDomain)
        assertEquals(53, parsed.dstPort)

        val nxResponse = DnsPacketFilter.buildNxDomainResponsePacket(rawQuery, parsed)
        assertTrue(nxResponse.size >= 40)
        // Verify QR=1 (response) and RCODE=3 (NXDOMAIN) in DNS header at offset 28
        val dnsFlagsHigh = nxResponse[28 + 2].toInt() and 0xFF
        val dnsFlagsLow = nxResponse[28 + 3].toInt() and 0xFF
        assertTrue("QR response bit must be set", (dnsFlagsHigh and 0x80) != 0)
        assertEquals("RCODE must be 3 (NXDOMAIN)", 3, dnsFlagsLow and 0x0F)
    }

    private fun buildSyntheticIpv4UdpDnsQuery(domain: String): ByteArray {
        val dns = ByteArrayOutputStream()
        // Transaction ID + standard query flags + QDCOUNT=1 + 0 answers/auth/add
        dns.write(byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        for (label in domain.split('.')) {
            dns.write(label.length)
            dns.write(label.toByteArray(Charsets.US_ASCII))
        }
        dns.write(0x00) // terminator
        dns.write(byteArrayOf(0x00, 0x01, 0x00, 0x01)) // QTYPE=A, QCLASS=IN
        val dnsBytes = dns.toByteArray()

        val totalLen = 20 + 8 + dnsBytes.size
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x45.toByte()
        pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[8] = 64
        pkt[9] = 17 // UDP
        // src 10.215.0.1 -> dst 10.215.0.2
        pkt[12] = 10; pkt[13] = 215.toByte(); pkt[14] = 0; pkt[15] = 1
        pkt[16] = 10; pkt[17] = 215.toByte(); pkt[18] = 0; pkt[19] = 2
        // UDP srcPort 54321 -> dstPort 53
        pkt[20] = 0xD4.toByte(); pkt[21] = 0x31
        pkt[22] = 0x00; pkt[23] = 53
        val udpLen = 8 + dnsBytes.size
        pkt[24] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsBytes, 0, pkt, 28, dnsBytes.size)
        return pkt
    }
}
