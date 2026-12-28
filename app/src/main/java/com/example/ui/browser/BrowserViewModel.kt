package com.example.ui.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.dictionary.PinyinUtils
import com.example.data.repository.HanScrollRepository
import com.example.data.repository.ParsedChapterItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder

enum class SiteCategory {
    FEATURED,
    GRADED_READERS,
    WEB_NOVELS,
    NATIVE_READING
}

data class QuickSite(
    val id: String,
    val title: String,
    val subtitle: String,
    val hskRange: String,
    val hskTier: Int,
    val category: SiteCategory,
    val badge: String,
    val url: String,
    val featured: Boolean = false
)

data class BrowserUiState(
    val currentUrl: String = "",
    val pageTitle: String = "",
    val addressInput: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val errorMessage: String? = null,
    val isExtracting: Boolean = false,
    val isSavingSeries: Boolean = false,
    val extractionNotice: String? = null,
    val pendingLoadUrl: String? = null,
    val reloadSignal: Int = 0,
    val isDesktopMode: Boolean = false
) {
    val isQidianPage: Boolean
        get() = currentUrl.contains("qidian.com", ignoreCase = true)

    val quickSites: List<QuickSite> = DEFAULT_QUICK_SITES
}

private val DEFAULT_QUICK_SITES = listOf(
    QuickSite(
        id = "qidian_mobile",
        title = "起点中文网 · Qidian",
        subtitle = "Chinese web novels",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.FEATURED,
        badge = "Primary",
        url = "https://m.qidian.com/",
        featured = true
    ),
    // Graded Readers & Learner Sites (HSK 1–6)
    QuickSite(
        id = "chinese_graded_reader",
        title = "ChineseGradedReader",
        subtitle = "Strict beginner vocabulary short stories",
        hskRange = "HSK 1–3",
        hskTier = 1,
        category = SiteCategory.GRADED_READERS,
        badge = "Graded",
        url = "https://chinesegradedreader.com/"
    ),
    QuickSite(
        id = "mandarin_bean",
        title = "Mandarin Bean",
        subtitle = "Free leveled short stories & reading lessons",
        hskRange = "HSK 1–6",
        hskTier = 2,
        category = SiteCategory.GRADED_READERS,
        badge = "Graded",
        url = "https://mandarinbean.com/"
    ),
    QuickSite(
        id = "studycli_readers",
        title = "CLI Graded Readers",
        subtitle = "Curated graded stories organized by HSK level",
        hskRange = "HSK 1–6",
        hskTier = 2,
        category = SiteCategory.GRADED_READERS,
        badge = "Graded",
        url = "https://studycli.org/chinese-resources/graded-readers/"
    ),
    QuickSite(
        id = "hsk_reading",
        title = "HSK Reading",
        subtitle = "Short passages & dialogues sorted by HSK tier",
        hskRange = "HSK 1–6",
        hskTier = 2,
        category = SiteCategory.GRADED_READERS,
        badge = "Graded",
        url = "https://hskreading.com/"
    ),
    QuickSite(
        id = "chinese_reading_practice",
        title = "Chinese Reading Practice",
        subtitle = "Short stories, fables, jokes & cultural essays",
        hskRange = "HSK 2–5",
        hskTier = 3,
        category = SiteCategory.GRADED_READERS,
        badge = "Stories",
        url = "https://chinesereadingpractice.com/"
    ),
    QuickSite(
        id = "gushi365",
        title = "故事365 · Children's Stories",
        subtitle = "Native fairy tales, fables & bedtime stories",
        hskRange = "HSK 3–4",
        hskTier = 3,
        category = SiteCategory.GRADED_READERS,
        badge = "Fables",
        url = "https://www.gushi365.com/"
    ),
    // Web Novels & Qidian
    QuickSite(
        id = "jjwxc",
        title = "晋江文学城 · JJWXC",
        subtitle = "Modern romance, slice-of-life & light web fiction",
        hskRange = "HSK 4–6",
        hskTier = 4,
        category = SiteCategory.WEB_NOVELS,
        badge = "Novels",
        url = "https://m.jjwxc.net/"
    ),
    QuickSite(
        id = "qidian_rank",
        title = "Qidian Rankings",
        subtitle = "Top trending & monthly ticket charts",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.WEB_NOVELS,
        badge = "Qidian",
        url = "https://m.qidian.com/rank/"
    ),
    QuickSite(
        id = "qidian_search",
        title = "Qidian Search",
        subtitle = "Find books by title or author",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.WEB_NOVELS,
        badge = "Qidian",
        url = "https://m.qidian.com/soushu/"
    ),
    QuickSite(
        id = "qidian_free",
        title = "Qidian Free Books",
        subtitle = "Free & limited-time readable chapters",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.WEB_NOVELS,
        badge = "Qidian",
        url = "https://m.qidian.com/free/"
    ),
    QuickSite(
        id = "qidian_desktop",
        title = "Qidian Desktop",
        subtitle = "Full web catalog (www.qidian.com)",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.WEB_NOVELS,
        badge = "Desktop",
        url = "https://www.qidian.com/"
    ),
    // News, Literature & Classics
    QuickSite(
        id = "chinanews",
        title = "中国新闻网",
        subtitle = "Daily Chinese news articles",
        hskRange = "HSK 5–6",
        hskTier = 5,
        category = SiteCategory.NATIVE_READING,
        badge = "News",
        url = "https://m.chinanews.com/"
    ),
    QuickSite(
        id = "gushiwen",
        title = "古诗文网",
        subtitle = "Classical poetry & essays",
        hskRange = "HSK 6+",
        hskTier = 6,
        category = SiteCategory.NATIVE_READING,
        badge = "Classics",
        url = "https://m.gushiwen.cn/"
    ),
    QuickSite(
        id = "wikisource",
        title = "维基文库",
        subtitle = "Public domain Chinese literature",
        hskRange = "HSK 6+",
        hskTier = 6,
        category = SiteCategory.NATIVE_READING,
        badge = "Library",
        url = "https://zh.wikisource.org/"
    )
)

