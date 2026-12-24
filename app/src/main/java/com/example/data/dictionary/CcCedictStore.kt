package com.example.data.dictionary

import android.content.Context
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/**
 * Compact, zero-GC, offline CC-CEDICT dictionary store (~121,800 Simplified Chinese entries).
 *
 * Data is stored as one flat UTF-8 ByteArray sorted strictly by unsigned UTF-8 key bytes,
 * indexed by a single IntArray of line-start offsets:
 *  - ~8 MB total RAM (vs. 45+ MB for 121k HashMap entries)
 *  - O(log N) (~17 comparisons) exact lookup
 *  - Instant sequential scan for Hanzi / Pinyin / English search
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

            // Count lines first so arrays are allocated at exact size (zero resizing churn)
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
     * Scans the flat CC-CEDICT store for matching Hanzi, Pinyin (tone-marked or plain),
     * or English definitions. Allocates DictionaryEntry objects only for retained matches.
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

        // Keep ranked buckets without sorting 121k entries
        val b0 = ArrayList<DictionaryEntry>(4)   // exact hanzi
        val b1 = ArrayList<DictionaryEntry>(8)   // exact plain pinyin
        val b2 = ArrayList<DictionaryEntry>(24)  // hanzi starts with
        val b3 = ArrayList<DictionaryEntry>(24)  // pinyin starts with
        val b4 = ArrayList<DictionaryEntry>(24)  // definition starts with
        val b5 = ArrayList<DictionaryEntry>(32)  // contains match

        fun totalFound() = b0.size + b1.size + b2.size + b3.size + b4.size

        for (i in 0 until count) {
            val s = starts[i]
            val ke = kEnds[i]
            val e = ends[i]

            if (queryUtf8 != null) {
                val keyLen = ke - s
                if (keyLen < queryUtf8.size) continue
                val exact = keyLen == queryUtf8.size && bytesMatchAt(rawBytes, s, queryUtf8)
                val prefix = !exact && bytesMatchAt(rawBytes, s, queryUtf8)
                val contains = !exact && !prefix && bytesContains(rawBytes, s, ke, queryUtf8)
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

            // ASCII / Pinyin / English query: fast ASCII check on def + pinyin region first
            val defTab = indexOfByte(rawBytes, ke + 1, e, TAB_BYTE)
            if (defTab < 0) continue

            val pyRaw = String(rawBytes, ke + 1, defTab - (ke + 1), Charsets.UTF_8)
            val pyLower = pyRaw.lowercase()
            val pyPlain = PinyinUtils.stripTones(pyLower)
            val defRaw = String(rawBytes, defTab + 1, e - (defTab + 1), Charsets.UTF_8)
            val defLower = defRaw.lowercase()

            val bucket = when {
                plainQuery.isNotEmpty() && pyPlain == plainQuery -> 1
                plainQuery.isNotEmpty() && pyPlain.startsWith(plainQuery) -> 3
                defLower.startsWith(trimmed) -> 4
                pyLower.contains(trimmed) ||
                    (plainQuery.isNotEmpty() && pyPlain.contains(plainQuery)) ||
                    defLower.contains(trimmed) -> 5
                else -> -1
            }
            if (bucket < 0) continue

            // Cap weaker buckets once strong buckets are well populated
            if (bucket == 5 && b5.size >= limit) continue
            if (bucket == 4 && b4.size >= limit) continue
            if (bucket == 3 && b3.size >= limit) continue

            val hanzi = String(rawBytes, s, ke - s, Charsets.UTF_8)
            val entry = DictionaryEntry(hanzi, pyRaw, defRaw, hskLookup(hanzi))
            when (bucket) {
                1 -> b1.add(entry)
                3 -> b3.add(entry)
                4 -> b4.add(entry)
                5 -> b5.add(entry)
            }
            if (totalFound() >= limit * 2 && b1.size >= 20) break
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
