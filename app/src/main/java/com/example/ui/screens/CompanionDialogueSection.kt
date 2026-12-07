package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.companion.CompanionTurn
import com.example.companion.CompanionVoicePersona
import com.example.companion.LiveCaptionState
import com.example.companion.LiveVoiceSessionState
import com.example.companion.ReasoningBackendMode
import com.example.companion.SituationalSpiritualWisdomEngine
import com.example.companion.SystemIntegrityDiagnostics
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.FreedomSwitch
import com.example.ui.theme.GlassCard
import com.example.ui.theme.GlassDivider
import com.example.ui.theme.LoraFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Interactive Voice + Reviewable Live Caption dialogue card inside the Companion Workspace.
 * Suppresses proactive notifications while displayed; supports natural conversational backend
 * switching ("switch to Firebase AI", "switch to Local AI", "hybrid mode") with zero manual switch.
 */
@Composable
fun CompanionVoiceDialogueCard(
    reasoningMode: ReasoningBackendMode,
    voicePersona: CompanionVoicePersona,
    liveVoiceState: LiveVoiceSessionState,
    liveCaption: LiveCaptionState,
    turns: List<CompanionTurn>,
    voiceSpokenEnabled: Boolean,
    hasMicPermission: () -> Boolean,
    onConversationActiveChanged: (Boolean) -> Unit,
    onSelectVoicePersona: (CompanionVoicePersona) -> Unit,
    onToggleLiveVoice: (onError: (String) -> Unit) -> Unit,
    onStopLiveVoice: () -> Unit,
    onSendMessage: (String) -> Unit,
    onStartListening: (onPartial: (String) -> Unit, onError: (String) -> Unit) -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleVoiceSpoken: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val focusManager = LocalFocusManager.current
    var draft by remember { mutableStateOf("") }
    var micNotice by remember { mutableStateOf<String?>(null) }
    var pendingLiveStart by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onConversationActiveChanged(true)
        onDispose {
            onStopListening()
            onStopLiveVoice()
            onConversationActiveChanged(false)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micNotice = null
            if (pendingLiveStart) {
                pendingLiveStart = false
                onToggleLiveVoice { err -> micNotice = err }
            } else {
                onStartListening(
                    { partial -> draft = partial },
                    { err -> micNotice = err }
                )
            }
        } else {
            pendingLiveStart = false
            micNotice = "Microphone permission declined — you can type your message below."
        }
    }

    val quickPrompts = remember {
        listOf(
            "Premanand Maharaj guidance",
            "Srila Prabhupada on focus",
            "Amarendra Prabhu advice",
            "Switch to Firebase AI",
            "Switch to Local AI",
            "Switch to Hybrid"
        )
    }

    GlassCard(
        accentBorderColor = g.devotionalGold.copy(alpha = 0.45f),
        contentPadding = PaddingValues(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("companion_dialogue_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = g.devotionalGold,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Voice & Hybrid Companion",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = g.textPrimary
                    )
                    Text(
                        text = "${reasoningMode.label} · Say 'switch to Firebase AI' or 'local AI'",
                        style = MaterialTheme.typography.labelSmall,
                        color = g.textSecondary
                    )
                }
            }

            IconButton(
                onClick = {
                    if (liveCaption.isSpeaking) onStopSpeaking()
                    else onToggleVoiceSpoken(!voiceSpokenEnabled)
                },
                modifier = Modifier.testTag("companion_voice_mute_toggle")
            ) {
                Icon(
                    imageVector = if (voiceSpokenEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                    contentDescription = if (voiceSpokenEnabled) "Spoken voice enabled" else "Spoken voice muted",
                    tint = if (voiceSpokenEnabled) g.devotionalGold else g.textMuted
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Gemini Live Full-Duplex Natural Voice Button (interruptible human voice like Gemini Live / ChatGPT Live)
        val isLiveOn = liveVoiceState == LiveVoiceSessionState.ACTIVE ||
            liveVoiceState == LiveVoiceSessionState.CONNECTING
        Button(
            onClick = {
                if (isLiveOn) {
                    onToggleLiveVoice { err -> micNotice = err }
                } else if (hasMicPermission()) {
                    micNotice = null
                    onToggleLiveVoice { err -> micNotice = err }
                } else {
                    pendingLiveStart = true
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isLiveOn) g.lotusRose else g.devotionalGold,
                contentColor = Color(0xFF141827)
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("companion_gemini_live_button")
        ) {
            Icon(
                imageVector = if (isLiveOn) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when (liveVoiceState) {
                    LiveVoiceSessionState.ACTIVE -> "End Live Voice · ${voicePersona.displayName}"
                    LiveVoiceSessionState.CONNECTING -> "Connecting Gemini Live (${voicePersona.displayName})…"
                    else -> "Start Live Voice · ${voicePersona.displayName} (${voicePersona.styleHint})"
                },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            )
        }

        Spacer(Modifier.height(8.dp))

        // Natural Voice Persona selector chips (used by both Gemini Live & Gemini 3.8 Natural Voice)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CompanionVoicePersona.entries.forEach { persona ->
                val selected = persona == voicePersona
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) g.devotionalGold.copy(alpha = 0.22f)
                            else g.glassSurfaceElevated
                        )
                        .border(
                            1.dp,
                            if (selected) g.devotionalGold else g.glassBorder,
                            RoundedCornerShape(50)
                        )
                        .clickable { onSelectVoicePersona(persona) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("voice_persona_${persona.voiceId.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = persona.displayName,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) g.devotionalGold else g.textSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Reviewable Live Caption Transcript Strip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(g.glassSurfaceElevated)
                .border(
                    1.dp,
                    if (liveCaption.isLiveVoiceActive) g.devotionalGold.copy(alpha = 0.55f) else g.glassBorder,
                    RoundedCornerShape(16.dp)
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = when {
                    liveCaption.isLiveConnecting -> "GEMINI LIVE · CONNECTING (${voicePersona.displayName})…"
                    liveCaption.isLiveVoiceActive && liveCaption.isSpeaking -> "GEMINI LIVE · SPEAKING (${voicePersona.displayName})"
                    liveCaption.isLiveVoiceActive -> "GEMINI LIVE · LISTENING — SPEAK OR INTERRUPT ANYTIME"
                    liveCaption.isListening -> "LIVE CAPTION · LISTENING…"
                    liveCaption.isThinking -> "LIVE CAPTION · REASONING (${liveCaption.activeBackendLabel})"
                    liveCaption.isSpeaking -> "LIVE CAPTION · ${liveCaption.voiceEngineLabel.uppercase()}"
                    else -> "REVIEWABLE CAPTION · ${liveCaption.voiceEngineLabel}"
                },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                ),
                color = g.devotionalGold
            )
            if (liveCaption.isLiveVoiceActive && liveCaption.liveUserTranscript.isNotBlank()) {
                Text(
                    text = "You: ${liveCaption.liveUserTranscript}",
                    style = MaterialTheme.typography.labelSmall,
                    color = g.primaryAccent
                )
            }
            Text(
                text = liveCaption.currentCaptionText.ifBlank {
                    "Tap Start Live Voice for natural, interruptible conversation, or type below. Notifications pause while talking."
                },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = g.textPrimary
            )
            if (!micNotice.isNullOrBlank()) {
                Text(
                    text = micNotice.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = g.lotusRose
                )
            }
        }

        if (turns.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                turns.takeLast(4).forEach { turn ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (turn.isUser) g.primaryAccent.copy(alpha = 0.14f)
                                else g.glassSurfaceElevated
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (turn.isUser) "You" else turn.backendLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (turn.isUser) g.primaryAccent else g.devotionalGold
                        )
                        Text(
                            text = turn.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick conversational prompt & backend-switch chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { prompt ->
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .clip(RoundedCornerShape(50))
                        .background(g.glassSurfaceElevated)
                        .border(1.dp, g.glassBorder, RoundedCornerShape(50))
                        .clickable {
                            focusManager.clearFocus()
                            onSendMessage(prompt)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = g.textPrimary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Voice + Text Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledIconButton(
                onClick = {
                    if (liveCaption.isListening) {
                        onStopListening()
                    } else if (hasMicPermission()) {
                        micNotice = null
                        onStartListening(
                            { partial -> draft = partial },
                            { err -> micNotice = err }
                        )
                    } else {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (liveCaption.isListening) g.lotusRose else g.devotionalGold,
                    contentColor = Color(0xFF141827)
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("companion_dialogue_mic_button")
            ) {
                Icon(
                    imageVector = if (liveCaption.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (liveCaption.isListening) "Stop listening" else "Speak to Smaranam"
                )
            }

            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = {
                    Text(
                        text = "Talk, paste link to pre-check, or switch AI…",
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        val cleaned = draft.trim()
                        if (cleaned.isNotEmpty()) {
                            draft = ""
                            focusManager.clearFocus()
                            onSendMessage(cleaned)
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = g.devotionalGold,
                    unfocusedBorderColor = g.glassBorder,
                    focusedTextColor = g.textPrimary,
                    unfocusedTextColor = g.textPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("companion_dialogue_input")
            )

            FilledIconButton(
                onClick = {
                    val cleaned = draft.trim()
                    if (cleaned.isNotEmpty()) {
                        draft = ""
                        focusManager.clearFocus()
                        onSendMessage(cleaned)
                    }
                },
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = g.primaryAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("companion_dialogue_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send to Smaranam"
                )
            }
        }
    }
}

/**
 * Non-random Situational Spiritual Wisdom Card matching current context to verified scripture
 * references + clearly labeled thematic summaries from Srila Prabhupada, Premanand Maharaj,
 * and Amarendra Prabhu.
 */
@Composable
fun SituationalSpiritualWisdomCardView(
    card: SituationalSpiritualWisdomEngine.SituationalWisdomCard,
    onSpeakAloud: () -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    GlassCard(
        accentBorderColor = g.devotionalGold.copy(alpha = 0.42f),
        contentPadding = PaddingValues(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("situational_wisdom_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SITUATIONAL WISDOM · ${card.situation.label.uppercase()}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp
                    ),
                    color = g.devotionalGold
                )
                Text(
                    text = card.headline,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = g.textPrimary
                )
            }
            IconButton(
                onClick = onSpeakAloud,
                modifier = Modifier.testTag("situational_wisdom_speak_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Read situational wisdom aloud",
                    tint = g.devotionalGold
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = "${card.scriptureCitation} (Direct Scripture Reference)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = g.primaryAccent
        )
        Text(
            text = card.scriptureTheme,
            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
            color = g.textSecondary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = card.teacherGuidanceSummary,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = g.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = card.epistemicNote,
            style = MaterialTheme.typography.labelSmall,
            color = g.textMuted
        )
    }
}

/**
 * Android-Wide Companion Surfaces (Optional Floating Bubble + Actionable Notification)
 * and Honest System Integrity & Monthly Threat Research Card.
 */
@Composable
fun SystemIntegrityAndSurfaceCard(
    bubbleEnabled: Boolean,
    diagnostics: SystemIntegrityDiagnostics,
    onToggleBubble: (Boolean) -> Unit,
    onSendActionableNotification: () -> Unit,
    onRunMonthlySyncNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val g = FreedomGlass.colors
    val context = LocalContext.current
    val hasOverlay = remember(bubbleEnabled) { Settings.canDrawOverlays(context) }

    val lastSyncLabel = remember(diagnostics.lastMonthlyResearchWallMs) {
        if (diagnostics.lastMonthlyResearchWallMs <= 0L) {
            "Scheduled monthly (Wi-Fi or mobile data)"
        } else {
            val fmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            "Last synced ${fmt.format(Date(diagnostics.lastMonthlyResearchWallMs))} · Monthly auto-sync active"
        }
    }

    GlassCard(
        contentPadding = PaddingValues(18.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("companion_surface_and_integrity_card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = g.shieldActive,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Android-Wide Surfaces & Protection Integrity",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = g.textPrimary
            )
        }
        Spacer(Modifier.height(10.dp))

        // Optional Floating Bubble toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Optional Floating Companion Bubble",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = g.textPrimary
                )
                Text(
                    text = if (hasOverlay) {
                        "Draggable lotus badge with pop-up live caption, voice & wisdom menu over any app"
                    } else {
                        "Requires Display Over Other Apps permission to float outside Smaranam"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = g.textSecondary
                )
            }
            Spacer(Modifier.width(12.dp))
            FreedomSwitch(
                checked = bubbleEnabled && hasOverlay,
                onCheckedChange = { enable ->
                    if (enable && !Settings.canDrawOverlays(context)) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    } else {
                        onToggleBubble(enable)
                    }
                },
                modifier = Modifier.testTag("companion_floating_bubble_switch")
            )
        }

        GlassDivider()
        Spacer(Modifier.height(10.dp))

        // System Integrity Diagnostics
        Text(
            text = "Active Reasoning: ${diagnostics.reasoningMode.label}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = g.devotionalGold
        )
        Text(
            text = "Local Protection: Active · Visual LiteRT: ${if (diagnostics.visualClassifierReady) "Ready" else "Standby"} · Firebase AI: ${if (diagnostics.firebaseAiReady) "Ready" else "Offline"}",
            style = MaterialTheme.typography.labelSmall,
            color = g.textPrimary
        )
        Text(
            text = "Quarantined blocked videos: ${diagnostics.quarantinedVideosCount} · Monthly evasion signatures: ${diagnostics.monthlyPatternsCount}",
            style = MaterialTheme.typography.labelSmall,
            color = g.textSecondary
        )
        Text(
            text = lastSyncLabel,
            style = MaterialTheme.typography.labelSmall,
            color = g.textSecondary
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = diagnostics.honestLimitsNote,
            style = MaterialTheme.typography.labelSmall,
            color = g.textMuted
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onSendActionableNotification,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("companion_send_notif_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = g.devotionalGold,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Quick Shade", style = MaterialTheme.typography.labelMedium, color = g.devotionalGold)
            }

            OutlinedButton(
                onClick = onRunMonthlySyncNow,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, g.shieldActive.copy(alpha = 0.55f)),
                modifier = Modifier
                    .weight(1f)
                    .testTag("companion_monthly_sync_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = g.shieldActive,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Sync Threats", style = MaterialTheme.typography.labelMedium, color = g.shieldActive)
            }
        }
    }
}