class BrowserViewModel(
    private val repository: HanScrollRepository,
    initialUrl: String? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        if (!initialUrl.isNullOrBlank()) {
            val normalized = normalizeInputToUrl(initialUrl)
            BrowserUiState(
                currentUrl = normalized,
                addressInput = normalized,
                pendingLoadUrl = normalized,
                isLoading = true
            )
        } else {
            BrowserUiState()
        }
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    fun onAddressInputChanged(value: String) {
        _uiState.update { it.copy(addressInput = value) }
    }

    fun submitAddress() {
        val raw = _uiState.value.addressInput.trim()
        if (raw.isEmpty()) return
        openUrl(normalizeInputToUrl(raw))
    }

    fun openUrl(url: String) {
        val clean = url.trim()
        if (clean.isEmpty()) return
        val normalized = normalizeInputToUrl(clean)
        _uiState.update {
            it.copy(
                currentUrl = normalized,
                addressInput = normalized,
                pendingLoadUrl = normalized,
                errorMessage = null,
                extractionNotice = null,
                isLoading = true,
                progress = 10
            )
        }
    }

    fun consumePendingLoadUrl() {
        _uiState.update { it.copy(pendingLoadUrl = null) }
    }

    fun goHome() {
        _uiState.update {
            it.copy(
                currentUrl = "",
                pageTitle = "",
                addressInput = "",
                pendingLoadUrl = null,
                isLoading = false,
                progress = 0,
                canGoBack = false,
                canGoForward = false,
                errorMessage = null,
                extractionNotice = null
            )
        }
    }

    fun triggerReload() {
        _uiState.update {
            it.copy(
                reloadSignal = it.reloadSignal + 1,
                errorMessage = null,
                isLoading = true
            )
        }
    }

    fun toggleDesktopMode() {
        _uiState.update {
            val next = !it.isDesktopMode
            it.copy(
                isDesktopMode = next,
                reloadSignal = if (it.currentUrl.isNotBlank()) it.reloadSignal + 1 else it.reloadSignal,
                extractionNotice = if (next) "Desktop view enabled" else "Mobile view enabled"
            )
        }
    }

    fun onPageStarted(url: String) {
        _uiState.update {
            it.copy(
                currentUrl = url,
                addressInput = url,
                isLoading = true,
                errorMessage = null
            )
        }
    }

    fun onPageFinished(url: String, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(
                currentUrl = url.ifBlank { it.currentUrl },
                addressInput = url.ifBlank { it.addressInput },
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = canGoForward
            )
        }
    }

    fun onHistoryUpdated(canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update {
            it.copy(canGoBack = canGoBack, canGoForward = canGoForward)
        }
    }

    fun onProgressChanged(progress: Int) {
        _uiState.update {
            it.copy(
                progress = progress.coerceIn(0, 100),
                isLoading = progress < 100
            )
        }
    }

    fun onPageTitleReceived(title: String) {
        _uiState.update { it.copy(pageTitle = title.trim()) }
    }

    fun onPageError(description: String) {
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = description.ifBlank { "Unable to load page." }
            )
        }
    }

    fun beginExtracting() {
        _uiState.update { it.copy(isExtracting = true, extractionNotice = null) }
    }

    fun beginSavingSeries() {
        _uiState.update { it.copy(isSavingSeries = true, extractionNotice = null) }
    }

    fun clearNotice() {
        _uiState.update { it.copy(extractionNotice = null) }
    }

    fun handleExtractedSeriesJson(rawJsResult: String?) {
        if (rawJsResult.isNullOrBlank() || rawJsResult == "null") {
            _uiState.update {
                it.copy(
                    isSavingSeries = false,
                    extractionNotice = "Open a book or catalog page to save a series."
                )
            }
            return
        }

        val parsed: JSONObject = try {
            val tok = JSONTokener(rawJsResult).nextValue()
            when (tok) {
                is String -> JSONObject(tok)
                is JSONObject -> tok
                else -> throw IllegalArgumentException("Unexpected JS payload")
            }
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    isSavingSeries = false,
                    extractionNotice = "Could not read series info from this page."
                )
            }
            return
        }

        val title = parsed.optString("seriesTitle").trim().ifBlank { _uiState.value.pageTitle.ifBlank { "Saved Series" } }
        val author = parsed.optString("author").trim()
        val siteName = parsed.optString("siteName").trim().ifBlank { "Web" }
        val coverUrl = parsed.optString("coverUrl").trim()
        val sourceUrl = parsed.optString("sourceUrl").trim().ifBlank { _uiState.value.currentUrl }
        val catalogUrl = parsed.optString("catalogUrl").trim().ifBlank { sourceUrl }
        val chaptersArray = parsed.optJSONArray("chapters")

        val chapters = mutableListOf<ParsedChapterItem>()
        if (chaptersArray != null) {
            for (i in 0 until chaptersArray.length()) {
                val obj = chaptersArray.optJSONObject(i) ?: continue
                val cTitle = obj.optString("title").trim()
                val cUrl = obj.optString("url").trim()
                val isVip = obj.optBoolean("isVip", false)
                if (cTitle.isNotBlank() && cUrl.startsWith("http")) {
                    chapters.add(ParsedChapterItem(title = cTitle, url = cUrl, isVipLocked = isVip))
                }
            }
        }

        viewModelScope.launch {
            repository.saveOrUpdateSeries(
                title = title,
                author = author,
                sourceUrl = sourceUrl,
                catalogUrl = catalogUrl,
                siteName = siteName,
                chapters = chapters,
                coverUrl = coverUrl
            )
            val msg = if (chapters.isNotEmpty()) {
                "Saved \"$title\" (${chapters.size} chapters) to Library."
            } else {
                "Saved \"$title\" — open its catalog/TOC page to capture chapter list."
            }
            _uiState.update { it.copy(isSavingSeries = false, extractionNotice = msg) }
        }
    }

    fun handleExtractedJson(rawJsResult: String?, onOpenReader: (Long) -> Unit) {
        if (rawJsResult.isNullOrBlank() || rawJsResult == "null") {
            _uiState.update {
                it.copy(
                    isExtracting = false,
                    extractionNotice = "Open a chapter page first, then tap Read."
                )
            }
            return
        }

        val parsed: JSONObject = try {
            val tok = JSONTokener(rawJsResult).nextValue()
            when (tok) {
                is String -> JSONObject(tok)
                is JSONObject -> tok
                else -> throw IllegalArgumentException("Unexpected JS payload")
            }
        } catch (_: Exception) {
            _uiState.update {
                it.copy(
                    isExtracting = false,
                    extractionNotice = "Could not parse this page. Wait for it to finish loading and try again."
                )
            }
            return
        }

        val title = parsed.optString("title").trim()
        val bookTitle = parsed.optString("bookTitle").trim()
        val author = parsed.optString("author").trim()
        val coverUrl = parsed.optString("coverUrl").trim()
        val body = parsed.optString("body").trim()
        val cjkCount = parsed.optInt("cjkCount", PinyinUtils.countCjkChars(body))
        val sourceUrl = parsed.optString("sourceUrl").ifBlank { _uiState.value.currentUrl }
        val nextChapterUrl = parsed.optString("nextChapterUrl").trim()
        val prevChapterUrl = parsed.optString("prevChapterUrl").trim()
        val isVipLocked = parsed.optBoolean("isVipLocked", false)

        if (isVipLocked) {
            _uiState.update {
                it.copy(
                    isExtracting = false,
                    extractionNotice = "This Qidian chapter looks VIP-locked. Sign in or unlock it in the browser first."
                )
            }
            return
        }

        if (cjkCount < 40 || body.isBlank()) {
            _uiState.update {
                it.copy(
                    isExtracting = false,
                    extractionNotice = "No chapter text found here yet. Navigate to a chapter page and tap Read."
                )
            }
            return
        }

        val isQidian = sourceUrl.contains("qidian.com", ignoreCase = true)
        val estimatedHsk = estimateHskFromLengthAndSource(cjkCount, isQidian)

        viewModelScope.launch {
            val articleId = repository.importArticle(
                title = title.ifBlank { _uiState.value.pageTitle.ifBlank { "Web Chapter" } },
                body = body,
                englishTitle = bookTitle,
                author = author,
                sourceUrl = sourceUrl,
                category = if (isQidian) "Qidian" else "Web",
                hskLevel = estimatedHsk,
                nextChapterUrl = nextChapterUrl,
                prevChapterUrl = prevChapterUrl,
                coverUrl = coverUrl
            )
            _uiState.update { it.copy(isExtracting = false, extractionNotice = null) }
            onOpenReader(articleId)
        }
    }

    private fun estimateHskFromLengthAndSource(cjkCount: Int, isQidian: Boolean): Int {
        if (isQidian) return 5
        return when {
            cjkCount < 250 -> 2
            cjkCount < 600 -> 3
            cjkCount < 1400 -> 4
            else -> 5
        }
    }

    companion object {
        fun normalizeInputToUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "https://m.qidian.com/"
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return trimmed
            }
            val looksLikeDomain = !trimmed.contains(' ') &&
                trimmed.contains('.') &&
                trimmed.none { it.code > 127 }
            return if (looksLikeDomain) {
                "https://$trimmed"
            } else {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                "https://m.qidian.com/soushu/$encoded.html"
            }
        }
    }
}
