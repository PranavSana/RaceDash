package com.sana.racedash.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.sana.racedash.ThemeMode

// F1 red is the one fixed accent in both themes.
private val DarkColorScheme = darkColorScheme(
    primary = AccentRed, secondary = AccentRed, tertiary = AccentRed,
    background = DarkBackground, surface = DarkSurface,
    surfaceVariant = DarkSurfaceHigh, surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh, surfaceContainerHighest = DarkSurfaceHigh,
    onPrimary = Color.White, onSecondary = Color.White, onTertiary = Color.White,
    onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0x99FFFFFF),
    outline = Color(0x1FFFFFFF), outlineVariant = Color(0x1FFFFFFF)
)

private val LightColorScheme = lightColorScheme(
    primary = AccentRed, secondary = AccentRed, tertiary = AccentRed,
    background = Color.White, surface = Color(0xFFF2F2F7),
    surfaceVariant = Color(0xFFE5E5EA), surfaceContainer = Color(0xFFF2F2F7),
    surfaceContainerHigh = Color(0xFFE5E5EA), surfaceContainerHighest = Color(0xFFE5E5EA),
    onPrimary = Color.White, onSecondary = Color.White, onTertiary = Color.White,
    onBackground = Color(0xFF111111), onSurface = Color(0xFF111111), onSurfaceVariant = Color(0x99111111),
    outline = Color(0x1F000000), outlineVariant = Color(0x1F000000)
)

@Composable
fun RaceDashTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
        }
    }
    MaterialTheme(colorScheme = if (dark) DarkColorScheme else LightColorScheme, typography = Typography, content = content)
}
