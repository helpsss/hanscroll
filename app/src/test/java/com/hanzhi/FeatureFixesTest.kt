package com.hanzhi

import com.hanzhi.audio.MandarinSyllableTtsTable
import com.hanzhi.audio.TtsPronunciationResolver
import com.hanzhi.data.dictionary.CcCedictStore
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.KangxiRadicals
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.ChapterGrouping
import com.hanzhi.data.local.DeckCardOrder
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.AnkiQueueBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Normalizer

class FeatureFixesTest {

    @Test
    fun qidianSeoBoilerplateTitleIsCleanedIntoSeriesAuthorAndChapter() {
        val cleaned = ChapterGrouping.cleanWebTitleMetadata(
            rawTitle = "玄鉴仙族(季越人)小说在线阅读-首发起点中文网手机版",
            rawBookTitle = "",
            rawAuthor = "",
            bodyFirstLine = "第一章 陆江仙"
        )
        assertEquals("玄鉴仙族", cleaned.bookTitle)
        assertEquals("季越人", cleaned.author)
        assertEquals("第一章 陆江仙", cleaned.chapterTitle)
        assertTrue(ChapterGrouping.isSeoBoilerplateTitle("玄鉴仙族(季越人)小说在线阅读-首发起点中文网手机版"))
    }

    @Test
    fun ttsPronunciationResolverDisambiguatesIsolatedPolyphones() {
        assertEquals("孩", TtsPronunciationResolver.resolveForTts("还", "hái"))
        assertEquals("环", TtsPronunciationResolver.resolveForTts("还", "huán"))
        assertEquals("孩", TtsPronunciationResolver.resolveForTts("还", "hái / huán"))
        assertEquals("纸", TtsPronunciationResolver.resolveForTts("只", "zhǐ"))
        assertEquals("知", TtsPronunciationResolver.resolveForTts("只", "zhī"))
        assertEquals("常", TtsPronunciationResolver.resolveForTts("长", "cháng"))
        assertEquals("掌", TtsPronunciationResolver.resolveForTts("长", "zhǎng"))

        // Multi-character words & full sentences stay untouched
        assertEquals("还有", TtsPronunciationResolver.resolveForTts("还有", "hái yǒu"))
        assertEquals("我还没有吃饭。", TtsPronunciationResolver.resolveForTts("我还没有吃饭。", null))

        // Kangxi radical codepoints normalize via NFKC to standard CJK for TTS engines
        assertEquals("水", TtsPronunciationResolver.resolveForTts("\u2F54", "shuǐ"))
    }

    @Test
    fun kangxiRadicalsHasComplete214OrderedEntries() {
        val radicals = KangxiRadicals.all
        assertEquals(214, radicals.size)
        assertEquals((1..214).toList(), radicals.map { it.number })
        assertEquals("一", radicals.first().character)
        assertEquals("\u2F00", radicals.first().unicodeRadical)
        assertEquals("龠", radicals.last().character)
        assertEquals("\u2FD5", radicals.last().unicodeRadical)
        assertEquals(214, radicals.map { it.unicodeRadical }.toSet().size)

        radicals.forEach { r ->
            assertTrue("Missing character for #${r.number}", r.character.isNotBlank())
            assertTrue("Missing pinyin for #${r.number}", r.pinyin.isNotBlank())
            assertTrue("Missing meaning for #${r.number}", r.meaning.isNotBlank())
            assertTrue("Missing examples for #${r.number}", r.examples.isNotBlank())
            assertTrue("Invalid strokes for #${r.number}", r.strokes in 1..17)
            assertEquals(
                "NFKC mismatch for #${r.number}",
                Normalizer.normalize(r.unicodeRadical, Normalizer.Form.NFKC),
                r.character
            )
        }
    }

