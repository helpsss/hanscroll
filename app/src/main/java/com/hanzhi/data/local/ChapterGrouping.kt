package com.hanzhi.data.local

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class GroupedChapterItem(
    val article: ArticleSummary,
    val derivedNumber: Int?,
    val displayNumberLabel: String,
    val ordinalIndex: Int
)

@Immutable
data class OnlineBookGroup(
    val groupKey: String,
    val bookTitle: String,
    val author: String,
    val category: String,
    val coverKey: String,
    val hskLevel: Int,
    val seriesId: Long?,
    val chapters: List<GroupedChapterItem>,
    val activeChapter: GroupedChapterItem,
    val latestChapter: GroupedChapterItem,
    val isBookmarked: Boolean,
    val totalCharacters: Int,
    val lastReadAt: Long,
    val createdAt: Long
) {
    val chapterCount: Int get() = chapters.size
    val readChaptersCount: Int get() = chapters.count { it.article.scrollProgress >= 0.85f }
    val articleIds: List<Long> get() = chapters.map { it.article.id }
}

/**
 * Pure utilities for normalizing web-novel chapter URLs, parsing Chinese & Arabic chapter
 * numbers, sanitizing extracted bodies, and grouping standalone downloaded chapters into
 * unified story entries.
 */
object ChapterGrouping {

