package com.example.data.dictionary

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Compact, zero-GC, offline CC-CEDICT dictionary store (~121,863 Simplified Chinese entries).
 *
 * Data is stored as one flat UTF-8 ByteArray sorted strictly by unsigned UTF-8 key bytes,
 * indexed by a single IntArray of line-start offsets:
 *  - ~8 MB total RAM
 *  - O(log N) (~17 comparisons) exact lookup
 *  - Zero-allocation byte-level scan for Hanzi, tone-stripped Pinyin, and English search
 *
 * Attribution: CC-CEDICT (CC BY-SA 4.0) — https://www.mdbg.net/chinese/dictionary?page=cc-cedict
 */
internal object CcCedictStore {

    private const val TAG = "CcCedictStore"
    private const val ASSET_FILE = "cc_cedict.tsv.gz"
    private const val TAB_BYTE: Byte = 0x09
    private const val LF_BYTE: Byte = 0x0A

    @Volatile
    private var loaded: Boolean = false

    @Volatile
    private var loading: Boolean = false

    private val lock = Any()

    // Flat sorted TSV payload: hanzi\tpinyin\tdefinition\n
    private var data: ByteArray = ByteArray(0)
    private var lineStarts: IntArray = IntArray(0)
    private var lineEnds: IntArray = IntArray(0)
    private var keyEnds: IntArray = IntArray(0)

    val size: Int
        get() = if (loaded) lineStarts.size else 0

    val isLoaded: Boolean
        get() = loaded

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

    /**
     * Loads directly from any gzipped InputStream (useful for unit tests without Context).
     */
    internal fun loadFromGzipStream(rawStream: InputStream): Boolean {
        if (loaded) return true
        synchronized(lock) {
            if (loaded) return true
            val bytes = GZIPInputStream(rawStream, 32 * 1024).use { gz ->
                val out = ByteArrayOutputStream(8 * 1024 * 1024)
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val read = gz.read(buf)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }

            var count = 0
            var pos = 0
            val n = bytes.size
            while (pos < n) {
                var nl = pos
                while (nl < n && bytes[nl] != LF_BYTE) nl++
                if (nl > pos) count++
                pos = nl + 1
            }

            val starts = IntArray(count)
            val ends = IntArray(count)
            val kEnds = IntArray(count)

            var idx = 0
            pos = 0
            while (pos < n && idx < count) {
                var nl = pos
                while (nl < n && bytes[nl] != LF_BYTE) nl++
                if (nl > pos) {
                    var tab = pos
                    while (tab < nl && bytes[tab] != TAB_BYTE) tab++
                    if (tab < nl) {
                        starts[idx] = pos
                        kEnds[idx] = tab
                        ends[idx] = nl
                        idx++
                    }
                }
                pos = nl + 1
            }

            data = bytes
            lineStarts = if (idx == count) starts else starts.copyOf(idx)
            keyEnds = if (idx == count) kEnds else kEnds.copyOf(idx)
            lineEnds = if (idx == count) ends else ends.copyOf(idx)
            loaded = true
            return true
        }
    }

    fun contains(hanzi: String): Boolean {
        if (!loaded || hanzi.isEmpty()) return false
        return binarySearchKey(hanzi.toByteArray(Charsets.UTF_8)) >= 0
    }

    fun lookup(hanzi: String, hskLevel: Int = 0): DictionaryEntry? {
        if (!loaded || hanzi.isEmpty()) return null
        val idx = binarySearchKey(hanzi.toByteArray(Charsets.UTF_8))
        if (idx < 0) return null
        return parseLine(idx, hskLevel)
    }

