package com.hanzhi.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer
import java.util.Locale

@Immutable
data class SystemVoiceInfo(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
    val qualityScore: Int
)

data class RawVoiceDescriptor(
    val name: String,
    val language: String,
    val country: String,
    val localeTag: String,
    val isNetworkRequired: Boolean,
    val quality: Int,
    val features: Set<String>
)

/**
 * Pure, testable filter & deduplicator for Android TTS voices.
 */
object TtsVoiceFilter {
    private const val NOT_INSTALLED_FEATURE = "notInstalled"

    fun canonicalSpeakerKey(name: String, country: String): String {
        val lower = name.trim().lowercase(Locale.ROOT)
        val withoutTier = lower
            .removeSuffix("-local")
            .removeSuffix("-network")
            .removeSuffix("_local")
            .removeSuffix("_network")
        val normalizedLang = when {
            withoutTier.startsWith("cmn-") -> "zh-" + withoutTier.removePrefix("cmn-")
            withoutTier.startsWith("cmn_") -> "zh-" + withoutTier.removePrefix("cmn_")
            withoutTier.startsWith("zh_") -> "zh-" + withoutTier.removePrefix("zh_")
            else -> withoutTier
        }.replace('_', '-')
        return if (normalizedLang.isBlank()) {
            "zh-${country.lowercase(Locale.ROOT)}"
        } else {
            normalizedLang
        }
    }

    private fun isGenericLanguageAlias(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return lower.endsWith("-language") || lower.endsWith("_language") ||
            lower == "zh-cn" || lower == "cmn-cn" || lower == "zh-tw" || lower == "cmn-tw"
    }

    fun filterAndDeduplicate(rawVoices: List<RawVoiceDescriptor>): List<SystemVoiceInfo> {
        val installedMandarin = rawVoices.filter { v ->
            val lang = v.language.lowercase(Locale.ROOT)
            val country = v.country.uppercase(Locale.ROOT)
            val isMandarinLang = lang == "zh" || lang == "cmn"
            val isNotCantonese = country != "HK"
            val isInstalled = v.features.none { feat ->
                feat.equals(NOT_INSTALLED_FEATURE, ignoreCase = true) ||
                    feat.contains("notinstalled", ignoreCase = true)
            }
            isMandarinLang && isNotCantonese && isInstalled
        }

        if (installedMandarin.isEmpty()) return emptyList()

        val countriesWithNamedVoices = installedMandarin
            .filterNot { isGenericLanguageAlias(it.name) }
            .map { it.country.uppercase(Locale.ROOT) }
            .toSet()

        val concreteVoices = installedMandarin.filter { v ->
            !isGenericLanguageAlias(v.name) || v.country.uppercase(Locale.ROOT) !in countriesWithNamedVoices
        }

        val bestPerSpeaker = concreteVoices
            .groupBy { canonicalSpeakerKey(it.name, it.country) }
            .values
            .map { group ->
                group.sortedWith(
                    compareByDescending<RawVoiceDescriptor> { !it.isNetworkRequired }
                        .thenByDescending { it.quality }
                        .thenBy { it.name.length }
                        .thenBy { it.name }
                ).first()
            }
            .sortedWith(
                compareByDescending<RawVoiceDescriptor> { !it.isNetworkRequired }
                    .thenByDescending { v ->
                        when (v.country.uppercase(Locale.ROOT)) {
                            "CN" -> 3
                            "SG" -> 2
                            "TW" -> 1
                            else -> 0
                        }
                    }
                    .thenByDescending { it.quality }
                    .thenBy { it.name }
            )

        val regionCounts = HashMap<String, Int>()
        return bestPerSpeaker.map { voice ->
            val region = when (voice.country.uppercase(Locale.ROOT)) {
                "CN" -> "Mainland"
                "TW" -> "Taiwan"
                "SG" -> "Singapore"
                else -> "Mandarin"
            }
            val ordinal = (regionCounts[region] ?: 0) + 1
            regionCounts[region] = ordinal
            val suffix = if (voice.isNetworkRequired) " · Network" else ""
            SystemVoiceInfo(
                name = voice.name,
                displayLabel = "$region $ordinal$suffix",
                localeTag = voice.localeTag,
                isOffline = !voice.isNetworkRequired,
                qualityScore = voice.quality
            )
        }
    }
}

/**
 * Resolves isolated single-character Mandarin entries—including polyphones (多音字),
 * rare CC-CEDICT characters, and all 214 Kangxi radicals—to unambiguous monophonic
 * Simplified Chinese characters matching the intended pinyin syllable and tone before
 * passing to Android TextToSpeech.
 *
 * Substituting a verified monophonic character from [MandarinSyllableTtsTable] works
 * reliably across every offline Android TTS engine (unlike SSML `<phoneme>` tags, which
 * many OEM engines ignore or read aloud literally).
 */
