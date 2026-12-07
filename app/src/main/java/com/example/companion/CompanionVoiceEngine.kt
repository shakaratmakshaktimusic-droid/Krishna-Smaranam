package com.example.companion

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as AndroidTtsVoice
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice as GeminiVoice
import com.google.firebase.ai.type.generationConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedHashMap
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Natural-voice & speech controller for Krishna-Smaranam.
 *
 * Voice Priority Architecture (Natural First, Graceful Offline Continuity):
 *  1. **Gemini 3.8 Flash-Lite TTS** (`gemini-3.8-flash-lite-tts`, automatic failover to
 *     `gemini-3.8-flash-tts`) via Firebase AI Logic with `ResponseModality.AUDIO` and
 *     expressive prebuilt voice personas (`Charon`, `Aoede`, `Kore`, `Fenrir`, `Puck`).
 *     Plays 24kHz studio-grade human audio smoothly over Android `AudioTrack` and caches recent
 *     clips in a bounded RAM LRU (max 12 clips) so replaying wisdom cards is instant.
 *  2. **Upgraded Local Neural TTS Fallback**: Automatically used when the user selects
 *     `LOCAL_ONLY` mode, is offline, or if cloud synthesis is temporarily unavailable —
 *     automatically choosing the highest-quality local neural voice installed on the device
 *     rather than robotic legacy voices.
 *  3. **Live Caption & Privacy Invariants**:
 *     - Every spoken word is synchronized immediately into [UnifiedIntelligenceCoordinator.liveCaption].
 *     - Respects Do Not Disturb and active voice calls.
 *     - All text sent to Gemini neural speech passes through [FirebaseAiLogicSpecialist.sanitizeOutboundText].
 *     - Instant barge-in cancellation: calling [stopSpeaking] or starting listening immediately
 *       flushes and stops `AudioTrack` + cancels in-flight synthesis.
 */