    private val QIDIAN_CHAPTER_RE = Regex("""qidian\.com/chapter/(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
    private val QIDIAN_BOOK_RE = Regex("""qidian\.com/(?:book|chapter)/(\d+)""", RegexOption.IGNORE_CASE)
    private val JJWXC_NOVEL_RE = Regex("""jjwxc\.net/[^?]*\?[^#]*novelid=(\d+)""", RegexOption.IGNORE_CASE)
    private val GENERIC_BOOK_PATH_RE = Regex("""^https?://([^/]+)/((?:book|read|xs|novel|files/article/html/\d+|[\d_]+)(?:/[\w-]+)?)/[^/]+$""", RegexOption.IGNORE_CASE)

    private val PROLOGUE_RE = Regex("""^(?:序章|楔子|引子|前言|序幕|开篇|prologue\b)""", RegexOption.IGNORE_CASE)
    private val CN_CHAPTER_RE = Regex("""第\s*([零〇一二两三四五六七八九十百千万0-9]+)\s*[章回节卷集话幕篇]""")
    private val EN_CHAPTER_RE = Regex("""(?:chapter|ch\.?)\s*(\d{1,5})\b""", RegexOption.IGNORE_CASE)
    private val LEADING_NUM_RE = Regex("""^\s*(\d{1,5})\s*[\.、\-:：\s]+""")

    private val NON_CHAPTER_TAIL_RE = Regex("""/(catalog|index|dir|contents?|book/\d+)/?$""", RegexOption.IGNORE_CASE)

    /**
     * Produces a canonical comparison key for chapter URLs so trailing slashes, http/https,
     * tracking params, or `m.qidian.com` vs `www.qidian.com` variants match reliably.
     */
    fun normalizeChapterUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val noFragment = trimmed.substringBefore('#')
        val qm = QIDIAN_CHAPTER_RE.find(noFragment)
        if (qm != null) {
            return "qidian:chapter:${qm.groupValues[1]}:${qm.groupValues[2]}"
        }
        val base = noFragment.substringBefore('?').trimEnd('/')
        val query = noFragment.substringAfter('?', "")
        val keptParams = if (query.isNotBlank()) {
            query.split('&')
                .filter { p ->
                    val k = p.substringBefore('=').lowercase(Locale.ROOT)
                    k.isNotBlank() &&
                        !k.startsWith("utm_") &&
                        k != "from" &&
                        k != "spm" &&
                        k != "share" &&
                        k != "ref"
                }
                .sorted()
                .joinToString("&")
        } else {
            ""
        }
        val normalizedBase = base
            .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
            .lowercase(Locale.ROOT)
        return if (keptParams.isNotEmpty()) "$normalizedBase?$keptParams" else normalizedBase
    }

    /**
     * Checks whether [candidateUrl] is a genuine adjacent chapter URL (not the current page,
     * not a Qidian `/book/<id>` info/catalog page, and not a generic index/catalog page).
     */
    fun isValidChapterUrl(candidateUrl: String, currentUrl: String = ""): Boolean {
        val clean = candidateUrl.trim()
        if (clean.isEmpty()) return false
        val normCandidate = normalizeChapterUrl(clean)
        if (normCandidate.isEmpty()) return false
        if (currentUrl.isNotBlank() && normCandidate == normalizeChapterUrl(currentUrl)) return false
        if (clean.contains("qidian.com", ignoreCase = true)) {
            return QIDIAN_CHAPTER_RE.containsMatchIn(clean)
        }
        val pathOnly = clean.substringBefore('#').substringBefore('?')
        if (NON_CHAPTER_TAIL_RE.containsMatchIn(pathOnly)) return false
        return true
    }

    fun isRemoteCoverUrl(key: String?): Boolean {
        val trimmed = key?.trim().orEmpty()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    /**
     * Derives the official Qidian / Yuewen CDN book cover URL directly from any
     * Qidian `/book/<id>` or `/chapter/<id>/<chapterId>` URL.
     */
    fun deriveQidianCoverUrl(url: String?): String {
        val clean = url?.trim().orEmpty()
        if (clean.isEmpty() || !clean.contains("qidian.com", ignoreCase = true)) return ""
        val match = QIDIAN_BOOK_RE.find(clean) ?: return ""
        val bookId = match.groupValues[1]
        if (bookId.isBlank()) return ""
        return "https://bookcover.yuewen.com/qdbimg/349573/$bookId/180"
    }

    private val TRAILING_COMMENT_SPACE_RE = Regex("""\s+\d{1,5}$""")
    private val TRAILING_COMMENT_CJK_RE = Regex("""([\u4e00-\u9fff）)])\d{1,4}$""")
    private val PROMO_LINE_RE = Regex(
        """(下载起点|打开\s*App|起点读书|顿悟.*仙法|百本好书|全订称号|限时领取|立即查看|扫码下载|客户端看书|本章完\s*$|求月票|求推荐票|求收藏|求订阅)""",
        RegexOption.IGNORE_CASE
    )
    private val SEO_SITE_BOILERPLATE_RE = Regex(
        """(小说在线阅读|首发起点|起点中文网|起点女生网|手机版|免费阅读|最新章节|全文阅读|无弹窗|在线阅读|笔趣阁|晋江文学城|纵横中文网)""",
        RegexOption.IGNORE_CASE
    )
    private val QIDIAN_SEO_BOOK_AUTHOR_RE = Regex(
        """^《?([^《》()（）\-|_]{1,40}?)》?\s*[（(]([^()（）]{1,25})[)）]\s*(?:小说|在线|免费|最新|全文|首发|起点).*$"""
    )
    private val CHAPTER_HEADING_RE = Regex(
        """^(?:第\s*[零〇一二两三四五六七八九十百千万0-9]+\s*[章回节卷集话幕篇]|序章|楔子|引子|前言|尾声|番外|chapter\s+\d+)""",
        RegexOption.IGNORE_CASE
    )

    data class CleanedWebTitleMetadata(
        val chapterTitle: String,
        val bookTitle: String,
        val author: String
    )

    fun isSeoBoilerplateTitle(raw: String): Boolean {
        val clean = raw.trim()
        if (clean.isEmpty()) return false
        return SEO_SITE_BOILERPLATE_RE.containsMatchIn(clean)
    }

    /**
     * Separates noisy web-novel SEO page titles (e.g. "玄鉴仙族(季越人)小说在线阅读-首发起点中文网手机版")
     * into clean bookTitle, author, and chapterTitle, optionally promoting a leading chapter heading
     * from the extracted body when the page title only contained SEO boilerplate.
     */
    fun cleanWebTitleMetadata(
        rawTitle: String,
        rawBookTitle: String = "",
        rawAuthor: String = "",
        bodyFirstLine: String = ""
    ): CleanedWebTitleMetadata {
        var title = cleanChapterTitle(rawTitle)
        var book = rawBookTitle.trim().replace("《", "").replace("》", "")
        var author = rawAuthor.trim()

        val seoMatch = QIDIAN_SEO_BOOK_AUTHOR_RE.find(title)
        if (seoMatch != null) {
            if (book.isBlank()) book = seoMatch.groupValues[1].trim()
            if (author.isBlank()) author = seoMatch.groupValues[2].trim()
            title = ""
        } else if (isSeoBoilerplateTitle(title)) {
            val parts = title.split(Regex("""[|_]|[-–—]"""))
                .map { it.trim() }
                .filter { it.isNotBlank() && !isSeoBoilerplateTitle(it) }
            val chapterPart = parts.firstOrNull { CHAPTER_HEADING_RE.containsMatchIn(it) }
            val otherParts = parts.filter { it != chapterPart }
            if (chapterPart != null) {
                title = cleanChapterTitle(chapterPart)
                if (book.isBlank()) {
                    book = otherParts.firstOrNull().orEmpty().replace("《", "").replace("》", "")
                }
            } else {
                val candidate = parts.firstOrNull().orEmpty()
                val nestedAuthor = Regex("""^([^()（）]{1,40})[（(]([^()（）]{1,25})[)）]$""").find(candidate)
                if (nestedAuthor != null) {
                    if (book.isBlank()) book = nestedAuthor.groupValues[1].trim()
                    if (author.isBlank()) author = nestedAuthor.groupValues[2].trim()
                    title = ""
                } else {
                    if (book.isBlank() && candidate.isNotBlank()) {
                        book = candidate.replace("《", "").replace("》", "")
                    }
                    title = ""
                }
            }
        }

        if (isSeoBoilerplateTitle(book)) {
            val bookSeo = QIDIAN_SEO_BOOK_AUTHOR_RE.find(book)
            if (bookSeo != null) {
                book = bookSeo.groupValues[1].trim()
                if (author.isBlank()) author = bookSeo.groupValues[2].trim()
            } else {
                book = book.split(Regex("""[|_]|[-–—]"""))
                    .map { it.trim() }
                    .firstOrNull { it.isNotBlank() && !isSeoBoilerplateTitle(it) }
                    .orEmpty()
            }
        }

        val cleanFirstLine = cleanChapterTitle(bodyFirstLine)
        if ((title.isBlank() || title == book) &&
            cleanFirstLine.length in 2..48 &&
            CHAPTER_HEADING_RE.containsMatchIn(cleanFirstLine)
        ) {
            title = cleanFirstLine
        }

        if (title.isBlank() && book.isNotBlank()) {
            title = book
        }

        return CleanedWebTitleMetadata(
            chapterTitle = title,
            bookTitle = book,
            author = author
        )
    }

    /**
     * Stable key for storing per-series character name overrides (custom & excluded names),
     * shared automatically across all chapters of the same online novel/series.
     */
    fun seriesNameKeyFor(article: ArticleSummary): String {
        return extractBookKey(article) ?: "article:${article.id}"
    }

    fun seriesNameKeyFor(article: ArticleEntity): String = seriesNameKeyFor(article.toSummary())

    /**
     * Removes trailing Qidian/web-novel comment-count badges (e.g. "第一章 初入 42" -> "第一章 初入")
     * while preserving genuine chapter numbers like "第12章".
     */
    fun cleanChapterTitle(raw: String): String {
        var s = raw.replace(Regex("\\s+"), " ").trim()
        if (s.isEmpty()) return ""
        s = s.replace(TRAILING_COMMENT_SPACE_RE, "").trim()
        val cjkMatch = TRAILING_COMMENT_CJK_RE.find(s)
        if (cjkMatch != null) {
            val prevChar = cjkMatch.groupValues[1].firstOrNull()
            if (prevChar != null && prevChar !in setOf('第', '卷', '部', '篇', '集', '册', '回', '章', '节', '话', '年', '月', '日')) {
                s = s.substring(0, cjkMatch.range.first + 1).trim()
            }
        }
        return s
    }

    private val TONE_VOWEL_RE = Regex("""[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜĀÁǍÀĒÉĚÈĪÍǏÌŌÓǑÒŪÚǓÙǕǗǙǛ]""")
    private val PINYIN_TOKEN = """[A-Za-zāáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜüÜvV'\-]+"""
    private val PINYIN_SYL_SEQ = """$PINYIN_TOKEN(?:\s+$PINYIN_TOKEN){0,5}"""
    private val LEAKED_DUAL_CJK_PINYIN_RE = Regex("""([\u4e00-\u9fff]{1,6})\s+(?:[\u4e00-\u9fff]\s*){1,6}\s*$PINYIN_SYL_SEQ""")
    private val LEAKED_DOUBLED_WORD_PINYIN_RE = Regex("""([\u4e00-\u9fff]{2,4})\1\s*$PINYIN_SYL_SEQ""")
    private val LEAKED_DOUBLED_CHAR_ONE_SYL_RE = Regex("""([\u4e00-\u9fff])\1$PINYIN_TOKEN(?![ \t]+$PINYIN_TOKEN)""")
    private val LEAKED_ADJACENT_CJK_PINYIN_RE = Regex("""([\u4e00-\u9fff]{1,6})\s*$PINYIN_SYL_SEQ""")
    private val SPACE_BETWEEN_CJK_RE = Regex("""(?<=[\u4e00-\u9fff\u3400-\u4dbf])\s+(?=[\u4e00-\u9fff\u3400-\u4dbf，。！？；：、）》」”])""")
    private val SPACE_AFTER_CJK_OPEN_PUNCT_RE = Regex("""(?<=[，。！？；：、（《「“])\s+(?=[\u4e00-\u9fff\u3400-\u4dbf])""")
    private val CJK_CHAR_RE = Regex("""[\u4e00-\u9fff\u3400-\u4dbf]""")

    /**
     * Strips inline dual-script + pinyin leaks (e.g. "今年 今年jīn nián 高铁 高 鐵 gāo tiě")
     * ONLY when a paragraph clearly contains repeated tone-marked pinyin bound to CJK tokens.
     */
    private fun stripLeakedInlinePinyin(line: String): String {
        val toneCount = TONE_VOWEL_RE.findAll(line).count()
        val cjkCount = CJK_CHAR_RE.findAll(line).count()
        if (toneCount < 3 || cjkCount < 6) return line
        val step1 = LEAKED_DUAL_CJK_PINYIN_RE.replace(line, "$1")
        val step2 = LEAKED_DOUBLED_WORD_PINYIN_RE.replace(step1, "$1")
        val step3 = LEAKED_DOUBLED_CHAR_ONE_SYL_RE.replace(step2, "$1")
        val step4 = LEAKED_ADJACENT_CJK_PINYIN_RE.replace(step3, "$1")
        val cleaned = step4
            .let { SPACE_BETWEEN_CJK_RE.replace(it, "") }
            .let { SPACE_AFTER_CJK_OPEN_PUNCT_RE.replace(it, "") }
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return if (CJK_CHAR_RE.findAll(cleaned).count() >= 4 && !TONE_VOWEL_RE.containsMatchIn(cleaned)) {
            cleaned
        } else {
            line
        }
    }

    /**
     * Normalizes extracted chapter bodies: strips Qidian promo banners, removes leaked
     * inline dual-script/pinyin runs from graded-reader pages, and drops consecutive duplicate
     * paragraphs caused by nested mobile DOM containers.
     */
    fun sanitizeExtractedBody(rawBody: String): String {
        if (rawBody.isBlank()) return ""
        val rawParas = rawBody.split(Regex("\n+"))
        val out = ArrayList<String>(rawParas.size)
        var lastNormalized = ""
        for (rawLine in rawParas) {
            val normalizedLine = rawLine.replace(Regex("[\\u00A0\\u3000\\s]+"), " ").trim()
            val line = stripLeakedInlinePinyin(normalizedLine)
            if (line.length < 2) continue
            if (line.length <= 50 && PROMO_LINE_RE.containsMatchIn(line)) continue
            val norm = line.replace(Regex("\\s+"), "")
            if (norm.isEmpty() || norm == lastNormalized) continue
            out.add(line)
            lastNormalized = norm
        }
        return out.joinToString("\n\n")
    }

    /**
     * Resolves the best available cover key.
     * For Qidian book/chapter URLs, the deterministic book-ID cover URL ALWAYS takes
     * precedence so scraped recommendation thumbnails can never corrupt the book cover.
     */
    fun resolveCoverKey(
        explicitCoverUrl: String = "",
        sourceUrl: String = "",
        existingCoverKey: String = "",
        fallbackKey: String = "scholar"
    ): String {
        val qidianCover = deriveQidianCoverUrl(sourceUrl)
        if (qidianCover.isNotBlank()) return qidianCover
        val cleanExplicit = explicitCoverUrl.trim()
        if (isRemoteCoverUrl(cleanExplicit)) return cleanExplicit
        val cleanExisting = existingCoverKey.trim()
        if (isRemoteCoverUrl(cleanExisting)) return cleanExisting
        return cleanExisting.ifBlank { fallbackKey }
    }

    /**
     * Derives a stable grouping key representing the parent novel/story for an online article.
     */
    fun extractBookKey(article: ArticleSummary): String? {
        if (article.seriesId != null) {
            return "series:${article.seriesId}"
        }
        val url = article.sourceUrl.trim()
        if (url.isNotBlank()) {
            val qBook = QIDIAN_BOOK_RE.find(url)
            if (qBook != null) {
                return "qidian:${qBook.groupValues[1]}"
            }
            val jjwxc = JJWXC_NOVEL_RE.find(url)
            if (jjwxc != null) {
                return "jjwxc:${jjwxc.groupValues[1]}"
            }
            val generic = GENERIC_BOOK_PATH_RE.find(url.substringBefore('?').substringBefore('#'))
            if (generic != null) {
                val host = generic.groupValues[1].lowercase(Locale.ROOT)
                    .removePrefix("www.")
                    .removePrefix("m.")
                val path = generic.groupValues[2].lowercase(Locale.ROOT).trimEnd('/')
                if (path.isNotBlank()) {
                    return "site:$host/$path"
                }
            }
        }
        val cleanBook = normalizeBookTitleKey(article.englishTitle)
        if (cleanBook.isNotBlank()) {
            return "title:$cleanBook"
        }
        return null
    }

    fun extractBookKey(article: ArticleEntity): String? = extractBookKey(article.toSummary())

    private fun normalizeBookTitleKey(raw: String): String {
        return raw.trim()
            .replace("《", "")
            .replace("》", "")
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
    }

    /**
     * Parses a chapter number from Chinese numerals (`第一章`, `第十二章`, `第一百零五章`),
     * Arabic numerals (`第24章`, `Chapter 24`, `24. 标题`), or prologue markers (`序章` -> 0).
     */
    fun parseChapterNumber(title: String): Int? {
        val clean = title.trim()
        if (clean.isEmpty()) return null
        if (PROLOGUE_RE.containsMatchIn(clean)) return 0

        CN_CHAPTER_RE.find(clean)?.let { match ->
            val rawNum = match.groupValues[1]
            rawNum.toIntOrNull()?.let { return it }
            parseChineseNumeral(rawNum)?.let { return it }
        }
        EN_CHAPTER_RE.find(clean)?.let { match ->
            match.groupValues[1].toIntOrNull()?.let { return it }
        }
        LEADING_NUM_RE.find(clean)?.let { match ->
            match.groupValues[1].toIntOrNull()?.let { return it }
        }
        return null
    }

    /**
     * Converts Chinese numeral strings (`一`, `十`, `十二`, `一百零五`, `两千三百四十`, `一二三`) to Int.
     */
    fun parseChineseNumeral(raw: String): Int? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        s.toIntOrNull()?.let { return it }

        val digitMap = mapOf(
            '零' to 0, '〇' to 0,
            '一' to 1, '壹' to 1,
            '二' to 2, '两' to 2, '兩' to 2, '贰' to 2,
            '三' to 3, '叁' to 3,
            '四' to 4, '肆' to 4,
            '五' to 5, '伍' to 5,
            '六' to 6, '陆' to 6,
            '七' to 7, '柒' to 7,
            '八' to 8, '捌' to 8,
            '九' to 9, '玖' to 9
        )
        val unitMap = mapOf(
            '十' to 10, '拾' to 10,
            '百' to 100, '佰' to 100,
            '千' to 1000, '仟' to 1000,
            '万' to 10_000, '萬' to 10_000
        )

        if (s.none { it in unitMap }) {
            var acc = 0
            for (ch in s) {
                val d = digitMap[ch] ?: return null
                acc = acc * 10 + d
            }
            return acc
        }

        var total = 0
        var section = 0
        var number = 0
        var lastUnit = 0
        var hadZero = false

        for (ch in s) {
            val digit = digitMap[ch]
            if (digit != null) {
                if (digit == 0) {
                    hadZero = true
                } else {
                    number = digit
                }
                continue
            }
            val unit = unitMap[ch] ?: return null
            if (unit == 10_000) {
                section = (section + number) * unit
                total += section
                section = 0
                number = 0
                lastUnit = unit
                hadZero = false
            } else {
                val factor = if (number == 0 && unit == 10 && section == 0 && total == 0) 1 else number
                section += factor * unit
                number = 0
                lastUnit = unit
                hadZero = false
            }
        }
        if (number > 0) {
            if (!hadZero && lastUnit >= 100 && number < 10) {
                section += number * (lastUnit / 10)
            } else {
                section += number
            }
        }
        return total + section
    }

    fun formatChapterLabel(derivedNumber: Int?, fallbackOrdinal: Int): String {
        return when {
            derivedNumber == 0 -> "Prologue"
            derivedNumber != null && derivedNumber > 0 -> "Ch. $derivedNumber"
            else -> "Ch. $fallbackOrdinal"
        }
    }

    /**
     * Groups online articles (downloaded or opened from the web) into one [OnlineBookGroup]
     * per story, unifying chapters by `seriesId`, Qidian/site book ID, book title, AND
     * `prevChapterUrl`/`nextChapterUrl` chains.
     */
    fun groupOnlineArticles(
        articles: List<ArticleSummary>,
        seriesList: List<SeriesEntity> = emptyList()
    ): List<OnlineBookGroup> {
        val online = articles.filter { it.sourceUrl.isNotBlank() || it.seriesId != null }
        if (online.isEmpty()) return emptyList()

        val n = online.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var cur = x
            while (parent[cur] != r) {
                val next = parent[cur]
                parent[cur] = r
                cur = next
            }
            return r
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }

        val firstByBookKey = HashMap<String, Int>()
        online.forEachIndexed { idx, article ->
            val key = extractBookKey(article)
            if (key != null) {
                val prevIdx = firstByBookKey.putIfAbsent(key, idx)
                if (prevIdx != null) union(prevIdx, idx)
            }
        }

        val idxByNormUrl = HashMap<String, Int>(n * 2)
        online.forEachIndexed { idx, article ->
            val norm = normalizeChapterUrl(article.sourceUrl)
            if (norm.isNotBlank()) idxByNormUrl[norm] = idx
        }
        online.forEachIndexed { idx, article ->
            val nextNorm = normalizeChapterUrl(article.nextChapterUrl)
            if (nextNorm.isNotBlank()) {
                idxByNormUrl[nextNorm]?.let { targetIdx -> union(idx, targetIdx) }
            }
            val prevNorm = normalizeChapterUrl(article.prevChapterUrl)
            if (prevNorm.isNotBlank()) {
                idxByNormUrl[prevNorm]?.let { targetIdx -> union(idx, targetIdx) }
            }
        }

        val seriesById = seriesList.associateBy { it.id }
        val clusters = LinkedHashMap<Int, MutableList<ArticleSummary>>()
        online.forEachIndexed { idx, article ->
            clusters.getOrPut(find(idx)) { mutableListOf() }.add(article)
        }

        return clusters.values.map { rawCluster ->
            buildBookGroup(rawCluster, seriesById)
        }.sortedWith(
            compareByDescending<OnlineBookGroup> { it.lastReadAt }
                .thenByDescending { it.createdAt }
        )
    }

