package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.ScheduleCalculator
import com.example.ui.FreedomUiState
import com.example.ui.theme.DevotionalArtworkBanner
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.PeacockFeatherEmblem
import com.example.ui.theme.SacredTilakDivider
import kotlinx.coroutines.flow.StateFlow

/**
 * Focus-first home. Keeps the devotional visual identity while removing the daily-feed,
 * verse retrieval, checklist and companion surfaces from the primary screen.
 */
@Composable
fun FocusHomeScreen(
    uiState: FreedomUiState,
    remainingMillisFlow: StateFlow<Long>,
    onStartSessionClick: () -> Unit,
    onStopSession: () -> Unit,
    onOpenSessions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val remainingMillis by remainingMillisFlow.collectAsStateWithLifecycle()
    val activeSession = uiState.activeSession?.takeIf { it.active }
    val schedules = remember(uiState.schedules) {
        uiState.schedules.sortedWith(compareByDescending<com.example.data.local.ScheduleEntity> { it.enabled }.thenBy { it.name })
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "KRISHNA SMARANAM",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp
                    ),
                    color = g.devotionalGold
                )
                Text(
                    text = "A quieter space for focus",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Text(
                    text = "Make time for what matters.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = g.textSecondary
                )
            }
            PeacockFeatherEmblem(size = 58.dp, contentDesc = "Krishna Smaranam")
        }

        DevotionalArtworkBanner(
            drawableResId = R.drawable.img_hero_krishna_twilight,
            contentDescription = "Sri Krishna Vrindavan twilight artwork",
            overline = "A MOMENT FOR WHAT MATTERS",
            title = "Focus with purpose",
            subtitle = "Protect your attention and make room for meaningful work.",
            minHeight = 166.dp,
            badgeText = if (activeSession != null) "Session active" else "Ready to focus"
        )

        SacredTilakDivider()

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = Color.Transparent,
            border = androidx.compose.foundation.BorderStroke(1.dp, g.glassBorder)
        ) {
            Column(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(
                                g.primaryAccent.copy(alpha = if (g.isDark) 0.30f else 0.16f),
                                g.devotionalGold.copy(alpha = if (g.isDark) 0.16f else 0.12f),
                                g.glassSurfaceElevated
                            )
                        )
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = g.primaryAccent.copy(alpha = 0.14f),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Icon(
                            imageVector = if (activeSession != null) Icons.Rounded.Shield else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = g.primaryAccent,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (activeSession != null) "Focus session active" else "Ready when you are",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = g.textPrimary
                        )
                        Text(
                            text = if (activeSession != null) activeSession.label else "Protect your attention from distractions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (activeSession != null) {
                    Text(
                        text = formatFocusCountdown(remainingMillis),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = g.primaryAccent
                    )
                    Button(
                        onClick = onStopSession,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = g.primaryAccent,
                            contentColor = g.onPrimaryAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("End Focus Session", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onStartSessionClick,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = g.primaryAccent,
                            contentColor = g.onPrimaryAccent
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Start Focus Session", fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Icon(Icons.Rounded.ArrowForward, contentDescription = null)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Your saved sessions",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Text(
                    text = "Schedules you have already created",
                    style = MaterialTheme.typography.bodySmall,
                    color = g.textSecondary
                )
            }
            TextButton(onClick = onOpenSessions) {
                Text("Manage", color = g.primaryAccent)
            }
        }

        if (schedules.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurfaceElevated,
                border = androidx.compose.foundation.BorderStroke(1.dp, g.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = g.devotionalGold)
                    Text("No saved sessions yet", fontWeight = FontWeight.SemiBold, color = g.textPrimary)
                    Text("Create a session schedule and it will appear here.", color = g.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            schedules.forEach { schedule ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenSessions),
                    shape = RoundedCornerShape(20.dp),
                    color = g.glassSurfaceElevated,
                    border = androidx.compose.foundation.BorderStroke(1.dp, g.glassBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = if (schedule.enabled) g.primaryAccent.copy(alpha = 0.12f) else g.glassBorder.copy(alpha = 0.35f),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Icon(
                                imageVector = if (schedule.enabled) Icons.Rounded.CheckCircle else Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = if (schedule.enabled) g.primaryAccent else g.textSecondary,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                schedule.name,
                                color = g.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (schedule.isRecurring) {
                                    "${ScheduleCalculator.formatMinuteOfDay(schedule.startMinuteOfDay)} – ${ScheduleCalculator.formatMinuteOfDay(schedule.endMinuteOfDay)} · ${ScheduleCalculator.formatDaysSummary(schedule.daysMask)}"
                                } else {
                                    "One-time session"
                                },
                                color = g.textSecondary,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            if (schedule.enabled) "ON" else "OFF",
                            color = if (schedule.enabled) g.primaryAccent else g.textSecondary,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

private fun formatFocusCountdown(remainingMillis: Long): String {
    val totalSeconds = (remainingMillis.coerceAtLeast(0L) + 999L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}