    @Test
    fun customAndExcludedSeriesNamesAffectSegmentation() {
        val (customTokens, _) = ChineseDictionary.segmentParagraph(
            paragraph = "陆江仙看着远方的山。",
            customNames = setOf("陆江仙")
        )
        val merged = customTokens.firstOrNull { it.text == "陆江仙" }
        assertTrue("Custom name should be segmented as a single detected-name token", merged != null && merged.isDetectedName)

        val (excludedTokens, _) = ChineseDictionary.segmentParagraph(
            paragraph = "陆江仙看着远方的山。",
            customNames = emptySet(),
            excludedNames = setOf("陆江仙")
        )
        assertFalse(
            "Excluded name must not be tagged as detected name",
            excludedTokens.any { it.text == "陆江仙" && it.isDetectedName }
        )
    }

    @Test
    fun pinyinUmlautSearchMatchesNushiNvshiAndPreservesEnglishV() {
        assertEquals("nushi", PinyinUtils.stripTones("nǚ shì"))
        assertEquals("lue", PinyinUtils.stripTones("lüè"))
        assertEquals("nu", PinyinUtils.stripTones("NǙ"))

        val asset = File("src/main/assets/cc_cedict.dat")
        assertTrue("cc_cedict.dat must exist", asset.exists())
        asset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }

        val byU = ChineseDictionary.search("nushi")
        val byV = ChineseDictionary.search("nvshi")
        val byUmlaut = ChineseDictionary.search("nüshi")

        assertTrue("nushi should match 女士", byU.any { it.hanzi == "女士" })
        assertTrue("nvshi should match 女士", byV.any { it.hanzi == "女士" })
        assertTrue("nüshi should match 女士", byUmlaut.any { it.hanzi == "女士" })

