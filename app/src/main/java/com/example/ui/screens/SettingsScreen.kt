package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.blocker.PermissionStatusChecker
import com.example.domain.DndMode
import com.example.domain.FilterUpdateFrequency
import com.example.domain.ThemeMode
import com.example.ui.FreedomUiState
import com.example.ui.theme.DevotionalArtworkBanner
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.FreedomSwitch
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GlassDivider
import com.example.ui.theme.GlassSegmentedControl

@Suppress("UNUSED_PARAMETER")
@Composable
fun SettingsScreen(
    uiState: FreedomUiState,
    permissionChecker: PermissionStatusChecker,
    openBlockingDirectly: Boolean = false,
    onConsumeOpenBlockingDirectly: () -> Unit = {},
    onRefreshPermissions: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetLockedModeDefault: (Boolean) -> Unit,
    onSetDndEnabled: (Boolean) -> Unit,
    onSetDndMode: (DndMode) -> Unit,
    onSetHideNotifications: (Boolean) -> Unit,
    onSetFilterFrequency: (FilterUpdateFrequency) -> Unit,
    onUpdateFiltersNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val context = LocalContext.current
    val permissions = uiState.permissions

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            DevotionalArtworkBanner(
                drawableResId = R.drawable.img_sessions_temple_twilight,
                contentDescription = "Devotional twilight artwork",
                overline = "A CALMER PHONE",
                title = "Settings",
                subtitle = "Only the essentials for reliable focus.",
                minHeight = 132.dp,
                badgeText = if (permissions?.isCoreBlockingReady == true) "Protection ready" else "Setup needed"
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Required access",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                GlassCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                    PermissionRow(
                        icon = Icons.Rounded.Security,
                        title = "Accessibility Service",
                        subtitle = "Runs the app and website blocking rules.",
                        granted = permissions?.accessibilityEnabled == true && permissions.accessibilityServiceConnected
                    ) {
                        runCatching { context.startActivity(permissionChecker.createAccessibilitySettingsIntent()) }
                    }
                    GlassDivider()
                    PermissionRow(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = "Device Administrator",
                        subtitle = "Adds uninstall protection during locked sessions.",
                        granted = permissions?.deviceAdminEnabled == true
                    ) {
                        runCatching { context.startActivity(permissionChecker.createDeviceAdminIntent()) }
                    }
                    GlassDivider()
                    PermissionRow(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Notification Access",
                        subtitle = "Lets Smaranam manage notifications from blocked apps.",
                        granted = permissions?.notificationListenerEnabled == true
                    ) {
                        runCatching { context.startActivity(permissionChecker.createNotificationListenerSettingsIntent()) }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Focus protection",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                GlassCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Locked Mode by default",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Make active focus sessions harder to exit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        FreedomSwitch(
                            checked = uiState.lockedModeDefault,
                            onCheckedChange = onSetLockedModeDefault
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                GlassCard(contentPadding = PaddingValues(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = g.primaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = g.textPrimary
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassSegmentedControl(
                        options = ThemeMode.entries.map { it.label },
                        selectedIndex = uiState.themeMode.ordinal,
                        onSelect = { onSetThemeMode(ThemeMode.entries[it]) },
                        testTagPrefix = "theme_mode"
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    val g = FreedomGlass.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = g.primaryAccent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = g.textPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = g.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            text = if (granted) "Enabled" else "Set up",
            color = if (granted) g.shieldActive else g.lockedAmber,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}
