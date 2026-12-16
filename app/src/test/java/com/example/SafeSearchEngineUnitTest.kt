package com.example

import com.example.domain.ContentProtectionConfig
import com.example.domain.SafeSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeSearchEngineUnitTest {

    private val forcedConfig = ContentProtectionConfig(safeSearchEnabled = true)

    @Test
    fun nativeGoogleApp_safeSearchOffBanner_isRedirectedToSafeSearchUrl() {
        val decision = SafeSearchEngine.evaluateNativeGoogleApp(
            query = "study material",
            visibleSnippets = listOf("SafeSearch is off"),
            config = forcedConfig,
            strictMode = false
        )

        assertTrue(decision is SafeSearchEngine.NativeGoogleAppDecision.EnforceSafeSearchInBrowser)
        val enforced = decision as SafeSearchEngine.NativeGoogleAppDecision.EnforceSafeSearchInBrowser
        assertTrue(enforced.enforcedUrl.contains("safe=active"))
        assertTrue(enforced.enforcedUrl.contains("ssui=on"))
        assertTrue(enforced.enforcedUrl.contains("study"))
    }

    @Test
    fun nativeGoogleApp_safeSearchSettingsTampering_isBlocked() {
        val decision = SafeSearchEngine.evaluateNativeGoogleApp(
            query = null,
            visibleSnippets = listOf("SafeSearch", "Turn off SafeSearch", "Explicit results"),
            config = forcedConfig,
            strictMode = false
        )

        assertTrue(decision is SafeSearchEngine.NativeGoogleAppDecision.BlockSafeSearchTamper)
    }

    @Test
    fun supportedBrowserSearch_isRedirectedWithSafeSearchEnabled() {
        val decision = SafeSearchEngine.evaluateUrl(
            rawUrl = "https://www.google.com/search?q=study+material",
            config = forcedConfig,
            strictMode = true
        )

        assertTrue(decision is SafeSearchEngine.Decision.EnforceRedirect)
        val enforced = decision as SafeSearchEngine.Decision.EnforceRedirect
        assertTrue(enforced.enforcedUrl.contains("safe=active"))
    }

    @Test
    fun youtubeSearch_isNotTreatedAsASafeSearchProvider() {
        val decision = SafeSearchEngine.evaluateUrl(
            rawUrl = "https://www.youtube.com/results?search_query=study",
            config = forcedConfig,
            strictMode = true
        )

        assertEquals(SafeSearchEngine.Decision.NotASearchUrl, decision)
    }
}