    /**
     * Zero-allocation byte-level scan across all 121k+ CC-CEDICT entries for Hanzi,
     * Pinyin (tone-marked or tone-stripped), or English definitions.
     * Allocates Strings ONLY for matching entries.
     */
    fun search(
        query: String,
        limit: Int = 80,
        hskLookup: (String) -> Int
    ): List<DictionaryEntry> {
        if (!loaded || query.isBlank()) return emptyList()
        val rawBytes = data
        val starts = lineStarts
        val kEnds = keyEnds
        val ends = lineEnds
        val count = starts.size

        val trimmed = query.trim().lowercase()
        val plainQuery = PinyinUtils.stripTones(trimmed)
        val isCjkQuery = trimmed.any { PinyinUtils.isCjkChar(it) }
        val queryUtf8 = if (isCjkQuery) trimmed.toByteArray(Charsets.UTF_8) else null
        val defQueryAscii = if (!isCjkQuery) trimmed.toByteArray(Charsets.UTF_8) else null
        val plainPinyinBytes = if (!isCjkQuery && plainQuery.isNotEmpty()) plainQuery.toByteArray(Charsets.US_ASCII) else null

        val b0 = ArrayList<DictionaryEntry>(4)   // exact hanzi
        val b1 = ArrayList<DictionaryEntry>(16)  // exact plain pinyin
        val b2 = ArrayList<DictionaryEntry>(32)  // hanzi starts with
        val b3 = ArrayList<DictionaryEntry>(32)  // pinyin starts with
        val b4 = ArrayList<DictionaryEntry>(32)  // definition starts with
        val b5 = ArrayList<DictionaryEntry>(48)  // contains match

        // Reusable scratch buffer for tone-stripped pinyin bytes of one line (zero heap churn)
        val pyScratch = ByteArray(128)

        for (i in 0 until count) {
            val s = starts[i]
            val ke = kEnds[i]
            val e = ends[i]

            if (queryUtf8 != null) {
                val keyLen = ke - s
                if (keyLen < queryUtf8.size) continue
                val exact = keyLen == queryUtf8.size && bytesMatchAt(rawBytes, s, queryUtf8)
                val prefix = !exact && bytesMatchAt(rawBytes, s, queryUtf8)
                val contains = !exact && !prefix && b5.size < limit && bytesContains(rawBytes, s, ke, queryUtf8)
                if (!exact && !prefix && !contains) continue
                val entry = parseLine(i, 0) ?: continue
                val enriched = entry.copy(hskLevel = hskLookup(entry.hanzi))
                when {
                    exact -> b0.add(enriched)
                    prefix && b2.size < limit -> b2.add(enriched)
                    contains && b5.size < limit -> b5.add(enriched)
                }
                if (b0.size >= 1 && b2.size >= limit) break
                continue
            }

            // ASCII / Pinyin / English query — zero String allocation unless matched
            val defTab = indexOfByte(rawBytes, ke + 1, e, TAB_BYTE)
            if (defTab < 0) continue

            var bucket = -1

            // 1. Check tone-stripped pinyin bytes first (exact -> prefix -> contains)
            if (plainPinyinBytes != null) {
                val pyLen = foldPinyinToPlainAscii(rawBytes, ke + 1, defTab, pyScratch)
                if (pyLen >= plainPinyinBytes.size) {
                    if (pyLen == plainPinyinBytes.size && bytesMatchAt(pyScratch, 0, plainPinyinBytes)) {
                        bucket = 1
                    } else if (b3.size < limit && bytesMatchAt(pyScratch, 0, plainPinyinBytes)) {
                        bucket = 3
                    } else if (b5.size < limit && bytesContains(pyScratch, 0, pyLen, plainPinyinBytes)) {
                        bucket = 5
                    }
                }
            }

            // 2. Check English definition bytes case-insensitively
            if (bucket != 1 && defQueryAscii != null && defQueryAscii.isNotEmpty()) {
                val defStart = defTab + 1
                if (asciiStartsWithIgnoreCase(rawBytes, defStart, e, defQueryAscii)) {
                    if (bucket < 0 || bucket > 4) bucket = 4
                } else if (bucket < 0 && b5.size < limit && asciiContainsIgnoreCase(rawBytes, defStart, e, defQueryAscii)) {
                    bucket = 5
                }
            }

            if (bucket < 0) continue
            if (bucket == 5 && b5.size >= limit) continue
            if (bucket == 4 && b4.size >= limit) continue
            if (bucket == 3 && b3.size >= limit) continue

            val entry = parseLine(i, 0) ?: continue
            val enriched = entry.copy(hskLevel = hskLookup(entry.hanzi))
            when (bucket) {
                1 -> b1.add(enriched)
                3 -> b3.add(enriched)
                4 -> b4.add(enriched)
                5 -> b5.add(enriched)
            }
            if (b1.size >= limit && b3.size >= limit) break
        }

        val out = ArrayList<DictionaryEntry>(limit)
        fun addSorted(list: List<DictionaryEntry>) {
            if (out.size >= limit) return
            val sorted = list.sortedWith(
                compareBy<DictionaryEntry> { if (it.hskLevel == 0) 99 else it.hskLevel }
                    .thenBy { it.hanzi.length }
            )
            for (item in sorted) {
                out.add(item)
                if (out.size >= limit) return
            }
        }
        addSorted(b0)
        addSorted(b1)
        addSorted(b2)
        addSorted(b3)
        addSorted(b4)
        addSorted(b5)
        return out
    }