        val englishVery = ChineseDictionary.search("very")
        assertTrue("English query 'very' should still match definitions with 'very'", englishVery.any { it.hanzi == "很" })
    }

    @Test
    fun multiDeckQueueBuilderEnforcesPerDeckDailyLimits() {
        val now = 1_700_000_000_000L

        fun makeCard(id: String, deckId: String, state: Int, dueAt: Long = now - 1_000L) = SavedWordEntity(
            hanzi = id,
            pinyin = "a",
            pinyinPlain = "a",
            definition = "def",
            hskLevel = 1,
            deckId = deckId,
            cardState = state,
            nextReviewAt = dueAt
        )

        // Mirrors user screenshot: HSK 1 (24 learning, 276 new, newCap=0), HSK 2 (197 new, cap=100), HSK 3 (491 new, cap=100)
        val hsk1Cards = (1..24).map { makeCard("h1_l_$it", "hsk1", CardState.LEARNING, now - it * 1_000L) } +
            (1..276).map { makeCard("h1_n_$it", "hsk1", CardState.NEW, now + it) }
        val hsk2Cards = (1..197).map { makeCard("h2_n_$it", "hsk2", CardState.NEW, now + it) }
        val hsk3Cards = (1..491).map { makeCard("h3_n_$it", "hsk3", CardState.NEW, now + it) }

        val result = AnkiQueueBuilder.buildMultiDeck(
            deckSpecs = listOf(
                AnkiQueueBuilder.DeckQueueSpec(hsk1Cards, newRemaining = 0, reviewRemaining = 200),
                AnkiQueueBuilder.DeckQueueSpec(hsk2Cards, newRemaining = 100, reviewRemaining = 200),
                AnkiQueueBuilder.DeckQueueSpec(hsk3Cards, newRemaining = 100, reviewRemaining = 200)
            ),
            now = now
        )

        assertEquals(224, result.queue.size)
        assertEquals(200, result.newCount)
        assertEquals(24, result.learnCount)
        assertEquals(0, result.reviewCount)

        // Also verify per-deck review caps are enforced independently
        val revDeckA = (1..50).map { makeCard("ra_$it", "deck_a", CardState.REVIEW, now - it * 1_000L) }
        val revDeckB = (1..50).map { makeCard("rb_$it", "deck_b", CardState.REVIEW, now - it * 1_000L) }
        val revResult = AnkiQueueBuilder.buildMultiDeck(
            deckSpecs = listOf(
                AnkiQueueBuilder.DeckQueueSpec(revDeckA, newRemaining = 0, reviewRemaining = 10),
                AnkiQueueBuilder.DeckQueueSpec(revDeckB, newRemaining = 0, reviewRemaining = 5)
            ),
            now = now
        )
        assertEquals(15, revResult.reviewCount)
        assertEquals(15, revResult.queue.size)
    }

    @Test
    fun aiInlineMarkdownRendersItalicBoldAndStripsRawAsterisks() {
        val sample = "*Folk mnemonic note:* providing the *qīng* sound with **車** and ***巠*** (`qing`)."
        val rendered = com.hanzhi.ui.components.parseInlineMarkdown(
            line = sample,
            baseColor = androidx.compose.ui.graphics.Color.White
        )
        assertEquals(
            "Folk mnemonic note: providing the qīng sound with 車 and 巠 (qing).",
            rendered.text
        )
        assertFalse("No raw asterisks should remain", rendered.text.contains('*'))
        assertFalse("No raw backticks should remain", rendered.text.contains('`'))
        assertTrue(
            "Italic spans must be applied",
            rendered.spanStyles.any { it.item.fontStyle == androidx.compose.ui.text.font.FontStyle.Italic }
        )
        assertTrue(
            "Bold spans must be applied",
            rendered.spanStyles.any { it.item.fontWeight == androidx.compose.ui.text.font.FontWeight.SemiBold }
        )
    }

    @Test
    fun all214KangxiRadicalsAndHskSingleCharsResolveAccuratelyInTtsTable() {
        val asset = File("src/main/assets/cc_cedict.dat")
        assertTrue("cc_cedict.dat must exist", asset.exists())
        asset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }

        // Specific user-reported broken pronunciations
        assertEquals("机", TtsPronunciationResolver.resolveForTts("\u2F0F", "jī")) // Radical 16 几 (jī)
        assertEquals("机", TtsPronunciationResolver.resolveForTts("几", "jī"))
        assertEquals("己", TtsPronunciationResolver.resolveForTts("几", "jǐ"))
        assertEquals("砍", TtsPronunciationResolver.resolveForTts("\u2F10", "kǎn")) // Radical 17 凵 (kǎn)
        assertEquals("砍", TtsPronunciationResolver.resolveForTts("凵", "kǎn"))
        assertEquals("喊", TtsPronunciationResolver.resolveForTts("\u2F1A", "hǎn")) // Radical 27 厂 (hǎn)
        assertEquals("滚", TtsPronunciationResolver.resolveForTts("\u2F01", "gǔn")) // Radical 2 丨 (gǔn)
        assertEquals("狗", TtsPronunciationResolver.resolveForTts("狗", "gǒu"))
        assertEquals("砍", TtsPronunciationResolver.resolveForTts("凵", null)) // Dictionary fallback when pinyin omitted

        // Isolated single-character clarity pacing
        assertEquals(0.85f, TtsPronunciationResolver.effectiveSpeechRate("狗", 0.95f), 0.001f)
        assertEquals(0.75f, TtsPronunciationResolver.effectiveSpeechRate("狗", 0.75f), 0.001f)
        assertEquals(0.95f, TtsPronunciationResolver.effectiveSpeechRate("小狗", 0.95f), 0.001f)
        assertEquals(1.1f, TtsPronunciationResolver.effectiveSpeechRate("我们今天学习汉字。", 1.1f), 0.001f)

        // 1. Audit ALL 214 Kangxi Radicals
        val missingRadicals = mutableListOf<String>()
        for (radical in KangxiRadicals.all) {
            val mapped = MandarinSyllableTtsTable.monophoneFor(radical.pinyin)
            if (mapped == null) {
                missingRadicals.add("#${radical.number} ${radical.character} (${radical.pinyin})")
            }
        }
        assertTrue("Unmapped Kangxi radicals: $missingRadicals", missingRadicals.isEmpty())

        // 2. Audit ALL single-character HSK 1-7 entries in cc_cedict.dat
        val missingHsk = mutableListOf<String>()
        for (level in 1..7) {
            for (entry in CcCedictStore.entriesByHsk(level)) {
                if (entry.hanzi.codePointCount(0, entry.hanzi.length) == 1) {
                    val mapped = MandarinSyllableTtsTable.monophoneFor(entry.pinyin)
                    if (mapped == null) {
                        missingHsk.add("HSK$level ${entry.hanzi} (${entry.pinyin})")
                    }
                }
            }
        }
        assertTrue("Unmapped single-char HSK entries: $missingHsk", missingHsk.isEmpty())

        // 3. Cross-verify EVERY entry in MandarinSyllableTtsTable against CC-CEDICT primary pronunciation
        val bestBySyllable = HashMap<String, Pair<Int, String>>() // key -> (rank, hanzi)
        java.util.zip.GZIPInputStream(asset.inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                val parts = line.split('\t')
                if (parts.size >= 3) {
                    val hanzi = parts[0]
                    val py = parts[1]
                    if (hanzi.codePointCount(0, hanzi.length) == 1 && !py.contains('/') && !py.contains(',')) {
                        val key = MandarinSyllableTtsTable.canonicalKey(py)
                        if (key.isNotEmpty()) {
                            val hsk = parts.getOrNull(3)?.toIntOrNull() ?: 0
                            val freq = parts.getOrNull(4)?.toIntOrNull() ?: 0
                            val rank = (if (hsk in 1..7) hsk else 20) * 10 + (if (freq in 1..3) freq else 9)
                            val prev = bestBySyllable[key]
                            if (prev == null || rank < prev.first) {
                                bestBySyllable[key] = rank to hanzi
                            }
                        }
                    }
                }
            }
        }

        val mismatchedEntries = mutableListOf<String>()
        for ((key, charStr) in MandarinSyllableTtsTable.syllableToMonophone) {
            assertEquals("Table value for $key must be a single character", 1, charStr.codePointCount(0, charStr.length))
            val dictEntry = CcCedictStore.lookup(charStr)
            if (dictEntry != null) {
                val dictKey = MandarinSyllableTtsTable.canonicalKey(dictEntry.pinyin)
                val isNeutral = key.endsWith('5')
                val baseMatches = key.dropLast(1) == dictKey.dropLast(1)
                val matchesAlt = bestBySyllable[key] == null &&
                    Regex("\\[([^\\]]+)\\]").findAll(dictEntry.definition).any { m ->
                        MandarinSyllableTtsTable.canonicalKey(m.groupValues[1]) == key
                    }
                if (dictKey != key && !(isNeutral && baseMatches) && !matchesAlt) {
                    val suggestion = bestBySyllable[key]?.second ?: "NONE"
                    mismatchedEntries.add("$key->$charStr(got:$dictKey,suggest:$suggestion)")
                }
            }
        }
        val unmappedCommon = bestBySyllable.entries
            .filter { (k, v) -> !MandarinSyllableTtsTable.syllableToMonophone.containsKey(k) && v.first < 200 }
            .map { (k, v) -> "$k->${v.second}" }
            .sorted()
        assertTrue(
            "Mismatched(${mismatchedEntries.size}): ${mismatchedEntries.joinToString(", ")} | MissingCommon(${unmappedCommon.size}): ${unmappedCommon.joinToString(", ")}",
            mismatchedEntries.isEmpty() && unmappedCommon.isEmpty()
        )
    }

    @Test
    fun deckCardOrderingAndInterleavedMultiDeckQueueWorkAsExpected() {
        val now = 1_700_000_000_000L

        fun makeCard(id: String, deckId: String, state: Int, dueAt: Long) = SavedWordEntity(
            hanzi = id,
            pinyin = id,
            pinyinPlain = id,
            definition = "def",
            hskLevel = 1,
            deckId = deckId,
            cardState = state,
            nextReviewAt = dueAt
        )

        val alphaCards = (1..20).map { i -> makeCard("w_%02d".format(i), "hsk_1", CardState.NEW, now + i) }

        // Sequential keeps original insertion order
        val seq = AnkiQueueBuilder.build(
            scopedWords = alphaCards,
            now = now,
            newRemaining = 20,
            reviewRemaining = 0,
            cardOrder = DeckCardOrder.SEQUENTIAL,
            shuffleSeed = 42L
        ).queue.map { it.hanzi }
        assertEquals(alphaCards.map { it.hanzi }, seq)

        // Random produces a non-alphabetical permutation that is deterministic for the same seed
        val rand1 = AnkiQueueBuilder.build(
            scopedWords = alphaCards,
            now = now,
            newRemaining = 20,
            reviewRemaining = 0,
            cardOrder = DeckCardOrder.RANDOM,
            shuffleSeed = 12345L
        ).queue.map { it.hanzi }
        val rand2 = AnkiQueueBuilder.build(
            scopedWords = alphaCards,
            now = now,
            newRemaining = 20,
            reviewRemaining = 0,
            cardOrder = DeckCardOrder.RANDOM,
            shuffleSeed = 12345L
        ).queue.map { it.hanzi }
        val randReshuffled = AnkiQueueBuilder.build(
            scopedWords = alphaCards,
            now = now,
            newRemaining = 20,
            reviewRemaining = 0,
            cardOrder = DeckCardOrder.RANDOM,
            shuffleSeed = 99999L
        ).queue.map { it.hanzi }
        assertEquals("Random order must stay stable for same seed", rand1, rand2)
        assertFalse("Random order must differ from sequential", rand1 == seq)
        assertFalse("New shuffle seed must change order", rand1 == randReshuffled)

        // Frequency order prioritizes tier 1 before tier 2 before tier 3 before unranked
        val freqCards = listOf(
            makeCard("tier3_a", "d", CardState.NEW, now + 1),
            makeCard("unranked_b", "d", CardState.NEW, now + 2),
            makeCard("tier1_c", "d", CardState.NEW, now + 3),
            makeCard("tier2_d", "d", CardState.NEW, now + 4)
        )
        val freqOrdered = AnkiQueueBuilder.build(
            scopedWords = freqCards,
            now = now,
            newRemaining = 10,
            reviewRemaining = 0,
            cardOrder = DeckCardOrder.FREQUENCY,
            shuffleSeed = 7L,
            frequencyTierProvider = { h ->
                when (h) {
                    "tier1_c" -> 1
                    "tier2_d" -> 2
                    "tier3_a" -> 3
                    else -> 99
                }
            }
        ).queue.map { it.hanzi }
        assertEquals(listOf("tier1_c", "tier2_d", "tier3_a", "unranked_b"), freqOrdered)

        // Multi-deck Study All interleaves decks round-robin (both reviews and new cards)
        val deckANew = (1..3).map { makeCard("A_n$it", "deck_a", CardState.NEW, now + it) }
        val deckBNew = (1..3).map { makeCard("B_n$it", "deck_b", CardState.NEW, now + it) }
        val deckCNew = (1..2).map { makeCard("C_n$it", "deck_c", CardState.NEW, now + it) }
        val interleaved = AnkiQueueBuilder.buildMultiDeck(
            deckSpecs = listOf(
                AnkiQueueBuilder.DeckQueueSpec(deckANew, newRemaining = 3, reviewRemaining = 0),
                AnkiQueueBuilder.DeckQueueSpec(deckBNew, newRemaining = 3, reviewRemaining = 0),
                AnkiQueueBuilder.DeckQueueSpec(deckCNew, newRemaining = 2, reviewRemaining = 0)
            ),
            now = now
        ).queue.map { it.hanzi }
        assertEquals(
            listOf("A_n1", "B_n1", "C_n1", "A_n2", "B_n2", "C_n2", "A_n3", "B_n3"),
            interleaved
        )
    }
}
