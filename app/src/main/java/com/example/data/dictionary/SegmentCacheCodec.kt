package com.example.data.dictionary

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Compact binary serialization for persisted story segmentation caches.
 * Stores token text, flags (isCjk / isDetectedName / contextualPinyin override), and sentence index,
 * while hydrating live [DictionaryEntry] references from in-memory [CcCedictStore] on load (~1-3 ms per chapter).
 * Preserves contextual polyphone readings losslessly across cache round-trips.
 */
data class CachedSegmentationPayload(
    val titleTokens: List<TextToken>?,
    val bookTitleTokens: List<TextToken>?,
    val paragraphTokens: List<List<TextToken>>,
    val sentences: List<String>
)

object SegmentCacheCodec {

    private const val MAGIC = 0x43545343 // "CTSC"
    private const val FORMAT_VERSION = 2

    private const val FLAG_IS_CJK = 1
    private const val FLAG_IS_DETECTED_NAME = 2
    private const val FLAG_HAS_CONTEXTUAL_PINYIN = 4

    fun encode(payload: CachedSegmentationPayload): ByteArray {
        val baos = ByteArrayOutputStream(8192)
        DataOutputStream(baos).use { out ->
            out.writeInt(MAGIC)
            out.writeByte(FORMAT_VERSION)

            writeNullableTokenList(out, payload.titleTokens)
            writeNullableTokenList(out, payload.bookTitleTokens)

            out.writeInt(payload.paragraphTokens.size)
            for (para in payload.paragraphTokens) {
                writeTokenList(out, para)
            }

            out.writeInt(payload.sentences.size)
            for (s in payload.sentences) {
                out.writeUTF(s)
            }
        }
        return baos.toByteArray()
    }

    fun decode(bytes: ByteArray): CachedSegmentationPayload? {
        if (bytes.size < 9) return null
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { inp ->
                val magic = inp.readInt()
                if (magic != MAGIC) return null
                val ver = inp.readByte().toInt()
                if (ver != FORMAT_VERSION) return null

                val titleTokens = readNullableTokenList(inp)
                val bookTitleTokens = readNullableTokenList(inp)

                val paraCount = inp.readInt()
                if (paraCount < 0 || paraCount > 50_000) return null
                val paragraphs = ArrayList<List<TextToken>>(paraCount)
                for (p in 0 until paraCount) {
                    paragraphs.add(readTokenList(inp))
                }

                val sentCount = inp.readInt()
                if (sentCount < 0 || sentCount > 100_000) return null
                val sentences = ArrayList<String>(sentCount)
                for (s in 0 until sentCount) {
                    sentences.add(inp.readUTF())
                }

                CachedSegmentationPayload(
                    titleTokens = titleTokens,
                    bookTitleTokens = bookTitleTokens,
                    paragraphTokens = paragraphs,
                    sentences = sentences
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun writeNullableTokenList(out: DataOutputStream, tokens: List<TextToken>?) {
        if (tokens == null) {
            out.writeInt(-1)
        } else {
            writeTokenList(out, tokens)
        }
    }

    private fun writeTokenList(out: DataOutputStream, tokens: List<TextToken>) {
        out.writeInt(tokens.size)
        for (tok in tokens) {
            out.writeUTF(tok.text)
            val basePinyin = if (tok.isCjk && !tok.isDetectedName && tok.entry != null) {
                ChineseDictionary.lookupBase(tok.text)?.pinyin
            } else {
                null
            }
            val contextualPinyin = tok.entry?.pinyin?.takeIf {
                basePinyin != null && it != basePinyin
            }
            var flags = 0
            if (tok.isCjk) flags = flags or FLAG_IS_CJK
            if (tok.isDetectedName) flags = flags or FLAG_IS_DETECTED_NAME
            if (contextualPinyin != null) flags = flags or FLAG_HAS_CONTEXTUAL_PINYIN
            out.writeByte(flags)
            out.writeInt(tok.sentenceIndex)
            if (contextualPinyin != null) {
                out.writeUTF(contextualPinyin)
            }
        }
    }

    private fun readNullableTokenList(inp: DataInputStream): List<TextToken>? {
        val count = inp.readInt()
        if (count < 0) return null
        return readTokenListWithCount(inp, count)
    }

    private fun readTokenList(inp: DataInputStream): List<TextToken> {
        val count = inp.readInt()
        return readTokenListWithCount(inp, count)
    }

    private fun readTokenListWithCount(inp: DataInputStream, count: Int): List<TextToken> {
        if (count <= 0) return emptyList()
        val list = ArrayList<TextToken>(count)
        for (i in 0 until count) {
            val text = inp.readUTF()
            val flags = inp.readByte().toInt()
            val sentenceIndex = inp.readInt()
            val isCjk = (flags and FLAG_IS_CJK) != 0
            val isDetectedName = (flags and FLAG_IS_DETECTED_NAME) != 0
            val hasContextualPinyin = (flags and FLAG_HAS_CONTEXTUAL_PINYIN) != 0
            val contextualPinyin = if (hasContextualPinyin) inp.readUTF() else null
            val baseEntry = if (isCjk && !isDetectedName) ChineseDictionary.lookupBase(text) else null
            val entry = if (baseEntry != null && contextualPinyin != null) {
                baseEntry.withPreferredReading(contextualPinyin)
            } else {
                baseEntry
            }
            list.add(
                TextToken(
                    text = text,
                    isCjk = isCjk,
                    sentenceIndex = sentenceIndex,
                    entry = entry,
                    isSaved = false,
                    isDetectedName = isDetectedName
                )
            )
        }
        return list
    }
}
