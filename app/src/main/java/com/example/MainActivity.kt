package com.example

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppDarkMode
import com.example.data.local.ReaderSettings
import com.example.ui.navigation.HanScrollApp
import com.example.ui.theme.HanScrollTheme

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        appContainer = AppContainer(applicationContext)
        val initialMode = appContainer.preferences.getCachedAppDarkMode()
        val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (initialMode) {
            AppDarkMode.LIGHT -> false
            AppDarkMode.DARK -> true
            AppDarkMode.SYSTEM -> systemIsDark
        }

        // Paint the native window background immediately to match the saved theme (zero flash)
        val darkBg = Color.parseColor("#141716")
        val lightBg = Color.parseColor("#FBF7F0")
        window.setBackgroundDrawable(ColorDrawable(if (initialDark) darkBg else lightBg))
        enableEdgeToEdge(
            statusBarStyle = if (initialDark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            },
            navigationBarStyle = if (initialDark) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
        )

        super.onCreate(savedInstanceState)

        setContent {
            val initialPinyinColors = appContainer.preferences.getCachedPinyinColors()
            val settings by appContainer.preferences.settings.collectAsStateWithLifecycle(
                initialValue = ReaderSettings(
                    appDarkMode = initialMode,
                    pinyinColors = initialPinyinColors
                )
            )
            val darkTheme = when (settings.appDarkMode) {
                AppDarkMode.LIGHT -> false
                AppDarkMode.DARK -> true
                AppDarkMode.SYSTEM -> isSystemInDarkTheme()
            }
            LaunchedEffect(darkTheme) {
                window.setBackgroundDrawable(ColorDrawable(if (darkTheme) darkBg else lightBg))
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }
            HanScrollTheme(darkTheme = darkTheme) {
                HanScrollApp(container = appContainer)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::appContainer.isInitialized) {
            appContainer.ttsManager.shutdown()
        }
    }
}
