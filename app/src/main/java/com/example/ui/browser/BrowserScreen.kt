package com.example.ui.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.NewsreaderFontFamily

private const val DESKTOP_CHROME_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.6478.122 Safari/537.36"

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    pendingUrl: String?,
    onConsumePendingUrl: () -> Unit,
    onOpenReader: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastBackUrl by remember { mutableStateOf("") }
    var lastBackTimeMs by remember { mutableStateOf(0L) }

    LaunchedEffect(pendingUrl) {
        if (!pendingUrl.isNullOrBlank()) {
            viewModel.openUrl(pendingUrl)
            onConsumePendingUrl()
        }
    }

    LaunchedEffect(uiState.extractionNotice) {
        val notice = uiState.extractionNotice
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            viewModel.clearNotice()
        }
    }

    val isBrowsing = uiState.currentUrl.isNotBlank()

    BackHandler(enabled = isBrowsing) {
        val wv = webViewRef
        val now = System.currentTimeMillis()
        val stuckInRedirectLoop = uiState.currentUrl == lastBackUrl && (now - lastBackTimeMs) < 2000L
        if (wv != null && wv.canGoBack() && !stuckInRedirectLoop) {
            lastBackUrl = uiState.currentUrl
            lastBackTimeMs = now
            wv.goBack()
        } else {
            lastBackUrl = ""
            viewModel.goHome()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            BrowserAddressBar(
                input = uiState.addressInput,
                isBrowsing = isBrowsing,
                isQidian = uiState.isQidianPage,
                isLoading = uiState.isLoading,
                progress = uiState.progress,
                isDesktopMode = uiState.isDesktopMode,
                onInputChanged = viewModel::onAddressInputChanged,
                onSubmit = {
                    focusManager.clearFocus()
                    viewModel.submitAddress()
                },
                onHomeClick = {
                    focusManager.clearFocus()
                    viewModel.goHome()
                },
                onClearClick = { viewModel.onAddressInputChanged("") },
                onToggleDesktop = { viewModel.toggleDesktopMode() }
            )
        },
        bottomBar = {
            if (isBrowsing) {
                BrowserToolbar(
                    canGoBack = uiState.canGoBack,
                    canGoForward = uiState.canGoForward,
                    isExtracting = uiState.isExtracting,
                    isSavingSeries = uiState.isSavingSeries,
                    onBack = { webViewRef?.takeIf { it.canGoBack() }?.goBack() },
                    onForward = { webViewRef?.takeIf { it.canGoForward() }?.goForward() },
                    onReload = { viewModel.triggerReload() },
                    onHome = { viewModel.goHome() },
                    onSaveSeries = {
                        val wv = webViewRef ?: return@BrowserToolbar
                        viewModel.beginSavingSeries()
                        wv.evaluateJavascript(WebExtractorScript.EXTRACT_SERIES_JS) { result ->
                            viewModel.handleExtractedSeriesJson(result)
                        }
                    },
                    onReadMode = {
                        val wv = webViewRef ?: return@BrowserToolbar
                        viewModel.beginExtracting()
                        wv.evaluateJavascript(WebExtractorScript.EXTRACT_CHAPTER_JS) { result ->
                            viewModel.handleExtractedJson(result, onOpenReader)
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!isBrowsing) {
                QuickSitesHub(
                    sites = uiState.quickSites,
                    onSelectSite = { viewModel.openUrl(it.url) }
                )
            } else {
                QidianWebViewContainer(
                    uiState = uiState,
                    onWebViewReady = { webViewRef = it },
                    onConsumePendingUrl = viewModel::consumePendingLoadUrl,
                    onPageStarted = viewModel::onPageStarted,
                    onPageFinished = viewModel::onPageFinished,
                    onHistoryUpdated = viewModel::onHistoryUpdated,
                    onProgressChanged = viewModel::onProgressChanged,
                    onPageTitle = viewModel::onPageTitleReceived,
                    onPageError = viewModel::onPageError
                )

                val err = uiState.errorMessage
                if (err != null) {
                    BrowserErrorBanner(
                        message = err,
                        onRetry = viewModel::triggerReload,
                        onGoHome = viewModel::goHome,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserAddressBar(
    input: String,
    isBrowsing: Boolean,
    isQidian: Boolean,
    isLoading: Boolean,
    progress: Int,
    isDesktopMode: Boolean,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onHomeClick: () -> Unit,
    onClearClick: () -> Unit,
    onToggleDesktop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isBrowsing) {
                    IconButton(
                        onClick = onHomeClick,
                        modifier = Modifier.testTag("browser_top_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GridView,
                            contentDescription = stringResource(R.string.cd_browser_home),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                    border = BorderStroke(
                        1.dp,
                        if (isQidian) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isQidian) Icons.Outlined.Public else Icons.Filled.Search,
                            contentDescription = null,
                            tint = if (isQidian) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (input.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.browser_url_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = input,
                                onValueChange = onInputChanged,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_url_input")
                            )
                        }
                        if (input.isNotEmpty()) {
                            IconButton(
                                onClick = onClearClick,
                                modifier = Modifier.testTag("browser_clear_url_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (isBrowsing) {
                    IconButton(
                        onClick = onToggleDesktop,
                        modifier = Modifier.testTag("browser_desktop_toggle")
                    ) {
                        Icon(
                            imageVector = if (isDesktopMode) Icons.Filled.Computer else Icons.Filled.PhoneAndroid,
                            contentDescription = if (isDesktopMode) "Switch to mobile site" else "Switch to desktop site",
                            tint = if (isDesktopMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Button(
                        onClick = onSubmit,
                        enabled = input.isNotBlank(),
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("browser_go_button")
                    ) {
                        Text("Go", maxLines = 1)
                    }
                }
            }

            if (isBrowsing && isLoading && progress < 100) {
                LinearProgressIndicator(
                    progress = { (progress / 100f).coerceIn(0.05f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun QuickSitesHub(
    sites: List<QuickSite>,
    onSelectSite: (QuickSite) -> Unit
) {
    val featured = sites.firstOrNull { it.featured }
    val qidianExtras = sites.filter { !it.featured && it.badge in listOf("Qidian", "Desktop") }
    val otherSites = sites.filter { !it.featured && it.badge !in listOf("Qidian", "Desktop") }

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Built-in Browser",
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = NewsreaderFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Browse Qidian or any Chinese novel site, then tap Read to open chapters with pinyin and instant lookup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                            }
                            Text(
                                text = featured.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "App-banner blocker & chapter parser active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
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

            item(key = "qidian_section_label") {
                Text(
                    text = "Qidian Shortcuts",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(qidianExtras, key = { it.id }) { site ->
                QuickSiteRow(site = site, onClick = { onSelectSite(site) })
            }

            item(key = "other_section_label") {
                Text(
                    text = "More Chinese Reading Sites",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            items(otherSites, key = { it.id }) { site ->
                QuickSiteRow(site = site, onClick = { onSelectSite(site) })
            }

            item(key = "browser_tip") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tip: You can type Chinese book titles directly in the address bar to search Qidian. Once you open a chapter, tap Read at the bottom to extract clean text and next-chapter links.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                    imageVector = Icons.Filled.Language,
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
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = site.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun BrowserToolbar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    isExtracting: Boolean,
    isSavingSeries: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onHome: () -> Unit,
    onSaveSeries: () -> Unit,
    onReadMode: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        enabled = canGoBack,
                        modifier = Modifier.testTag("browser_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_browser_back)
                        )
                    }
                    IconButton(
                        onClick = onForward,
                        enabled = canGoForward,
                        modifier = Modifier.testTag("browser_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.cd_browser_forward)
                        )
                    }
                    IconButton(
                        onClick = onReload,
                        modifier = Modifier.testTag("browser_reload_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.cd_browser_reload)
                        )
                    }
                    IconButton(
                        onClick = onHome,
                        modifier = Modifier.testTag("browser_home_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GridView,
                            contentDescription = stringResource(R.string.cd_browser_home)
                        )
                    }
                    IconButton(
                        onClick = onSaveSeries,
                        enabled = !isSavingSeries,
                        modifier = Modifier.testTag("browser_save_series_button")
                    ) {
                        if (isSavingSeries) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = "Save series to Library",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }

                Button(
                    onClick = onReadMode,
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("browser_read_mode_button")
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.browser_read_mode),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowserErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.widthIn(max = 360.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Could not load page",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onGoHome, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)) {
                    Text("Sites", maxLines = 1)
                }
                Button(onClick = onRetry) {
                    Text("Retry", maxLines = 1)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun QidianWebViewContainer(
    uiState: BrowserUiState,
    onWebViewReady: (WebView) -> Unit,
    onConsumePendingUrl: () -> Unit,
    onPageStarted: (String) -> Unit,
    onPageFinished: (String, Boolean, Boolean) -> Unit,
    onHistoryUpdated: (Boolean, Boolean) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageTitle: (String) -> Unit,
    onPageError: (String) -> Unit
) {
    var lastReloadSignal by remember { mutableStateOf(uiState.reloadSignal) }
    var lastDesktopMode by remember { mutableStateOf(uiState.isDesktopMode) }

    AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .testTag("browser_webview"),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    loadsImagesAutomatically = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    setSupportZoom(true)
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    userAgentString = if (uiState.isDesktopMode) {
                        DESKTOP_CHROME_USER_AGENT
                    } else {
                        WebExtractorScript.MOBILE_CHROME_USER_AGENT
                    }
                    cacheMode = WebSettings.LOAD_DEFAULT
                }

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        onProgressChanged(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            onPageTitle(title)
                        }
                    }

                    override fun onJsConfirm(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?
                    ): Boolean {
                        val msg = message.orEmpty()
                        if (msg.contains("App", ignoreCase = true) ||
                            msg.contains("客户端") ||
                            msg.contains("起点读书") ||
                            msg.contains("打开应用") ||
                            msg.contains("下载")
                        ) {
                            result?.cancel()
                            return true
                        }
                        return super.onJsConfirm(view, url, message, result)
                    }

                    override fun onJsAlert(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?
                    ): Boolean {
                        val msg = message.orEmpty()
                        if (msg.contains("App", ignoreCase = true) ||
                            msg.contains("客户端") ||
                            msg.contains("起点读书") ||
                            msg.contains("打开应用")
                        ) {
                            result?.confirm()
                            return true
                        }
                        return super.onJsAlert(view, url, message, result)
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val uri = request?.url ?: return false
                        val scheme = uri.scheme?.lowercase() ?: return false
                        // Stay inside WebView for http/https; swallow qidian://, intent://, etc.
                        if (scheme != "http" && scheme != "https") return true
                        val host = uri.host?.lowercase().orEmpty()
                        val full = uri.toString().lowercase()
                        // Block app-download store redirects triggered by Qidian banners
                        if (host.contains("a.app.qq.com") ||
                            host.contains("download.qidian.com") ||
                            host.contains("itunes.apple.com") ||
                            full.endsWith(".apk")
                        ) {
                            return true
                        }
                        return false
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        if (!url.isNullOrBlank()) {
                            onPageStarted(url)
                        }
                        view?.evaluateJavascript(WebExtractorScript.QIDIAN_CLEANUP_JS, null)
                    }

                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                        view?.evaluateJavascript(WebExtractorScript.QIDIAN_CLEANUP_JS, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript(WebExtractorScript.QIDIAN_CLEANUP_JS, null)
                        onPageFinished(
                            url.orEmpty(),
                            view?.canGoBack() ?: false,
                            view?.canGoForward() ?: false
                        )
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        onHistoryUpdated(view?.canGoBack() ?: false, view?.canGoForward() ?: false)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            val uri: Uri? = request.url
                            val scheme = uri?.scheme?.lowercase()
                            if (scheme == "http" || scheme == "https") {
                                onPageError(error?.description?.toString().orEmpty())
                            }
                        }
                    }
                }

                onWebViewReady(this)
                if (uiState.currentUrl.isNotBlank()) {
                    loadUrl(uiState.currentUrl)
                    onConsumePendingUrl()
                }
            }
        },
        update = { webView ->
            if (lastDesktopMode != uiState.isDesktopMode) {
                lastDesktopMode = uiState.isDesktopMode
                webView.settings.userAgentString = if (uiState.isDesktopMode) {
                    DESKTOP_CHROME_USER_AGENT
                } else {
                    WebExtractorScript.MOBILE_CHROME_USER_AGENT
                }
                webView.settings.useWideViewPort = true
                webView.settings.loadWithOverviewMode = true
            }
            val pending = uiState.pendingLoadUrl
            if (!pending.isNullOrBlank()) {
                webView.loadUrl(pending)
                onConsumePendingUrl()
            }
            if (lastReloadSignal != uiState.reloadSignal) {
                lastReloadSignal = uiState.reloadSignal
                if (pending.isNullOrBlank()) {
                    webView.reload()
                }
            }
        }
    )
}
