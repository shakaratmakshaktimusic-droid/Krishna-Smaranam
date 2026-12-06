package com.example

import com.example.data.DefaultBlocklists
import com.example.data.DomainCategory
import com.example.data.GuardRepository
import com.example.data.PackageRuleType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlocklistRulesTest {

    @Test
    fun normalizesUrlsAndSubdomainsConsistently() {
        assertEquals("fmhy.net", GuardRepository.normalizeDomain("https://www.fmhy.net/videopiracyguide"))
        assertEquals("netflix.com", GuardRepository.normalizeDomain("http://m.netflix.com:443/browse?jbv=123"))
        assertEquals("hotstar.com", GuardRepository.normalizeDomain("  HOTSTAR.COM.  "))
    }

    @Test
    fun defaultBlocklistsCoverMajorOttPlatformsAndFmhyMirrors() {
        val domains = DefaultBlocklists.blockedDomains.associate { it.domain to it.category }
        assertEquals(DomainCategory.OTT_STREAMING, domains["netflix.com"])
        assertEquals(DomainCategory.OTT_STREAMING, domains["primevideo.com"])
        assertEquals(DomainCategory.OTT_STREAMING, domains["hotstar.com"])
        assertEquals(DomainCategory.OTT_STREAMING, domains["disneyplus.com"])
        assertEquals(DomainCategory.PIRACY_FMHY, domains["fmhy.net"])
        assertEquals(DomainCategory.PIRACY_FMHY, domains["fmhy.pages.dev"])
        assertEquals(DomainCategory.PIRACY_FMHY, domains["fmhy.vercel.app"])
    }

    @Test
    fun defaultPackageRulesCoverVerifiedYoutubeClientsAndBankingExclusionsWithoutInventingMorpheId() {
        val pkgRules = DefaultBlocklists.packageRules.associate { it.packageName to it.ruleType }
        assertEquals(PackageRuleType.MONITORED_VIDEO_CLIENT, pkgRules["com.google.android.youtube"])
        assertEquals(PackageRuleType.MONITORED_VIDEO_CLIENT, pkgRules["app.revanced.android.youtube"])
        assertEquals(PackageRuleType.MONITORED_VIDEO_CLIENT, pkgRules["org.schabi.newpipe"])
        assertEquals(PackageRuleType.MONITORED_VIDEO_CLIENT, pkgRules["com.github.libretube"])

        assertEquals(PackageRuleType.BLOCKED_OTT, pkgRules["com.netflix.mediaclient"])
        assertEquals(PackageRuleType.BLOCKED_OTT, pkgRules["com.amazon.avod.thirdpartyclient"])
        assertEquals(PackageRuleType.BLOCKED_OTT, pkgRules["in.startv.hotstar"])

        assertEquals(PackageRuleType.SENSITIVE_EXCLUDED, pkgRules["com.google.android.apps.nbu.paisa.user"])
        assertEquals(PackageRuleType.SENSITIVE_EXCLUDED, pkgRules["com.phonepe.app"])

        // Confirm we never invented a fake package identifier for Morphe
        assertFalse(pkgRules.keys.any { it.contains("morphe", ignoreCase = true) })
        assertTrue(DefaultBlocklists.sensitivePackageTokens.contains("upi"))
        assertTrue(DefaultBlocklists.sensitivePackageTokens.contains("bank"))
    }
}
