package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

sealed interface VoiceCaptureState {
    data object Idle : VoiceCaptureState
    data class Listening(
        val sessionTag: String,
        val partialText: String = "",
        val rmsNormalized: Float = 0f
    ) : VoiceCaptureState

    data class Error(val message: String) : VoiceCaptureState
}

sealed interface TtsPlaybackState {
    data object Idle : TtsPlaybackState
    data class Speaking(val utteranceId: String) : TtsPlaybackState
}

class VoiceIoManager(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var speechRecognizer: SpeechRecognizer? = null
    private var activeSessionTag: String = ""
    private var activeOnFinalResult: ((String) -> Unit)? = null

    private val _captureState = MutableStateFlow<VoiceCaptureState>(VoiceCaptureState.Idle)
    val captureState: StateFlow<VoiceCaptureState> = _captureState.asStateFlow()

    private val _ttsState = MutableStateFlow<TtsPlaybackState>(TtsPlaybackState.Idle)
    val ttsState: StateFlow<TtsPlaybackState> = _ttsState.asStateFlow()

    private val _ttsWarning = MutableStateFlow<String?>(null)
    val ttsWarning: StateFlow<String?> = _ttsWarning.asStateFlow()

    private var isTtsReady = false
    private var tts: TextToSpeech? = null

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { status ->
            isTtsReady = status == TextToSpeech.SUCCESS
            if (isTtsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _ttsState.value = TtsPlaybackState.Speaking(utteranceId.orEmpty())
                    }

                    override fun onDone(utteranceId: String?) {
                        _ttsState.value = TtsPlaybackState.Idle
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _ttsState.value = TtsPlaybackState.Idle
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _ttsState.value = TtsPlaybackState.Idle
                    }
                })
            }
        }
    }

    fun startListening(
        sessionTag: String,
        bcp47Locale: String?,
        preferOffline: Boolean,
        onFinalResult: (String) -> Unit
    ) {
        mainHandler.post {
            stopSpeakingInternal()

            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _captureState.value = VoiceCaptureState.Error(
                    "Speech recognition is not available on this device. You can still type text to translate."
                )
                return@post
            }

            destroyRecognizerInternal()

            activeSessionTag = sessionTag
            activeOnFinalResult = onFinalResult

            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _captureState.value = VoiceCaptureState.Listening(
                        sessionTag = activeSessionTag,
                        partialText = "",
                        rmsNormalized = 0.1f
                    )
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    val current = _captureState.value
                    if (current is VoiceCaptureState.Listening) {
                        // Typical speech RMS dB ranges roughly from -2 to 10
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                        _captureState.value = current.copy(rmsNormalized = normalized)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onError(error: Int) {
                    val message = mapSpeechError(error)
                    _captureState.value = VoiceCaptureState.Error(message)
                    destroyRecognizerInternal()
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    _captureState.value = VoiceCaptureState.Idle
                    val callback = activeOnFinalResult
                    destroyRecognizerInternal()
                    if (spoken.isNotEmpty()) {
                        callback?.invoke(spoken)
                    } else {
                        _captureState.value = VoiceCaptureState.Error(
                            "Could not hear any speech. Please try speaking closer to the microphone."
                        )
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull().orEmpty()
                    val current = _captureState.value
                    if (current is VoiceCaptureState.Listening && partial.isNotBlank()) {
                        _captureState.value = current.copy(partialText = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (!bcp47Locale.isNullOrBlank()) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, bcp47Locale)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, bcp47Locale)
                }
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }

            _captureState.value = VoiceCaptureState.Listening(sessionTag = sessionTag)
            runCatching {
                recognizer.startListening(intent)
            }.onFailure { err ->
                _captureState.value = VoiceCaptureState.Error(
                    err.localizedMessage ?: "Unable to start microphone listening."
                )
                destroyRecognizerInternal()
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
        }
    }

    fun cancelListening() {
        mainHandler.post {
            destroyRecognizerInternal()
            _captureState.value = VoiceCaptureState.Idle
        }
    }

    fun clearCaptureError() {
        if (_captureState.value is VoiceCaptureState.Error) {
            _captureState.value = VoiceCaptureState.Idle
        }
    }

    fun speak(
        text: String,
        bcp47Locale: String,
        speechRate: Float = 1.0f,
        utteranceId: String = UUID.randomUUID().toString()
    ) {
        if (text.isBlank()) return
        mainHandler.post {
            val engine = tts
            if (!isTtsReady || engine == null) {
                _ttsWarning.value = "Text-to-Speech engine is not ready on this device."
                return@post
            }

            val targetLocale = Locale.forLanguageTag(bcp47Locale)
            val availability = engine.setLanguage(targetLocale)
            if (availability == TextToSpeech.LANG_MISSING_DATA ||
                availability == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                _ttsWarning.value =
                    "Voice output for ${targetLocale.displayLanguage} is not installed on this device's TTS engine."
                return@post
            }

            _ttsWarning.value = null
            engine.setSpeechRate(speechRate.coerceIn(0.6f, 1.5f))
            _ttsState.value = TtsPlaybackState.Speaking(utteranceId)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            stopSpeakingInternal()
        }
    }

    fun clearTtsWarning() {
        _ttsWarning.value = null
    }

    private fun stopSpeakingInternal() {
        runCatching { tts?.stop() }
        _ttsState.value = TtsPlaybackState.Idle
    }

    private fun destroyRecognizerInternal() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        activeOnFinalResult = null
    }

    fun release() {
        mainHandler.post {
            destroyRecognizerInternal()
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
            isTtsReady = false
        }
    }

    private fun mapSpeechError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
        SpeechRecognizer.ERROR_CLIENT -> "Speech capture stopped."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is required to listen."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Network speech error. Download offline speech pack or check connection."
        SpeechRecognizer.ERROR_NO_MATCH ->
            "No matching speech heard. Try speaking clearly."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Speech engine is busy. Please wait a moment."
        SpeechRecognizer.ERROR_SERVER ->
            "Speech recognition server error."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Listening timed out before speech was detected."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Selected spoken language is not supported by this device's speech engine."
        else -> "Speech recognition could not complete (code $error)."
    }
}
