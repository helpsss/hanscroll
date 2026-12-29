package com.hanzhi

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
import com.hanzhi.ai.configureAppCheck
import com.hanzhi.data.local.AppDarkMode
import com.hanzhi.ui.navigation.HanzhiApp
import com.hanzhi.ui.theme.HanzhiTheme

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        appContainer = AppContainer.getInstance(applicationContext)
        val initialSettings = appContainer.settingsStore.current
        val systemIsDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val initialDark = when (initialSettings.appDarkMode) {
            AppDarkMode.LIGHT -> false
            AppDarkMode.DARK -> true
            AppDarkMode.SYSTEM -> systemIsDark
        }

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
        configureAppCheck(this, intent)

        setContent {
            val settings by appContainer.settingsStore.settings.collectAsStateWithLifecycle()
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
            HanzhiTheme(darkTheme = darkTheme) {
                HanzhiApp(container = appContainer)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing && ::appContainer.isInitialized) {
            appContainer.ttsManager.stop()
        }
    }
}
