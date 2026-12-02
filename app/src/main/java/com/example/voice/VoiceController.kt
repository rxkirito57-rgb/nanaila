package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.model.LanguageUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

sealed interface VoiceInputState {
    data object Idle : VoiceInputState
    data class Listening(
        val partialText: String = "",
        val rmsLevel: Float = 0f,
        val localeTag: String = "bn-BD"
    ) : VoiceInputState
    data class Error(val message: String) : VoiceInputState
}

data class VoiceOutputState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val speakingMessageId: String? = null,
    val bengaliVoiceAvailable: Boolean = true,
    val lastNotice: String? = null
)

class VoiceController(context: Context) {
    private val appContext = context.applicationContext

    private val _inputState = MutableStateFlow<VoiceInputState>(VoiceInputState.Idle)
    val inputState: StateFlow<VoiceInputState> = _inputState.asStateFlow()

    private val _outputState = MutableStateFlow(VoiceOutputState())
    val outputState: StateFlow<VoiceOutputState> = _outputState.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var isReleased = false
    private var activeFinalUtteranceId: String? = null
    private var onFinalTranscription: ((String) -> Unit)? = null

    init {
        initTts()
    }

    private fun initTts() {
        try {
            var createdEngine: TextToSpeech? = null
            createdEngine = TextToSpeech(appContext) { status ->
                if (isReleased) return@TextToSpeech
                val engine = createdEngine ?: tts
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    isTtsReady = true
                    val bnBd = engine.isLanguageAvailable(LOCALE_BN_BD)
                    val bnIn = engine.isLanguageAvailable(LOCALE_BN_IN)
                    val hasBengali = bnBd >= TextToSpeech.LANG_AVAILABLE || bnIn >= TextToSpeech.LANG_AVAILABLE
                    engine.setSpeechRate(1.0f)
                    engine.setPitch(1.02f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            val currentMessageId = _outputState.value.speakingMessageId
                            if (utteranceId == null || currentMessageId == null || utteranceId.startsWith(currentMessageId)) {
                                _outputState.value = _outputState.value.copy(isSpeaking = true)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            if (utteranceId == null || utteranceId == activeFinalUtteranceId) {
                                activeFinalUtteranceId = null
                                _outputState.value = _outputState.value.copy(
                                    isSpeaking = false,
                                    speakingMessageId = null
                                )
                            }
                        }

                        private fun clearSpeakingIfMatches(utteranceId: String?) {
                            if (utteranceId == null || utteranceId == activeFinalUtteranceId ||
                                _outputState.value.speakingMessageId?.let { utteranceId.startsWith(it) } == true
                            ) {
                                activeFinalUtteranceId = null
                                _outputState.value = _outputState.value.copy(
                                    isSpeaking = false,
                                    speakingMessageId = null
                                )
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            clearSpeakingIfMatches(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            clearSpeakingIfMatches(utteranceId)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            if (!interrupted && (utteranceId == null || utteranceId == activeFinalUtteranceId)) {
                                activeFinalUtteranceId = null
                                _outputState.value = _outputState.value.copy(
                                    isSpeaking = false,
                                    speakingMessageId = null
                                )
                            }
                        }
                    })
                    _outputState.value = _outputState.value.copy(
                        isReady = true,
                        bengaliVoiceAvailable = hasBengali
                    )
                } else {
                    runCatching { Log.w(TAG, "TextToSpeech init failed with status $status") }
                    _outputState.value = _outputState.value.copy(isReady = false)
                }
            }
            tts = createdEngine
        } catch (e: Exception) {
            runCatching { Log.e(TAG, "Error initializing TTS", e) }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(localeTag: String, onResult: (String) -> Unit) {
        if (!isSpeechRecognitionAvailable()) {
            _inputState.value = VoiceInputState.Error(
                "Speech recognition service is not available on this device."
            )
            return
        }

        stopSpeaking()
        onFinalTranscription = onResult

        try {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _inputState.value = VoiceInputState.Listening(
                        partialText = "",
                        rmsLevel = 0.2f,
                        localeTag = localeTag
                    )
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    val current = _inputState.value
                    if (current is VoiceInputState.Listening) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                        _inputState.value = current.copy(rmsLevel = normalized)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try speaking again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic to try again."
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Network error during voice recognition."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "Microphone permission is required for voice input."
                        else -> "Voice recognition unavailable right now."
                    }
                    _inputState.value = VoiceInputState.Error(message)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val transcript = matches?.firstOrNull()?.trim().orEmpty()
                    _inputState.value = VoiceInputState.Idle
                    if (transcript.isNotEmpty()) {
                        onFinalTranscription?.invoke(transcript)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    val current = _inputState.value
                    if (current is VoiceInputState.Listening && partial.isNotBlank()) {
                        _inputState.value = current.copy(partialText = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            _inputState.value = VoiceInputState.Listening(localeTag = localeTag)
            recognizer.startListening(intent)
        } catch (e: Exception) {
            runCatching { Log.e(TAG, "Failed to start SpeechRecognizer", e) }
            _inputState.value = VoiceInputState.Error(
                e.localizedMessage ?: "Unable to start microphone."
            )
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _inputState.value = VoiceInputState.Idle
    }

    fun cancelListening() {
        onFinalTranscription = null
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        _inputState.value = VoiceInputState.Idle
    }

    fun clearInputError() {
        if (_inputState.value is VoiceInputState.Error) {
            _inputState.value = VoiceInputState.Idle
        }
    }

    fun speak(messageId: String, rawText: String) {
        val engine = tts
        if (!isTtsReady || engine == null) {
            _outputState.value = _outputState.value.copy(
                lastNotice = "Voice synthesizer is still initializing."
            )
            return
        }

        val cleanText = sanitizeForSpeech(rawText)
        if (cleanText.isBlank()) return

        val isBengali = LanguageUtils.containsBengali(cleanText)
        val targetLocale = if (isBengali) {
            when {
                engine.isLanguageAvailable(LOCALE_BN_BD) >= TextToSpeech.LANG_AVAILABLE -> LOCALE_BN_BD
                engine.isLanguageAvailable(LOCALE_BN_IN) >= TextToSpeech.LANG_AVAILABLE -> LOCALE_BN_IN
                else -> null
            }
        } else {
            when {
                engine.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE -> Locale.US
                engine.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE -> Locale.ENGLISH
                else -> Locale.getDefault()
            }
        }

        if (isBengali && targetLocale == null) {
            _outputState.value = _outputState.value.copy(
                lastNotice = "Bengali TTS voice data is not installed on this device.",
                isSpeaking = false,
                speakingMessageId = null
            )
            return
        }

        val langStatus = engine.setLanguage(targetLocale ?: Locale.US)
        if (langStatus == TextToSpeech.LANG_MISSING_DATA || langStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
            _outputState.value = _outputState.value.copy(
                lastNotice = if (isBengali) {
                    "Bengali TTS voice data is not installed on this device."
                } else {
                    "Voice language is not supported on this device."
                },
                isSpeaking = false,
                speakingMessageId = null
            )
            return
        }

        val baseId = messageId.ifBlank { UUID.randomUUID().toString() }
        val chunks = chunkSpeechText(cleanText)
        val finalUtteranceId = if (chunks.size == 1) baseId else "${baseId}_${chunks.lastIndex}"
        activeFinalUtteranceId = finalUtteranceId
        _outputState.value = _outputState.value.copy(
            isSpeaking = true,
            speakingMessageId = baseId,
            lastNotice = null
        )

        chunks.forEachIndexed { index, chunk ->
            val utteranceId = if (chunks.size == 1) baseId else "${baseId}_$index"
            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val status = engine.speak(chunk, queueMode, null, utteranceId)
            if (status == TextToSpeech.ERROR) {
                activeFinalUtteranceId = null
                _outputState.value = _outputState.value.copy(
                    isSpeaking = false,
                    speakingMessageId = null,
                    lastNotice = "Unable to play voice response on this device."
                )
                return
            }
        }
    }

    fun stopSpeaking() {
        activeFinalUtteranceId = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _outputState.value = _outputState.value.copy(
            isSpeaking = false,
            speakingMessageId = null
        )
    }

    fun dismissNotice() {
        _outputState.value = _outputState.value.copy(lastNotice = null)
    }

    fun release() {
        isReleased = true
        activeFinalUtteranceId = null
        onFinalTranscription = null
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
        } catch (_: Exception) {
        }
    }

    internal companion object {
        private const val TAG = "VoiceController"
        private const val MAX_TTS_CHUNK_CHARS = 3500
        private val LOCALE_BN_BD: Locale = Locale.forLanguageTag("bn-BD")
        private val LOCALE_BN_IN: Locale = Locale.forLanguageTag("bn-IN")

        fun sanitizeForSpeech(text: String): String =
            text.replace(Regex("```[\\s\\S]*?```"), " code block omitted ")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
                .replace(Regex("[*_`#>~]"), "")
                .replace(Regex("\\s+"), " ")
                .trim()

        fun chunkSpeechText(text: String, maxChars: Int = MAX_TTS_CHUNK_CHARS): List<String> {
            if (text.length <= maxChars) return listOf(text)
            val result = mutableListOf<String>()
            var start = 0
            while (start < text.length) {
                val end = (start + maxChars).coerceAtMost(text.length)
                if (end == text.length) {
                    result.add(text.substring(start).trim())
                    break
                }
                val searchFrom = (end - 1).coerceAtLeast(start)
                val breakIndex = maxOf(
                    text.lastIndexOf('।', searchFrom),
                    text.lastIndexOf('.', searchFrom),
                    text.lastIndexOf('?', searchFrom),
                    text.lastIndexOf('!', searchFrom),
                    text.lastIndexOf(' ', searchFrom)
                )
                val splitAt = if (breakIndex >= start) breakIndex + 1 else end
                val segment = text.substring(start, splitAt).trim()
                if (segment.isNotEmpty()) {
                    result.add(segment)
                }
                start = splitAt
            }
            return result.ifEmpty { listOf(text) }
        }
    }
}
