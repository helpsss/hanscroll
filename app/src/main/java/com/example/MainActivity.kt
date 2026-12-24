package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.AppDarkMode
import com.example.data.local.ReaderSettings
import com.example.ui.navigation.HanScrollApp
import com.example.ui.theme.HanScrollTheme

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        appContainer = AppContainer(applicationContext)

        setContent {
            val settings by appContainer.preferences.settings.collectAsStateWithLifecycle(
                initialValue = ReaderSettings()
            )
            val darkTheme = when (settings.appDarkMode) {
                AppDarkMode.LIGHT -> false
                AppDarkMode.DARK -> true
                AppDarkMode.SYSTEM -> isSystemInDarkTheme()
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
