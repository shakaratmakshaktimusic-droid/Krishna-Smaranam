package com.example.companion

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.LiveAudioConversationConfig
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Real-time bidirectional Gemini Live native-audio conversation manager for Krishna-Smaranam.
 *
 * Delivers a natural, human-sounding, interruptible voice experience (like Gemini Live / ChatGPT Live)
 * powered by Firebase AI Logic (`gemini-3.1-flash-live-preview` with `ResponseModality.AUDIO` and
 * selectable expressive voices: Charon, Aoede, Kore, Fenrir, Puck).
 *
 * Privacy & Lifecycle Invariants:
 *  - Strictly user-initiated (tap "Live Voice" to connect, tap "End Live" to disconnect).
 *  - ZERO background recording; microphone is active ONLY while a live session is explicitly running.
 *  - NEVER streams screenshots, accessibility trees, package names, or private browsing logs.
 *  - Streams both user & companion speech transcripts into [UnifiedIntelligenceCoordinator.liveCaption]
 *    so every spoken sentence stays reviewable as a live caption.
 *  - Automatically suppresses proactive companion notifications while Live Voice is active.
 */
@OptIn(PublicPreviewAPI::class)
class GeminiLiveVoiceSessionManager(
    private val appContext: Context,
    private val coordinator: UnifiedIntelligenceCoordinator
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _sessionState = MutableStateFlow(LiveVoiceSessionState.IDLE)
    val sessionState: StateFlow<LiveVoiceSessionState> = _sessionState.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val sessionLock = Any()
    private var activeSession: LiveSession? = null
    private var activeJob: Job? = null

    // Rolling caption buffers for the current live turn
    private val currentInputTranscript = StringBuilder()
    private val currentOutputTranscript = StringBuilder()

    fun isActiveOrConnecting(): Boolean =
        _sessionState.value == LiveVoiceSessionState.ACTIVE ||
            _sessionState.value == LiveVoiceSessionState.CONNECTING

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Starts a bidirectional real-time Gemini Live voice session with natural human speech,
     * barge-in interruption, and live captions.
     */
    @SuppressLint("MissingPermission")
    fun startLiveVoiceSession(
        persona: CompanionVoicePersona,
        onBeforeStart: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        if (!hasRecordAudioPermission()) {
            val msg = "Microphone permission is required for Live Voice."
            _lastError.value = msg
            _sessionState.value = LiveVoiceSessionState.ERROR
            onError(msg)
            return
        }
        if (coordinator.reasoningMode.value == ReasoningBackendMode.LOCAL_ONLY) {
            val msg = "You are in Local AI Only mode. Switch to Hybrid explicitly to use Gemini Live Voice."
            _lastError.value = msg
            _sessionState.value = LiveVoiceSessionState.ERROR
            coordinator.updateLiveVoiceState(
                active = false,
                connecting = false,
                voiceEngineLabel = "Local AI Only",
                captionText = msg
            )
            onError(msg)
            return
        }
        if (!coordinator.optionalCloudAvailable) {
            val msg = "Gemini Live is unavailable until Firebase project configuration is installed. Local voice remains available."
            _lastError.value = msg
            _sessionState.value = LiveVoiceSessionState.ERROR
            coordinator.updateLiveVoiceState(
                active = false,
                connecting = false,
                voiceEngineLabel = "Local AI",
                captionText = msg
            )
            onError(msg)
            return
        }


        // Stop any existing session or local TTS cleanly before opening full-duplex Live Audio
        stopLiveVoiceSession()
        onBeforeStart()

        _lastError.value = null
        _sessionState.value = LiveVoiceSessionState.CONNECTING
        coordinator.setConversationActive(true)
        coordinator.updateLiveVoiceState(
            active = false,
            connecting = true,
            voiceEngineLabel = "Gemini Live · ${persona.displayName}",
            captionText = "Connecting to Gemini Live (${persona.displayName})…"
        )

        activeJob = scope.launch {
            try {
                val liveModel = Firebase.ai.liveModel(
                    modelName = LIVE_MODEL_NAME,
                    generationConfig = liveGenerationConfig {
                        responseModality = ResponseModality.AUDIO
                        speechConfig = SpeechConfig(voice = Voice(persona.voiceId))
                        inputAudioTranscription = AudioTranscriptionConfig()
                        outputAudioTranscription = AudioTranscriptionConfig()
                    },
                    systemInstruction = content {
                        text(buildLiveSystemInstruction(persona))
                    }
                )

                val session = withTimeout(CONNECT_TIMEOUT_MS) {
                    liveModel.connect()
                }
                synchronized(sessionLock) {
                    activeSession = session
                    currentInputTranscript.clear()
                    currentOutputTranscript.clear()
                }

                _sessionState.value = LiveVoiceSessionState.ACTIVE
                coordinator.updateLiveVoiceState(
                    active = true,
                    connecting = false,
                    voiceEngineLabel = "Gemini Live · ${persona.displayName}",
                    captionText = "Live Voice connected (${persona.displayName}). Speak naturally — you can interrupt anytime."
                )

                val audioConfig = LiveAudioConversationConfig.Builder().apply {
                    transcriptHandler = { inputTranscription, outputTranscription ->
                        handleLiveTranscriptions(
                            inputChunk = inputTranscription?.text,
                            outputChunk = outputTranscription?.text,
                            persona = persona
                        )
                    }
                    goAwayHandler = {
                        Log.w(TAG, "Gemini Live server requested session wrap-up")
                    }
                    enableInterruptions = true
                }.build()

                session.startAudioConversation(audioConfig)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini Live connection timed out", e)
                val msg = "Live Voice connection timed out. Check internet connection or tap to retry."
                failAndCleanup(msg, onError)
            } catch (e: CancellationException) {
                cleanupSessionResources()
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini Live session failed", e)
                val msg = e.localizedMessage?.take(140)
                    ?: "Live Voice could not connect right now. Standard natural voice remains available."
                failAndCleanup(msg, onError)
            }
        }
    }

    fun stopLiveVoiceSession() {
        flushBufferedLiveTurnsOnStop()
        val jobToCancel = activeJob
        activeJob = null
        jobToCancel?.cancel()

        scope.launch {
            cleanupSessionResources()
        }

        _sessionState.value = LiveVoiceSessionState.IDLE
        coordinator.updateLiveVoiceState(
            active = false,
            connecting = false,
            voiceEngineLabel = "Gemini Natural Voice",
            isSpeaking = false
        )
    }

    private fun handleLiveTranscriptions(
        inputChunk: String?,
        outputChunk: String?,
        persona: CompanionVoicePersona
    ) {
        synchronized(sessionLock) {
            if (!inputChunk.isNullOrEmpty()) {
                // User started speaking (or interrupted mid-sentence): flush any previous assistant turn
                if (currentOutputTranscript.isNotEmpty()) {
                    val finishedReply = currentOutputTranscript.toString().trim()
                    currentOutputTranscript.clear()
                    if (finishedReply.isNotEmpty()) {
                        coordinator.recordLiveVoiceTurn(
                            isUser = false,
                            text = finishedReply,
                            backendLabel = "Gemini Live · ${persona.displayName}"
                        )
                    }
                }
                currentInputTranscript.append(inputChunk)
                val userText = currentInputTranscript.toString().trim()
                coordinator.updateLiveVoiceState(
                    active = true,
                    connecting = false,
                    voiceEngineLabel = "Gemini Live · ${persona.displayName}",
                    userTranscript = userText,
                    isSpeaking = false
                )
            }

            if (!outputChunk.isNullOrEmpty()) {
                // Assistant started speaking: flush completed user utterance into conversation history
                if (currentInputTranscript.isNotEmpty()) {
                    val finishedUser = currentInputTranscript.toString().trim()
                    currentInputTranscript.clear()
                    if (finishedUser.isNotEmpty()) {
                        coordinator.recordLiveVoiceTurn(
                            isUser = true,
                            text = finishedUser,
                            backendLabel = "You (Live Voice)"
                        )
                    }
                }
                currentOutputTranscript.append(outputChunk)
                val spokenSoFar = currentOutputTranscript.toString().trim()
                coordinator.updateLiveVoiceState(
                    active = true,
                    connecting = false,
                    voiceEngineLabel = "Gemini Live · ${persona.displayName}",
                    captionText = spokenSoFar,
                    isSpeaking = true
                )
            }
        }
    }

    private fun flushBufferedLiveTurnsOnStop() {
        val persona = coordinator.voicePersona.value
        synchronized(sessionLock) {
            val pendingUser = currentInputTranscript.toString().trim()
            currentInputTranscript.clear()
            if (pendingUser.isNotEmpty()) {
                coordinator.recordLiveVoiceTurn(
                    isUser = true,
                    text = pendingUser,
                    backendLabel = "You (Live Voice)"
                )
            }
            val pendingReply = currentOutputTranscript.toString().trim()
            currentOutputTranscript.clear()
            if (pendingReply.isNotEmpty()) {
                coordinator.recordLiveVoiceTurn(
                    isUser = false,
                    text = pendingReply,
                    backendLabel = "Gemini Live · ${persona.displayName}"
                )
            }
        }
    }

    private suspend fun cleanupSessionResources() {
        val session = synchronized(sessionLock) {
            val s = activeSession
            activeSession = null
            currentInputTranscript.clear()
            currentOutputTranscript.clear()
            s
        }
        if (session != null) {
            runCatching { session.stopAudioConversation() }
            runCatching { session.close() }
        }
    }

    private suspend fun failAndCleanup(msg: String, onError: (String) -> Unit) {
        cleanupSessionResources()
        _lastError.value = msg
        _sessionState.value = LiveVoiceSessionState.ERROR
        coordinator.updateLiveVoiceState(
            active = false,
            connecting = false,
            voiceEngineLabel = "Gemini Natural Voice",
            captionText = msg,
            isSpeaking = false
        )
        onError(msg)
    }

    companion object {
        private const val TAG = "GeminiLiveVoice"
        const val LIVE_MODEL_NAME = "gemini-3.1-flash-live-preview"
        private const val CONNECT_TIMEOUT_MS = 18_000L

        internal fun buildLiveSystemInstruction(persona: CompanionVoicePersona): String =
            "You are Krishna-Smaranam, a calm, intelligent, natural-speaking personal companion " +
                "rooted in Gaudiya Vaishnava values (Bhagavad Gita, Srimad Bhagavatam, Sri Chaitanya Charitamrita, Upadesamrita). " +
                "Speak naturally and warmly in a ${persona.styleHint.lowercase()} conversational tone — like a thoughtful, " +
                "attentive friend and mentor, never robotic or preachy. " +
                "Keep spoken responses concise (2 to 4 natural sentences unless the user asks to go deeper). " +
                "NEVER fabricate verbatim Sanskrit verses or verbatim quotes from Srila Prabhupada, Premanand Maharaj, or Amarendra Prabhu; " +
                "if sharing their guidance, clearly speak of it as a faithful summary of their teachings and cite verified verse references only when certain. " +
                "Never assist with explicit, romantic/suggestive, or harmful content or bypassing protection."
    }
}