    /**
     * Returns the ordered chapters belonging to the same story as [currentArticle].
     */
    fun findOrderedBookChaptersFor(
        currentArticle: ArticleSummary,
        allArticles: List<ArticleSummary>,
        seriesList: List<SeriesEntity> = emptyList()
    ): List<GroupedChapterItem> {
        if (currentArticle.sourceUrl.isBlank() && currentArticle.seriesId == null) {
            val num = parseChapterNumber(currentArticle.title)
            return listOf(
                GroupedChapterItem(
                    article = currentArticle,
                    derivedNumber = num,
                    displayNumberLabel = formatChapterLabel(num, 1),
                    ordinalIndex = 1
                )
            )
        }
        val groups = groupOnlineArticles(allArticles, seriesList)
        val matched = groups.firstOrNull { g -> g.chapters.any { it.article.id == currentArticle.id } }
        return matched?.chapters ?: listOf(
            GroupedChapterItem(
                article = currentArticle,
                derivedNumber = parseChapterNumber(currentArticle.title),
                displayNumberLabel = formatChapterLabel(parseChapterNumber(currentArticle.title), 1),
                ordinalIndex = 1
            )
        )
    }

    private fun buildBookGroup(
        cluster: List<ArticleSummary>,
        seriesById: Map<Long, SeriesEntity>
    ): OnlineBookGroup {
        val chainRank = computeChainOrder(cluster)

        val parsedNumbers = cluster.associate { it.id to parseChapterNumber(it.title) }
        val sortedArticles = cluster.sortedWith(
            Comparator { a, b ->
                val na = parsedNumbers[a.id]
                val nb = parsedNumbers[b.id]
                if (na != null && nb != null && na != nb) {
                    return@Comparator na.compareTo(nb)
                }
                val ca = chainRank[a.id]
                val cb = chainRank[b.id]
                if (ca != null && cb != null && ca != cb) {
                    return@Comparator ca.compareTo(cb)
                }
                if (a.chapterIndex >= 0 && b.chapterIndex >= 0 && a.chapterIndex != b.chapterIndex) {
                    return@Comparator a.chapterIndex.compareTo(b.chapterIndex)
                }
                a.createdAt.compareTo(b.createdAt)
            }
        )

        val groupedItems = sortedArticles.mapIndexed { idx, article ->
            val num = parsedNumbers[article.id] ?: article.chapterIndex.takeIf { it >= 0 }?.plus(1)
            val ordinal = idx + 1
            GroupedChapterItem(
                article = article,
                derivedNumber = num,
                displayNumberLabel = formatChapterLabel(num, ordinal),
                ordinalIndex = ordinal
            )
        }

        val linkedSeries = cluster.firstNotNullOfOrNull { it.seriesId?.let(seriesById::get) }
        val derivedBookTitle = resolveBookTitle(sortedArticles, linkedSeries)
        val author = linkedSeries?.author?.ifBlank { null }
            ?: sortedArticles.firstNotNullOfOrNull { it.author.trim().ifBlank { null } }
            ?: ""
        val category = linkedSeries?.siteName?.ifBlank { null }
            ?: sortedArticles.firstNotNullOfOrNull { it.category.trim().ifBlank { null } }
            ?: "Web"
        val activeChapter = groupedItems
            .filter { it.article.lastReadAt > 0L }
            .maxByOrNull { it.article.lastReadAt }
            ?: groupedItems.first()
        val latestChapter = groupedItems.last()

        val groupKey = linkedSeries?.let { "series:${it.id}" }
            ?: sortedArticles.firstNotNullOfOrNull { extractBookKey(it) }
            ?: "article:${sortedArticles.first().id}"

        val resolvedCoverKey = listOfNotNull(
            linkedSeries?.sourceUrl?.let(::deriveQidianCoverUrl)?.ifBlank { null },
            sortedArticles.firstNotNullOfOrNull { deriveQidianCoverUrl(it.sourceUrl).ifBlank { null } },
            linkedSeries?.coverKey?.takeIf(::isRemoteCoverUrl),
            sortedArticles.firstNotNullOfOrNull { it.coverKey.takeIf(::isRemoteCoverUrl) }
        ).firstOrNull() ?: linkedSeries?.coverKey ?: activeChapter.article.coverKey

        return OnlineBookGroup(
            groupKey = groupKey,
            bookTitle = derivedBookTitle,
            author = author,
            category = category,
            coverKey = resolvedCoverKey,
            hskLevel = activeChapter.article.hskLevel,
            seriesId = linkedSeries?.id ?: sortedArticles.firstNotNullOfOrNull { it.seriesId },
            chapters = groupedItems,
            activeChapter = activeChapter,
            latestChapter = latestChapter,
            isBookmarked = sortedArticles.any { it.isBookmarked },
            totalCharacters = sortedArticles.sumOf { it.characterCount },
            lastReadAt = sortedArticles.maxOfOrNull { it.lastReadAt } ?: 0L,
            createdAt = sortedArticles.maxOfOrNull { it.createdAt } ?: 0L
        )
    }

