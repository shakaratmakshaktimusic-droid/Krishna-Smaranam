package com.example.ui.screens.companion

import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.companion.CompanionVoicePersona
import com.example.companion.DevicePerformanceProfile
import com.example.companion.PreLoadNetworkPolicy
import com.example.companion.ReasoningBackendMode
import com.example.ui.theme.FreedomGlass
import java.util.Locale

/**
 * Intelligence, Resource Budget, Privacy Transparency, JARVIS Auto-Invoke & Android Gateways Centre.
 */
@Composable
fun CompanionIntelligenceCentre(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    bottomPadding: Dp
) {
    val g = FreedomGlass.colors

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "local_companion.litertlm"
            callbacks.onImportLocalModelUri(uri, fileName)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("companion_intelligence_centre"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Local AI Core, RAM Footprint & Optional .litertlm Model Slot
        item(key = "intel_resource_card") {
            val res = uiState.resourceSnapshot
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = g.devotionalGold)
                        Column {
                            Text(
                                text = "Local AI Engine & Resource Budget",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = g.textPrimary
                            )
                            Text(
                                text = if (res != null) {
                                    "App RAM: ~${res.appFootprintMb} MB · Device: ${res.availableRamMb}/${res.totalRamMb} MB free · ${res.cpuCores} cores"
                                } else {
                                    "Negligible idle footprint (<35 MB RAM)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textSecondary
                            )
                        }
                    }

                    if (res != null) {
                        Text(
                            text = res.recommendationNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary
                        )
                    }

                    // 100% Local-Only Default vs Opt-In Cloud AI Selector
                    Text(
                        text = "Reasoning Mode (100% Local Default)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ReasoningBackendMode.LOCAL_ONLY to "100% Local (Default)",
                            ReasoningBackendMode.HYBRID_LOCAL_DECIDES to "Hybrid (Opt-In Cloud)",
                            ReasoningBackendMode.FIREBASE_AI_PREFERRED to "Cloud Preferred"
                        ).forEach { (mode, label) ->
                            val selected = uiState.reasoningMode == mode
                            Surface(
                                onClick = { callbacks.onSetReasoningMode(mode) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) g.devotionalGold.copy(alpha = 0.22f) else g.glassSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) g.devotionalGold else g.glassBorder),
                                modifier = Modifier.testTag("reasoning_mode_${mode.id}")
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) g.textPrimary else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    // Device Performance Profile Selector
                    Text(
                        text = "Device Hardware Profile",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DevicePerformanceProfile.entries.forEach { profile ->
                            val selected = uiState.deviceProfileOverride == profile
                            Surface(
                                onClick = { callbacks.onSetDeviceProfileOverride(profile) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) g.primarySoft else g.glassSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) g.primaryAccent else g.glassBorder)
                            ) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.primaryAccent else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    // Optional On-Device .litertlm Model Slot (No Model Weights Bundled)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = g.glassSurfaceElevated,
                        border = BorderStroke(1.dp, g.glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Optional Local .litertlm Model (Imported Separately)",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Text(
                                text = uiState.localModelStatus.statusSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { modelPickerLauncher.launch(arrayOf("*/*")) },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("import_local_model_button")
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (uiState.localModelStatus.isModelInstalled) "Replace Model" else "Import .litertlm")
                                }
                                if (uiState.localModelStatus.isModelInstalled) {
                                    OutlinedButton(
                                        onClick = callbacks.onUnloadLocalModel,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text("Unload RAM")
                                    }
                                    OutlinedButton(
                                        onClick = callbacks.onRemoveLocalModel,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text("Remove")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Privacy & Outbound Transparency Monitor
        item(key = "privacy_transparency_card") {
            val t = uiState.outboundTelemetry
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.shieldActive.copy(alpha = 0.40f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("privacy_transparency_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = g.shieldActive)
                        Text(
                            text = "Data Security & Outbound Transparency",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                    }
                    Text(
                        text = "HTTPS-only · Multi-hop SSRF protected · Zero screenshots, OTPs, passwords, UPI IDs, cards, or Accessibility trees ever leave your phone. Wikipedia/Wikimedia excluded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryBadge("Pre-Load", "${t.preLoadChecksToday}", Modifier.weight(1f))
                        TelemetryBadge("ISKCON Img", "${t.devotionalImagesToday}", Modifier.weight(1f))
                        TelemetryBadge("Cloud AI", "${t.cloudAiCallsToday}", Modifier.weight(1f))
                        TelemetryBadge("Firewall", "${t.firewallBlockedSecretsToday}", Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. JARVIS-Style Spoken Auto-Invocation Policy
        item(key = "autoinvoke_card") {
            val cfg = uiState.autoInvokeConfig
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = g.devotionalGold)
                            Column {
                                Text(
                                    text = "Proactive Voice Auto-Invocation",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = g.textPrimary
                                )
                                Text(
                                    text = "Speaks concise Krishna Smaranam & detachment guidance when drifting (respects calls, DND, quiet hours, and devotional study).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = g.textSecondary
                                )
                            }
                        }
                        Switch(
                            checked = cfg.enabled,
                            onCheckedChange = { callbacks.onUpdateAutoInvokeConfig(cfg.copy(enabled = it)) },
                            modifier = Modifier.testTag("autoinvoke_enabled_toggle")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Speak Aloud (Transient Audio Ducking)",
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textPrimary
                        )
                        Switch(
                            checked = cfg.spokenVoiceEnabled,
                            onCheckedChange = { callbacks.onUpdateAutoInvokeConfig(cfg.copy(spokenVoiceEnabled = it)) }
                        )
                    }

                    Text(
                        text = "Phone-Attachment Detach Alert: ${cfg.attachmentThresholdMinutes} min · Cooldown: ${cfg.cooldownMinutes} min",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(15, 25, 40).forEach { mins ->
                            val selected = cfg.attachmentThresholdMinutes == mins
                            Surface(
                                onClick = { callbacks.onUpdateAutoInvokeConfig(cfg.copy(attachmentThresholdMinutes = mins)) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) g.primarySoft else g.glassSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) g.primaryAccent else g.glassBorder)
                            ) {
                                Text(
                                    text = "${mins}m Detach",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.primaryAccent else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = callbacks.onMuteAutoInvokeTwoHours,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("Quiet 2h", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // 4. Pre-Load, Google App Tab-Gate & ISKCON Visuals Policy
        item(key = "preload_visuals_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = g.shieldActive)
                        Text(
                            text = "Pre-Load Shield & ISKCON Visuals",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PreLoadNetworkPolicy.entries.forEach { policy ->
                            val selected = uiState.preLoadPolicy == policy
                            Surface(
                                onClick = { callbacks.onSetPreLoadPolicy(policy) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) g.primarySoft else g.glassSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) g.primaryAccent else g.glassBorder)
                            ) {
                                Text(
                                    text = policy.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.primaryAccent else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Native Google App Tab-Switch Gate", style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
                            Text("Blocks risky Images & Videos tabs before thumbnails load", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                        }
                        Switch(
                            checked = uiState.googleAppTabGuardEnabled,
                            onCheckedChange = callbacks.onSetGoogleAppTabGuard
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Online ISKCON Darshan Images", style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
                            Text("Strictly mayapur.com, vedabase.io, krishna.com (LiteRT verified)", style = MaterialTheme.typography.labelSmall, color = g.textMuted)
                        }
                        Switch(
                            checked = uiState.devotionalVisualsOnlineEnabled,
                            onCheckedChange = callbacks.onSetDevotionalVisualsOnline
                        )
                    }
                }
            }
        }

        // 5. Local Neural Voice Tuning & Persona
        item(key = "voice_tuning_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = g.devotionalGold)
                            Text(
                                text = "Voice & Cadence Tuning",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = g.textPrimary
                            )
                        }
                        Switch(
                            checked = uiState.voiceSpokenEnabled,
                            onCheckedChange = callbacks.onSetVoiceSpokenEnabled
                        )
                    }

                    Text(
                        text = String.format(Locale.US, "Speech Pace: %.2fx", uiState.localVoiceRate),
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                    Slider(
                        value = uiState.localVoiceRate,
                        onValueChange = { callbacks.onSetLocalVoiceTuning(it, uiState.localVoicePitch) },
                        valueRange = 0.70f..1.30f
                    )

                    Text(
                        text = String.format(Locale.US, "Voice Pitch: %.2f", uiState.localVoicePitch),
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                    Slider(
                        value = uiState.localVoicePitch,
                        onValueChange = { callbacks.onSetLocalVoiceTuning(uiState.localVoiceRate, it) },
                        valueRange = 0.80f..1.20f
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompanionVoicePersona.entries.forEach { p ->
                            val selected = uiState.voicePersona == p
                            Surface(
                                onClick = { callbacks.onSelectVoicePersona(p) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) g.devotionalGold.copy(alpha = 0.20f) else g.glassSurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) g.devotionalGold else g.glassBorder)
                            ) {
                                Text(
                                    text = p.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) g.textPrimary else g.textSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Android-Wide Gateways & Permissions (Replacing Removed Floating Bubble!)
        item(key = "gateways_card") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AddToHomeScreen, contentDescription = null, tint = g.primaryAccent)
                        Column {
                            Text(
                                text = "Android-Wide Entry Gateways",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = g.textPrimary
                            )
                            Text(
                                text = "Zero floating overlays — reach Smaranam from Quick Settings, Notification Shade, Launcher Shortcuts, or Assist.",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = callbacks.onRequestAddQuickSettingsTile,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("add_qs_tile_button")
                        ) {
                            Text("Add Quick Tile")
                        }
                        OutlinedButton(
                            onClick = { callbacks.onOpenSystemSettingsAction(Settings.ACTION_VOICE_INPUT_SETTINGS) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Assist App")
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    PermissionRow("Accessibility Bridge", uiState.accessibilityReady) {
                        callbacks.onOpenSystemSettingsAction(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    }
                    PermissionRow("Notification Access", uiState.notificationAccessReady) {
                        callbacks.onOpenSystemSettingsAction(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    }
                    PermissionRow("Do Not Disturb Access", uiState.dndAccessReady) {
                        callbacks.onOpenSystemSettingsAction(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    }
                    PermissionRow("Microphone (Voice)", uiState.micPermissionReady) {
                        callbacks.onRequestMicPermission()
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryBadge(label: String, count: String, modifier: Modifier = Modifier) {
    val g = FreedomGlass.colors
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = g.glassSurfaceElevated,
        border = BorderStroke(1.dp, g.glassBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = g.devotionalGold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = g.textMuted
            )
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onGrant: () -> Unit) {
    val g = FreedomGlass.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
        if (granted) {
            Text(
                text = "Active",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = g.shieldActive
            )
        } else {
            OutlinedButton(
                onClick = onGrant,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Text("Enable", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
