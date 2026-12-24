package com.example.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.data.local.TtsBackendMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    val activeBackendLabel: String = "System TTS",
    val statusMessage: String? = null
)

class ChineseTtsManager(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val packManager = NeuralTtsPackManager(appContext)
    private val neuralEngine = SherpaOnnxTtsEngine()

    private var tts: TextToSpeech? = null
    private var sentencesQueue: List<String> = emptyList()
    private var currentQueueIndex: Int = -1
    private var isSequenceMode: Boolean = false
    private var neuralPlaybackJob: Job? = null

    private var desiredBackendMode: TtsBackendMode = TtsBackendMode.SYSTEM
    private var desiredSystemVoiceName: String = ""
    private var desiredNeuralPackId: String = "xiao_ya_int8"
    private var speechPitch: Float = 1.0f

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _availableSystemVoices = MutableStateFlow<List<SystemVoiceInfo>>(emptyList())
    val availableSystemVoices: StateFlow<List<SystemVoiceInfo>> = _availableSystemVoices.asStateFlow()

    val neuralPackStates: StateFlow<Map<String, PackDownloadState>> = packManager.packStates
    val neuralPacks: List<NeuralVoicePack> = packManager.availablePacks

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureChineseLocaleAndVoices()
            } else {
                _state.value = _state.value.copy(
                    isReady = false,
                    isChineseAvailable = false,
                    statusMessage = "System speech engine unavailable. Download an On-Device Neural voice in Settings."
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
                        speakCurrentSentenceSystem()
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

        _state.value = _state.value.copy(
            isReady = true,
            isChineseAvailable = chosen || _availableSystemVoices.value.isNotEmpty(),
            statusMessage = buildStatusMessage(chosen || _availableSystemVoices.value.isNotEmpty()),
            activeBackendLabel = resolveActiveBackendLabel()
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
                        val country = voice.locale?.country?.uppercase(Locale.ROOT).orEmpty()
                        when (country) {
                            "CN" -> 3
                            "SG" -> 2
                            "TW" -> 1
                            else -> 0
                        }
                    }
                    .thenBy { it.name }
            )

        val infos = mandarinVoices.mapIndexed { idx, voice ->
            val region = when (voice.locale?.country?.uppercase(Locale.ROOT)) {
                "CN" -> "Mainland"
                "TW" -> "Taiwan"
                "HK" -> "Hong Kong"
                "SG" -> "Singapore"
                else -> "Mandarin"
            }
            val tier = if (!voice.isNetworkConnectionRequired) "Offline" else "Network"
            val quality = when {
                voice.quality >= Voice.QUALITY_HIGH -> "HD"
                voice.quality >= Voice.QUALITY_NORMAL -> "Std"
                else -> "Lite"
            }
            val shortTag = voice.name
                .substringAfterLast('-')
                .substringAfterLast('_')
                .takeIf { it.length in 2..10 && it != "local" && it != "network" }
                ?.uppercase(Locale.ROOT)
                ?: "#${idx + 1}"

            SystemVoiceInfo(
                name = voice.name,
                displayLabel = "$region $shortTag · $tier $quality",
                localeTag = voice.locale?.toLanguageTag().orEmpty(),
                isOffline = !voice.isNetworkConnectionRequired,
                qualityScore = voice.quality
            )
        }
        _availableSystemVoices.value = infos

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

    fun applySettings(
        speechRate: Float,
        pitch: Float,
        backendMode: TtsBackendMode,
        systemVoiceName: String,
        neuralPackId: String
    ) {
        val clampedRate = speechRate.coerceIn(0.55f, 1.8f)
        val clampedPitch = pitch.coerceIn(0.7f, 1.3f)
        val voiceChanged = desiredSystemVoiceName != systemVoiceName
        desiredBackendMode = backendMode
        desiredSystemVoiceName = systemVoiceName
        desiredNeuralPackId = neuralPackId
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
            pitch = clampedPitch,
            activeBackendLabel = resolveActiveBackendLabel(),
            statusMessage = buildStatusMessage(_state.value.isChineseAvailable)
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

    fun downloadNeuralPack(packId: String, onInstalled: (() -> Unit)? = null) {
        packManager.startDownload(packId) {
            _state.value = _state.value.copy(
                activeBackendLabel = resolveActiveBackendLabel(),
                statusMessage = buildStatusMessage(_state.value.isChineseAvailable)
            )
            onInstalled?.invoke()
        }
    }

    fun cancelNeuralPackDownload(packId: String) {
        packManager.cancelDownload(packId)
    }

    fun deleteNeuralPack(packId: String) {
        neuralEngine.unloadIfMatches(packId)
        packManager.deletePack(packId)
        _state.value = _state.value.copy(
            activeBackendLabel = resolveActiveBackendLabel(),
            statusMessage = buildStatusMessage(_state.value.isChineseAvailable)
        )
    }

    private fun resolveActiveNeuralPack(): NeuralVoicePack? {
        if (desiredBackendMode != TtsBackendMode.NEURAL_ONNX) return null
        return packManager.getInstalledPackOrNull(desiredNeuralPackId)
    }

    private fun resolveActiveBackendLabel(): String {
        val neural = resolveActiveNeuralPack()
        return if (neural != null) {
            "Neural · ${neural.displayName}"
        } else {
            val selectedSys = _availableSystemVoices.value.firstOrNull { it.name == desiredSystemVoiceName }
                ?: _availableSystemVoices.value.firstOrNull()
            if (selectedSys != null) "System · ${selectedSys.displayLabel}" else "System TTS"
        }
    }

    private fun buildStatusMessage(systemChineseAvailable: Boolean): String? {
        if (desiredBackendMode == TtsBackendMode.NEURAL_ONNX) {
            val pack = packManager.getInstalledPackOrNull(desiredNeuralPackId)
            return if (pack != null) {
                null
            } else {
                "Neural voice pack not downloaded yet — using System TTS fallback."
            }
        }
        return if (systemChineseAvailable) {
            null
        } else {
            "Install a Mandarin voice in Settings or download an On-Device Neural voice."
        }
    }

    fun speakWord(text: String) {
        if (text.isBlank()) return
        stopInternal(resetIndex = false)

        val neuralPack = resolveActiveNeuralPack()
        if (neuralPack != null) {
            val rate = _state.value.speechRate
            val packDir = packManager.packDirectory(neuralPack.id)
            neuralPlaybackJob = scope.launch {
                neuralEngine.speakBlocking(neuralPack, packDir, text, rate)
            }
            return
        }

        val engine = tts ?: return
        if (!_state.value.isReady) return
        engine.setSpeechRate(_state.value.speechRate)
        engine.setPitch(speechPitch)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word_${System.currentTimeMillis()}")
    }

    fun startReadingSentences(sentences: List<String>, startIndex: Int = 0) {
        if (sentences.isEmpty()) return
        stopInternal(resetIndex = false)

        sentencesQueue = sentences
        currentQueueIndex = startIndex.coerceIn(0, sentences.lastIndex)
        isSequenceMode = true

        val neuralPack = resolveActiveNeuralPack()
        if (neuralPack != null) {
            val packDir = packManager.packDirectory(neuralPack.id)
            neuralPlaybackJob = scope.launch {
                var idx = currentQueueIndex
                while (isActive && isSequenceMode && idx in sentencesQueue.indices) {
                    currentQueueIndex = idx
                    _state.value = _state.value.copy(
                        isPlaying = true,
                        activeSentenceIndex = idx,
                        activeBackendLabel = "Neural · ${neuralPack.displayName}"
                    )
                    val completed = neuralEngine.speakBlocking(
                        pack = neuralPack,
                        packDir = packDir,
                        text = sentencesQueue[idx],
                        speed = _state.value.speechRate
                    )
                    if (!completed || !isSequenceMode) break
                    idx++
                }
                if (isSequenceMode) {
                    isSequenceMode = false
                    _state.value = _state.value.copy(isPlaying = false, activeSentenceIndex = -1)
                }
            }
            return
        }

        val engine = tts ?: return
        if (!_state.value.isReady) return
        speakCurrentSentenceSystem()
    }

    fun pause() {
        stopInternal(resetIndex = false)
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun stop() {
        stopInternal(resetIndex = true)
    }

    fun stepSentence(delta: Int, sentences: List<String>) {
        if (sentences.isEmpty()) return
        val base = if (_state.value.activeSentenceIndex >= 0) _state.value.activeSentenceIndex else 0
        val target = (base + delta).coerceIn(0, sentences.lastIndex)
        startReadingSentences(sentences, target)
    }

    private fun stopInternal(resetIndex: Boolean) {
        isSequenceMode = false
        neuralPlaybackJob?.cancel()
        neuralPlaybackJob = null
        neuralEngine.stopCurrentPlayback()
        tts?.stop()
        _state.value = _state.value.copy(
            isPlaying = false,
            activeSentenceIndex = if (resetIndex) -1 else _state.value.activeSentenceIndex
        )
    }

    private fun speakCurrentSentenceSystem() {
        val engine = tts ?: return
        val idx = currentQueueIndex
        if (idx !in sentencesQueue.indices) return
        val sentence = sentencesQueue[idx]
        engine.setSpeechRate(_state.value.speechRate)
        engine.setPitch(speechPitch)
        _state.value = _state.value.copy(
            isPlaying = true,
            activeSentenceIndex = idx,
            activeBackendLabel = resolveActiveBackendLabel()
        )
        engine.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "sent_$idx")
    }

    fun shutdown() {
        stopInternal(resetIndex = true)
        neuralEngine.release()
        tts?.shutdown()
        tts = null
    }
}
