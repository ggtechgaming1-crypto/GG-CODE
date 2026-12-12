package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val ttsEnabled: Boolean = true,
    val spokenText: String = "",
    val isFinalResult: Boolean = false,
    val errorMessage: String? = null
)

class VoiceManager(private val context: Context) {

    private val _voiceState = MutableStateFlow(VoiceUiState())
    val voiceState: StateFlow<VoiceUiState> = _voiceState.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var speechRecognizer: SpeechRecognizer? = null

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val hindiResult = tts?.setLanguage(Locale("hi", "IN"))
                if (hindiResult == TextToSpeech.LANG_MISSING_DATA || hindiResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.language = Locale.US
                }
                tts?.setSpeechRate(1.0f)
                tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                    }
                    override fun onError(utteranceId: String?) {
                        _voiceState.value = _voiceState.value.copy(isSpeaking = false)
                    }
                })
                isTtsReady = true
            }
        }
    }

    fun setTtsEnabled(enabled: Boolean) {
        _voiceState.value = _voiceState.value.copy(ttsEnabled = enabled)
        if (!enabled) {
            stopSpeaking()
        }
    }

    fun speak(text: String, force: Boolean = false) {
        if (!force && !_voiceState.value.ttsEnabled) return
        if (!isTtsReady || text.isBlank()) return

        val cleanText = text
            .replace(Regex("```[\\s\\S]*?```"), " Code block screen par dikhaya gaya hai. ")
            .replace(Regex("[*#_`~]"), "")
            .take(1500)

        _voiceState.value = _voiceState.value.copy(isSpeaking = true, errorMessage = null)
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, "gg_code_tts")
    }

    fun stopSpeaking() {
        tts?.stop()
        _voiceState.value = _voiceState.value.copy(isSpeaking = false)
    }

    fun startListening(languageTag: String = "hi-IN") {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceState.value = _voiceState.value.copy(
                errorMessage = "Device par Speech Recognition available nahi hai."
            )
            return
        }

        stopSpeaking()
        var sessionConsumed = false
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    sessionConsumed = false
                    _voiceState.value = _voiceState.value.copy(
                        isListening = true,
                        spokenText = "",
                        isFinalResult = false,
                        errorMessage = null
                    )
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (sessionConsumed) return
                    sessionConsumed = true
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording me dikkat aayi."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Aawaz saaf nahi thi, dobara bolein."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Koi aawaz sunai nahi di."
                        SpeechRecognizer.ERROR_NETWORK -> "Network me dikkat hai."
                        else -> "STT error code: $error"
                    }
                    _voiceState.value = _voiceState.value.copy(
                        isListening = false,
                        isFinalResult = false,
                        errorMessage = msg
                    )
                }

                override fun onResults(results: Bundle?) {
                    if (sessionConsumed) return
                    sessionConsumed = true
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val bestMatch = matches?.firstOrNull().orEmpty().trim()
                    _voiceState.value = _voiceState.value.copy(
                        isListening = false,
                        spokenText = bestMatch,
                        isFinalResult = bestMatch.isNotBlank(),
                        errorMessage = null
                    )
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (sessionConsumed) return
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull().orEmpty()
                    if (partial.isNotBlank()) {
                        _voiceState.value = _voiceState.value.copy(
                            spokenText = partial,
                            isFinalResult = false
                        )
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
        _voiceState.value = _voiceState.value.copy(isListening = false)
    }

    fun clearSpokenText() {
        _voiceState.value = _voiceState.value.copy(spokenText = "", isFinalResult = false)
    }

    fun release() {
        stopSpeaking()
        tts?.shutdown()
        tts = null
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
}
