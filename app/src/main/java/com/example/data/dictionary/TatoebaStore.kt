package com.example.data.dictionary

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream

/**
 * Offline open-source example sentence store backed by `assets/tatoeba_zh.dat` (~1.3 MB gzipped):
 *  - 10,896 direct HSK 3.0 syllabus examples (CC BY 4.0, with verified tone-marked pinyin & English)
 *  - 22,505 clean Simplified Chinese Tatoeba Mandarin–English pairs (CC BY 2.0 FR)
 *
 * Uses a fast character-bucket inverted index on Tatoeba sentences so lookups for any of the
 * 121,000+ CC-CEDICT headwords return genuine native sentences in < 1 ms without scanning all rows.
 */
internal object TatoebaStore {

    private const val TAG = "TatoebaStore"
    private const val ASSET_FILE = "tatoeba_zh.dat"

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var loading: Boolean = false

    private val lock = Any()

    // Direct HSK 3.0 exact-word examples: hanzi -> ExampleSentence
    private var directMap: HashMap<String, ExampleSentence> = HashMap()

    // Tatoeba Mandarin-English pairs
    private var tatZh: Array<String> = emptyArray()
    private var tatEn: Array<String> = emptyArray()

    // Inverted index: CJK char -> compact IntArray of sentence indices in tatZh/tatEn
    private var charIndex: HashMap<Char, IntArray> = HashMap()

    val isLoaded: Boolean get() = loaded
    val directCount: Int get() = if (loaded) directMap.size else 0
    val tatoebaCount: Int get() = if (loaded) tatZh.size else 0

    fun ensureLoaded(context: Context): Boolean {
        if (loaded) return true
        synchronized(lock) {
            if (loaded) return true
            if (loading) return false
            loading = true
            return try {
                context.assets.open(ASSET_FILE).use { stream ->
                    loadFromGzipStream(stream)
                }
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to load $ASSET_FILE", t)
                false
            } finally {
                loading = false
            }
        }
    }

    internal fun loadFromGzipStream(rawStream: InputStream): Boolean {
        if (loaded) return true
        synchronized(lock) {
            if (loaded) return true
            val hskMap = HashMap<String, ExampleSentence>(12000)
            val zhList = ArrayList<String>(24000)
            val enList = ArrayList<String>(24000)

            BufferedReader(InputStreamReader(GZIPInputStream(rawStream, 32 * 1024), Charsets.UTF_8)).use { br ->
                while (true) {
                    val line = br.readLine() ?: break
                    if (line.length < 4) continue
                    val tag = line[0]
                    if (tag == 'H' && line[1] == '\t') {
                        val t1 = line.indexOf('\t', 2)
                        val t2 = if (t1 > 0) line.indexOf('\t', t1 + 1) else -1
                        val t3 = if (t2 > 0) line.indexOf('\t', t2 + 1) else -1
                        if (t1 > 2 && t2 > t1 && t3 > t2) {
                            val hanzi = line.substring(2, t1)
                            val zh = line.substring(t1 + 1, t2)
                            val py = line.substring(t2 + 1, t3)
                            val en = line.substring(t3 + 1)
                            if (zh.isNotEmpty() && en.isNotEmpty()) {
                                hskMap[hanzi] = ExampleSentence(
                                    chinese = zh,
                                    pinyin = py,
                                    english = en,
                                    sourceLabel = "HSK 3.0"
                                )
                            }
                        }
                    } else if (tag == 'T' && line[1] == '\t') {
                        val t1 = line.indexOf('\t', 2)
                        if (t1 > 2) {
                            val zh = line.substring(2, t1)
                            val en = line.substring(t1 + 1)
                            if (zh.isNotEmpty() && en.isNotEmpty()) {
                                zhList.add(zh)
                                enList.add(en)
                            }
                        }
                    }
                }
            }

            // Build compact inverted index by unique CJK char in each Tatoeba sentence
            val counts = HashMap<Char, Int>(4096)
            val seen = HashSet<Char>(32)
            for (i in zhList.indices) {
                seen.clear()
                val s = zhList[i]
                for (k in s.indices) {
                    val c = s[k]
                    if (PinyinUtils.isCjkChar(c) && seen.add(c)) {
                        counts[c] = (counts[c] ?: 0) + 1
                    }
                }
            }
            val indexMap = HashMap<Char, IntArray>(counts.size * 2)
            val writePos = HashMap<Char, Int>(counts.size * 2)
            for ((ch, cnt) in counts) {
                indexMap[ch] = IntArray(cnt)
                writePos[ch] = 0
            }
            for (i in zhList.indices) {
                seen.clear()
                val s = zhList[i]
                for (k in s.indices) {
                    val c = s[k]
                    if (PinyinUtils.isCjkChar(c) && seen.add(c)) {
                        val arr = indexMap[c] ?: continue
                        val pos = writePos[c] ?: 0
                        if (pos < arr.size) {
                            arr[pos] = i
                            writePos[c] = pos + 1
                        }
                    }
                }
            }

            directMap = hskMap
            tatZh = zhList.toTypedArray()
            tatEn = enList.toTypedArray()
            charIndex = indexMap
            loaded = true
            return true
        }
    }

    fun directExampleFor(hanzi: String): ExampleSentence? {
        if (!loaded || hanzi.isEmpty()) return null
        return directMap[hanzi]
    }

    /**
     * Finds up to [maxResults] genuine Simplified Chinese Tatoeba Mandarin–English pairs
     * containing [hanzi]. Uses the rarest CJK character in [hanzi] to narrow the inverted-index
     * candidate list for sub-millisecond lookup.
     */
    fun searchTatoeba(
        hanzi: String,
        maxResults: Int = 3,
        excludeChinese: Set<String> = emptySet()
    ): List<ExampleSentence> {
        if (!loaded || hanzi.isEmpty() || tatZh.isEmpty()) return emptyList()

        // Pick the rarest CJK character in `hanzi` from our inverted index
        var rarestBucket: IntArray? = null
        for (i in hanzi.indices) {
            val ch = hanzi[i]
            if (!PinyinUtils.isCjkChar(ch)) continue
            val bucket = charIndex[ch] ?: return emptyList()
            if (rarestBucket == null || bucket.size < rarestBucket.size) {
                rarestBucket = bucket
            }
        }
        val candidates = rarestBucket ?: return emptyList()

        val results = ArrayList<ExampleSentence>(maxResults)
        val zhArr = tatZh
        val enArr = tatEn
        for (idx in candidates) {
            val zh = zhArr[idx]
            if (zh.contains(hanzi) && !excludeChinese.contains(zh)) {
                results.add(
                    ExampleSentence(
                        chinese = zh,
                        pinyin = "", // filled lazily by caller only for the top returned results
                        english = enArr[idx],
                        sourceLabel = "Tatoeba"
                    )
                )
                if (results.size >= maxResults) break
            }
        }
        return results
    }
}
