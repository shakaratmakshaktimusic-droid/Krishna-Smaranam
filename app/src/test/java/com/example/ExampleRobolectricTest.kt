package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import com.example.data.DomainCategory
import com.example.data.EnforcementActionStep
import com.example.data.EnforcementOutcome
import com.example.data.EnforcementStepResult
import com.example.data.GuardDatabase
import com.example.data.GuardRepository
import com.example.data.PackageRuleType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: GuardDatabase
    private lateinit var repository: GuardRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = GuardDatabase.createInMemory(context)
        repository = GuardRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appNameMatchesPlatformMetadata() {
        assertEquals("AI Content Guard", context.getString(R.string.app_name))
    }

    @Test
    fun seedsDefaultOttPiracyFmhyAndBankingExclusionRulesLocally() = runTest {
        repository.ensureSeededAndWarmCache()

        // OTT platforms & subdomains
        assertEquals(DomainCategory.OTT_STREAMING, repository.matchBlockedDomain("www.netflix.com"))
        assertEquals(DomainCategory.OTT_STREAMING, repository.matchBlockedDomain("m.hotstar.com"))
        assertEquals(DomainCategory.OTT_STREAMING, repository.matchBlockedDomain("https://www.primevideo.com/detail/123"))
        assertTrue(repository.isBlockedOttPackage("com.netflix.mediaclient"))
        assertTrue(repository.isBlockedOttPackage("in.startv.hotstar"))
        assertTrue(repository.isBlockedOttPackage("com.amazon.avod.thirdpartyclient"))

        // Piracy directories including FMHY & mirrors
        assertEquals(DomainCategory.PIRACY_FMHY, repository.matchBlockedDomain("fmhy.net"))
        assertEquals(DomainCategory.PIRACY_FMHY, repository.matchBlockedDomain("sub.fmhy.pages.dev"))
        assertEquals(DomainCategory.PIRACY_FMHY, repository.matchBlockedDomain("fmhy.vercel.app"))
        assertEquals(DomainCategory.PIRACY_FMHY, repository.matchBlockedDomain("watchmovies-free-hd.example"))

        // Adult TLD & explicit sites
        assertEquals(DomainCategory.ADULT_EXPLICIT, repository.matchBlockedDomain("randomsite.xxx"))
        assertEquals(DomainCategory.ADULT_EXPLICIT, repository.matchBlockedDomain("pornhub.com"))

        // Harmless domains allowed
        assertNull(repository.matchBlockedDomain("wikipedia.org"))
        assertNull(repository.matchBlockedDomain("developer.android.com"))

        // Banking / UPI privacy exclusions
        assertTrue(repository.isSensitiveExcludedPackage("com.google.android.apps.nbu.paisa.user"))
        assertTrue(repository.isSensitiveExcludedPackage("com.phonepe.app"))
        assertTrue(repository.isSensitiveExcludedPackage("com.example.mybank.upi"))
        assertFalse(repository.isSensitiveExcludedPackage("com.google.android.youtube"))
    }

    @Test
    fun supportsCustomVideoClientsAndSanitizedLocalIncidentLogs() = runTest {
        repository.ensureSeededAndWarmCache()

        // Verified built-in clients
        assertTrue(repository.isMonitoredVideoClient("com.google.android.youtube"))
        assertTrue(repository.isMonitoredVideoClient("org.schabi.newpipe"))
        assertTrue(repository.isMonitoredVideoClient("com.github.libretube"))
        assertTrue(repository.isMonitoredVideoClient("app.revanced.android.youtube"))

        // User adds custom fork (e.g. YouTube Morphe build) without inventing package IDs
        val added = repository.addOrUpdatePackageRule(
            packageName = "org.custom.morphe.client",
            displayName = "YouTube Morphe (User Build)",
            ruleType = PackageRuleType.MONITORED_VIDEO_CLIENT,
            note = "User added"
        )
        assertTrue(added)
        assertTrue(repository.isMonitoredVideoClient("org.custom.morphe.client"))

        // Record sanitized incident log locally
        repository.recordIncident(
            EnforcementOutcome(
                verdict = ClassificationVerdict.EXPLICIT,
                category = ContentCategory.BLOCKED_OTT_STREAMING,
                offendingPackage = "com.netflix.mediaclient",
                triggeredLock = true,
                steps = listOf(
                    EnforcementStepResult(EnforcementActionStep.BLOCK_CONTENT, true, "Accessibility"),
                    EnforcementStepResult(EnforcementActionStep.STOP_PLAYBACK, true, "AudioFocus"),
                    EnforcementStepResult(EnforcementActionStep.CLOSE_OR_RESTRICT_APP, true, "HOME+kill"),
                    EnforcementStepResult(EnforcementActionStep.LOCK_DEVICE, true, "lockNow")
                ),
                latencyMs = 14L
            )
        )
        val logs = repository.recentIncidentsFlow.first()
        assertEquals(1, logs.size)
        assertEquals("com.netflix.mediaclient", logs.first().offendingPackage)
        assertTrue(logs.first().deviceLocked)
    }
}
