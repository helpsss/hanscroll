package com.hanzhi.data.dictionary

import android.util.Log
import com.hankcs.hanlp.HanLP
import com.hankcs.hanlp.corpus.io.IIOAdapter
import com.hankcs.hanlp.seg.Segment
import com.hankcs.hanlp.seg.common.Term
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

data class HanLpToken(
    val word: String,
    val nature: String
) {
    val isPersonName: Boolean
        get() = nature == "nr" || nature == "nr1" || nature == "nr2" ||
            nature == "nrj" || nature == "nrf"

    val isPlaceName: Boolean
        get() = nature.startsWith("ns")

    val isOrgName: Boolean
        get() = nature.startsWith("nt")
}

/**
 * Thread-safe wrapper around HanLP Portable 1.8.5 (Apache 2.0) for bigram Viterbi
 * segmentation, HMM NER, ICTCLAS POS tagging, and Aho-Corasick Pinyin disambiguation.
 */
internal object HanLpEngine {

    private const val TAG = "HanLpEngine"

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var available: Boolean = false

    private val lock = Any()

    @Volatile
    private var segmenter: Segment? = null

    fun isAvailable(): Boolean = available

    fun ensureInitialized(): Boolean {
        if (initialized) return available
        synchronized(lock) {
            if (initialized) return available
            try {
                val defaultLoader = HanLpEngine::class.java.classLoader
                HanLP.Config.IOAdapter = object : IIOAdapter {
                    override fun open(path: String): InputStream {
                        val normalized = path.removePrefix("/")
                        val stream = defaultLoader?.getResourceAsStream(normalized)
                            ?: HanLpEngine::class.java.getResourceAsStream("/$normalized")
                            ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(normalized)
                        if (stream != null) return stream
                        if (normalized.startsWith("data/dictionary/custom/") && normalized.endsWith(".txt")) {
                            return ByteArrayInputStream(ByteArray(0))
                        }
                        throw IOException("HanLP resource not found: $path")
                    }

                    override fun create(path: String): OutputStream {
                        return object : OutputStream() {
                            override fun write(b: Int) {}
                            override fun write(b: ByteArray, off: Int, len: Int) {}
                        }
                    }
                }

                val seg = HanLP.newSegment()
                    .enableNameRecognize(true)
                    .enableTranslatedNameRecognize(true)
                    .enableJapaneseNameRecognize(true)
                    .enablePlaceRecognize(false)
                    .enableOrganizationRecognize(false)
                    .enableCustomDictionary(false)
                    .enableOffset(false)
                    .enablePartOfSpeechTagging(true)

                seg.seg("林凡看着天空。")
                segmenter = seg
                available = true
            } catch (t: Throwable) {
                Log.w(TAG, "HanLP unavailable; falling back to local BMM segmenter", t)
                segmenter = null
                available = false
            } finally {
                initialized = true
            }
            return available
        }
    }

    private val trailingNonNameParticles = setOf(
        '和', '与', '跟', '及', '或', '而', '但', '却', '说', '问', '笑', '道',
        '的', '了', '着', '过', '吗', '呢', '吧', '啊', '呀', '在', '是', '有',
        '没', '不', '也', '都', '就', '又', '还', '把', '被', '让', '给', '从',
        '向', '对', '到', '去', '来', '中', '里', '外', '上', '下', '前', '后'
    )

    private val foreignNameTailChars = setOf(
        '丽', '娜', '莉', '妮', '娅', '莎', '琳', '丝', '薇', '雅', '尔', '斯',
        '克', '恩', '蒂', '德', '拉', '兰', '诺', '卡', '玛', '菲', '特', '森',
        '顿', '洛', '雷', '蒙', '萨', '塔', '托', '瓦', '韦', '希', '伊', '弗'
    )

