package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.AppContainer
import com.example.R
import com.example.data.local.ReaderSettings
import com.example.ui.browser.BrowserScreen
import com.example.ui.browser.BrowserViewModel
import com.example.ui.components.LocalPinyinColors
import com.example.ui.dictionary.DictionaryScreen
import com.example.ui.dictionary.DictionaryViewModel
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.settings.SettingsScreen
import com.example.ui.settings.SettingsViewModel
import com.example.ui.wordbook.WordbookScreen
import com.example.ui.wordbook.WordbookViewModel
import kotlinx.coroutines.launch

object HanScrollRoutes {
    const val MAIN_TABS = "main_tabs"
    const val LIBRARY = "library"
    const val BROWSER = "browser"
    const val DICTIONARY = "dictionary"
    const val WORDBOOK = "wordbook"
    const val SETTINGS = "settings"
    const val READER = "reader/{articleId}"

    fun reader(articleId: Long) = "reader/$articleId"
}

private const val PAGE_LIBRARY = 0
private const val PAGE_BROWSER = 1
private const val PAGE_DICTIONARY = 2
private const val PAGE_WORDBOOK = 3
private const val PAGE_SETTINGS = 4
private const val TOTAL_MAIN_PAGES = 5

private data class TopDestination(
    val pageIndex: Int,
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topDestinations = listOf(
    TopDestination(
        pageIndex = PAGE_LIBRARY,
        route = HanScrollRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
        unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
        testTag = "nav_library"
    ),
    TopDestination(
        pageIndex = PAGE_BROWSER,
        route = HanScrollRoutes.BROWSER,
        labelRes = R.string.nav_browser,
        selectedIcon = Icons.Filled.Language,
        unselectedIcon = Icons.Outlined.Language,
        testTag = "nav_browser"
    ),
    TopDestination(
        pageIndex = PAGE_DICTIONARY,
        route = HanScrollRoutes.DICTIONARY,
        labelRes = R.string.nav_dictionary,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_dictionary"
    ),
    TopDestination(
        pageIndex = PAGE_WORDBOOK,
        route = HanScrollRoutes.WORDBOOK,
        labelRes = R.string.nav_wordbook,
        selectedIcon = Icons.Filled.Bookmarks,
        unselectedIcon = Icons.Outlined.Bookmarks,
        testTag = "nav_wordbook"
    ),
    TopDestination(
        pageIndex = PAGE_SETTINGS,
        route = HanScrollRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

@Composable
fun HanScrollApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == null || currentRoute == HanScrollRoutes.MAIN_TABS
    val initialSettings = remember {
        ReaderSettings(
            appDarkMode = container.preferences.getCachedAppDarkMode(),
            pinyinColors = container.preferences.getCachedPinyinColors()
        )
    }
    val appSettings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = initialSettings)
    val pendingBrowserUrl by container.pendingBrowserUrl.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(initialPage = PAGE_LIBRARY) { TOTAL_MAIN_PAGES }
    val scope = rememberCoroutineScope()
    val snappySpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 1800f
        )
    }

    val navigateToPage: (Int) -> Unit = { targetPage ->
        if (currentRoute != HanScrollRoutes.MAIN_TABS) {
            navController.popBackStack(HanScrollRoutes.MAIN_TABS, inclusive = false)
        }
        scope.launch {
            pagerState.animateScrollToPage(
                page = targetPage.coerceIn(0, TOTAL_MAIN_PAGES - 1),
                animationSpec = snappySpring
            )
        }
    }

    val openUrlInBrowser: (String) -> Unit = { url ->
        container.requestBrowserUrl(url)
        navigateToPage(PAGE_BROWSER)
    }

    CompositionLocalProvider(LocalPinyinColors provides appSettings.pinyinColors) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showTopLevelNav && !useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            topDestinations.forEach { dest ->
                                val selected = pagerState.currentPage == dest.pageIndex
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToPage(dest.pageIndex) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes), maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showTopLevelNav && useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            topDestinations.forEach { dest ->
                                val selected = pagerState.currentPage == dest.pageIndex
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToPage(dest.pageIndex) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = HanScrollRoutes.MAIN_TABS,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(HanScrollRoutes.MAIN_TABS) {
                            val libraryVm: LibraryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        LibraryViewModel(
                                            container.repository,
                                            container.preferences,
                                            container.articleFetcher,
                                            container.seriesDownloader
                                        )
                                    }
                                }
                            )
                            val browserVm: BrowserViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer { BrowserViewModel(container.repository) }
                                }
                            )
                            val dictionaryVm: DictionaryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        DictionaryViewModel(
                                            container.repository,
                                            container.ttsManager,
                                            container.sentenceTranslator
                                        )
                                    }
                                }
                            )
                            val wordbookVm: WordbookViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        WordbookViewModel(
                                            container.repository,
                                            container.preferences,
                                            container.ttsManager,
                                            container.sentenceTranslator
                                        )
                                    }
                                }
                            )
                            val settingsVm: SettingsViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        SettingsViewModel(
                                            container.repository,
                                            container.preferences,
                                            container.ttsManager
                                        )
                                    }
                                }
                            )

                            val browserState by browserVm.uiState.collectAsStateWithLifecycle()
                            val isBrowserWebpageOpen = browserState.currentUrl.isNotBlank()

                            BackHandler(enabled = pagerState.currentPage != PAGE_LIBRARY) {
                                scope.launch {
                                    pagerState.animateScrollToPage(PAGE_LIBRARY, animationSpec = snappySpring)
                                }
                            }

                            val outerFlingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                pagerSnapDistance = PagerSnapDistance.atMost(1),
                                snapAnimationSpec = snappySpring,
                                snapPositionalThreshold = 0.22f
                            )

                            HorizontalPager(
                                state = pagerState,
                                // Pause horizontal swipe ONLY when an actual webpage is open inside Browser
                                userScrollEnabled = !(pagerState.currentPage == PAGE_BROWSER && isBrowserWebpageOpen),
                                beyondViewportPageCount = 1,
                                flingBehavior = outerFlingBehavior,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("main_horizontal_pager")
                            ) { page ->
                                when (page) {
                                    PAGE_LIBRARY -> LibraryScreen(
                                        viewModel = libraryVm,
                                        onOpenArticle = { id -> navController.navigate(HanScrollRoutes.reader(id)) },
                                        onOpenUrlInBrowser = openUrlInBrowser
                                    )
                                    PAGE_BROWSER -> BrowserScreen(
                                        viewModel = browserVm,
                                        pendingUrl = pendingBrowserUrl,
                                        onConsumePendingUrl = container::consumeBrowserUrl,
                                        onOpenReader = { id -> navController.navigate(HanScrollRoutes.reader(id)) }
                                    )
                                    PAGE_DICTIONARY -> DictionaryScreen(viewModel = dictionaryVm)
                                    PAGE_WORDBOOK -> WordbookScreen(
                                        viewModel = wordbookVm,
                                        onOpenDictionary = { navigateToPage(PAGE_DICTIONARY) }
                                    )
                                    PAGE_SETTINGS -> SettingsScreen(viewModel = settingsVm)
                                }
                            }
                        }

                        composable(
                            route = HanScrollRoutes.READER,
                            arguments = listOf(navArgument("articleId") { type = NavType.LongType })
                        ) { entry ->
                            val articleId = entry.arguments?.getLong("articleId") ?: 0L
                            val vm: ReaderViewModel = viewModel(
                                key = "reader_$articleId",
                                factory = viewModelFactory {
                                    initializer {
                                        ReaderViewModel(
                                            initialArticleId = articleId,
                                            repository = container.repository,
                                            preferences = container.preferences,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            seriesDownloader = container.seriesDownloader,
                                            articleFetcher = container.articleFetcher
                                        )
                                    }
                                }
                            )
                            ReaderScreen(
                                viewModel = vm,
                                onBack = {
                                    if (!navController.popBackStack()) {
                                        navigateToPage(PAGE_LIBRARY)
                                    }
                                },
                                onOpenArticle = { nextId -> vm.switchToArticle(nextId) },
                                onOpenChapterUrl = openUrlInBrowser
                            )
                        }
                    }
                }
            }
        }
    }
}
