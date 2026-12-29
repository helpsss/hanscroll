package com.hanzhi

import com.hanzhi.audio.TtsPronunciationResolver
import com.hanzhi.data.dictionary.ChineseDictionary
import com.hanzhi.data.dictionary.KangxiRadicals
import com.hanzhi.data.local.ChapterGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
}
