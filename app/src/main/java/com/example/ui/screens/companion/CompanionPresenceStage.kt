package com.example.ui.screens.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.agent.AgentStepStatus
import com.example.agent.AgentTaskPlan
import com.example.agent.AgentTaskStatus
import com.example.companion.AdaptiveVigilancePosture
import com.example.companion.LiveVoiceSessionState
import com.example.companion.ReasoningBackendMode
import com.example.ui.theme.FreedomGlass
import java.io.File

/**
 * Voice-First Agentic OS Presence Stage (NOT a chatbot bubble list!).
 *
 * Hierarchy:
 *  1. Krishna Smaranam & ISKCON Darshan Visual Card + Put Phone Down (Practical Seva) button.
 *  2. Ambient Living Presence Voice Orb + explicit mic/voice controls + live caption readout.
 *  3. Dynamic Action Stage: Live Multi-Step Agent Execution HUD (with Approve/Cancel) OR
 *     Situational Gaudiya Wisdom Card.
 *  4. Quick Agentic & Seva Intent Chips + Unified Command Bar + Slide-up Transcript Drawer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompanionPresenceStage(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    bottomPadding: Dp,
    onOpenActivity: () -> Unit,
    onOpenIntelligence: () -> Unit
) {
    val g = FreedomGlass.colors
    var commandText by remember { mutableStateOf("") }
    var showTranscriptSheet by remember { mutableStateOf(false) }

    val quickCommands = remember {
        listOf(
            "Put phone down for 30m seva",
            "Open YouTube and search Bhagavatam class",
            "Turn on DND and start 45m focus",
            "Check my notifications",
            "How is my phone rhythm today?",
            "Show Krishna darshan"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomPadding + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Status banner (e.g., Quick Settings added or Local Model imported)
        if (!uiState.statusBanner.isNullOrBlank()) {
            item(key = "status_banner") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = g.shieldActive.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, g.shieldActive.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.statusBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // 2. Krishna Smaranam #1 Priority — ISKCON Darshan & Phone Detachment Hero Card
        item(key = "darshan_card") {
            IskconDarshanDetachmentCard(
                uiState = uiState,
                onRefreshDarshan = callbacks.onRefreshDarshanVisual,
                onPutPhoneDownSeva = { callbacks.onStartPracticalSeva(30) }
            )
        }

        // 3. Living Presence Voice Orb & Live Caption Console
        item(key = "voice_presence_orb") {
            LivingPresenceVoiceCard(
                uiState = uiState,
                callbacks = callbacks,
                onOpenIntelligence = onOpenIntelligence
            )
        }

        // 4. Dynamic Stage: Active Multi-Step Agent HUD (takes top focus when running or awaiting approval)
        val activePlan = uiState.activeAgentPlan
        if (activePlan != null) {
            item(key = "active_agent_hud") {
                LiveAgentHudCard(
                    plan = activePlan,
                    onApprove = callbacks.onApproveAgentStep,
                    onCancel = callbacks.onCancelAgentTask,
                    onRetry = callbacks.onRetryAgentStep,
                    onManualFallback = callbacks.onOpenManualFallback,
                    onDismiss = callbacks.onDismissAgentPlan,
                    onOpenActivity = onOpenActivity
                )
            }
        }

        // 5. Situational Gaudiya Wisdom & Suggested Action Card
        item(key = "situational_wisdom") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.30f)),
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
                        Text(
                            text = "${uiState.wisdomCard.scriptureCitation} · ${uiState.wisdomCard.teacherFocus.displayName}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = g.devotionalGold
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = g.primarySoft
                        ) {
                            Text(
                                text = "Local Core",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.primaryAccent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        text = uiState.wisdomCard.headline,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                    Text(
                        text = uiState.wisdomCard.teacherGuidanceSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary
                    )
                    uiState.pulse.suggestedAction?.let { proposal ->
                        FilledTonalButton(
                            onClick = { callbacks.onExecuteProposal(proposal) },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("presence_suggested_action")
                        ) {
                            Text(proposal.label)
                        }
                    }
                }
            }
        }

        // 6. Quick Voice/Agentic Action Chips
        item(key = "quick_chips") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(quickCommands) { cmd ->
                    Surface(
                        onClick = { callbacks.onSubmitCommand(cmd) },
                        shape = RoundedCornerShape(50),
                        color = g.glassSurfaceElevated,
                        border = BorderStroke(1.dp, g.glassBorder)
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.labelMedium,
                            color = g.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // 7. Unified Voice + Text Command Bar + Slide-up Transcript Drawer Button
        item(key = "command_bar") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = g.glassSurface,
                border = BorderStroke(1.dp, g.glassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commandText,
                            onValueChange = { commandText = it },
                            placeholder = {
                                Text("Give an Android command, inspect a URL, or reflect…")
                            },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = g.devotionalGold,
                                unfocusedBorderColor = g.glassBorder,
                                focusedTextColor = g.textPrimary,
                                unfocusedTextColor = g.textPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("presence_command_input")
                        )
                        FilledIconButton(
                            onClick = {
                                val clean = commandText.trim()
                                if (clean.isNotEmpty()) {
                                    commandText = ""
                                    callbacks.onSubmitCommand(clean)
                                }
                            },
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = g.devotionalGold,
                                contentColor = Color(0xFF141726)
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("presence_command_send")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send command"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${uiState.conversationHistory.size} persisted turns · 100% local DB",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textMuted
                        )
                        OutlinedButton(
                            onClick = { showTranscriptSheet = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("presence_open_transcript_drawer")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Transcript Drawer", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    if (showTranscriptSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTranscriptSheet = false },
            containerColor = g.glassSurfaceElevated
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Persistent Session Transcript",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = g.textPrimary
                    )
                    OutlinedButton(
                        onClick = { callbacks.onClearConversationHistory() },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Clear")
                    }
                }
                if (uiState.conversationHistory.isEmpty()) {
                    Text(
                        text = "No spoken or typed exchanges yet. Everything stays strictly local on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = g.textSecondary,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.conversationHistory.reversed(), key = { it.id }) { turn ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (turn.isUser) g.primarySoft else g.glassSurface,
                                border = BorderStroke(1.dp, g.glassBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (turn.isUser) "You" else "Smaranam · ${turn.backendLabel}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (turn.isUser) g.primaryAccent else g.devotionalGold
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = turn.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = g.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun IskconDarshanDetachmentCard(
    uiState: CompanionOsUiState,
    onRefreshDarshan: () -> Unit,
    onPutPhoneDownSeva: () -> Unit
) {
    val g = FreedomGlass.colors
    val card = uiState.devotionalVisual
    val posture = uiState.rhythmSnapshot.posture

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = g.glassSurface,
        border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("presence_darshan_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            ) {
                val cachedPath = card?.localCachedFilePath
                if (!cachedPath.isNullOrBlank() && File(cachedPath).exists()) {
                    AsyncImage(
                        model = File(cachedPath),
                        contentDescription = card.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = card?.localDrawableResId ?: R.drawable.img_hero_krishna_twilight),
                        contentDescription = card?.title ?: "Krishna Smaranam Darshan",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Subtle bottom scrim for high-contrast text legibility
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x220B1020), Color(0x660B1020), Color(0xDD0B1020))
                            )
                        )
                )

                // Top badges: Vigilance Posture + LiteRT Verified
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = when (posture) {
                            AdaptiveVigilancePosture.ATTACHMENT_ALERT,
                            AdaptiveVigilancePosture.HEIGHTENED_VIGILANCE -> g.lockedAmber.copy(alpha = 0.90f)
                            else -> Color(0xCC111930)
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = if (posture == AdaptiveVigilancePosture.CALM || posture == AdaptiveVigilancePosture.FOCUSED) {
                                    g.devotionalGold
                                } else {
                                    Color(0xFF141726)
                                },
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = posture.label,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (posture == AdaptiveVigilancePosture.CALM || posture == AdaptiveVigilancePosture.FOCUSED) {
                                    Color.White
                                } else {
                                    Color(0xFF141726)
                                }
                            )
                        }
                    }

                    IconButton(
                        onClick = onRefreshDarshan,
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color(0x99111930), CircleShape)
                            .testTag("presence_refresh_darshan")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh ISKCON darshan visual",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Bottom Darshan title & verified source
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    Text(
                        text = card?.title ?: "Krishna Smaranam Darshan",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${card?.verseCitation ?: "Bhagavad-gita 9.27"} · ${card?.sourceLabel ?: "Offline Verified"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE7D3A3)
                    )
                }
            }

            // Practical Seva Detachment Action Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Detach & Active Seva",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                    Text(
                        text = "${uiState.rhythmSnapshot.practicalSevaSessionsToday} seva session(s) today · Use phone purposefully",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onPutPhoneDownSeva,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = g.devotionalGold,
                        contentColor = Color(0xFF141726)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("presence_put_phone_down_seva")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelfImprovement,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Put Phone Down", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun LivingPresenceVoiceCard(
    uiState: CompanionOsUiState,
    callbacks: CompanionOsCallbacks,
    onOpenIntelligence: () -> Unit
) {
    val g = FreedomGlass.colors
    val caption = uiState.liveCaption
    val isLocalDefault = uiState.reasoningMode == ReasoningBackendMode.LOCAL_ONLY
    val isLiveOn = uiState.liveVoiceState == LiveVoiceSessionState.ACTIVE ||
        uiState.liveVoiceState == LiveVoiceSessionState.CONNECTING

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = g.glassSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (caption.isListening || caption.isSpeaking) g.devotionalGold else g.glassBorder
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Lightweight Living Presence Voice Orb
                Box(
                    modifier = Modifier.size(72.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val ringColor = when {
                        caption.isListening -> g.lotusRose
                        caption.isSpeaking -> g.devotionalGold
                        caption.isThinking -> g.primaryAccent
                        else -> g.devotionalGold.copy(alpha = 0.55f)
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            color = ringColor.copy(alpha = 0.14f),
                            radius = size.minDimension * 0.48f
                        )
                        drawCircle(
                            color = ringColor,
                            radius = size.minDimension * 0.44f,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                    FilledIconButton(
                        onClick = {
                            if (caption.isListening) {
                                callbacks.onStopListening()
                            } else if (!uiState.micPermissionReady) {
                                callbacks.onRequestMicPermission()
                            } else {
                                callbacks.onStartListening()
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (caption.isListening) g.lotusRose else g.devotionalGold,
                            contentColor = Color(0xFF141726)
                        ),
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("presence_voice_orb_button")
                    ) {
                        Icon(
                            imageVector = if (caption.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (caption.isListening) "Stop listening" else "Speak to Smaranam",
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = g.shieldActive,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = when {
                                caption.isListening -> "MIC ACTIVE · LISTENING LOCALLY"
                                caption.isThinking -> "THINKING · ${caption.activeBackendLabel.uppercase()}"
                                caption.isSpeaking -> "SPEAKING · ${caption.voiceEngineLabel.uppercase()}"
                                uiState.isSpeechPaused -> "VOICE PAUSED"
                                isLocalDefault -> "100% LOCAL AI READY · ZERO CLOUD"
                                else -> "${uiState.reasoningMode.label.uppercase()} READY"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (caption.isListening) g.lotusRose else g.devotionalGold
                        )
                    }
                    Text(
                        text = caption.currentCaptionText.ifBlank { uiState.wisdomCard.spokenMessage },
                        style = MaterialTheme.typography.bodyMedium,
                        color = g.textPrimary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Playback controls (Pause / Resume / Stop) + Optional Cloud Live button (only when opted in)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (caption.isSpeaking) {
                    OutlinedButton(
                        onClick = callbacks.onPauseSpeaking,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("presence_voice_pause")
                    ) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause voice", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pause")
                    }
                    OutlinedButton(
                        onClick = callbacks.onStopSpeaking,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("presence_voice_stop")
                    ) {
                        Icon(Icons.Rounded.VolumeOff, contentDescription = "Stop voice", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                } else if (uiState.isSpeechPaused) {
                    FilledTonalButton(
                        onClick = callbacks.onResumeSpeaking,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("presence_voice_resume")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume voice", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Resume")
                    }
                }

                if (!isLocalDefault) {
                    FilledTonalButton(
                        onClick = callbacks.onToggleLiveVoice,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("presence_cloud_live_toggle")
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isLiveOn) "End Live Voice" else "Live Voice")
                    }
                } else {
                    Surface(
                        onClick = onOpenIntelligence,
                        shape = RoundedCornerShape(50),
                        color = g.glassSurfaceElevated,
                        border = BorderStroke(1.dp, g.glassBorder)
                    ) {
                        Text(
                            text = "Local Neural Voice · ${uiState.resourceSnapshot?.appFootprintMb ?: 28} MB RAM",
                            style = MaterialTheme.typography.labelSmall,
                            color = g.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LiveAgentHudCard(
    plan: AgentTaskPlan,
    onApprove: () -> Unit,
    onCancel: () -> Unit,
    onRetry: (String) -> Unit,
    onManualFallback: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenActivity: () -> Unit
) {
    val g = FreedomGlass.colors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = g.glassSurfaceElevated,
        border = BorderStroke(
            width = 1.2.dp,
            color = when (plan.status) {
                AgentTaskStatus.WAITING_CONFIRMATION -> g.lockedAmber
                AgentTaskStatus.COMPLETED -> g.shieldActive
                AgentTaskStatus.FAILED -> g.dangerCoral
                else -> g.primaryAccent
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_agent_hud_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ANDROID AGENT · ${plan.status.label.uppercase()}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (plan.requiresApprovalNow) g.lockedAmber else g.primaryAccent
                    )
                    Text(
                        text = plan.intentSummary,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = g.textPrimary
                    )
                }
                if (plan.status != AgentTaskStatus.EXECUTING) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss task", tint = g.textSecondary)
                    }
                }
            }

            plan.clarificationQuestion?.let { q ->
                Text(text = q, style = MaterialTheme.typography.bodySmall, color = g.textPrimary)
            }

            plan.steps.forEach { step ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (step.status == AgentStepStatus.VERIFIED_SUCCESS) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.AutoAwesome
                        },
                        contentDescription = null,
                        tint = when (step.status) {
                            AgentStepStatus.VERIFIED_SUCCESS -> g.shieldActive
                            AgentStepStatus.WAITING_CONFIRMATION -> g.lockedAmber
                            AgentStepStatus.FAILED -> g.dangerCoral
                            else -> g.primaryAccent
                        },
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${step.title} · ${step.status.label}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = g.textPrimary
                        )
                        if (step.verificationNote.isNotBlank()) {
                            Text(
                                text = step.verificationNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = g.textSecondary
                            )
                        }
                        if (step.status == AgentStepStatus.NEEDS_MANUAL_FALLBACK && step.manualFallbackAction.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { onManualFallback(step.manualFallbackAction) },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(step.manualFallbackLabel.ifBlank { "Open Settings" }, style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { onRetry(step.stepId) },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Retry", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            if (plan.requiresApprovalNow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = g.devotionalGold,
                            contentColor = Color(0xFF141726)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_approve_button")
                    ) {
                        Text("Approve & Run", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                }
            } else if (plan.finalSummary.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = plan.finalSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onOpenActivity,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Text("Activity Log", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
