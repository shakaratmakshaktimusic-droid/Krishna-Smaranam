package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.guardPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ai_content_guard_prefs"
)

data class GuardSettings(
    val protectionEnabled: Boolean = true,
    val lockOnExplicit: Boolean = true,
    val lockOnSuggestive: Boolean = true,
    val lockOnBlockedOtt: Boolean = true,
    val strictFailClosedOnUncertain: Boolean = true,
    val blockOttPlatforms: Boolean = true,
    val blockPiracyDirectories: Boolean = true,
    val blockUnknownStreamingHeuristics: Boolean = true,
    val monitorYoutubeClients: Boolean = true,
    val monitorBrowsersAndSearch: Boolean = true,
    val visualFrameInspectionEnabled: Boolean = false,
    val localDnsVpnEnabled: Boolean = false,
    val verifiedBlocklistAutoCheck: Boolean = false,
    val performanceProfile: PerformanceProfile = PerformanceProfile.BALANCED,
    val blocklistVersion: String = "2026.12.06-local",
    val lastBlocklistVerifiedMs: Long = 0L,
    val lastSelfCheckSummary: String = "Initial local verification pending"
)

class GuardPreferencesRepository(private val context: Context) {

    private object Keys {
        val PROTECTION_ENABLED = booleanPreferencesKey("protection_enabled")
        val LOCK_ON_EXPLICIT = booleanPreferencesKey("lock_on_explicit")
        val LOCK_ON_SUGGESTIVE = booleanPreferencesKey("lock_on_suggestive")
        val LOCK_ON_BLOCKED_OTT = booleanPreferencesKey("lock_on_blocked_ott")
        val STRICT_FAIL_CLOSED = booleanPreferencesKey("strict_fail_closed")
        val BLOCK_OTT = booleanPreferencesKey("block_ott")
        val BLOCK_PIRACY = booleanPreferencesKey("block_piracy")
        val BLOCK_UNKNOWN_STREAMING = booleanPreferencesKey("block_unknown_streaming")
        val MONITOR_YOUTUBE = booleanPreferencesKey("monitor_youtube")
        val MONITOR_BROWSERS = booleanPreferencesKey("monitor_browsers")
        val VISUAL_INSPECTION = booleanPreferencesKey("visual_inspection")
        val LOCAL_DNS_VPN = booleanPreferencesKey("local_dns_vpn")
        val AUTO_UPDATE_CHECK = booleanPreferencesKey("auto_update_check")
        val PERFORMANCE_PROFILE = stringPreferencesKey("performance_profile")
        val BLOCKLIST_VERSION = stringPreferencesKey("blocklist_version")
        val LAST_BLOCKLIST_VERIFIED = longPreferencesKey("last_blocklist_verified")
        val LAST_SELF_CHECK = stringPreferencesKey("last_self_check")
    }

    val settingsFlow: Flow<GuardSettings> = context.guardPreferencesDataStore.data.map { prefs ->
        val profileName = prefs[Keys.PERFORMANCE_PROFILE] ?: PerformanceProfile.BALANCED.name
        val profile = runCatching { PerformanceProfile.valueOf(profileName) }
            .getOrDefault(PerformanceProfile.BALANCED)
        GuardSettings(
            protectionEnabled = prefs[Keys.PROTECTION_ENABLED] ?: true,
            lockOnExplicit = prefs[Keys.LOCK_ON_EXPLICIT] ?: true,
            lockOnSuggestive = prefs[Keys.LOCK_ON_SUGGESTIVE] ?: true,
            lockOnBlockedOtt = prefs[Keys.LOCK_ON_BLOCKED_OTT] ?: true,
            strictFailClosedOnUncertain = prefs[Keys.STRICT_FAIL_CLOSED] ?: true,
            blockOttPlatforms = prefs[Keys.BLOCK_OTT] ?: true,
            blockPiracyDirectories = prefs[Keys.BLOCK_PIRACY] ?: true,
            blockUnknownStreamingHeuristics = prefs[Keys.BLOCK_UNKNOWN_STREAMING] ?: true,
            monitorYoutubeClients = prefs[Keys.MONITOR_YOUTUBE] ?: true,
            monitorBrowsersAndSearch = prefs[Keys.MONITOR_BROWSERS] ?: true,
            visualFrameInspectionEnabled = prefs[Keys.VISUAL_INSPECTION] ?: false,
            localDnsVpnEnabled = prefs[Keys.LOCAL_DNS_VPN] ?: false,
            verifiedBlocklistAutoCheck = prefs[Keys.AUTO_UPDATE_CHECK] ?: false,
            performanceProfile = profile,
            blocklistVersion = prefs[Keys.BLOCKLIST_VERSION] ?: "2026.12.06-local",
            lastBlocklistVerifiedMs = prefs[Keys.LAST_BLOCKLIST_VERIFIED] ?: 0L,
            lastSelfCheckSummary = prefs[Keys.LAST_SELF_CHECK] ?: "Local rules verified"
        )
    }

    suspend fun updateProtectionEnabled(enabled: Boolean) {
        context.guardPreferencesDataStore.edit { it[Keys.PROTECTION_ENABLED] = enabled }
    }

    suspend fun updateLockPolicies(
        lockOnExplicit: Boolean,
        lockOnSuggestive: Boolean,
        lockOnBlockedOtt: Boolean
    ) {
        context.guardPreferencesDataStore.edit {
            it[Keys.LOCK_ON_EXPLICIT] = lockOnExplicit
            it[Keys.LOCK_ON_SUGGESTIVE] = lockOnSuggestive
            it[Keys.LOCK_ON_BLOCKED_OTT] = lockOnBlockedOtt
        }
    }

    suspend fun updateStrictFailClosed(enabled: Boolean) {
        context.guardPreferencesDataStore.edit { it[Keys.STRICT_FAIL_CLOSED] = enabled }
    }

    suspend fun updatePlatformRules(
        blockOtt: Boolean,
        blockPiracy: Boolean,
        blockUnknownStreaming: Boolean
    ) {
        context.guardPreferencesDataStore.edit {
            it[Keys.BLOCK_OTT] = blockOtt
            it[Keys.BLOCK_PIRACY] = blockPiracy
            it[Keys.BLOCK_UNKNOWN_STREAMING] = blockUnknownStreaming
        }
    }

    suspend fun updateServiceFlags(
        visualInspection: Boolean? = null,
        localDnsVpn: Boolean? = null
    ) {
        context.guardPreferencesDataStore.edit {
            if (visualInspection != null) it[Keys.VISUAL_INSPECTION] = visualInspection
            if (localDnsVpn != null) it[Keys.LOCAL_DNS_VPN] = localDnsVpn
        }
    }

    suspend fun updatePerformanceProfile(profile: PerformanceProfile) {
        context.guardPreferencesDataStore.edit { it[Keys.PERFORMANCE_PROFILE] = profile.name }
    }

    suspend fun updateVerifiedBlocklistAutoCheck(enabled: Boolean) {
        context.guardPreferencesDataStore.edit { it[Keys.AUTO_UPDATE_CHECK] = enabled }
    }

    suspend fun recordBlocklistVerification(version: String, timestampMs: Long, summary: String) {
        context.guardPreferencesDataStore.edit {
            it[Keys.BLOCKLIST_VERSION] = version
            it[Keys.LAST_BLOCKLIST_VERIFIED] = timestampMs
            it[Keys.LAST_SELF_CHECK] = summary
        }
    }
}
