package com.example

import com.example.data.local.ArticleEntity
import com.example.data.local.ChapterGrouping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterGroupingTest {

    @Test
    fun parseChapterNumber_handlesChineseArabicAndPrologue() {
        assertEquals(0, ChapterGrouping.parseChapterNumber("序章 启程"))
        assertEquals(0, ChapterGrouping.parseChapterNumber("楔子"))
        assertEquals(1, ChapterGrouping.parseChapterNumber("第一章 初入"))
        assertEquals(12, ChapterGrouping.parseChapterNumber("第十二章 夜行"))
        assertEquals(105, ChapterGrouping.parseChapterNumber("第一百零五章 归途"))
        assertEquals(320, ChapterGrouping.parseChapterNumber("第三百二章 决战"))
        assertEquals(2048, ChapterGrouping.parseChapterNumber("第2048章 尾声"))
        assertEquals(17, ChapterGrouping.parseChapterNumber("Chapter 17: Crossroads"))
        assertEquals(9, ChapterGrouping.parseChapterNumber("9. 山间小路"))
    }

    @Test
    fun normalizeAndValidateChapterUrl_canonicalizesQidianAndRejectsBookInfo() {
        val mobile = "http://m.qidian.com/chapter/103981234/77889900/?from=app#top"
        val desktop = "https://www.qidian.com/chapter/103981234/77889900"
        assertEquals(
            ChapterGrouping.normalizeChapterUrl(mobile),
            ChapterGrouping.normalizeChapterUrl(desktop)
        )
        assertTrue(ChapterGrouping.isValidChapterUrl(desktop, currentUrl = "https://www.qidian.com/chapter/103981234/77889899/"))
        assertFalse(ChapterGrouping.isValidChapterUrl("https://m.qidian.com/book/103981234/", currentUrl = desktop))
        assertFalse(ChapterGrouping.isValidChapterUrl("https://www.qidian.com/book/103981234", currentUrl = desktop))
        assertFalse(ChapterGrouping.isValidChapterUrl(mobile, currentUrl = desktop))
        assertFalse(ChapterGrouping.isValidChapterUrl("https://example.com/novel/10/catalog/"))
    }

    @Test
    fun groupOnlineArticles_unifiesQidianChaptersAndSortsByDerivedNumber() {
        val titles = listOf(
            "第五章 试炼",
            "第一章 初入",
            "第八章 突破",
            "第三章 秘境",
            "第二章 启程",
            "第七章 归来",
            "第四章 奇遇",
            "第六章 暗流"
        )
        val articles = titles.mapIndexed { idx, title ->
            ArticleEntity(
                id = (idx + 1).toLong(),
                title = title,
                englishTitle = "",
                sourceUrl = "https://www.qidian.com/chapter/103981234/${7000 + idx}/",
                category = "Qidian",
                body = "正文内容",
                characterCount = 1800,
                isImported = true,
                lastReadAt = if (title.startsWith("第三章")) 5000L else 0L,
                createdAt = 1000L + idx
            )
        }

        val groups = ChapterGrouping.groupOnlineArticles(articles)
        assertEquals(1, groups.size)
        val group = groups.first()
        assertEquals(8, group.chapterCount)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7, 8), group.chapters.map { it.derivedNumber })
        assertEquals(
            listOf("Ch. 1", "Ch. 2", "Ch. 3", "Ch. 4", "Ch. 5", "Ch. 6", "Ch. 7", "Ch. 8"),
            group.chapters.map { it.displayNumberLabel }
        )
        assertEquals("Ch. 3", group.activeChapter.displayNumberLabel)
        assertEquals("Ch. 8", group.latestChapter.displayNumberLabel)
    }

    @Test
    fun groupOnlineArticles_unifiesUnnumberedChainByPrevNextLinks() {
        val a3 = ArticleEntity(
            id = 3L,
            title = "风起云涌",
            englishTitle = "",
            sourceUrl = "https://novel.example.org/p/c3",
            prevChapterUrl = "https://novel.example.org/p/c2/",
            body = "三",
            isImported = true,
            createdAt = 300L
        )
        val a1 = ArticleEntity(
            id = 1L,
            title = "初见江湖",
            englishTitle = "",
            sourceUrl = "https://novel.example.org/p/c1",
            nextChapterUrl = "https://novel.example.org/p/c2",
            body = "一",
            isImported = true,
            createdAt = 100L
        )
        val a2 = ArticleEntity(
            id = 2L,
            title = "夜宿古庙",
            englishTitle = "",
            sourceUrl = "https://novel.example.org/p/c2",
            prevChapterUrl = "https://novel.example.org/p/c1",
            nextChapterUrl = "https://novel.example.org/p/c3",
            body = "二",
            isImported = true,
            createdAt = 200L
        )

        val groups = ChapterGrouping.groupOnlineArticles(listOf(a3, a1, a2))
        assertEquals(1, groups.size)
        assertEquals(listOf(1L, 2L, 3L), groups.first().chapters.map { it.article.id })
        assertEquals(listOf("Ch. 1", "Ch. 2", "Ch. 3"), groups.first().chapters.map { it.displayNumberLabel })
    }

    @Test
    fun deriveAndResolveWebnovelCoverUrl_picksQidianCdnAndExplicitCovers() {
        val qidianChapter = "https://www.qidian.com/chapter/1010868264/405976997/"
        val expectedQidianCover = "https://bookcover.yuewen.com/qdbimg/349573/1010868264/180"
        assertEquals(expectedQidianCover, ChapterGrouping.deriveQidianCoverUrl(qidianChapter))
        assertEquals(
            expectedQidianCover,
            ChapterGrouping.resolveCoverKey(sourceUrl = qidianChapter, existingCoverKey = "scholar")
        )
        // For Qidian URLs, the deterministic book-ID cover always wins over scraped cover URLs
        // (preventing sidebar/recommendation covers from hijacking the book's real cover).
        assertEquals(
            expectedQidianCover,
            ChapterGrouping.resolveCoverKey(
                explicitCoverUrl = "https://cdn.example.com/book42.jpg",
                sourceUrl = qidianChapter,
                existingCoverKey = "scholar"
            )
        )
        // For non-Qidian sites, explicit scraped cover URLs are respected.
        assertEquals(
            "https://cdn.example.com/book42.jpg",
            ChapterGrouping.resolveCoverKey(
                explicitCoverUrl = "https://cdn.example.com/book42.jpg",
                sourceUrl = "https://novel.example.org/book/42/ch1",
                existingCoverKey = "scholar"
            )
        )

        val legacyQidianArticle = ArticleEntity(
            id = 99L,
            title = "第一章 绯红",
            englishTitle = "",
            sourceUrl = qidianChapter,
            coverKey = "scholar",
            body = "正文",
            isImported = true
        )
        val group = ChapterGrouping.groupOnlineArticles(listOf(legacyQidianArticle)).first()
        assertEquals(expectedQidianCover, group.coverKey)
    }
}
