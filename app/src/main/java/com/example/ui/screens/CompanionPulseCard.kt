package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.companion.CompanionActionProposal
import com.example.companion.CompanionInterventionKind
import com.example.companion.CompanionPulse
import com.example.companion.SpecialistHealth
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.GlassCard
import com.example.ui.theme.LoraFontFamily
import com.example.ui.theme.rememberFreedomHaptics
import kotlinx.coroutines.flow.StateFlow

/**
 * Compact, calm Vrindavan Twilight card embedded in TodayScreen.
 * Surfaces the unified local multi-model companion's current reflection, personal growth pulse,
 * approval-gated suggested action, micro-feedback controls, and one-tap access to Research & Memory.
 */
@Composable
fun CompanionPulseCard(
    companionPulseFlow: StateFlow<CompanionPulse>,
    onOpenCompanion: (CompanionWorkspaceTab, String) -> Unit,
    onFeedback: (Boolean, CompanionInterventionKind) -> Unit,
    onApproveAction: (CompanionActionProposal) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val haptics = rememberFreedomHaptics()
    val pulse by companionPulseFlow.collectAsStateWithLifecycle()
    var pendingAction by remember { mutableStateOf<CompanionActionProposal?>(null) }

    val activeSpecialists = remember(pulse.specialists) {
        pulse.specialists.count { it.health == SpecialistHealth.READY }
    }
    val accentColor = when (pulse.interventionKind) {
        CompanionInterventionKind.ENCOURAGE_GROWTH -> g.shieldActive
        CompanionInterventionKind.COMPASSIONATE_RECOVERY,
        CompanionInterventionKind.GENTLE_REDIRECT -> g.lockedAmber
        CompanionInterventionKind.KRISHNA_SMARANAM,
        CompanionInterventionKind.STUDY_SUPPORT -> g.devotionalGold
        CompanionInterventionKind.SILENT -> g.primaryAccent
    }

    GlassCard(
        accentBorderColor = accentColor.copy(alpha = 0.42f),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("today_companion_pulse_card")
    ) {
        // Header row: Companion identity + unified local brain readiness pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                    haptics.tap()
                    onOpenCompanion(CompanionWorkspaceTab.GROWTH, "")
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = if (g.isDark) 0.20f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Smaranam Companion",
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "COMPANION · ${pulse.interventionKind.label.uppercase()}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.9.sp
                        ),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeSpecialists > 0) {
                        Text(
                            text = "$activeSpecialists local models unified · offline-first",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Quiet micro-feedback icons (48dp touch targets)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        haptics.tap()
                        onFeedback(true, pulse.interventionKind)
                    },
                    modifier = Modifier.testTag("companion_pulse_helpful_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ThumbUpOffAlt,
                        contentDescription = "Helpful companion guidance",
                        tint = g.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        onFeedback(false, pulse.interventionKind)
                    },
                    modifier = Modifier.testTag("companion_pulse_quiet_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ThumbDownOffAlt,
                        contentDescription = "Ask companion to stay quieter",
                        tint = g.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = pulse.headline,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = LoraFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = g.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = pulse.body,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = g.textSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        pulse.situationalWisdom?.let { wisdom ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${wisdom.scriptureCitation} · ${wisdom.teacherFocus.displayName}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = g.devotionalGold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!pulse.autonomyPausedReason.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = pulse.autonomyPausedReason!!,
                style = MaterialTheme.typography.labelSmall,
                color = g.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(12.dp))

        // Compact action row: optional approval-gated action + Research + Open Companion
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val action = pulse.suggestedAction
            if (action != null) {
                OutlinedButton(
                    onClick = {
                        haptics.tap()
                        pendingAction = action
                    },
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("companion_pulse_suggested_action")
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    haptics.tap()
                    onOpenCompanion(CompanionWorkspaceTab.RESEARCH, "")
                },
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, g.glassBorder),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("companion_pulse_research_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = g.textPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Research",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = g.textPrimary,
                    maxLines = 1
                )
            }

            Spacer(Modifier.weight(1f))

            TextButton(
                onClick = {
                    haptics.tap()
                    onOpenCompanion(CompanionWorkspaceTab.GROWTH, "")
                },
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("companion_pulse_open_workspace")
            ) {
                Text(
                    text = "Talk",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = g.primaryAccent
                )
            }
        }
    }

    val actionToConfirm = pendingAction
    if (actionToConfirm != null) {
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = {
                Text(
                    text = "Confirm Companion Action",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            text = {
                Text(
                    text = "${actionToConfirm.label}\n\n${actionToConfirm.description}",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingAction = null
                        onApproveAction(actionToConfirm)
                    },
                    modifier = Modifier.testTag("companion_pulse_confirm_action")
                ) {
                    Text("Approve", color = g.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) {
                    Text("Cancel", color = g.textSecondary)
                }
            }
        )
    }
}
