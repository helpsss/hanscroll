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
 * Resolves isolated single-character Mandarin polyphones (多音字) to unambiguous monophonic
 * homophones matching the intended pinyin tone before passing to Android TextToSpeech.
 *
 * Android's Mandarin TTS engines default isolated polyphones (such as 还 -> huán instead of hái)
 * to their classical/citation verb reading when there is no surrounding sentence context, and many
 * OEM TTS engines read raw SSML tags aloud. Substituting a verified monophonic homophone for
 * single-character playback works reliably across every offline Android TTS engine.
 */
object TtsPronunciationResolver {

    private val singleCharHomophones: Map<Pair<String, String>, String> = mapOf(
        // 还 / 還
        ("还" to "hái") to "孩",
        ("还" to "huán") to "环",
        ("還" to "hái") to "孩",
        ("還" to "huán") to "环",
        // 只 / 隻
        ("只" to "zhǐ") to "纸",
        ("只" to "zhī") to "知",
        ("隻" to "zhī") to "知",
        // 行
        ("行" to "xíng") to "型",
        ("行" to "háng") to "航",
        // 长 / 長
        ("长" to "cháng") to "常",
        ("长" to "zhǎng") to "掌",
        ("長" to "cháng") to "常",
        ("長" to "zhǎng") to "掌",
        // 乐 / 樂
        ("乐" to "yuè") to "月",
        ("樂" to "yuè") to "月",
        // 重
        ("重" to "zhòng") to "众",
        ("重" to "chóng") to "虫",
        // 为 / 為
        ("为" to "wèi") to "位",
        ("为" to "wéi") to "维",
        ("為" to "wèi") to "位",
        ("為" to "wéi") to "维",
        // 都
        ("都" to "dōu") to "兜",
        ("都" to "dū") to "督",
        // 好 / 少 / 发 / 会 / 分 / 看 / 觉 / 难 / 干 / 空 / 当 / 应
        ("好" to "hào") to "浩",
        ("少" to "shào") to "绍",
        ("发" to "fà") to "珐",
        ("会" to "huì") to "惠",
        ("会" to "kuài") to "快",
        ("會" to "huì") to "惠",
        ("會" to "kuài") to "快",
        ("分" to "fēn") to "芬",
        ("分" to "fèn") to "份",
        ("看" to "kān") to "刊",
        ("觉" to "jué") to "决",
        ("觉" to "jiào") to "叫",
        ("覺" to "jué") to "决",
        ("覺" to "jiào") to "叫",
        ("难" to "nán") to "男",
        ("難" to "nán") to "男",
        ("干" to "gān") to "肝",
        ("干" to "gàn") to "赣",
        ("空" to "kòng") to "控",
        ("当" to "dàng") to "档",
        ("當" to "dàng") to "档",
        ("应" to "yīng") to "英",
        ("应" to "yìng") to "硬",
        ("應" to "yīng") to "英",
        ("應" to "yìng") to "硬",
        // 数 / 相 / 量 / 便 / 传 / 转 / 倒 / 结 / 朝 / 调 / 参 / 落 / 省 / 角
        ("数" to "shù") to "树",
        ("数" to "shǔ") to "鼠",
        ("數" to "shù") to "树",
        ("數" to "shǔ") to "鼠",
        ("相" to "xiāng") to "香",
        ("相" to "xiàng") to "象",
        ("量" to "liàng") to "亮",
        ("量" to "liáng") to "良",
        ("便" to "biàn") to "变",
        ("便" to "pián") to "骈",
        ("传" to "chuán") to "船",
        ("传" to "zhuàn") to "撰",
        ("傳" to "chuán") to "船",
        ("傳" to "zhuàn") to "撰",
        ("转" to "zhuàn") to "撰",
        ("轉" to "zhuàn") to "撰",
        ("倒" to "dǎo") to "岛",
        ("倒" to "dào") to "到",
        ("结" to "jié") to "节",
        ("结" to "jiē") to "阶",
        ("結" to "jié") to "节",
        ("結" to "jiē") to "阶",
        ("朝" to "cháo") to "潮",
        ("朝" to "zhāo") to "招",
        ("调" to "diào") to "吊",
        ("调" to "tiáo") to "条",
        ("調" to "diào") to "吊",
        ("調" to "tiáo") to "条",
        ("参" to "cān") to "餐",
        ("参" to "shēn") to "申",
        ("參" to "cān") to "餐",
        ("參" to "shēn") to "申",
        ("落" to "luò") to "洛",
        ("落" to "là") to "辣",
        ("省" to "xǐng") to "醒",
        ("角" to "jiǎo") to "脚",
        ("角" to "jué") to "决",
        // 曾 / 单 / 给 / 将 / 称 / 藏 / 种 / 背 / 教 / 假 / 间 / 兴 / 要 / 中 / 和 / 没 / 得 / 地 / 着
        ("曾" to "céng") to "层",
        ("曾" to "zēng") to "增",
        ("单" to "dān") to "丹",
        ("单" to "shàn") to "善",
        ("單" to "dān") to "丹",
        ("單" to "shàn") to "善",
        ("给" to "jǐ") to "己",
        ("給" to "jǐ") to "己",
        ("将" to "jiāng") to "江",
        ("将" to "jiàng") to "酱",
        ("將" to "jiāng") to "江",
        ("將" to "jiàng") to "酱",
        ("称" to "chēng") to "撑",
        ("称" to "chèn") to "衬",
        ("稱" to "chēng") to "撑",
        ("稱" to "chèn") to "衬",
        ("藏" to "zàng") to "葬",
        ("种" to "zhǒng") to "肿",
        ("种" to "zhòng") to "众",
        ("種" to "zhǒng") to "肿",
        ("種" to "zhòng") to "众",
        ("背" to "bèi") to "备",
        ("背" to "bēi") to "杯",
        ("教" to "jiāo") to "交",
        ("教" to "jiào") to "叫",
        ("假" to "jiǎ") to "甲",
        ("假" to "jià") to "价",
        ("间" to "jiān") to "坚",
        ("间" to "jiàn") to "剑",
        ("兴" to "xīng") to "星",
        ("兴" to "xìng") to "幸",
        ("興" to "xīng") to "星",
        ("興" to "xìng") to "幸",
        ("要" to "yào") to "药",
        ("要" to "yāo") to "腰",
        ("中" to "zhōng") to "忠",
        ("中" to "zhòng") to "众",
        ("和" to "hé") to "河",
        ("和" to "hè") to "贺",
        ("和" to "huó") to "活",
        ("没" to "méi") to "梅",
        ("没" to "mò") to "默",
        ("沒" to "méi") to "梅",
        ("沒" to "mò") to "默",
        ("得" to "dé") to "德",
        ("地" to "dì") to "弟",
        ("着" to "zhuó") to "卓",
        ("着" to "zhāo") to "招",
        // 处 / 差 / 弹 / 率 / 系 / 累 / 血 / 露 / 薄 / 降 / 强 / 曲 / 宁 / 舍 / 禁 / 供 / 奔 / 载 / 划 / 切 / 更 / 盛 / 蒙 / 散 / 丧 / 吐
        ("处" to "chù") to "触",
        ("处" to "chǔ") to "楚",
        ("處" to "chù") to "触",
        ("處" to "chǔ") to "楚",
        ("差" to "chà") to "岔",
        ("差" to "chā") to "叉",
        ("差" to "chāi") to "拆",
        ("弹" to "tán") to "谈",
        ("弹" to "dàn") to "淡",
        ("彈" to "tán") to "谈",
        ("彈" to "dàn") to "淡",
        ("率" to "lǜ") to "律",
        ("率" to "shuài") to "帅",
        ("系" to "xì") to "细",
        ("系" to "jì") to "记",
        ("係" to "xì") to "细",
        ("累" to "lèi") to "泪",
        ("累" to "lěi") to "垒",
        ("血" to "xiě") to "写",
        ("露" to "lù") to "路",
        ("露" to "lòu") to "漏",
        ("薄" to "báo") to "雹",
        ("薄" to "bó") to "博",
        ("降" to "jiàng") to "酱",
        ("降" to "xiáng") to "祥",
        ("强" to "qiáng") to "墙",
        ("强" to "qiǎng") to "抢",
        ("强" to "jiàng") to "酱",
        ("強" to "qiáng") to "墙",
        ("強" to "qiǎng") to "抢",
        ("曲" to "qū") to "区",
        ("曲" to "qǔ") to "取",
        ("宁" to "níng") to "凝",
        ("宁" to "nìng") to "佞",
        ("舍" to "shè") to "社",
        ("禁" to "jìn") to "进",
        ("禁" to "jīn") to "今",
        ("供" to "gōng") to "工",
        ("供" to "gòng") to "共",
        ("奔" to "bèn") to "笨",
        ("载" to "zài") to "在",
        ("载" to "zǎi") to "宰",
        ("划" to "huá") to "华",
        ("划" to "huà") to "画",
        ("劃" to "huá") to "华",
        ("劃" to "huà") to "画",
        ("切" to "qiè") to "窃",
        ("更" to "gēng") to "耕",
        ("盛" to "shèng") to "圣",
        ("盛" to "chéng") to "城",
        ("蒙" to "méng") to "盟",
        ("蒙" to "měng") to "猛",
        ("散" to "sǎn") to "伞",
        ("丧" to "sāng") to "桑",
        ("吐" to "tǔ") to "土",
        ("吐" to "tù") to "兔"
    )

    private val syllableDelimiterRegex = Regex("""[/,;|\s()\[\]·]+""")

    fun primarySyllable(pinyin: String?): String {
        val raw = pinyin?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return raw.split(syllableDelimiterRegex)
            .firstOrNull { it.isNotBlank() }
            ?.lowercase(Locale.ROOT)
            .orEmpty()
    }

    fun resolveForTts(text: String, pinyin: String?): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        // Convert Unicode Kangxi Radicals (U+2F00..U+2FD5) to standard CJK ideographs for TTS engines
        val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFKC)
        if (normalized.codePointCount(0, normalized.length) != 1) {
            return normalized
        }
        val syllable = primarySyllable(pinyin)
        if (syllable.isEmpty()) return normalized
        return singleCharHomophones[normalized to syllable] ?: normalized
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
        engine.setSpeechRate(_state.value.speechRate)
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
