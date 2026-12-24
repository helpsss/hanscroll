package com.example.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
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

object HanScrollRoutes {
    const val LIBRARY = "library"
    const val BROWSER = "browser"
    const val DICTIONARY = "dictionary"
    const val WORDBOOK = "wordbook"
    const val SETTINGS = "settings"
    const val READER = "reader/{articleId}"

    fun reader(articleId: Long) = "reader/$articleId"
}

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val topDestinations = listOf(
    TopDestination(
        route = HanScrollRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
        unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
        testTag = "nav_library"
    ),
    TopDestination(
        route = HanScrollRoutes.BROWSER,
        labelRes = R.string.nav_browser,
        selectedIcon = Icons.Filled.Language,
        unselectedIcon = Icons.Outlined.Language,
        testTag = "nav_browser"
    ),
    TopDestination(
        route = HanScrollRoutes.DICTIONARY,
        labelRes = R.string.nav_dictionary,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_dictionary"
    ),
    TopDestination(
        route = HanScrollRoutes.WORDBOOK,
        labelRes = R.string.nav_wordbook,
        selectedIcon = Icons.Filled.Bookmarks,
        unselectedIcon = Icons.Outlined.Bookmarks,
        testTag = "nav_wordbook"
    ),
    TopDestination(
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
    val showTopLevelNav = topDestinations.any { it.route == currentRoute }
    val appSettings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = ReaderSettings())
    val pendingBrowserUrl by container.pendingBrowserUrl.collectAsStateWithLifecycle()

    val navigateTab: (String) -> Unit = { route ->
        if (route == HanScrollRoutes.LIBRARY) {
            val popped = navController.popBackStack(HanScrollRoutes.LIBRARY, inclusive = false)
            if (!popped) {
                navController.navigate(HanScrollRoutes.LIBRARY) {
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(HanScrollRoutes.LIBRARY) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val openUrlInBrowser: (String) -> Unit = { url ->
        container.requestBrowserUrl(url)
        navController.navigate(HanScrollRoutes.BROWSER) {
            popUpTo(HanScrollRoutes.LIBRARY) { saveState = true }
            launchSingleTop = true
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
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            topDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTab(dest.route) },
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
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTab(dest.route) },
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
                        startDestination = HanScrollRoutes.LIBRARY,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(HanScrollRoutes.LIBRARY) {
                            val vm: LibraryViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer {
                                        LibraryViewModel(
                                            container.repository,
                                            container.articleFetcher,
                                            container.seriesDownloader
                                        )
                                    }
                                }
                            )
                            LibraryScreen(
                                viewModel = vm,
                                onOpenArticle = { id -> navController.navigate(HanScrollRoutes.reader(id)) },
                                onOpenUrlInBrowser = openUrlInBrowser
                            )
                        }

                        composable(HanScrollRoutes.BROWSER) {
                            val vm: BrowserViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer { BrowserViewModel(container.repository) }
                                }
                            )
                            BrowserScreen(
                                viewModel = vm,
                                pendingUrl = pendingBrowserUrl,
                                onConsumePendingUrl = container::consumeBrowserUrl,
                                onOpenReader = { id -> navController.navigate(HanScrollRoutes.reader(id)) }
                            )
                        }

                        composable(HanScrollRoutes.DICTIONARY) {
                            val vm: DictionaryViewModel = viewModel(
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
                            DictionaryScreen(viewModel = vm)
                        }

                        composable(HanScrollRoutes.WORDBOOK) {
                            val vm: WordbookViewModel = viewModel(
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
                            WordbookScreen(
                                viewModel = vm,
                                onOpenDictionary = { navigateTab(HanScrollRoutes.DICTIONARY) }
                            )
                        }

                        composable(HanScrollRoutes.SETTINGS) {
                            val vm: SettingsViewModel = viewModel(
                                factory = viewModelFactory {
                                    initializer { SettingsViewModel(container.repository, container.preferences, container.ttsManager) }
                                }
                            )
                            SettingsScreen(viewModel = vm)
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
                                            articleId = articleId,
                                            repository = container.repository,
                                            preferences = container.preferences,
                                            ttsManager = container.ttsManager,
                                            sentenceTranslator = container.sentenceTranslator,
                                            seriesDownloader = container.seriesDownloader
                                        )
                                    }
                                }
                            )
                            ReaderScreen(
                                viewModel = vm,
                                onBack = {
                                    if (!navController.popBackStack()) {
                                        navigateTab(HanScrollRoutes.LIBRARY)
                                    }
                                },
                                onOpenArticle = { nextId ->
                                    navController.navigate(HanScrollRoutes.reader(nextId)) {
                                        popUpTo(HanScrollRoutes.LIBRARY)
                                    }
                                },
                                onOpenChapterUrl = openUrlInBrowser
                            )
                        }
                    }
                }
            }
        }
    }
}
