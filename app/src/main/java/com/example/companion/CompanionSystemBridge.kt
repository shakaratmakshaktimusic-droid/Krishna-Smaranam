package com.example.companion

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.FreedomApplication
import com.example.MainActivity
import com.example.R
import com.example.ui.theme.FreedomGlass
import com.example.ui.theme.FreedomTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Android-wide actionable notification bridge for Krishna-Smaranam Agentic OS.
 *
 * Capabilities:
 *  - Inline typed reply directly from the notification shade (`RemoteInput`).
 *  - One-tap "Speak" action opening [CompanionVoiceReplyActivity] for unified voice dialogue.
 *  - One-tap "Detach · Seva" action starting a 30m practical detachment focus shield immediately.
 *  - One-tap "Quiet 2h" action silencing spoken auto-invocations for 2 hours.
 *  - Strict active-conversation suppression: NEVER posts proactive alerts while the user is
 *    actively conversing in the Companion tab or voice sheet.
 */
class CompanionNotificationController(
    private val appContext: Context,
    private val coordinator: UnifiedIntelligenceCoordinator
) {
    fun ensureChannel() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Smaranam Companion Dialogue",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Actionable voice & text replies and reviewable spoken captions"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    /**
     * Posts a proactive companion nudge ONLY when no conversation is actively underway.
     * Returns true if posted, false if suppressed.
     */
    fun postProactiveGuidanceIfPermitted(
        headline: String,
        body: String,
        wisdomCitation: String? = null
    ): Boolean {
        if (coordinator.isConversationActive.value) return false
        return postCompanionNotification(
            title = headline,
            captionBody = body,
            subText = wisdomCitation ?: coordinator.reasoningMode.value.label,
            isOngoingCaption = false
        )
    }

    fun postAutoInvokeGuidanceNotification(
        headline: String,
        body: String,
        citation: String
    ): Boolean {
        if (coordinator.isConversationActive.value) return false
        return postCompanionNotification(
            title = headline,
            captionBody = body,
            subText = citation,
            isOngoingCaption = false,
            includeSevaAndQuietActions = true
        )
    }

    /**
     * Updates the reviewable live-caption notification after an inline notification reply so the
     * user can always read back what Smaranam spoke.
     */
    fun postReplyCaptionNotification(
        replyText: String,
        backendLabel: String
    ): Boolean {
        return postCompanionNotification(
            title = "Krishna-Smaranam · $backendLabel",
            captionBody = replyText,
            subText = "Spoken caption (reviewable)",
            isOngoingCaption = false,
            includeSevaAndQuietActions = false
        )
    }

    fun cancelActiveCompanionNotification() {
        runCatching { NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID) }
    }

    private fun postCompanionNotification(
        title: String,
        captionBody: String,
        subText: String,
        isOngoingCaption: Boolean,
        includeSevaAndQuietActions: Boolean = false
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        ensureChannel()

        val openAppIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "COMPANION")
        }
        val contentPi = PendingIntent.getActivity(
            appContext,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remoteInput = RemoteInput.Builder(KEY_INLINE_TEXT_REPLY)
            .setLabel("Reply or give a command…")
            .build()
        val replyIntent = Intent(appContext, CompanionNotificationActionReceiver::class.java).apply {
            action = ACTION_INLINE_REPLY
        }
        val replyPi = PendingIntent.getBroadcast(
            appContext,
            REQ_INLINE_REPLY,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        val inlineReplyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_launcher_foreground,
            "Reply",
            replyPi
        ).addRemoteInput(remoteInput).setAllowGeneratedReplies(false).build()

        val voiceIntent = Intent(appContext, CompanionVoiceReplyActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(CompanionVoiceReplyActivity.EXTRA_AUTO_LISTEN, true)
            putExtra(CompanionVoiceReplyActivity.EXTRA_ENTRY_POINT, "NOTIFICATION")
        }
        val voicePi = PendingIntent.getActivity(
            appContext,
            REQ_VOICE_REPLY,
            voiceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val speakAction = NotificationCompat.Action.Builder(
            R.drawable.ic_launcher_foreground,
            "Speak",
            voicePi
        ).build()

        val thirdAction = if (includeSevaAndQuietActions) {
            val sevaIntent = Intent(appContext, CompanionNotificationActionReceiver::class.java).apply {
                action = ACTION_START_SEVA_DETACH
            }
            val sevaPi = PendingIntent.getBroadcast(
                appContext,
                REQ_SEVA_DETACH,
                sevaIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(
                R.drawable.ic_launcher_foreground,
                "Detach · 30m",
                sevaPi
            ).build()
        } else {
            val stopVoiceIntent = Intent(appContext, CompanionNotificationActionReceiver::class.java).apply {
                action = ACTION_STOP_SPEAKING
            }
            val stopVoicePi = PendingIntent.getBroadcast(
                appContext,
                REQ_STOP_VOICE,
                stopVoiceIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            NotificationCompat.Action.Builder(
                R.drawable.ic_launcher_foreground,
                "Quiet 2h",
                stopVoicePi
            ).build()
        }

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title.take(70))
            .setContentText(captionBody.take(140))
            .setSubText(subText.take(48))
            .setStyle(NotificationCompat.BigTextStyle().bigText(captionBody.take(700)))
            .setContentIntent(contentPi)
            .setAutoCancel(!isOngoingCaption)
            .setOngoing(isOngoingCaption)
            .setOnlyAlertOnce(true)
            .addAction(inlineReplyAction)
            .addAction(speakAction)
            .addAction(thirdAction)
            .build()

        return runCatching {
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val CHANNEL_ID = "companion_dialogue_v1"
        const val NOTIFICATION_ID = 4208
        const val KEY_INLINE_TEXT_REPLY = "key_companion_inline_reply"
        const val ACTION_INLINE_REPLY = "com.example.companion.ACTION_INLINE_REPLY"
        const val ACTION_STOP_SPEAKING = "com.example.companion.ACTION_STOP_SPEAKING"
        const val ACTION_START_SEVA_DETACH = "com.example.companion.ACTION_START_SEVA_DETACH"

        private const val REQ_OPEN_APP = 4201
        private const val REQ_INLINE_REPLY = 4202
        private const val REQ_VOICE_REPLY = 4203
        private const val REQ_STOP_VOICE = 4204
        private const val REQ_SEVA_DETACH = 4205
    }
}

class CompanionNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext as? FreedomApplication ?: return
        val container = app.container

        when (action) {
            CompanionNotificationController.ACTION_STOP_SPEAKING -> {
                container.companionAutoInvoker.muteForHours(2)
            }

            CompanionNotificationController.ACTION_START_SEVA_DETACH -> {
                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        container.repository.startImmediateSession(
                            label = "Practical Seva · Phone Away",
                            blocklistId = 1L,
                            durationMinutes = 30,
                            strictMode = true
                        )
                        container.behavioralRhythmLearner.resetContinuousAttachmentTimer()
                        container.companionNotificationController.postReplyCaptionNotification(
                            replyText = "30-minute Practical Seva shield started. Put the phone down peacefully and remember Krishna.",
                            backendLabel = "Practical Seva"
                        )
                    } finally {
                        pending.finish()
                    }
                }
            }

            CompanionNotificationController.ACTION_INLINE_REPLY -> {
                val bundle = RemoteInput.getResultsFromIntent(intent)
                val typedText = bundle
                    ?.getCharSequence(CompanionNotificationController.KEY_INLINE_TEXT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (typedText.isEmpty()) return

                val pending = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val turn = container.intelligenceCoordinator.converse(
                            userInput = typedText,
                            entryPoint = "NOTIFICATION"
                        )
                        val allowVoice = container.fastStore.isCompanionVoiceSpokenEnabled()
                        container.companionVoiceEngine.speakWithCaption(
                            message = turn.text,
                            allowSpokenAudio = allowVoice
                        )
                        container.companionNotificationController.postReplyCaptionNotification(
                            replyText = turn.text,
                            backendLabel = turn.backendLabel
                        )
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}

/**
 * Compact Android-wide Voice & Agentic Presence Surface accessible from Quick Settings Tile,
 * Notification "Speak", Launcher Shortcuts, or System Assist (`ACTION_ASSIST`) while using any app.
 * Shares the exact same persistent Companion session and suppresses proactive alerts while open.
 */
class CompanionVoiceReplyActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)

        val app = application as? FreedomApplication
        val container = app?.container
        if (container == null) {
            finish()
            return
        }

        container.intelligenceCoordinator.setConversationActive(true)
        container.companionNotificationController.cancelActiveCompanionNotification()
        // Only start microphone capture for an explicit in-app entry-point request or the
        // system assistant action. An arbitrary external launch of this exported activity
        // must never silently start listening.
        val autoListen = intent?.getBooleanExtra(EXTRA_AUTO_LISTEN, false) == true ||
            intent?.action == Intent.ACTION_ASSIST
        val entryPoint = intent?.getStringExtra(EXTRA_ENTRY_POINT)
            ?: if (intent?.action == Intent.ACTION_ASSIST) "SYSTEM_ASSIST" else "VOICE_GATEWAY"

        setContent {
            FreedomTheme(themeMode = container.fastStore.getThemeMode()) {
                CompanionVoiceSheetContent(
                    coordinator = container.intelligenceCoordinator,
                    voiceEngine = container.companionVoiceEngine,
                    liveVoiceManager = container.geminiLiveVoiceManager,
                    allowVoiceOutput = container.fastStore.isCompanionVoiceSpokenEnabled(),
                    autoListenOnLaunch = autoListen,
                    entryPoint = entryPoint,
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onDestroy() {
        val app = application as? FreedomApplication
        app?.container?.geminiLiveVoiceManager?.stopLiveVoiceSession()
        app?.container?.companionVoiceEngine?.cancelListening()
        app?.container?.companionVoiceEngine?.stopSpeaking()
        app?.container?.intelligenceCoordinator?.setConversationActive(false)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_AUTO_LISTEN = "extra_auto_listen"
        const val EXTRA_ENTRY_POINT = "extra_entry_point"
    }
}

@Composable
private fun CompanionVoiceSheetContent(
    coordinator: UnifiedIntelligenceCoordinator,
    voiceEngine: CompanionVoiceEngine,
    liveVoiceManager: GeminiLiveVoiceSessionManager,
    allowVoiceOutput: Boolean,
    autoListenOnLaunch: Boolean,
    entryPoint: String,
    onClose: () -> Unit
) {
    val g = FreedomGlass.colors
    val caption by coordinator.liveCaption.collectAsStateWithLifecycle()
    val wisdom by coordinator.currentWisdomCard.collectAsStateWithLifecycle()
    val mode by coordinator.reasoningMode.collectAsStateWithLifecycle()
    val persona by coordinator.voicePersona.collectAsStateWithLifecycle()
    val liveState by liveVoiceManager.sessionState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf("") }
    var voiceStatusNote by remember { mutableStateOf<String?>(null) }

    fun submitTurn(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        inputText = ""
        voiceStatusNote = null
        scope.launch {
            val reply = coordinator.converse(clean, entryPoint = entryPoint)
            voiceEngine.speakWithCaption(reply.text, allowSpokenAudio = allowVoiceOutput)
        }
    }

    fun startVoiceCapture() {
        voiceStatusNote = "Listening locally…"
        voiceEngine.beginSingleTurnListening(
            onPartialTranscript = { partial -> inputText = partial },
            onFinalTranscript = { heard ->
                voiceStatusNote = null
                submitTurn(heard)
            },
            onFailure = { err -> voiceStatusNote = err }
        )
    }

    var pendingLiveStart by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingLiveStart) {
                pendingLiveStart = false
                liveVoiceManager.startLiveVoiceSession(
                    persona = persona,
                    onBeforeStart = { voiceEngine.stopSpeaking() },
                    onError = { err -> voiceStatusNote = err }
                )
            } else {
                startVoiceCapture()
            }
        } else {
            pendingLiveStart = false
            voiceStatusNote = "Microphone permission declined — you can type your command below."
        }
    }

    LaunchedEffect(autoListenOnLaunch) {
        if (autoListenOnLaunch) {
            // Local-First Default: always start fast on-device speech capture in LOCAL_ONLY mode
            if (voiceEngine.hasRecordAudioPermission()) {
                startVoiceCapture()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xEE111524), Color(0xF5171C30))
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(18.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = g.glassSurface,
            border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Krishna-Smaranam Companion",
                            tint = g.devotionalGold,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "Krishna-Smaranam Voice",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = g.textPrimary
                            )
                            Text(
                                text = "${mode.label} · Notifications paused during talk",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.textSecondary
                            )
                        }
                    }
                    Row {
                        if (caption.isSpeaking) {
                            IconButton(
                                onClick = { voiceEngine.stopSpeaking() },
                                modifier = Modifier.testTag("voice_sheet_mute_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VolumeOff,
                                    contentDescription = "Stop speaking",
                                    tint = g.devotionalGold
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                voiceEngine.stopSpeaking()
                                onClose()
                            },
                            modifier = Modifier.testTag("voice_sheet_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close voice dialogue",
                                tint = g.textSecondary
                            )
                        }
                    }
                }

                // Reviewable Live Caption Box
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = g.glassSurfaceElevated,
                    border = BorderStroke(1.dp, g.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = when {
                                caption.isLiveConnecting -> "GEMINI LIVE · CONNECTING (${persona.displayName})…"
                                caption.isLiveVoiceActive && caption.isSpeaking -> "GEMINI LIVE · SPEAKING (${persona.displayName})"
                                caption.isLiveVoiceActive -> "GEMINI LIVE · LISTENING — SPEAK OR INTERRUPT ANYTIME"
                                caption.isListening -> "LIVE CAPTION · LISTENING"
                                caption.isThinking -> "LIVE CAPTION · REASONING (${caption.activeBackendLabel})"
                                caption.isSpeaking -> "LIVE CAPTION · ${caption.voiceEngineLabel.uppercase()}"
                                else -> "REVIEWABLE CAPTION · ${caption.voiceEngineLabel}"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = g.devotionalGold
                        )
                        if (caption.isLiveVoiceActive && caption.liveUserTranscript.isNotBlank()) {
                            Text(
                                text = "You: ${caption.liveUserTranscript}",
                                style = MaterialTheme.typography.labelSmall,
                                color = g.primaryAccent
                            )
                        }
                        Text(
                            text = caption.currentCaptionText.ifBlank { wisdom.spokenMessage },
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.textPrimary
                        )
                        if (!voiceStatusNote.isNullOrBlank()) {
                            Text(
                                text = voiceStatusNote.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = g.lotusRose
                            )
                        }
                    }
                }

                // One-tap Gemini Live Full-Duplex Natural Voice Control
                val isLiveOn = liveState == LiveVoiceSessionState.ACTIVE || liveState == LiveVoiceSessionState.CONNECTING
                Button(
                    onClick = {
                        if (isLiveOn) {
                            liveVoiceManager.stopLiveVoiceSession()
                        } else if (voiceEngine.hasRecordAudioPermission()) {
                            voiceStatusNote = null
                            liveVoiceManager.startLiveVoiceSession(
                                persona = persona,
                                onBeforeStart = { voiceEngine.stopSpeaking() },
                                onError = { err -> voiceStatusNote = err }
                            )
                        } else {
                            pendingLiveStart = true
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLiveOn) g.lotusRose else g.devotionalGold,
                        contentColor = Color(0xFF141726)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_sheet_live_toggle")
                ) {
                    Icon(
                        imageVector = if (isLiveOn) Icons.Rounded.Stop else Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (liveState) {
                            LiveVoiceSessionState.ACTIVE -> "End Gemini Live Voice (${persona.displayName})"
                            LiveVoiceSessionState.CONNECTING -> "Connecting Live Voice…"
                            else -> "Start Gemini Live Voice · ${persona.displayName}"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }

                // Situational Scripture & Teacher Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = g.devotionalGold.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, g.devotionalGold.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${wisdom.scriptureCitation} · ${wisdom.teacherFocus.displayName}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = g.devotionalGold
                        )
                        Text(
                            text = wisdom.teacherGuidanceSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = g.textSecondary
                        )
                    }
                }

                // Voice + Typed Follow-Up Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledIconButton(
                        onClick = {
                            if (caption.isListening) {
                                voiceEngine.cancelListening()
                            } else if (voiceEngine.hasRecordAudioPermission()) {
                                startVoiceCapture()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (caption.isListening) g.lotusRose else g.devotionalGold,
                            contentColor = Color(0xFF141726)
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("voice_sheet_mic_button")
                    ) {
                        Icon(
                            imageVector = if (caption.isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (caption.isListening) "Stop listening" else "Speak to Smaranam"
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text("Ask, check link, or say 'switch to Firebase AI'…")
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
                            .testTag("voice_sheet_input")
                    )

                    FilledIconButton(
                        onClick = { submitTurn(inputText) },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = g.primaryAccent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("voice_sheet_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message"
                        )
                    }
                }
            }
        }
    }
}
