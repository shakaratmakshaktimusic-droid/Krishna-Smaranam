package com.example.companion

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.UUID

/**
 * On-demand spoken voice and speech input controller for Krishna-Smaranam.
 *
 * Design invariants:
 *  - Lazy TTS creation (zero idle memory or wake-locks until first spoken reply).
 *  - Respects Do Not Disturb and active voice calls so spoken output never interrupts calls.
 *  - Updates [UnifiedIntelligenceCoordinator.liveCaption] in real time so every spoken word stays
 *    readable as a reviewable caption.
 *  - Microphone recognition is strictly user-initiated (never continuous background listening) and
 *    immediately silences TTS when the user interrupts to speak.
 */
class CompanionVoiceEngine(
    private val appContext: Context,
    private val coordinator: UnifiedIntelligenceCoordinator
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ttsLock = Any()

    private var ttsEngine: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var queuedSpeech: String? = null
    private var activeRecognizer: SpeechRecognizer? = null

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    fun speakWithCaption(
        message: String,
        allowSpokenAudio: Boolean = true
    ) {
        val text = message.trim()
        if (text.isEmpty()) return

        // Always push reviewable caption immediately, even if audio is muted or DND is active
        coordinator.updateCaptionSpeaking(speaking = allowSpokenAudio, captionText = text)
        if (!allowSpokenAudio || shouldStaySilentForSystemState()) {
            coordinator.updateCaptionSpeaking(speaking = false, captionText = text)
            return
        }

        mainHandler.post {
            synchronized(ttsLock) {
                val engine = ttsEngine
                if (engine == null) {
                    queuedSpeech = text
                    ttsEngine = TextToSpeech(appContext) { status ->
                        synchronized(ttsLock) {
                            ttsReady = (status == TextToSpeech.SUCCESS)
                            val readyEngine = ttsEngine
                            if (ttsReady && readyEngine != null) {
                                configureVoiceProfile(readyEngine)
                                val pending = queuedSpeech
                                queuedSpeech = null
                                if (!pending.isNullOrBlank()) {
                                    dispatchUtterance(readyEngine, pending)
                                }
                            } else {
                                queuedSpeech = null
                                coordinator.updateCaptionSpeaking(speaking = false)
                            }
                        }
                    }
                } else if (ttsReady) {
                    dispatchUtterance(engine, text)
                } else {
                    queuedSpeech = text
                }
            }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            synchronized(ttsLock) {
                queuedSpeech = null
                runCatching { ttsEngine?.stop() }
            }
            coordinator.updateCaptionSpeaking(speaking = false)
        }
    }

    fun beginSingleTurnListening(
        onPartialTranscript: (String) -> Unit,
        onFinalTranscript: (String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        if (!hasRecordAudioPermission()) {
            onFailure("Microphone permission is needed to listen.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onFailure("On-device speech recognition service is unavailable on this device.")
            return
        }

        // Interrupt any ongoing spoken output cleanly before listening
        stopSpeaking()

        mainHandler.post {
            releaseRecognizerInternal()
            val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
            activeRecognizer = sr
            coordinator.updateCaptionListening(true)

            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    coordinator.updateCaptionListening(true)
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    coordinator.updateCaptionListening(false)
                }

                override fun onError(error: Int) {
                    coordinator.updateCaptionListening(false)
                    releaseRecognizerInternal()
                    onFailure(describeSpeechError(error))
                }

                override fun onResults(results: Bundle?) {
                    coordinator.updateCaptionListening(false)
                    val heard = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    releaseRecognizerInternal()
                    if (heard.isNotEmpty()) {
                        onFinalTranscript(heard)
                    } else {
                        onFailure("Did not catch any speech. Try speaking again or type a reply.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        onPartialTranscript(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }
            runCatching { sr.startListening(intent) }.onFailure {
                coordinator.updateCaptionListening(false)
                releaseRecognizerInternal()
                onFailure("Could not start voice listener.")
            }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            coordinator.updateCaptionListening(false)
            releaseRecognizerInternal()
        }
    }

    fun shutdown() {
        mainHandler.post {
            releaseRecognizerInternal()
            synchronized(ttsLock) {
                queuedSpeech = null
                ttsReady = false
                runCatching {
                    ttsEngine?.stop()
                    ttsEngine?.shutdown()
                }
                ttsEngine = null
            }
            coordinator.updateCaptionSpeaking(false)
            coordinator.updateCaptionListening(false)
        }
    }

    private fun releaseRecognizerInternal() {
        val sr = activeRecognizer ?: return
        activeRecognizer = null
        runCatching {
            sr.cancel()
            sr.destroy()
        }
    }

    private fun configureVoiceProfile(engine: TextToSpeech) {
        val localeRes = engine.setLanguage(Locale.getDefault())
        if (localeRes == TextToSpeech.LANG_MISSING_DATA || localeRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setSpeechRate(0.98f)
        engine.setPitch(1.0f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                coordinator.updateCaptionSpeaking(speaking = true)
            }

            override fun onDone(utteranceId: String?) {
                coordinator.updateCaptionSpeaking(speaking = false)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                coordinator.updateCaptionSpeaking(speaking = false)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                coordinator.updateCaptionSpeaking(speaking = false)
            }
        })
    }

    private fun dispatchUtterance(engine: TextToSpeech, text: String) {
        val id = "smaranam_${UUID.randomUUID()}"
        val spokenSlice = text.take(650)
        runCatching {
            engine.speak(spokenSlice, TextToSpeech.QUEUE_FLUSH, null, id)
        }.onFailure {
            coordinator.updateCaptionSpeaking(speaking = false)
        }
    }

    private fun shouldStaySilentForSystemState(): Boolean {
        val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audio != null) {
            val mode = audio.mode
            if (mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE
            ) {
                return true
            }
        }
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
        return filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
    }

    private fun describeSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio input error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition needs network or offline language pack."
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "No speech detected. Tap Speak to try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy; try again shortly."
        else -> "Voice input paused."
    }
}
