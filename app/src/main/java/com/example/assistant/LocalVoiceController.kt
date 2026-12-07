package com.example.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Voice I/O for the companion. Recognition is strictly on-device: there is no network fallback.
 * The caller must request RECORD_AUDIO only after the user taps the microphone.
 */
class LocalVoiceController(context: Context) {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false

    init {
        textToSpeech = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
    }

    val isOnDeviceRecognitionAvailable: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ): Boolean {
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            onError("Microphone permission is required.")
            return false
        }
        if (!isOnDeviceRecognitionAvailable) {
            onError("On-device speech recognition is unavailable on this phone. No online fallback was used.")
            return false
        }

        stopListening()
        recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
                override fun onPartialResults(partialResults: android.os.Bundle?) = Unit

                override fun onError(error: Int) {
                    onError("Speech recognition stopped (code $error).")
                }

                override fun onResults(results: android.os.Bundle?) {
                    val phrase = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (phrase.isNotBlank()) onResult(phrase)
                    else onError("I couldn't hear a clear phrase. Please try again.")
                }
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            startListening(intent)
        }
        return true
    }

    fun stopListening() {
        recognizer?.let { active ->
            runCatching { active.stopListening() }
            runCatching { active.destroy() }
        }
        recognizer = null
    }

    fun speak(text: String) {
        if (!ttsReady || text.isBlank()) return
        textToSpeech?.speak(
            text.take(MAX_SPOKEN_CHARS),
            TextToSpeech.QUEUE_FLUSH,
            null,
            "smaranam-${System.currentTimeMillis()}"
        )
    }

    fun shutdown() {
        stopListening()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
    }

    companion object {
        private const val MAX_SPOKEN_CHARS = 4_000
    }
}
