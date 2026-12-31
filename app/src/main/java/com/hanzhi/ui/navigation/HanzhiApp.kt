package com.hanzhi.ui.navigation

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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.hanzhi.AppContainer
import com.hanzhi.R
import com.hanzhi.ui.browser.BrowserScreen
import com.hanzhi.ui.browser.BrowserViewModel
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.LocalPinyinColors
import com.hanzhi.ui.dictionary.DictionaryScreen
import com.hanzhi.ui.dictionary.DictionaryViewModel
import com.hanzhi.ui.library.LibraryScreen
import com.hanzhi.ui.library.LibraryViewModel
import com.hanzhi.ui.reader.ReaderScreen
import com.hanzhi.ui.reader.ReaderViewModel
import com.hanzhi.ui.settings.SettingsScreen
import com.hanzhi.ui.settings.SettingsViewModel
import com.hanzhi.ui.wordbook.WordbookScreen
import com.hanzhi.ui.wordbook.WordbookViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object HanzhiRoutes {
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
        route = HanzhiRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = AppIcons.MenuBook,
        unselectedIcon = AppIcons.MenuBookOutlined,
        testTag = "nav_library"
    ),
    TopDestination(
        pageIndex = PAGE_BROWSER,
        route = HanzhiRoutes.BROWSER,
        labelRes = R.string.nav_browser,
        selectedIcon = AppIcons.Language,
        unselectedIcon = AppIcons.Language,
        testTag = "nav_browser"
    ),
    TopDestination(
        pageIndex = PAGE_DICTIONARY,
        route = HanzhiRoutes.DICTIONARY,
        labelRes = R.string.nav_dictionary,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_dictionary"
    ),
    TopDestination(
        pageIndex = PAGE_WORDBOOK,
        route = HanzhiRoutes.WORDBOOK,
        labelRes = R.string.nav_wordbook,
        selectedIcon = AppIcons.Bookmarks,
        unselectedIcon = AppIcons.BookmarksOutlined,
        testTag = "nav_wordbook"
    ),
    TopDestination(
        pageIndex = PAGE_SETTINGS,
        route = HanzhiRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

@Composable
fun HanzhiApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute == null || currentRoute == HanzhiRoutes.MAIN_TABS
    val appSettings by container.settingsStore.settings.collectAsStateWithLifecycle()
    val pendingBrowserUrl by container.pendingBrowserUrl.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(initialPage = PAGE_LIBRARY) { TOTAL_MAIN_PAGES }
    val scope = rememberCoroutineScope()
    val smoothSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 1100f
        )
    }

    var dictionarySearchFocusTrigger by remember { mutableIntStateOf(0) }

    val navigateToPage: (Int) -> Unit = remember(navController, scope, pagerState, smoothSpring) {
        { targetPage ->
            val clamped = targetPage.coerceIn(0, TOTAL_MAIN_PAGES - 1)
            val onMainTabs = navController.currentDestination?.route == HanzhiRoutes.MAIN_TABS
            if (onMainTabs && clamped == PAGE_DICTIONARY && pagerState.currentPage == PAGE_DICTIONARY) {
                dictionarySearchFocusTrigger += 1
            } else {
                if (!onMainTabs) {
                    navController.popBackStack(HanzhiRoutes.MAIN_TABS, inclusive = false)
                }
                scope.launch {
                    pagerState.animateScrollToPage(
                        page = clamped,
                        animationSpec = smoothSpring
                    )
                }
            }
        }
    }

    val openUrlInBrowser: (String) -> Unit = remember(container, navigateToPage) {
        { url ->
            container.requestBrowserUrl(url)
            navigateToPage(PAGE_BROWSER)
        }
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
                        MainBottomBar(
                            pagerState = pagerState,
                            onSelectPage = navigateToPage
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showTopLevelNav && useRail) {
                        MainNavigationRail(
                            pagerState = pagerState,
                            onSelectPage = navigateToPage
                        )
                    }

                    NavHost(
                        navController = navController,
                        startDestination = HanzhiRoutes.MAIN_TABS,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(HanzhiRoutes.MAIN_TABS) {
                            val libraryVm: LibraryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        LibraryViewModel(
                                            libraryRepository = container.libraryRepository,
                                            seriesRepository = container.seriesRepository,
                                            wordbookRepository = container.wordbookRepository,
                                            settingsStore = container.settingsStore,
                                            articleFetcher = container.articleFetcher,
                                            seriesDownloader = container.seriesDownloader,
                                            startupCache = container.startupCache
                                        )
                                    }
                                }
                            )
                            val browserVm: BrowserViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        BrowserViewModel(
                                            libraryRepository = container.libraryRepository,
                                            seriesRepository = container.seriesRepository
                                        )
                                    }
                                }
                            )
                            val dictionaryVm: DictionaryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        DictionaryViewModel(
                                            wordbookRepository = container.wordbookRepository,
                                            libraryRepository = container.libraryRepository,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            aiService = container.aiService
                                        )
                                    }
                                }
                            )
                            val wordbookVm: WordbookViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        WordbookViewModel(
                                            wordbookRepository = container.wordbookRepository,
                                            libraryRepository = container.libraryRepository,
                                            settingsStore = container.settingsStore,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            startupCache = container.startupCache
                                        )
                                    }
                                }
                            )
                            val settingsVm: SettingsViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        SettingsViewModel(
                                            libraryRepository = container.libraryRepository,
                                            wordbookRepository = container.wordbookRepository,
                                            settingsStore = container.settingsStore,
                                            ttsManager = container.ttsManager,
                                            backupManager = container.backupManager
                                        )
                                    }
                                }
                            )

                            // Warm up sibling tabs shortly after first frame so subsequent swipes
                            // are pure GPU translation without mid-gesture composition spikes.
                            var tabsWarmedUp by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) {
                                delay(350)
                                tabsWarmedUp = true
                            }

                            val browserState by browserVm.uiState.collectAsStateWithLifecycle()
                            val isBrowserWebpageOpen = browserState.currentUrl.isNotBlank()
                            val canSwipeMainPager by remember(pagerState, isBrowserWebpageOpen) {
                                derivedStateOf { !(pagerState.currentPage == PAGE_BROWSER && isBrowserWebpageOpen) }
                            }

                            MainTabsBackHandler(
                                pagerState = pagerState,
                                onBackToLibrary = {
                                    scope.launch {
                                        pagerState.animateScrollToPage(PAGE_LIBRARY, animationSpec = smoothSpring)
                                    }
                                }
                            )

                            val outerFlingBehavior = PagerDefaults.flingBehavior(
                                state = pagerState,
                                pagerSnapDistance = PagerSnapDistance.atMost(1),
                                snapAnimationSpec = smoothSpring,
                                snapPositionalThreshold = 0.25f
                            )

                            val isWordbookActive by remember(pagerState, showTopLevelNav) {
                                derivedStateOf {
                                    showTopLevelNav &&
                                        pagerState.currentPage == PAGE_WORDBOOK &&
                                        !pagerState.isScrollInProgress
                                }
                            }

                            HorizontalPager(
                                state = pagerState,
                                userScrollEnabled = canSwipeMainPager,
                                beyondViewportPageCount = if (tabsWarmedUp) TOTAL_MAIN_PAGES - 1 else 0,
                                flingBehavior = outerFlingBehavior,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("main_horizontal_pager")
                            ) { page ->
                                when (page) {
                                    PAGE_LIBRARY -> LibraryScreen(
                                        viewModel = libraryVm,
                                        onOpenArticle = { id -> navController.navigate(HanzhiRoutes.reader(id)) },
                                        onOpenUrlInBrowser = openUrlInBrowser
                                    )
                                    PAGE_BROWSER -> BrowserScreen(
                                        viewModel = browserVm,
                                        pendingUrl = pendingBrowserUrl,
                                        onConsumePendingUrl = container::consumeBrowserUrl,
                                        onOpenReader = { id -> navController.navigate(HanzhiRoutes.reader(id)) }
                                    )
                                    PAGE_DICTIONARY -> DictionaryScreen(
                                        viewModel = dictionaryVm,
                                        focusSearchTrigger = dictionarySearchFocusTrigger
                                    )
                                    PAGE_WORDBOOK -> WordbookScreen(
                                        viewModel = wordbookVm,
                                        isScreenVisible = isWordbookActive,
                                        onOpenDictionary = { navigateToPage(PAGE_DICTIONARY) }
                                    )
                                    PAGE_SETTINGS -> SettingsScreen(viewModel = settingsVm)
                                }
                            }
                        }

                        composable(
                            route = HanzhiRoutes.READER,
                            arguments = listOf(navArgument("articleId") { type = NavType.LongType })
                        ) { entry ->
                            val articleId = entry.arguments?.getLong("articleId") ?: 0L
                            val vm: ReaderViewModel = viewModel(
                                key = "reader_$articleId",
                                factory = viewModelFactory {
                                    initializer {
                                        ReaderViewModel(
                                            initialArticleId = articleId,
                                            libraryRepository = container.libraryRepository,
                                            seriesRepository = container.seriesRepository,
                                            wordbookRepository = container.wordbookRepository,
                                            settingsStore = container.settingsStore,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            aiService = container.aiService,
                                            seriesDownloader = container.seriesDownloader,
                                            articleFetcher = container.articleFetcher
                                        )
                                    }
                                }
                            )
                            val readerDictVm: DictionaryViewModel = viewModel(
                                key = "reader_dict_$articleId",
                                factory = viewModelFactory {
                                    initializer {
                                        DictionaryViewModel(
                                            wordbookRepository = container.wordbookRepository,
                                            libraryRepository = container.libraryRepository,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            aiService = container.aiService
                                        )
                                    }
                                }
                            )
                            ReaderScreen(
                                viewModel = vm,
                                dictionaryViewModel = readerDictVm,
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

@Composable
private fun MainBottomBar(
    pagerState: PagerState,
    onSelectPage: (Int) -> Unit
) {
    val currentPage by remember(pagerState) {
        derivedStateOf { pagerState.currentPage }
    }
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        topDestinations.forEach { dest ->
            val selected = currentPage == dest.pageIndex
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectPage(dest.pageIndex) },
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

@Composable
private fun MainNavigationRail(
    pagerState: PagerState,
    onSelectPage: (Int) -> Unit
) {
    val currentPage by remember(pagerState) {
        derivedStateOf { pagerState.currentPage }
    }
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        topDestinations.forEach { dest ->
            val selected = currentPage == dest.pageIndex
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectPage(dest.pageIndex) },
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

@Composable
private fun MainTabsBackHandler(
    pagerState: PagerState,
    onBackToLibrary: () -> Unit
) {
    val canGoBackToLibrary by remember(pagerState) {
        derivedStateOf { pagerState.currentPage != PAGE_LIBRARY }
    }
    BackHandler(enabled = canGoBackToLibrary, onBack = onBackToLibrary)
}
