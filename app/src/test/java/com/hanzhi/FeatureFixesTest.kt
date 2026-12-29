package com.hanzhi

import com.hanzhi.audio.TtsPronunciationResolver
import com.hanzhi.data.dictionary.CcCedictStore
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.KangxiRadicals
import com.hanzhi.data.dictionary.PinyinUtils
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.ChapterGrouping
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
}
