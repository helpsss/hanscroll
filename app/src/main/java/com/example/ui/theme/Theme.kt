package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val HanScrollLightColorScheme = lightColorScheme(
    primary = CinnabarPrimary,
    onPrimary = Color.White,
    primaryContainer = CinnabarContainer,
    onPrimaryContainer = OnCinnabarContainer,
    secondary = PineJadeSecondary,
    onSecondary = Color.White,
    secondaryContainer = PineJadeContainer,
    onSecondaryContainer = OnPineJadeContainer,
    tertiary = OchreTertiary,
    onTertiary = Color.White,
    tertiaryContainer = OchreContainer,
    onTertiaryContainer = OnOchreContainer,
    background = RicePaperBg,
    onBackground = InkCharcoal,
    surface = RicePaperBg,
    onSurface = InkCharcoal,
    surfaceVariant = WarmParchmentSurface,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F3E9),
    surfaceContainer = WarmParchmentSurface,
    surfaceContainerHigh = ParchmentContainerHigh,
    surfaceContainerHighest = Color(0xFFE4DAC8),
    outline = HairlineLight,
    outlineVariant = Color(0xFFE8E0D3),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

private val HanScrollDarkColorScheme = darkColorScheme(
    primary = CinnabarDark,
    onPrimary = Color(0xFF3E0F09),
    primaryContainer = CinnabarDarkContainer,
    onPrimaryContainer = Color(0xFFFFDAD5),
    secondary = PineJadeDark,
    onSecondary = Color(0xFF0A2E29),
    secondaryContainer = PineJadeDarkContainer,
    onSecondaryContainer = Color(0xFFB7EDE2),
    tertiary = OchreDark,
    onTertiary = Color(0xFF3A2400),
    tertiaryContainer = OchreDarkContainer,
    onTertiaryContainer = Color(0xFFFCE3B4),
    background = SumiDarkBg,
    onBackground = WarmIvoryText,
    surface = SumiDarkBg,
    onSurface = WarmIvoryText,
    surfaceVariant = SumiSurface,
    onSurfaceVariant = WarmIvoryMuted,
    surfaceContainerLowest = Color(0xFF0F1211),
    surfaceContainerLow = Color(0xFF181C1B),
    surfaceContainer = SumiSurface,
    surfaceContainerHigh = SumiContainerHigh,
    surfaceContainerHighest = Color(0xFF2F3735),
    outline = HairlineDark,
    outlineVariant = Color(0xFF29302E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

val HanScrollShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun HanScrollTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) HanScrollDarkColorScheme else HanScrollLightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HanScrollTypography,
        shapes = HanScrollShapes,
        content = content
    )
}
