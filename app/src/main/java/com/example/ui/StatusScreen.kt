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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayDisabled
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ModelReadiness
import com.example.data.ModelStage
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusSafe
import com.example.ui.theme.StatusWarning

@Composable
fun StatusScreen(
    state: GuardUiState,
    onToggleProtection: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenMediaListenerSettings: () -> Unit,
    onToggleLocalDnsVpn: (Boolean) -> Unit,
    onToggleScreenCapture: (Boolean) -> Unit,
    onTestRealDeviceLock: () -> Unit,
    onRefreshPermissions: () -> Unit
) {
    val perms = state.permissions
    val telemetry = state.telemetry
    val stage1Ready = state.aiModels.any {
        it.stage == ModelStage.STAGE1_FAST_VISUAL.name && it.readiness == ModelReadiness.READY.name
    }

    val overallTone = when {
        !state.settings.protectionEnabled -> BadgeTone.DANGER
        perms.coreProtectionReady && telemetry.localDnsVpnRunning -> BadgeTone.SAFE
        perms.coreProtectionReady -> BadgeTone.WARNING
        else -> BadgeTone.DANGER
    }
    val overallTitle = when {
        !state.settings.protectionEnabled -> "Protection Paused"
        perms.coreProtectionReady && telemetry.localDnsVpnRunning && telemetry.screenCaptureRunning && stage1Ready ->
            "Full On-Device Protection Active"
        perms.coreProtectionReady -> "Core Guard Active (Optional Layers Available)"
        else -> "Setup Required — Permissions Missing"
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("status_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(
                title = overallTitle,
                icon = Icons.Filled.Shield,
                trailingBadge = {
                    StatusBadge(
                        label = if (state.settings.protectionEnabled) {
                            "${perms.activeCount}/5 READY"
                        } else {
                            "PAUSED"
                        },
                        tone = overallTone
                    )
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Master Content Protection",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "100% local on-device analysis. Zero cloud AI, zero telemetry, zero uploads.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = state.settings.protectionEnabled,
                        onCheckedChange = onToggleProtection,
                        modifier = Modifier.testTag("master_protection_switch")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                KeyValueMetricRow(
                    label = "Live Status",
                    value = telemetry.lastVerdict.name,
                    valueColor = when (telemetry.lastVerdict.name) {
                        "SAFE" -> StatusSafe
                        "UNCERTAIN" -> StatusWarning
                        else -> StatusDanger
                    }
                )
                Text(
                    text = telemetry.lastStatusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRefreshPermissions,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("refresh_status_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Recheck permissions",
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Recheck")
                    }
                    FilledTonalButton(
                        onClick = onTestRealDeviceLock,
                        enabled = perms.deviceAdminActive || perms.accessibilityEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("test_lock_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Test real device lock",
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Test Lock")
                    }
                }
            }
        }

        // Strict 4-step Enforcement Pipeline Readiness
        item {
            SectionCard(
                title = "Incident Enforcement Order",
                icon = Icons.Filled.Security,
                trailingBadge = {
                    StatusBadge(
                        label = if (perms.deviceOwnerActive) "DEVICE OWNER" else "STANDARD MODE",
                        tone = if (perms.deviceOwnerActive) BadgeTone.SAFE else BadgeTone.NEUTRAL
                    )
                }
            ) {
                PipelineStepRow(
                    stepNum = "1",
                    title = "BLOCK offending content",
                    mechanism = if (perms.accessibilityEnabled) "Accessibility immediate navigation away" else "Needs Accessibility permission",
                    ready = perms.accessibilityEnabled
                )
                PipelineStepRow(
                    stepNum = "2",
                    title = "STOP video / audio playback",
                    mechanism = if (perms.mediaListenerEnabled) "MediaSession.stop() + Exclusive AudioFocus + MediaKey" else "Exclusive AudioFocus + MediaKey (enable Media Listener for direct stop)",
                    ready = true
                )
                PipelineStepRow(
                    stepNum = "3",
                    title = "CLOSE / RESTRICT offending app",
                    mechanism = if (perms.deviceOwnerActive) "Device Owner setPackagesSuspended()" else "HOME + background process cleanup (Android blocks force-stop without Device Owner)",
                    ready = perms.accessibilityEnabled || perms.deviceOwnerActive
                )
                PipelineStepRow(
                    stepNum = "4",
                    title = "LOCK real Android screen",
                    mechanism = when {
                        perms.deviceAdminActive -> "DevicePolicyManager.lockNow() (PIN/Biometric unlock required)"
                        perms.accessibilityEnabled -> "Accessibility GLOBAL_ACTION_LOCK_SCREEN fallback (API 28+)"
                        else -> "Needs Device Administrator permission"
                    },
                    ready = perms.deviceAdminActive || perms.accessibilityEnabled
                )
            }
        }

        // Active Protection Services (VPN + Screen Frame Inspection)
        item {
            SectionCard(
                title = "Active Protection Layers",
                icon = Icons.Filled.Dns
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Local DNS Domain Filter (VPN)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (telemetry.localDnsVpnRunning) {
                                "Active — ${telemetry.dnsQueriesBlocked} blocked / ${telemetry.dnsQueriesInspected} checked locally"
                            } else {
                                "Blocks adult, OTT (Netflix/Hotstar/Prime), and FMHY/piracy domains on-device. Does not decrypt HTTPS."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = telemetry.localDnsVpnRunning,
                        onCheckedChange = onToggleLocalDnsVpn,
                        modifier = Modifier.testTag("local_dns_vpn_switch")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("On-Device Video Frame Inspection", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (telemetry.screenCaptureRunning) {
                                "Active — ${telemetry.framesAnalyzed} frames scanned (${telemetry.currentSampleIntervalMs}ms cadence). Banking apps excluded."
                            } else {
                                "Requires explicit Android screen-capture consent each session. Runs LiteRT + ML Kit OCR locally and never saves frames."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = telemetry.screenCaptureRunning,
                        onCheckedChange = onToggleScreenCapture,
                        modifier = Modifier.testTag("screen_capture_switch")
                    )
                }
            }
        }

        // Permissions & Beginner Recovery Checklist
        item {
            SectionCard(
                title = "Required Permissions & Recovery",
                icon = Icons.Filled.AdminPanelSettings,
                trailingBadge = {
                    StatusBadge(
                        label = if (perms.coreProtectionReady) "CORE OK" else "ACTION NEEDED",
                        tone = if (perms.coreProtectionReady) BadgeTone.SAFE else BadgeTone.DANGER
                    )
                }
            ) {
                PermissionActionRow(
                    icon = Icons.Filled.Security,
                    title = "Accessibility Service (Required)",
                    explanation = "Reads visible browser URLs, Google Search queries, video titles, and blocks OTT apps. Banking & UPI apps are excluded.",
                    granted = perms.accessibilityEnabled,
                    buttonLabel = if (perms.accessibilityEnabled) "Settings" else "Enable",
                    testTag = "perm_accessibility_button",
                    onClick = onOpenAccessibilitySettings
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                PermissionActionRow(
                    icon = Icons.Filled.Lock,
                    title = "Device Administrator (Required for lockNow)",
                    explanation = "Lets AI Content Guard lock your actual Android lock screen immediately when unsafe content is confirmed.",
                    granted = perms.deviceAdminActive,
                    buttonLabel = if (perms.deviceAdminActive) "Active" else "Activate",
                    testTag = "perm_device_admin_button",
                    onClick = onRequestDeviceAdmin
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                PermissionActionRow(
                    icon = Icons.Filled.PlayDisabled,
                    title = "Media Control Listener (Recommended)",
                    explanation = "Allows direct MediaSession.stop() across YouTube, NewPipe, LibreTube, ReVanced, and background audio players.",
                    granted = perms.mediaListenerEnabled,
                    buttonLabel = if (perms.mediaListenerEnabled) "Manage" else "Grant",
                    testTag = "perm_media_listener_button",
                    onClick = onOpenMediaListenerSettings
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                PermissionActionRow(
                    icon = Icons.Filled.NotificationsActive,
                    title = "Protection Alerts (Android 13+)",
                    explanation = "Required to display active local service indicators and warn you if a permission is revoked or stops after reboot.",
                    granted = perms.notificationsGranted,
                    buttonLabel = if (perms.notificationsGranted) "Granted" else "Allow",
                    testTag = "perm_notifications_button",
                    onClick = onRequestNotificationPermission
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PipelineStepRow(
    stepNum: String,
    title: String,
    mechanism: String,
    ready: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatusBadge(
            label = "STEP $stepNum",
            tone = if (ready) BadgeTone.SAFE else BadgeTone.DANGER
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = mechanism,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionActionRow(
    icon: ImageVector,
    title: String,
    explanation: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = if (granted) "Active" else "Missing",
                    tint = if (granted) StatusSafe else StatusWarning
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = title, style = MaterialTheme.typography.titleSmall)
            }
            StatusBadge(
                label = if (granted) "ACTIVE" else "INACTIVE",
                tone = if (granted) BadgeTone.SAFE else BadgeTone.WARNING
            )
        }
        Text(
            text = explanation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            if (granted) {
                OutlinedButton(
                    onClick = onClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(testTag)
                ) {
                    Text(buttonLabel)
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null
                    )
                }
            } else {
                Button(
                    onClick = onClick,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(testTag)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(buttonLabel)
                }
            }
        }
    }
}