    /**
     * Folds a UTF-8 tone-marked pinyin byte slice into lowercase tone-stripped ASCII
     * without spaces (e.g. "lǜ chá" -> "lvcha") directly into [dest].
     */
    private fun foldPinyinToPlainAscii(buf: ByteArray, start: Int, end: Int, dest: ByteArray): Int {
        var i = start
        var out = 0
        val cap = dest.size
        while (i < end && out < cap) {
            val b0 = buf[i].toInt() and 0xFF
            if (b0 < 0x80) {
                if (b0 != 0x20) { // skip space
                    dest[out++] = if (b0 in 0x41..0x5A) (b0 + 32).toByte() else b0.toByte()
                }
                i++
            } else if ((b0 and 0xE0) == 0xC0 && i + 1 < end) {
                val b1 = buf[i + 1].toInt() and 0xFF
                val cp = ((b0 and 0x1F) shl 6) or (b1 and 0x3F)
                val mapped: Byte = when (cp) {
                    0x0101, 0x00E1, 0x01CE, 0x00E0, 0x0100, 0x00C1, 0x01CD, 0x00C0 -> 'a'.code.toByte()
                    0x0113, 0x00E9, 0x011B, 0x00E8, 0x0112, 0x00C9, 0x011A, 0x00C8 -> 'e'.code.toByte()
                    0x012B, 0x00ED, 0x01D0, 0x00EC, 0x012A, 0x00CD, 0x01CF, 0x00CC -> 'i'.code.toByte()
                    0x014D, 0x00F3, 0x01D2, 0x00F2, 0x014C, 0x00D3, 0x01D1, 0x00D2 -> 'o'.code.toByte()
                    0x016B, 0x00FA, 0x01D4, 0x00F9, 0x016A, 0x00DA, 0x01D3, 0x00D9 -> 'u'.code.toByte()
                    0x01D6, 0x01D8, 0x01DA, 0x01DC, 0x00FC, 0x01D5, 0x01D7, 0x01D9, 0x01DB, 0x00DC -> 'v'.code.toByte()
                    else -> 0
                }
                if (mapped != 0.toByte()) dest[out++] = mapped
                i += 2
            } else if ((b0 and 0xF0) == 0xE0) {
                i += 3
            } else {
                i += 4
            }
        }
        return out
    }

    private fun asciiStartsWithIgnoreCase(buf: ByteArray, start: Int, end: Int, lowerNeedle: ByteArray): Boolean {
        val len = lowerNeedle.size
        if (end - start < len) return false
        for (k in 0 until len) {
            var b = buf[start + k].toInt() and 0xFF
            if (b in 0x41..0x5A) b += 32
            if (b != (lowerNeedle[k].toInt() and 0xFF)) return false
        }
        return true
    }

    private fun asciiContainsIgnoreCase(buf: ByteArray, start: Int, end: Int, lowerNeedle: ByteArray): Boolean {
        val len = lowerNeedle.size
        if (len == 0) return true
        val limit = end - len
        if (limit < start) return false
        val first = lowerNeedle[0].toInt() and 0xFF
        var i = start
        while (i <= limit) {
            var b = buf[i].toInt() and 0xFF
            if (b in 0x41..0x5A) b += 32
            if (b == first && asciiStartsWithIgnoreCase(buf, i, end, lowerNeedle)) {
                return true
            }
            i++
        }
        return false
    }

    private fun parseLine(idx: Int, hskLevel: Int): DictionaryEntry? {
        val raw = data
        val s = lineStarts[idx]
        val ke = keyEnds[idx]
        val e = lineEnds[idx]
        val defTab = indexOfByte(raw, ke + 1, e, TAB_BYTE)
        if (defTab < 0) return null
        val hanzi = String(raw, s, ke - s, Charsets.UTF_8)
        val pinyin = String(raw, ke + 1, defTab - (ke + 1), Charsets.UTF_8)
        val definition = String(raw, defTab + 1, e - (defTab + 1), Charsets.UTF_8)
        return DictionaryEntry(hanzi, pinyin, definition, hskLevel)
    }

    private fun binarySearchKey(key: ByteArray): Int {
        val raw = data
        val starts = lineStarts
        val kEnds = keyEnds
        var lo = 0
        var hi = starts.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cmp = compareUnsigned(raw, starts[mid], kEnds[mid], key)
            when {
                cmp < 0 -> lo = mid + 1
                cmp > 0 -> hi = mid - 1
                else -> return mid
            }
        }
        return -1
    }

    private fun compareUnsigned(buf: ByteArray, start: Int, end: Int, key: ByteArray): Int {
        val aLen = end - start
        val bLen = key.size
        val minLen = minOf(aLen, bLen)
        for (i in 0 until minLen) {
            val a = buf[start + i].toInt() and 0xFF
            val b = key[i].toInt() and 0xFF
            if (a != b) return a - b
        }
        return aLen - bLen
    }

    private fun indexOfByte(buf: ByteArray, start: Int, end: Int, target: Byte): Int {
        for (i in start until end) {
            if (buf[i] == target) return i
        }
        return -1
    }

    private fun bytesMatchAt(buf: ByteArray, offset: Int, pattern: ByteArray): Boolean {
        for (i in pattern.indices) {
            if (buf[offset + i] != pattern[i]) return false
        }
        return true
    }

    private fun bytesContains(buf: ByteArray, start: Int, end: Int, pattern: ByteArray): Boolean {
        val limit = end - pattern.size
        var i = start
        while (i <= limit) {
            if (bytesMatchAt(buf, i, pattern)) return true
            i++
        }
        return false
    }
}
