package com.example.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TtsState(
    val isReady: Boolean = false,
    val isChineseAvailable: Boolean = false,
    val isPlaying: Boolean = false,
    val activeSentenceIndex: Int = -1,
    val speechRate: Float = 0.95f,
    val statusMessage: String? = null
)

class ChineseTtsManager(context: Context) {

    private var tts: TextToSpeech? = null
    private var sentencesQueue: List<String> = emptyList()
    private var currentQueueIndex: Int = -1
    private var isSequenceMode: Boolean = false

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    init {
        val appContext = context.applicationContext
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureChineseLocale()
            } else {
                _state.value = _state.value.copy(
                    isReady = false,
                    isChineseAvailable = false,
                    statusMessage = "Speech engine unavailable on this device."
                )
            }
        }
    }

    private fun configureChineseLocale() {
        val engine = tts ?: return
        val candidates = listOf(
            Locale.SIMPLIFIED_CHINESE,
            Locale.CHINA,
            Locale.CHINESE,
            Locale.TAIWAN
        )
        var chosen = false
        for (locale in candidates) {
            val result = engine.isLanguageAvailable(locale)
            if (result >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = locale
                chosen = true
                break
            }
        }
        engine.setSpeechRate(_state.value.speechRate)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (utteranceId?.startsWith("sent_") == true) {
                    val idx = utteranceId.removePrefix("sent_").toIntOrNull() ?: return
                    _state.value = _state.value.copy(isPlaying = true, activeSentenceIndex = idx)
                }
            }

            override fun onDone(utteranceId: String?) {
                if (isSequenceMode && utteranceId?.startsWith("sent_") == true) {
                    val next = currentQueueIndex + 1
                    if (next < sentencesQueue.size) {
                        currentQueueIndex = next
                        speakCurrentSentence()
                    } else {
                        isSequenceMode = false
                        _state.value = _state.value.copy(isPlaying = false, activeSentenceIndex = -1)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isSequenceMode = false
                _state.value = _state.value.copy(isPlaying = false)
            }
        })
        _state.value = _state.value.copy(
            isReady = true,
            isChineseAvailable = chosen,
            statusMessage = if (chosen) null else "Install a Mandarin voice in Android TTS settings for best playback."
        )
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 1.8f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
    }

    fun speakWord(text: String) {
        val engine = tts ?: return
        if (!_state.value.isReady || text.isBlank()) return
        isSequenceMode = false
        engine.stop()
        engine.setSpeechRate(_state.value.speechRate)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word_${System.currentTimeMillis()}")
    }

    fun startReadingSentences(sentences: List<String>, startIndex: Int = 0) {
        val engine = tts ?: return
        if (!_state.value.isReady || sentences.isEmpty()) return
        sentencesQueue = sentences
        currentQueueIndex = startIndex.coerceIn(0, sentences.lastIndex)
        isSequenceMode = true
        engine.stop()
        speakCurrentSentence()
    }

    fun pause() {
        isSequenceMode = false
        tts?.stop()
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun stop() {
        isSequenceMode = false
        tts?.stop()
        _state.value = _state.value.copy(isPlaying = false, activeSentenceIndex = -1)
    }

    fun stepSentence(delta: Int, sentences: List<String>) {
        if (sentences.isEmpty()) return
        val base = if (_state.value.activeSentenceIndex >= 0) _state.value.activeSentenceIndex else 0
        val target = (base + delta).coerceIn(0, sentences.lastIndex)
        startReadingSentences(sentences, target)
    }

    private fun speakCurrentSentence() {
        val engine = tts ?: return
        val idx = currentQueueIndex
        if (idx !in sentencesQueue.indices) return
        val sentence = sentencesQueue[idx]
        engine.setSpeechRate(_state.value.speechRate)
        _state.value = _state.value.copy(isPlaying = true, activeSentenceIndex = idx)
        engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "sent_$idx")
    }

    fun shutdown() {
        isSequenceMode = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