    private fun resolveBookTitle(
        sortedArticles: List<ArticleSummary>,
        linkedSeries: SeriesEntity?
    ): String {
        val seriesTitle = linkedSeries?.title?.trim()
        if (!seriesTitle.isNullOrEmpty()) return seriesTitle

        val titleCounts = sortedArticles
            .map { it.englishTitle.trim().replace("《", "").replace("》", "") }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
        val bestEnglishTitle = titleCounts.maxByOrNull { it.value }?.key
        if (!bestEnglishTitle.isNullOrBlank()) return bestEnglishTitle

        val firstTitle = sortedArticles.first().title.trim()
        if (sortedArticles.size == 1) return firstTitle
        val site = sortedArticles.first().category.ifBlank { "Web" }
        return "$site · $firstTitle"
    }

    private fun computeChainOrder(cluster: List<ArticleSummary>): Map<Long, Int> {
        if (cluster.size <= 1) return emptyMap()
        val byNormUrl = HashMap<String, ArticleSummary>()
        cluster.forEach { art ->
            val norm = normalizeChapterUrl(art.sourceUrl)
            if (norm.isNotBlank()) byNormUrl[norm] = art
        }

        val nextById = HashMap<Long, Long>()
        val hasIncoming = HashSet<Long>()
        cluster.forEach { art ->
            val nextNorm = normalizeChapterUrl(art.nextChapterUrl)
            val nextTarget = byNormUrl[nextNorm]
            if (nextTarget != null && nextTarget.id != art.id) {
                nextById[art.id] = nextTarget.id
                hasIncoming.add(nextTarget.id)
            }
            val prevNorm = normalizeChapterUrl(art.prevChapterUrl)
            val prevTarget = byNormUrl[prevNorm]
            if (prevTarget != null && prevTarget.id != art.id && !nextById.containsKey(prevTarget.id)) {
                nextById[prevTarget.id] = art.id
                hasIncoming.add(art.id)
            }
        }
        if (nextById.isEmpty()) return emptyMap()

        val heads = cluster.filter { it.id !in hasIncoming }.sortedBy { it.createdAt }
        val rank = HashMap<Long, Int>()
        var cursorRank = 0
        val visited = HashSet<Long>()

        for (head in heads) {
            var cur: Long? = head.id
            while (cur != null && visited.add(cur)) {
                rank[cur] = cursorRank++
                cur = nextById[cur]
            }
        }
        return rank
    }
}
