package com.example.ui.screens.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FreedomGlass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Agentic Activity & Pre-Load Shield Centre:
 *  - Active multi-step Android agent plan with live Approve / Cancel / Retry / Manual Fallback.
 *  - Live Pre-Load & Native Google App Tab-Gate Shield Feed.
 *  - Filterable persisted Agent Task Execution History.
 */
@Composable
fun CompanionActivityCentre(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    bottomPadding: Dp
) {
    val g = FreedomGlass.colors
    var selectedFilter by remember { mutableStateOf("ALL") }
    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    val filteredHistory = remember(uiState.agentTaskHistory, selectedFilter) {
        when (selectedFilter) {
            "COMPLETED" -> uiState.agentTaskHistory.filter { it.status == "COMPLETED" }
            "WAITING" -> uiState.agentTaskHistory.filter { it.status == "WAITING_CONFIRMATION" }
            "MANUAL" -> uiState.agentTaskHistory.filter {
                it.status == "PARTIAL_MANUAL_FALLBACK" || it.status == "FAILED" || it.status == "CANCELLED"
            }
            else -> uiState.agentTaskHistory
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("companion_activity_centre"),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Active Multi-Step Task
        uiState.activeAgentPlan?.let { plan ->
            item(key = "activity_live_plan") {
                LiveAgentHudCard(
                    plan = plan,
                    onApprove = callbacks.onApproveAgentStep,
                    onCancel = callbacks.onCancelAgentTask,
                    onRetry = callbacks.onRetryAgentStep,
                    onManualFallback = callbacks.onOpenManualFallback,
                    onDismiss = callbacks.onDismissAgentPlan,
                    onOpenActivity = {}
                )
            }
        }

        // 2. Live Pre-Load & Google App Tab-Gate Shield Feed
        item(key = "preload_shield_header") {
            Text(
                text = "Pre-Load & Google App Tab-Gate Feed",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = g.textPrimary
            )
        }

        if (uiState.recentPreLoadEvents.isEmpty()) {
            item(key = "preload_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = g.glassSurface,
                    border = BorderStroke(1.dp, g.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = g.shieldActive,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Pre-Load Shield Armed",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Text(
                                text = "Inspects Google App searches & Images/Videos tabs, YouTube videos, Wikipedia links, and browsers before unsafe media opens.",
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        }
                    }
                }
            }
        } else {
            items(uiState.recentPreLoadEvents.take(10), key = { it.id }) { event ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = g.glassSurface,
                    border = BorderStroke(
                        1.dp,
                        if (event.blocked) g.lockedAmber.copy(alpha = 0.45f) else g.glassBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (event.visionVerified) Icons.Rounded.Visibility else Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = if (event.blocked) g.lockedAmber else g.shieldActive,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "${event.surfaceLabel} · ${event.actionTaken}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (event.blocked) g.lockedAmber else g.textPrimary
                                )
                            }
                            Text(
                                text = timeFmt.format(Date(event.timestampMs)),
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textMuted
                            )
                        }
                        Text(
                            text = event.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary
                        )
                    }
                }
            }
        }

        // 3. Persisted Agentic Task History + Filter Chips
        item(key = "task_history_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Android Agent Task History (${uiState.agentTaskHistory.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = g.textPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "ALL" to "All",
                        "COMPLETED" to "Verified",
                        "WAITING" to "Awaiting Approval",
                        "MANUAL" to "Manual / Stopped"
                    ).forEach { (id, label) ->
                        val active = selectedFilter == id
                        Surface(
                            onClick = { selectedFilter = id },
                            shape = RoundedCornerShape(50),
                            color = if (active) g.primarySoft else g.glassSurface,
                            border = BorderStroke(1.dp, if (active) g.primaryAccent else g.glassBorder)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) g.primaryAccent else g.textSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (filteredHistory.isEmpty()) {
            item(key = "history_empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = g.glassSurface,
                    border = BorderStroke(1.dp, g.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No agent tasks recorded for this filter yet. Try saying \"Turn on DND and start 45m focus\" or \"Open YouTube and search Bhagavatam\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(filteredHistory, key = { it.taskId }) { task ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = g.glassSurface,
                    border = BorderStroke(1.dp, g.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (task.status == "COMPLETED") g.shieldActive else g.lockedAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = task.intentSummary,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = g.textPrimary
                                )
                            }
                            Text(
                                text = "${task.completedSteps}/${task.totalSteps}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = g.devotionalGold
                            )
                        }
                        Text(
                            text = "\"${task.commandText}\"",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted
                        )
                        if (task.verificationSummary.isNotBlank()) {
                            Text(
                                text = task.verificationSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
