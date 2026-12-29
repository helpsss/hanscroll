package com.hanzhi.data.remote

import com.hanzhi.data.local.ChapterGrouping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

data class FetchedArticle(
    val title: String,
    val body: String,
    val sourceUrl: String,
    val bookTitle: String = "",
    val author: String = "",
    val coverUrl: String = "",
    val nextChapterUrl: String = "",
    val prevChapterUrl: String = "",
    val isVipLocked: Boolean = false
)

class ArticleFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun fetchFromUrl(
        rawUrl: String,
        cookieHeader: String? = null
    ): Result<FetchedArticle> = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = normalizeUrl(rawUrl)
            val requestBuilder = Request.Builder()
                .url(normalizedUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            if (!cookieHeader.isNullOrBlank()) {
                requestBuilder.header("Cookie", cookieHeader)
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Could not load page (HTTP ${response.code}).")
                    )
                }
                val bytes = response.body?.bytes()
                    ?: return@withContext Result.failure(IllegalStateException("The page returned empty content."))

                val contentType = response.header("Content-Type")
                val charset = detectCharset(contentType, bytes)
                val html = String(bytes, charset)

                val extracted = if (contentType?.contains("text/plain", ignoreCase = true) == true) {
                    FetchedArticle(
                        title = normalizedUrl.substringAfterLast('/').ifBlank { "Imported text" },
                        body = html.trim(),
                        sourceUrl = normalizedUrl
                    )
                } else {
                    extractReadableArticle(html, normalizedUrl)
                }

                if (extracted.isVipLocked) {
                    return@withContext Result.success(extracted)
                }
                if (extracted.body.length < 15) {
                    Result.failure(
                        IllegalStateException("No readable article text was found on that page. Open it in the built-in Browser and tap Read.")
                    )
                } else {
                    Result.success(extracted)
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Failed to fetch article from URL.")
            )
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "Please enter a web URL." }
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun resolveUrl(base: String, href: String): String {
        val clean = href.trim()
        if (clean.isEmpty() || clean.startsWith("javascript:", true) || clean == "#") return ""
        return try {
            URI(base).resolve(clean).toString()
        } catch (_: Exception) {
            ""
        }
    }

    private fun detectCharset(contentType: String?, bytes: ByteArray): Charset {
        val headerMatch = contentType?.let {
            Regex("charset=([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)
        }
        val candidate = headerMatch ?: run {
            val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1)
            Regex("charset\\s*=\\s*[\"']?([A-Za-z0-9_\\-]+)", RegexOption.IGNORE_CASE)
                .find(head)?.groupValues?.get(1)
        }
        return try {
            when (candidate?.lowercase()) {
                "gb2312", "gbk" -> Charset.forName("GBK")
                "gb18030" -> Charset.forName("GB18030")
                "big5" -> Charset.forName("Big5")
                null -> Charsets.UTF_8
                else -> Charset.forName(candidate)
            }
        } catch (_: Exception) {
            Charsets.UTF_8
        }
    }

    private fun extractMetaContent(html: String, vararg names: String): String {
        val joined = names.joinToString("|") { Regex.escape(it) }
        val patterns = listOf(
            """<meta[^>]+(?:property|name)\s*=\s*["'](?:$joined)["'][^>]+content\s*=\s*["']([^"']+)["']""",
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:$joined)["']"""
        )
        for (pat in patterns) {
            val found = Regex(pat, RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            if (!found.isNullOrBlank()) {
                return decodeEntities(found).trim()
            }
        }
        return ""
    }

    private fun extractReadableArticle(html: String, url: String): FetchedArticle {
        val titleMatch = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)
        val fullDocTitle = titleMatch?.groupValues?.get(1)
            ?.let(::stripHtmlTags)
            ?.let(::decodeEntities)
            ?.trim()
            .orEmpty()

        // 1. Prefer structured OpenGraph novel metadata & embedded SSR JSON (Qidian / web-novel sites)
        var bookTitle = extractMetaContent(html, "og:novel:book_name", "og:novel:title")
        var author = extractMetaContent(html, "og:novel:author", "author")
        var chapterTitle = extractMetaContent(html, "og:novel:chapter_name")

        if (chapterTitle.isBlank()) {
            chapterTitle = Regex("""["']chapterInfo["']\s*:\s*\{[^\}]{0,600}["'](?:chapterName|cName|title)["']\s*:\s*["']([^"']{1,80})["']""")
                .find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim().orEmpty()
        }
        if (chapterTitle.isBlank()) {
            chapterTitle = Regex("""["'](?:chapterName|cName)["']\s*:\s*["']([^"']{1,80})["']""")
                .find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim().orEmpty()
        }
        if (bookTitle.isBlank()) {
            bookTitle = Regex("""["']bookInfo["']\s*:\s*\{[^\}]{0,500}["'](?:bookName|bookTitle|novelName)["']\s*:\s*["']([^"']{1,60})["']""")
                .find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim().orEmpty()
        }
        if (bookTitle.isBlank()) {
            bookTitle = Regex("""["'](?:bookName|bookTitle|novelName)["']\s*:\s*["']([^"']{1,60})["']""")
                .find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim().orEmpty()
        }
        if (author.isBlank()) {
            author = Regex("""["'](?:authorName|author)["']\s*:\s*["']([^"']{1,40})["']""")
                .find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim().orEmpty()
        }

        // 2. Clean heading <h1> inside body when structured chapterName isn't present
        if (chapterTitle.isBlank()) {
            val h1 = Regex("""<h1[^>]*>(.*?)</h1>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)
                ?.let(::stripHtmlTags)
                ?.let(::decodeEntities)
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            if (h1.length in 2..80 && !ChapterGrouping.isSeoBoilerplateTitle(h1)) {
                chapterTitle = h1
            }
        }

        // 3. Fallback to <title> (without breaking hyphenated English titles like "High-Speed Rail Travel")
        val fallbackDocTitle = fullDocTitle
            .substringBefore(" - ")
            .substringBefore(" | ")
            .substringBefore("_")
            .trim()
        if (bookTitle.isBlank()) {
            val guillemet = Regex("""《([^《》]{1,40})》""").find(fullDocTitle)?.groupValues?.get(1)?.trim()
            if (!guillemet.isNullOrBlank()) {
                bookTitle = guillemet
            } else if (!ChapterGrouping.isSeoBoilerplateTitle(fullDocTitle)) {
                val parts = fullDocTitle.split(Regex("""[|_]|\s+[-–—]\s+"""))
                    .map { it.trim() }
                    .filter { p -> p.length >= 2 && !ChapterGrouping.isSeoBoilerplateTitle(p) }
                if (parts.size >= 2) {
                    val alt = if (parts[0] == fallbackDocTitle) parts[1] else parts[0]
                    if (alt != fallbackDocTitle && alt.length <= 45) bookTitle = alt
                }
            }
        }
        val rawTitleCandidate = chapterTitle.ifBlank { fullDocTitle.ifBlank { fallbackDocTitle } }

        // Extract next / previous chapter links BEFORE stripping <nav>/<footer>
        var nextUrl = ""
        var prevUrl = ""
        val isQidian = url.contains("qidian.com", ignoreCase = true)
        val anchorRegex = Regex(
            """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (m in anchorRegex.findAll(html)) {
            val fullTag = m.value
            val href = resolveUrl(url, m.groupValues[1])
            if (href.isEmpty() || href == url) continue
            val label = decodeEntities(stripHtmlTags(m.groupValues[2])).replace(Regex("\\s+"), " ").trim()
            if (nextUrl.isEmpty() && (
                    label.contains("下一章") || label.contains("下章") ||
                        label.contains("下一节") || label.contains("下一页") ||
                        Regex("chapterNext|btnNext|next[-_]?chapter|pb_next|pt_next|qd_R109", RegexOption.IGNORE_CASE).containsMatchIn(fullTag)
                    )
            ) {
                nextUrl = href
            }
            if (prevUrl.isEmpty() && (
                    label.contains("上一章") || label.contains("上章") ||
                        label.contains("上一节") || label.contains("上一页") ||
                        Regex("chapterPrev|btnPrev|prev[-_]?chapter|pb_prev|pt_prev|qd_R107", RegexOption.IGNORE_CASE).containsMatchIn(fullTag)
                    )
            ) {
                prevUrl = href
            }
            if (nextUrl.isNotEmpty() && prevUrl.isNotEmpty()) break
        }

        // Qidian SSR JSON fallback (next/prev numeric chapter IDs inside vite-plugin-ssr_pageContext / g_data)
        if (isQidian && (nextUrl.isEmpty() || prevUrl.isEmpty())) {
            val pathMatch = Regex("""/chapter/(\d+)/(\d+)""").find(url)
            val bookId = pathMatch?.groupValues?.get(1)
            val curChapId = pathMatch?.groupValues?.get(2)
            val hostPrefix = if (url.contains("www.qidian.com", true)) "https://www.qidian.com" else "https://m.qidian.com"
            if (!bookId.isNullOrBlank()) {
                if (nextUrl.isEmpty()) {
                    val nUrl = Regex("""["']?(?:nextChapterUrl|nextUrl)["']?\s*[:=]\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.get(1)?.replace("\\u002F", "/")?.replace("\\/", "/")
                    if (!nUrl.isNullOrBlank()) nextUrl = resolveUrl(url, nUrl)
                }
                if (nextUrl.isEmpty()) {
                    val nid = Regex("""["']?(?:nextChapterId|nextCid|nextId|"next")(?:\s*:\s*|\s*=\s*)["']?(\d{5,})["']?""")
                        .find(html)?.groupValues?.get(1)
                    if (!nid.isNullOrBlank() && nid != curChapId) {
                        nextUrl = "$hostPrefix/chapter/$bookId/$nid/"
                    }
                }
                if (prevUrl.isEmpty()) {
                    val pUrl = Regex("""["']?(?:prevChapterUrl|prevUrl)["']?\s*[:=]\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(html)?.groupValues?.get(1)?.replace("\\u002F", "/")?.replace("\\/", "/")
                    if (!pUrl.isNullOrBlank()) prevUrl = resolveUrl(url, pUrl)
                }
                if (prevUrl.isEmpty()) {
                    val pid = Regex("""["']?(?:prevChapterId|prevCid|prevId|"prev")(?:\s*:\s*|\s*=\s*)["']?(\d{5,})["']?""")
                        .find(html)?.groupValues?.get(1)
                    if (!pid.isNullOrBlank() && pid != curChapId) {
                        prevUrl = "$hostPrefix/chapter/$bookId/$pid/"
                    }
                }
            }
        }
        var cleaned = html
            .replace(Regex("<(script|style|noscript|svg|nav|header|footer|aside|form)[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "\n")
            .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")

        // Prefer non-nested semantic containers first; avoid truncating nested <div> containers on short stories
        val containerPatterns = listOf(
            """<main[^>]*class=["'][^"']*content[^"']*["'][^>]*>(.*?)</main>""",
            """<article[^>]*>(.*?)</article>""",
            """<main[^>]*>(.*?)</main>""",
            """<div[^>]*class=["'][^"']*read-content[^"']*["'][^>]*>(.*?)</div>""",
            """<div[^>]*id=["']?(?:chaptercontent|content|nr1)["']?[^>]*>(.*?)</div>"""
        )
        for (pat in containerPatterns) {
            val found = Regex(pat, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(cleaned)?.groupValues?.get(1)
            val cjkLen = found?.count { it in '\u4E00'..'\u9FFF' } ?: 0
            if (found != null && cjkLen >= 15) {
                cleaned = found
                break
            }
        }

        val paragraphRegex = Regex("<(p|blockquote)[^>]*>(.*?)</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val paragraphs = paragraphRegex.findAll(cleaned)
            .map { decodeEntities(stripHtmlTags(it.groupValues[2])).replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 4 && !it.contains("下载起点") && !it.contains("打开App") }
            .toList()
        val paragraphCjkCount = paragraphs.sumOf { p -> p.count { it in '\u4E00'..'\u9FFF' } }

        val rawBody = if (paragraphs.size >= 2 || (paragraphs.isNotEmpty() && paragraphCjkCount >= 15)) {
            paragraphs.joinToString("\n\n")
        } else {
            val withBreaks = cleaned.replace(Regex("<(br|p|div|/p|/div|/li|/h[1-6])[^>]*>", RegexOption.IGNORE_CASE), "\n")
            stripHtmlTags(withBreaks)
                .let(::decodeEntities)
                .split(Regex("\n+"))
                .map { it.trim() }
                .filter { it.length >= 6 && !it.contains("下载起点") }
                .joinToString("\n\n")
        }
        var body = ChapterGrouping.sanitizeExtractedBody(rawBody)
        val bodyLines = body.split("\n\n").filter { it.isNotBlank() }
        val cleanedMeta = ChapterGrouping.cleanWebTitleMetadata(
            rawTitle = rawTitleCandidate,
            rawBookTitle = bookTitle,
            rawAuthor = author,
            bodyFirstLine = bodyLines.firstOrNull().orEmpty()
        )
        if (bodyLines.size >= 2 &&
            ChapterGrouping.cleanChapterTitle(bodyLines.first()) == cleanedMeta.chapterTitle
        ) {
            body = bodyLines.drop(1).joinToString("\n\n")
        }

        val isVipLocked = isQidian && body.length < 350 &&
            (html.contains("订阅本章") || html.contains("VIP章节") || html.contains("开通会员"))

        val validatedNext = if (ChapterGrouping.isValidChapterUrl(nextUrl, url)) nextUrl else ""
        val validatedPrev = if (ChapterGrouping.isValidChapterUrl(prevUrl, url)) prevUrl else ""
        val extractedCoverUrl = extractCoverUrl(html, url)

        return FetchedArticle(
            title = cleanedMeta.chapterTitle.ifBlank { "Imported Web Article" }.take(80),
            body = body.take(60_000),
            sourceUrl = url,
            bookTitle = cleanedMeta.bookTitle.take(60),
            author = cleanedMeta.author.take(40),
            coverUrl = extractedCoverUrl,
            nextChapterUrl = validatedNext,
            prevChapterUrl = validatedPrev,
            isVipLocked = isVipLocked
        )
    }

    private fun extractCoverUrl(html: String, pageUrl: String): String {
        fun cleanCandidate(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val unescaped = decodeEntities(raw.replace("\\u002F", "/").replace("\\/", "/")).trim()
            val abs = resolveUrl(pageUrl, unescaped)
            if (!ChapterGrouping.isRemoteCoverUrl(abs)) return ""
            val lower = abs.lowercase()
            if (lower.contains("favicon") || lower.contains("logo") || lower.contains("avatar") || lower.contains("qrcode")) {
                return ""
            }
            return abs
        }

        // 1. Qidian / Yuewen CDN book cover (fast & reliable from book ID)
        val qidianCover = ChapterGrouping.deriveQidianCoverUrl(pageUrl)
        if (qidianCover.isNotBlank()) return qidianCover

        // 2. OpenGraph / Twitter image metadata
        val metaPatterns = listOf(
            """<meta[^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image|og:novel:image)["'][^>]+content\s*=\s*["']([^"']+)["']""",
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["'](?:og:image|twitter:image|og:novel:image)["']"""
        )
        for (pat in metaPatterns) {
            val found = Regex(pat, RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            val resolved = cleanCandidate(found)
            if (resolved.isNotBlank()) return resolved
        }

        // 3. Embedded JSON bookCover / coverUrl fields
        val jsonCover = Regex("""["'](?:bookCover|coverUrl|bookImg|coverImg)["']\s*:\s*["']([^"']{6,300})["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.get(1)
        val resolvedJson = cleanCandidate(jsonCover)
        if (resolvedJson.isNotBlank()) return resolvedJson

        // 4. Common Chinese webnovel cover <img> containers
        val imgCover = Regex(
            """(?:id|class)\s*=\s*["'][^"']*(?:fmimg|book-?cover|book-?img|novel-?cover)[^"']*["'][^>]*>[\s\S]{0,400}?<img[^>]+(?:data-original|data-src|src)\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(html)?.groupValues?.get(1)
        return cleanCandidate(imgCover)
    }

    private fun stripHtmlTags(input: String): String {
        return input.replace(Regex("<[^>]+>"), "")
    }

    private fun decodeEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&mdash;", "—")
            .replace("&hellip;", "…")
            .replace(Regex("&#(\\d+);")) { match ->
                match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
            }
    }
}
