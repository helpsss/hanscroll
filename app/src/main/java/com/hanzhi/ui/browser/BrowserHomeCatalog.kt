package com.hanzhi.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.HskRangeBadge
import com.hanzhi.ui.theme.NewsreaderFontFamily

enum class SiteCategory {
    FEATURED,
    GRADED_READERS,
    WEB_NOVELS,
    NATIVE_READING
}

@Immutable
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

val DEFAULT_QUICK_SITES: List<QuickSite> = listOf(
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

@Composable
internal fun QuickSitesHub(
    sites: List<QuickSite>,
    onSelectSite: (QuickSite) -> Unit
) {
    val featured = sites.firstOrNull { it.featured }
    val gradedReaders = sites.filter { !it.featured && it.category == SiteCategory.GRADED_READERS }
    val webNovels = sites.filter { !it.featured && it.category == SiteCategory.WEB_NOVELS }
    val nativeSites = sites.filter { !it.featured && it.category == SiteCategory.NATIVE_READING }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "browser_hub_header") {
                Text(
                    text = "Browser",
                    style = MaterialTheme.typography.headlineMedium,
                    fontFamily = NewsreaderFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            if (featured != null) {
                item(key = featured.id) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { onSelectSite(featured) }
                            .testTag("quick_site_${featured.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "起",
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = featured.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "m.qidian.com",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                HskRangeBadge(
                                    label = featured.hskRange,
                                    level = featured.hskTier
                                )
                            }
                            Text(
                                text = featured.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onSelectSite(featured) },
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.testTag("open_qidian_button")
                                ) {
                                    Text("Open", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            if (gradedReaders.isNotEmpty()) {
                item(key = "graded_section_label") {
                    Text(
                        text = "Graded Readers & Learner Sites",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(gradedReaders, key = { it.id }) { site ->
                    QuickSiteRow(site = site, onClick = { onSelectSite(site) })
                }
            }

            if (webNovels.isNotEmpty()) {
                item(key = "qidian_section_label") {
                    Text(
                        text = "Web Novels & Qidian",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(webNovels, key = { it.id }) { site ->
                    QuickSiteRow(site = site, onClick = { onSelectSite(site) })
                }
            }

            if (nativeSites.isNotEmpty()) {
                item(key = "other_section_label") {
                    Text(
                        text = "News, Literature & Classics",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(nativeSites, key = { it.id }) { site ->
                    QuickSiteRow(site = site, onClick = { onSelectSite(site) })
                }
            }
        }
    }
}

@Composable
private fun QuickSiteRow(
    site: QuickSite,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("quick_site_${site.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = site.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = site.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HskRangeBadge(
                label = site.hskRange,
                level = site.hskTier
            )
        }
    }
}