    private val foreignTranslitMarkers = setOf(
        '黛', '莱', '恩', '奥', '克', '玛', '莎', '娜', '莉', '薇', '蒂', '菲',
        '阿', '艾', '伊', '亚', '特', '森', '尔', '斯', '德', '弗', '洛', '诺',
        '卡', '拉', '尼', '萨', '瑟', '塔', '瓦', '韦', '沃', '锡', '悉', '姆'
    )

    fun segment(text: String): List<HanLpToken>? {
        if (text.isEmpty()) return emptyList()
        if (!ensureInitialized()) return null
        val seg = segmenter ?: return null
        return try {
            val terms: List<Term> = seg.seg(text)
            val cleaned = ArrayList<HanLpToken>(terms.size)
            var i = 0
            while (i < terms.size) {
                val cur = terms[i]
                val word = cur.word
                val nature = cur.nature?.toString().orEmpty()

                if (nature == "nr" && word.length in 3..4 && word.last() in trailingNonNameParticles) {
                    cleaned.add(HanLpToken(word.dropLast(1), "nr"))
                    cleaned.add(HanLpToken(word.takeLast(1), "c"))
                    i++
                    continue
                }

                val isForeignOrTranslit = nature == "nrf" ||
                    (nature == "nr" && word.any { it in foreignTranslitMarkers })
                if (isForeignOrTranslit && word.length in 2..4 && i + 1 < terms.size) {
                    val next = terms[i + 1]
                    val nextNat = next.nature?.toString().orEmpty()
                    if (next.word.length == 1 &&
                        next.word[0] in foreignNameTailChars &&
                        next.word[0] !in trailingNonNameParticles &&
                        (nextNat.startsWith("n") || nextNat.startsWith("a") || nextNat == "b" || nextNat == "g" || nextNat == "j" || nextNat == "x")
                    ) {
                        cleaned.add(HanLpToken(word + next.word, "nrf"))
                        i += 2
                        continue
                    }
                }

                cleaned.add(HanLpToken(word, nature))
                i++
            }
            cleaned
        } catch (t: Throwable) {
            Log.w(TAG, "HanLP seg() failed", t)
            null
        }
    }

    fun pinyinFor(hanzi: String): String? {
        if (hanzi.isEmpty() || !ensureInitialized()) return null
        return try {
            val list = HanLP.convertToPinyinList(hanzi)
            if (list.isEmpty()) return null
            list.joinToString(" ") { p ->
                val mark = p.pinyinWithToneMark
                if (mark.isNullOrBlank() || mark == "none") "" else mark
            }.trim().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    fun pinyinPerChar(text: String): List<String>? {
        if (text.isEmpty() || !ensureInitialized()) return null
        return try {
            val list = HanLP.convertToPinyinList(text)
            if (list.size != text.length) return null
            List(list.size) { idx ->
                val p = list[idx]
                val mark = p.pinyinWithToneMark
                if (mark.isNullOrBlank() || mark == "none") "" else mark
            }
        } catch (_: Throwable) {
            null
        }
    }

    private val singleCharPinyinCache = ConcurrentHashMap<String, String>()

    fun defaultSingleCharPinyin(hanzi: String): String? {
        if (hanzi.length != 1 || !ensureInitialized()) return null
        return singleCharPinyinCache.computeIfAbsent(hanzi) {
            pinyinFor(it).orEmpty()
        }.takeIf { it.isNotEmpty() }
    }

    fun primaryNature(word: String): String? {
        if (word.isEmpty() || !ensureInitialized()) return null
        return try {
            val attr = com.hankcs.hanlp.dictionary.CoreDictionary.get(word) ?: return null
            val natures = attr.nature ?: return null
            val freqs = attr.frequency ?: return null
            if (natures.isEmpty()) return null
            var bestIdx = 0
            var bestFreq = if (freqs.isNotEmpty()) freqs[0] else 0
            for (i in 1 until minOf(natures.size, freqs.size)) {
                if (freqs[i] > bestFreq) {
                    bestFreq = freqs[i]
                    bestIdx = i
                }
            }
            natures[bestIdx]?.toString()
        } catch (_: Throwable) {
            null
        }
    }
}