class CompanionVoiceEngine(
    private val appContext: Context,
    private val coordinator: UnifiedIntelligenceCoordinator
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val ttsLock = Any()
    private val audioLock = Any()
    private val cacheLock = Any()

    private var fallbackTts: TextToSpeech? = null
    private var fallbackTtsReady: Boolean = false
    private var queuedFallbackSpeech: String? = null
    private var activeRecognizer: SpeechRecognizer? = null

    private var activeSpeechJob: Job? = null
    private var activeAudioTrack: AudioTrack? = null
    private var activeAudioFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var localSpeechRate: Float = 0.96f

    @Volatile
    private var localSpeechPitch: Float = 0.98f

    @Volatile
    private var lastSpokenTextForResume: String = ""

    private val _isPaused = kotlinx.coroutines.flow.MutableStateFlow(false)
    val isPaused: kotlinx.coroutines.flow.StateFlow<Boolean> = _isPaused

    // Lazy cached Gemini TTS models keyed by persona voiceId
    private val primaryTtsModels = HashMap<String, GenerativeModel>()
    private val fallbackTtsModels = HashMap<String, GenerativeModel>()

    // Bounded RAM-only LRU audio cache (max 12 clips, ~zero idle footprint)
    private val audioCache = object : LinkedHashMap<String, DecodedPcmAudio>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DecodedPcmAudio>?): Boolean =
            size > MAX_CACHED_CLIPS
    }

    internal data class DecodedPcmAudio(
        val pcmBytes: ByteArray,
        val sampleRateHz: Int
    )

    fun setLocalVoiceTuning(speechRate: Float, pitch: Float) {
        localSpeechRate = speechRate.coerceIn(0.65f, 1.35f)
        localSpeechPitch = pitch.coerceIn(0.75f, 1.25f)
        mainHandler.post {
            synchronized(ttsLock) {
                fallbackTts?.setSpeechRate(localSpeechRate)
                fallbackTts?.setPitch(localSpeechPitch)
            }
        }
    }

    /**
     * JARVIS-style transient ducked local voice invocation: briefly ducks background audio
     * (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`), speaks concisely using the fast offline local neural
     * voice (zero cloud latency), and abandons audio focus cleanly on completion.
     */
    fun speakDuckedAutoInvoke(message: String) {
        val text = message.trim().take(360)
        if (text.isEmpty()) return
        if (coordinator.liveCaption.value.isLiveVoiceActive || shouldStaySilentForSystemState()) return
        requestTransientDuckingFocus()
        lastSpokenTextForResume = text
        _isPaused.value = false
        stopPlaybackOnly(abandonFocus = false)
        speakWithLocalFallback(text)
    }

    fun pauseSpeaking() {
        val track = synchronized(audioLock) { activeAudioTrack }
        if (track != null && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
            runCatching { track.pause() }
            _isPaused.value = true
            coordinator.updateCaptionSpeaking(speaking = false)
            return
        }
        if (coordinator.liveCaption.value.isSpeaking) {
            _isPaused.value = true
            mainHandler.post {
                synchronized(ttsLock) {
                    runCatching { fallbackTts?.stop() }
                }
            }
            coordinator.updateCaptionSpeaking(speaking = false)
        }
    }

    fun resumeSpeaking() {
        if (!_isPaused.value) return
        val track = synchronized(audioLock) { activeAudioTrack }
        if (track != null && track.playState == AudioTrack.PLAYSTATE_PAUSED) {
            _isPaused.value = false
            runCatching { track.play() }
            coordinator.updateCaptionSpeaking(speaking = true)
            return
        }
        val textToResume = lastSpokenTextForResume
        _isPaused.value = false
        if (textToResume.isNotBlank()) {
            speakWithCaption(textToResume, allowSpokenAudio = true)
        }
    }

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

        // If Gemini Live full-duplex voice is active, do not double-speak over Live Audio
        if (coordinator.liveCaption.value.isLiveVoiceActive) {
            return
        }

        val persona = coordinator.voicePersona.value
        val useGeminiNaturalVoice = allowSpokenAudio &&
            coordinator.reasoningMode.value != ReasoningBackendMode.LOCAL_ONLY &&
            coordinator.optionalCloudAvailable

        // Push reviewable caption immediately so user sees text even while natural audio synthesizes
        coordinator.updateCaptionSpeaking(
            speaking = allowSpokenAudio,
            captionText = text,
            voiceEngineLabel = if (useGeminiNaturalVoice) {
                "Gemini Natural Voice · ${persona.displayName}"
            } else {
                "Local Neural Voice"
            }
        )

        if (!allowSpokenAudio || shouldStaySilentForSystemState()) {
            coordinator.updateCaptionSpeaking(speaking = false, captionText = text)
            return
        }

        lastSpokenTextForResume = text
        _isPaused.value = false
        // Cancel any previous playback immediately for crisp responsiveness
        stopPlaybackOnly()

        if (!useGeminiNaturalVoice) {
            speakWithLocalFallback(text)
            return
        }

        val speechSlice = FirebaseAiLogicSpecialist.sanitizeOutboundText(text).take(520)
        if (speechSlice.isBlank()) {
            coordinator.updateCaptionSpeaking(speaking = false)
            return
        }

        val cacheKey = "${persona.voiceId}|${speechSlice.hashCode()}"
        val cached = synchronized(cacheLock) { audioCache[cacheKey] }
        if (cached != null) {
            activeSpeechJob = ioScope.launch {
                playPcmOnAudioTrack(cached, "Gemini Natural Voice · ${persona.displayName}")
            }
            return
        }

        activeSpeechJob = ioScope.launch {
            try {
                val decoded = synthesizeGeminiNaturalAudio(speechSlice, persona)
                if (decoded != null && isActive) {
                    synchronized(cacheLock) {
                        audioCache[cacheKey] = decoded
                    }
                    playPcmOnAudioTrack(decoded, "Gemini Natural Voice · ${persona.displayName}")
                } else if (isActive) {
                    speakWithLocalFallback(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Gemini natural voice synthesis failed; falling back to local neural TTS", e)
                if (isActive) {
                    speakWithLocalFallback(text)
                }
            }
        }
    }

    fun stopSpeaking() {
        _isPaused.value = false
        stopPlaybackOnly(abandonFocus = true)
        coordinator.updateCaptionSpeaking(speaking = false)
    }

    private fun stopPlaybackOnly(abandonFocus: Boolean = true) {
        val job = activeSpeechJob
        activeSpeechJob = null
        job?.cancel()

        synchronized(audioLock) {
            val track = activeAudioTrack
            activeAudioTrack = null
            if (track != null) {
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                        track.flush()
                    }
                    track.stop()
                    track.release()
                }
            }
        }

        if (abandonFocus) {
            abandonTransientDuckingFocus()
        }

        mainHandler.post {
            synchronized(ttsLock) {
                queuedFallbackSpeech = null
                runCatching { fallbackTts?.stop() }
            }
        }
    }

    private fun requestTransientDuckingFocus() {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener {}
                .build()
            activeAudioFocusRequest = req
            runCatching { am.requestAudioFocus(req) }
        }
    }

    private fun abandonTransientDuckingFocus() {
        val req = activeAudioFocusRequest ?: return
        activeAudioFocusRequest = null
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { am.abandonAudioFocusRequest(req) }
        }
    }

    private suspend fun synthesizeGeminiNaturalAudio(
        text: String,
        persona: CompanionVoicePersona
    ): DecodedPcmAudio? {
        val spokenPrompt =
            "Read the following message aloud naturally in a warm, calm, human conversational voice without adding extra words:\n\n$text"

        val primary = getOrCreateTtsModel(PRIMARY_TTS_MODEL, persona, primaryTtsModels)
        val fallback = getOrCreateTtsModel(FALLBACK_TTS_MODEL, persona, fallbackTtsModels)

        val response = try {
            withTimeout(PRIMARY_TTS_TIMEOUT_MS) {
                primary.generateContent(spokenPrompt)
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini TTS ($PRIMARY_TTS_MODEL) timed out; failing over to $FALLBACK_TTS_MODEL")
            withTimeout(FALLBACK_TTS_TIMEOUT_MS) {
                fallback.generateContent(spokenPrompt)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientTtsFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary Gemini TTS hit transient error; failing over to $FALLBACK_TTS_MODEL", e)
            withTimeout(FALLBACK_TTS_TIMEOUT_MS) {
                fallback.generateContent(spokenPrompt)
            }
        }

        val audioPart = response.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filterIsInstance<InlineDataPart>()
            ?.firstOrNull { part ->
                part.mimeType.startsWith("audio/", ignoreCase = true) && part.inlineData.isNotEmpty()
            } ?: return null

        return decodeAudioBytesToPcm(audioPart.inlineData, audioPart.mimeType)
    }

    @OptIn(PublicPreviewAPI::class)
    private fun getOrCreateTtsModel(
        modelName: String,
        persona: CompanionVoicePersona,
        cache: HashMap<String, GenerativeModel>
    ): GenerativeModel = synchronized(cache) {
        cache.getOrPut(persona.voiceId) {
            Firebase.ai.generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(voice = GeminiVoice(persona.voiceId))
                }
            )
        }
    }

    private suspend fun playPcmOnAudioTrack(
        audio: DecodedPcmAudio,
        engineLabel: String
    ) {
        val sampleRate = audio.sampleRateHz.coerceIn(8_000, 48_000)
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        synchronized(audioLock) {
            activeAudioTrack = track
        }

        try {
            coordinator.updateCaptionSpeaking(speaking = true, voiceEngineLabel = engineLabel)
            track.play()

            val bytes = audio.pcmBytes
            var offset = 0
            val chunkSize = 4096
            while (offset < bytes.size && currentCoroutineContext().isActive) {
                val toWrite = minOf(chunkSize, bytes.size - offset)
                val written = track.write(bytes, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AudioTrack natural voice playback error", e)
        } finally {
            synchronized(audioLock) {
                if (activeAudioTrack === track) {
                    activeAudioTrack = null
                }
            }
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }
            coordinator.updateCaptionSpeaking(speaking = false)
        }
    }

    private fun speakWithLocalFallback(text: String) {
        coordinator.updateCaptionSpeaking(
            speaking = true,
            captionText = text,
            voiceEngineLabel = "Local Neural Voice (Offline Fallback)"
        )
        mainHandler.post {
            synchronized(ttsLock) {
                val engine = fallbackTts
                if (engine == null) {
                    queuedFallbackSpeech = text
                    fallbackTts = TextToSpeech(appContext) { status ->
                        synchronized(ttsLock) {
                            fallbackTtsReady = (status == TextToSpeech.SUCCESS)
                            val readyEngine = fallbackTts
                            if (fallbackTtsReady && readyEngine != null) {
                                configureBestLocalNeuralVoice(readyEngine)
                                val pending = queuedFallbackSpeech
                                queuedFallbackSpeech = null
                                if (!pending.isNullOrBlank()) {
                                    dispatchLocalUtterance(readyEngine, pending)
                                }
                            } else {
                                queuedFallbackSpeech = null
                                coordinator.updateCaptionSpeaking(speaking = false)
                            }
                        }
                    }
                } else if (fallbackTtsReady) {
                    dispatchLocalUtterance(engine, text)
                } else {
                    queuedFallbackSpeech = text
                }
            }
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

        // Interrupt any ongoing natural voice or TTS immediately before listening
        stopSpeaking()

        mainHandler.post {
            releaseRecognizerInternal()
            val sr = createPreferredSpeechRecognizer()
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
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }
            runCatching { sr.startListening(intent) }.onFailure {
                coordinator.updateCaptionListening(false)
                releaseRecognizerInternal()
                onFailure("Could not start voice listener.")
            }
        }
    }

    /**
     * Prefer Android's dedicated on-device recognizer whenever the device exposes one.
     * Older devices use the system recognizer with EXTRA_PREFER_OFFLINE as a best-effort fallback.
     */
    private fun createPreferredSpeechRecognizer(): SpeechRecognizer {
        return if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }
    }

    fun cancelListening() {
        mainHandler.post {
            coordinator.updateCaptionListening(false)
            releaseRecognizerInternal()
        }
    }

    fun shutdown() {
        stopPlaybackOnly()
        mainHandler.post {
            releaseRecognizerInternal()
            synchronized(ttsLock) {
                queuedFallbackSpeech = null
                fallbackTtsReady = false
                runCatching {
                    fallbackTts?.stop()
                    fallbackTts?.shutdown()
                }
                fallbackTts = null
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

    /**
     * Upgrades the offline Android TTS fallback to choose the highest-quality local neural voice
     * available on the device instead of legacy robotic voices.
     */
    private fun configureBestLocalNeuralVoice(engine: TextToSpeech) {
        val targetLocale = Locale.getDefault()
        val localeRes = engine.setLanguage(targetLocale)
        val effectiveLocale = if (localeRes == TextToSpeech.LANG_MISSING_DATA ||
            localeRes == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            engine.setLanguage(Locale.US)
            Locale.US
        } else {
            targetLocale
        }

        runCatching {
            val voices = engine.voices.orEmpty()
            val best = voices
                .filter { v ->
                    !v.isNetworkConnectionRequired &&
                        v.locale.language.equals(effectiveLocale.language, ignoreCase = true)
                }
                .maxByOrNull { scoreLocalVoiceQuality(it, effectiveLocale) }
            if (best != null) {
                engine.voice = best
            }
        }

        engine.setSpeechRate(localSpeechRate)
        engine.setPitch(localSpeechPitch)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                coordinator.updateCaptionSpeaking(speaking = true)
            }

            override fun onDone(utteranceId: String?) {
                abandonTransientDuckingFocus()
                coordinator.updateCaptionSpeaking(speaking = false)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                abandonTransientDuckingFocus()
                coordinator.updateCaptionSpeaking(speaking = false)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                abandonTransientDuckingFocus()
                coordinator.updateCaptionSpeaking(speaking = false)
            }
        })
    }

    private fun scoreLocalVoiceQuality(voice: AndroidTtsVoice, preferred: Locale): Int {
        var score = voice.quality
        if (voice.locale.country.equals(preferred.country, ignoreCase = true)) score += 150
        val nameLower = voice.name.lowercase()
        if (nameLower.contains("neural") || nameLower.contains("wavenet") || nameLower.contains("studio")) {
            score += 300
        }
        if (nameLower.contains("local")) score += 40
        if (voice.latency <= AndroidTtsVoice.LATENCY_NORMAL) score += 50
        return score
    }

    private fun dispatchLocalUtterance(engine: TextToSpeech, text: String) {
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

    private fun isTransientTtsFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "400" in msg || "401" in msg || "403" in msg) return false
            return "429" in msg || "503" in msg || "504" in msg ||
                "unavailable" in msg || "overloaded" in msg || "quota" in msg
        }
        return false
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

    companion object {
        private const val TAG = "CompanionVoiceEngine"
        const val PRIMARY_TTS_MODEL = "gemini-3.8-flash-lite-tts"
        const val FALLBACK_TTS_MODEL = "gemini-3.8-flash-tts"
        private const val PRIMARY_TTS_TIMEOUT_MS = 12_000L
        private const val FALLBACK_TTS_TIMEOUT_MS = 18_000L
        private const val DEFAULT_GEMINI_PCM_RATE_HZ = 24_000
        private const val MAX_CACHED_CLIPS = 12
        private val MIME_RATE_REGEX = Regex("rate=(\\d+)", RegexOption.IGNORE_CASE)

        /**
         * Pure-Kotlin decoder for Gemini TTS audio responses:
         *  - Handles RIFF/WAV containers (extracts sample rate from header & strips data header cleanly).
         *  - Handles raw `audio/L16;codec=pcm;rate=24000` (extracts rate from MIME type, defaults 24kHz).
         */
        internal fun decodeAudioBytesToPcm(rawBytes: ByteArray, mimeType: String): DecodedPcmAudio? {
            if (rawBytes.size < 4) return null

            // Check for RIFF/WAVE header
            if (rawBytes.size > 44 &&
                rawBytes[0] == 'R'.code.toByte() &&
                rawBytes[1] == 'I'.code.toByte() &&
                rawBytes[2] == 'F'.code.toByte() &&
                rawBytes[3] == 'F'.code.toByte()
            ) {
                val sampleRate = ByteBuffer.wrap(rawBytes, 24, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                    .takeIf { it in 8_000..48_000 } ?: DEFAULT_GEMINI_PCM_RATE_HZ
                val dataStart = findWavDataChunkOffset(rawBytes) ?: 44
                if (dataStart >= rawBytes.size) return null
                return DecodedPcmAudio(
                    pcmBytes = rawBytes.copyOfRange(dataStart, rawBytes.size),
                    sampleRateHz = sampleRate
                )
            }

            // Raw 16-bit PCM (audio/pcm or audio/L16;codec=pcm;rate=24000)
            val rateFromMime = MIME_RATE_REGEX.find(mimeType)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.takeIf { it in 8_000..48_000 }
                ?: DEFAULT_GEMINI_PCM_RATE_HZ

            return DecodedPcmAudio(pcmBytes = rawBytes, sampleRateHz = rateFromMime)
        }

        private fun findWavDataChunkOffset(wav: ByteArray): Int? {
            var pos = 12
            while (pos + 8 <= wav.size) {
                val isData = wav[pos] == 'd'.code.toByte() &&
                    wav[pos + 1] == 'a'.code.toByte() &&
                    wav[pos + 2] == 't'.code.toByte() &&
                    wav[pos + 3] == 'a'.code.toByte()
                if (isData) return pos + 8
                val chunkSize = ByteBuffer.wrap(wav, pos + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int
                    .coerceAtLeast(0)
                pos += 8 + chunkSize
            }
            return null
        }
    }
}
