package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PerformanceProfile
import java.text.DateFormat
import java.util.Date

@Composable
fun DiagnosticsScreen(
    state: GuardUiState,
    onUpdateLockPolicies: (explicit: Boolean, suggestive: Boolean, ott: Boolean) -> Unit,
    onUpdateStrictFailClosed: (Boolean) -> Unit,
    onUpdatePlatformRules: (ott: Boolean, piracy: Boolean, unknownStreaming: Boolean) -> Unit,
    onSelectPerformanceProfile: (PerformanceProfile) -> Unit,
    onClearIncidentLogs: () -> Unit
) {
    val settings = state.settings
    val perms = state.permissions
    val telemetry = state.telemetry

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("diagnostics_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Policy & Lock Controls
        item {
            SectionCard(
                title = "Enforcement & Strict Safety Settings",
                icon = Icons.Filled.Tune
            ) {
                SettingToggleRow(
                    title = "Lock device on EXPLICIT content",
                    subtitle = "Executes Block -> Stop Playback -> Close/Restrict -> DevicePolicyManager.lockNow().",
                    checked = settings.lockOnExplicit,
                    testTag = "toggle_lock_explicit",
                    onCheckedChange = {
                        onUpdateLockPolicies(it, settings.lockOnSuggestive, settings.lockOnBlockedOtt)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SettingToggleRow(
                    title = "Lock device on SUGGESTIVE / Kissing scenes",
                    subtitle = "Blocks and locks on sexualized, kissing, and prolonged intimate scenes.",
                    checked = settings.lockOnSuggestive,
                    testTag = "toggle_lock_suggestive",
                    onCheckedChange = {
                        onUpdateLockPolicies(settings.lockOnExplicit, it, settings.lockOnBlockedOtt)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SettingToggleRow(
                    title = "Lock device on blocked OTT / Piracy access",
                    subtitle = "Locks screen when Netflix, Prime Video, Hotstar, or FMHY/piracy destinations open.",
                    checked = settings.lockOnBlockedOtt,
                    testTag = "toggle_lock_ott",
                    onCheckedChange = {
                        onUpdateLockPolicies(settings.lockOnExplicit, settings.lockOnSuggestive, it)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SettingToggleRow(
                    title = "Strict Fail-Closed on UNCERTAIN",
                    subtitle = "Restricts unverified content instead of silently allowing it. Never locks solely on technical errors.",
                    checked = settings.strictFailClosedOnUncertain,
                    testTag = "toggle_fail_closed",
                    onCheckedChange = onUpdateStrictFailClosed
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SettingToggleRow(
                    title = "Block OTT Streaming Platforms",
                    subtitle = "Enforces local package & domain blocks for Netflix, Prime, Disney+ Hotstar, etc.",
                    checked = settings.blockOttPlatforms,
                    testTag = "toggle_block_ott",
                    onCheckedChange = {
                        onUpdatePlatformRules(it, settings.blockPiracyDirectories, settings.blockUnknownStreamingHeuristics)
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                SettingToggleRow(
                    title = "Block Piracy & FMHY Directories",
                    subtitle = "Blocks FMHY mirrors and unknown streaming heuristic hosts locally.",
                    checked = settings.blockPiracyDirectories,
                    testTag = "toggle_block_piracy",
                    onCheckedChange = {
                        onUpdatePlatformRules(settings.blockOttPlatforms, it, it)
                    }
                )
            }
        }

        // Performance, RAM & Thermal Diagnostics
        item {
            SectionCard(
                title = "Device Performance & Adaptive Sampling",
                icon = Icons.Filled.Speed
            ) {
                KeyValueMetricRow("Total / Available RAM", "${perms.totalRamMb} MB / ${perms.availableRamMb} MB")
                KeyValueMetricRow("Thermal Status", perms.thermalStatusLabel)
                KeyValueMetricRow(
                    "Frame Sampling Cadence",
                    if (telemetry.burstSamplingActive) {
                        "BURST (${telemetry.currentSampleIntervalMs} ms)"
                    } else {
                        "Routine (${telemetry.currentSampleIntervalMs} ms)"
                    }
                )
                KeyValueMetricRow("Active Video Window", telemetry.activeVideoWindowMode)

                Text(
                    text = "Performance Profile (Safety policy never weakens on slower devices):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PerformanceProfile.entries.forEach { profile ->
                        FilterChip(
                            selected = settings.performanceProfile == profile,
                            onClick = { onSelectPerformanceProfile(profile) },
                            label = {
                                Text(
                                    when (profile) {
                                        PerformanceProfile.LOW_MEMORY_SAVING -> "Battery"
                                        PerformanceProfile.BALANCED -> "Balanced"
                                        PerformanceProfile.HIGH_SENSITIVITY -> "High"
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }

        // Local Sanitized Incident History
        item {
            SectionCard(
                title = "Local Enforcement Log (${state.recentIncidents.size})",
                icon = Icons.Filled.History
            ) {
                Text(
                    text = "Privacy guarantee: Logs record only sanitized verdict category, package ID, and action status locally. Zero screenshots, URLs, or personal text are saved.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (state.recentIncidents.isEmpty()) {
                    Text(
                        text = "No enforcement incidents recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.recentIncidents.take(8).forEach { log ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        val timeText = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(log.timestampMs))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${log.verdict} — ${log.category}", style = MaterialTheme.typography.titleSmall)
                            StatusBadge(
                                label = if (log.deviceLocked) "LOCKED" else "RESTRICTED",
                                tone = if (log.deviceLocked) BadgeTone.DANGER else BadgeTone.WARNING
                            )
                        }
                        Text(
                            text = "${log.offendingPackage} • $timeText • ${log.latencyMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = log.enforcementSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedButton(
                        onClick = onClearIncidentLogs,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("clear_logs_button")
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Clear Local Logs")
                    }
                }
            }
        }

        // Honest Android Platform Limitations & Device Owner Note
        item {
            SectionCard(
                title = "Android Capabilities & Limitations",
                icon = Icons.Filled.Info
            ) {
                LimitationBullet(
                    "App Termination:",
                    "Ordinary Android apps cannot force-stop another app's process. Standard mode leaves the app via HOME and requests background cleanup. Provisioning Device Owner via ADB (adb shell dpm set-device-owner com.aistudio.aicontentguard.qvzmxr/com.example.service.GuardDeviceAdminReceiver) enables legitimate package suspension."
                )
                LimitationBullet(
                    "HTTPS & Local VPN:",
                    "The local DNS VPN blocks domains without decrypting HTTPS. Page text and search queries are inspected through the Accessibility Service instead."
                )
                LimitationBullet(
                    "Screen Capture & DRM:",
                    "Android requires explicit MediaProjection user consent (including after reboots) and blocks capturing FLAG_SECURE / DRM-protected video frames."
                )
                LimitationBullet(
                    "Frame Sampling & Visual Weights:",
                    "Adaptive sampling (320-1400ms) minimizes missed short scenes but cannot inspect every 60fps video frame. Visual AI requires verified .tflite weights imported in the AI Engine tab."
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun LimitationBullet(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = heading, style = MaterialTheme.typography.titleSmall)
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