object TtsPronunciationResolver {

    const val ISOLATED_CHAR_MAX_SPEECH_RATE: Float = 0.85f

    fun primarySyllable(pinyin: String?): String = MandarinSyllableTtsTable.canonicalKey(pinyin)

    fun resolveForTts(text: String, pinyin: String?): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        // Convert Unicode Kangxi Radicals (U+2F00..U+2FD5) to standard CJK ideographs for TTS engines
        val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFKC)
        if (normalized.codePointCount(0, normalized.length) != 1) {
            return normalized
        }
        val effectivePinyin = pinyin?.trim()?.takeIf { it.isNotEmpty() }
            ?: com.hanzhi.data.dictionary.ChineseDictionary.lookup(normalized)?.pinyin
        return MandarinSyllableTtsTable.monophoneFor(effectivePinyin) ?: normalized
    }

    /**
     * Isolated single Mandarin characters benefit from a slightly gentler speech rate cap so
     * offline TTS engines do not clip dipping 3rd-tone vowel contours (e.g. 狗 gǒu), while
     * multi-character words and full sentences keep the user's configured reading speed.
     */
    fun effectiveSpeechRate(spokenText: String, userRate: Float): Float {
        val trimmed = spokenText.trim()
        val isSingleChar = trimmed.isNotEmpty() && trimmed.codePointCount(0, trimmed.length) == 1
        return if (isSingleChar) minOf(userRate, ISOLATED_CHAR_MAX_SPEECH_RATE) else userRate
    }
}

@Immutable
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
    @Volatile
    private var tts: TextToSpeech? = null
    @Volatile
    private var initStarted: Boolean = false
    @Volatile
    private var pendingSpeakText: String? = null
    @Volatile
    private var pendingSpeakPinyin: String? = null

    private var sentencesQueue: List<String> = emptyList()
    private var currentQueueIndex: Int = -1
    private var isSequenceMode: Boolean = false
    private var desiredSystemVoiceName: String = ""
    private var speechPitch: Float = 1.0f

    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()

    private val _availableSystemVoices = MutableStateFlow<List<SystemVoiceInfo>>(emptyList())
    val availableSystemVoices: StateFlow<List<SystemVoiceInfo>> = _availableSystemVoices.asStateFlow()

    @Synchronized
    fun ensureInitialized() {
        if (initStarted) return
        initStarted = true
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                configureChineseLocaleAndVoices()
                val queued = pendingSpeakText
                val queuedPinyin = pendingSpeakPinyin
                pendingSpeakText = null
                pendingSpeakPinyin = null
                if (!queued.isNullOrBlank()) {
                    speakWord(queued, queuedPinyin)
                }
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
        ensureInitialized()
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

        val voiceByName = allVoices.associateBy { it.name }
        val descriptors = allVoices.map { voice ->
            val featuresSet = try {
                voice.features?.toSet().orEmpty()
            } catch (_: Throwable) {
                emptySet()
            }
            RawVoiceDescriptor(
                name = voice.name,
                language = voice.locale?.language.orEmpty(),
                country = voice.locale?.country.orEmpty(),
                localeTag = voice.locale?.toLanguageTag().orEmpty(),
                isNetworkRequired = voice.isNetworkConnectionRequired,
                quality = voice.quality,
                features = featuresSet
            )
        }

        val distinctVoices = TtsVoiceFilter.filterAndDeduplicate(descriptors)
        _availableSystemVoices.value = distinctVoices

        val preferredInfo = if (desiredSystemVoiceName.isNotBlank()) {
            distinctVoices.firstOrNull { it.name == desiredSystemVoiceName }
                ?: distinctVoices.firstOrNull()
        } else {
            distinctVoices.firstOrNull()
        }
        val preferredVoice = preferredInfo?.let { voiceByName[it.name] }
        if (preferredVoice != null) {
            try {
                engine.setVoice(preferredVoice)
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

    fun speakWord(text: String, pinyin: String? = null) {
        if (text.isBlank()) return
        ensureInitialized()
        isSequenceMode = false
        val engine = tts
        if (engine == null || !_state.value.isReady) {
            pendingSpeakText = text
            pendingSpeakPinyin = pinyin
            return
        }
        val spokenText = TtsPronunciationResolver.resolveForTts(text, pinyin)
        val effectiveRate = TtsPronunciationResolver.effectiveSpeechRate(spokenText, _state.value.speechRate)
        engine.setSpeechRate(effectiveRate)
        engine.setPitch(speechPitch)
        engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, "word_${System.currentTimeMillis()}")
    }

    fun startReadingSentences(sentences: List<String>, startIndex: Int = 0) {
        if (sentences.isEmpty()) return
        ensureInitialized()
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
        initStarted = false
    }
}
