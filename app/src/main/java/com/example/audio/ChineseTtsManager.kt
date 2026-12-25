package com.example.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class SystemVoiceInfo(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
    val qualityScore: Int
)

data class TtsState(
    val isReady: Boolean = false,
    val isChineseAvailable: Boolean = false,
    val isPlaying: Boolean = false,
    val activeSentenceIndex: Int = -1,
    val speechRate: Float = 0.95f,
    val pitch: Float = 1.0f,
    val statusMessage: String? = null
)

class ChineseTtsManager(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var sentencesQueue: List<String> = emptyList()
    private var currentQueueIndex: Int = -1
    private var isSequenceMode: Boolean = false
    private var desiredSystemVoiceName: String = ""
    private var speechPitch: Float = 1.0f

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _availableSystemVoices = MutableStateFlow<List<SystemVoiceInfo>>(emptyList())
    val availableSystemVoices: StateFlow<List<SystemVoiceInfo>> = _availableSystemVoices.asStateFlow()

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureChineseLocaleAndVoices()
            } else {
                _state.value = _state.value.copy(
                    isReady = false,
                    isChineseAvailable = false,
                    statusMessage = "Android speech engine unavailable on this device."
                )
            }
        }
    }

    private fun configureChineseLocaleAndVoices() {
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
        engine.setPitch(speechPitch)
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

        discoverAndApplySystemVoices(engine)

        val chineseOk = chosen || _availableSystemVoices.value.isNotEmpty()
        _state.value = _state.value.copy(
            isReady = true,
            isChineseAvailable = chineseOk,
            statusMessage = if (chineseOk) null else "Install a Mandarin voice in Android Text-to-Speech settings."
        )
    }

    fun refreshSystemVoices() {
        val engine = tts ?: return
        if (!_state.value.isReady) return
        discoverAndApplySystemVoices(engine)
    }

    private fun discoverAndApplySystemVoices(engine: TextToSpeech) {
        val allVoices: Set<Voice> = try {
            engine.voices.orEmpty()
        } catch (_: Throwable) {
            emptySet()
        }

        val mandarinVoices = allVoices
            .filter { voice ->
                val lang = voice.locale?.language?.lowercase(Locale.ROOT).orEmpty()
                lang == "zh" || lang == "cmn"
            }
            .sortedWith(
                compareByDescending<Voice> { !it.isNetworkConnectionRequired }
                    .thenByDescending { it.quality }
                    .thenByDescending { voice ->
                        when (voice.locale?.country?.uppercase(Locale.ROOT).orEmpty()) {
                            "CN" -> 3
                            "SG" -> 2
                            "TW" -> 1
                            else -> 0
                        }
                    }
                    .thenBy { it.name }
            )

        _availableSystemVoices.value = mandarinVoices.mapIndexed { idx, voice ->
            val region = when (voice.locale?.country?.uppercase(Locale.ROOT)) {
                "CN" -> "Mainland"
                "TW" -> "Taiwan"
                "HK" -> "Hong Kong"
                "SG" -> "Singapore"
                else -> "Mandarin"
            }
            val tier = if (!voice.isNetworkConnectionRequired) "Offline" else "Network"
            val shortTag = voice.name
                .substringAfterLast('-')
                .substringAfterLast('_')
                .takeIf { it.length in 2..10 && it != "local" && it != "network" }
                ?.uppercase(Locale.ROOT)
                ?: "#${idx + 1}"

            SystemVoiceInfo(
                name = voice.name,
                displayLabel = "$region $shortTag · $tier",
                localeTag = voice.locale?.toLanguageTag().orEmpty(),
                isOffline = !voice.isNetworkConnectionRequired,
                qualityScore = voice.quality
            )
        }

        val preferred = if (desiredSystemVoiceName.isNotBlank()) {
            mandarinVoices.firstOrNull { it.name == desiredSystemVoiceName }
        } else {
            mandarinVoices.firstOrNull()
        }
        if (preferred != null) {
            try {
                engine.voice = preferred
            } catch (_: Throwable) {
            }
        }
    }

    fun applySettings(speechRate: Float, pitch: Float, systemVoiceName: String) {
        val clampedRate = speechRate.coerceIn(0.55f, 1.8f)
        val clampedPitch = pitch.coerceIn(0.7f, 1.3f)
        val voiceChanged = desiredSystemVoiceName != systemVoiceName
        desiredSystemVoiceName = systemVoiceName
        speechPitch = clampedPitch

        tts?.let { engine ->
            engine.setSpeechRate(clampedRate)
            engine.setPitch(clampedPitch)
            if (voiceChanged && _state.value.isReady) {
                discoverAndApplySystemVoices(engine)
            }
        }

        _state.value = _state.value.copy(
            speechRate = clampedRate,
            pitch = clampedPitch
        )
    }

    fun setSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.55f, 1.8f)
        tts?.setSpeechRate(clamped)
        _state.value = _state.value.copy(speechRate = clamped)
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.7f, 1.3f)
        speechPitch = clamped
        tts?.setPitch(clamped)
        _state.value = _state.value.copy(pitch = clamped)
    }

    fun speakWord(text: String) {
        if (text.isBlank()) return
        isSequenceMode = false
        val engine = tts ?: return
        if (!_state.value.isReady) return
        engine.setSpeechRate(_state.value.speechRate)
        engine.setPitch(speechPitch)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word_${System.currentTimeMillis()}")
    }

    fun startReadingSentences(sentences: List<String>, startIndex: Int = 0) {
        if (sentences.isEmpty()) return
        val engine = tts ?: return
        if (!_state.value.isReady) return
        sentencesQueue = sentences
        currentQueueIndex = startIndex.coerceIn(0, sentences.lastIndex)
        isSequenceMode = true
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
        engine.setSpeechRate(_state.value.speechRate)
        engine.setPitch(speechPitch)
        _state.value = _state.value.copy(isPlaying = true, activeSentenceIndex = idx)
        engine.speak(sentencesQueue[idx], TextToSpeech.QUEUE_FLUSH, null, "sent_$idx")
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
