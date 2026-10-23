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
import androidx.compose.ui.unit.dp
import com.sana.racedash.ThemeMode

// F1 red is the one fixed accent in both themes.
private val DarkColorScheme = darkColorScheme(
    primary = AccentRed, secondary = AccentRed, tertiary = AccentRed,
    background = Color(0xFF161719), surface = Color(0xFF27282C),
    surfaceVariant = Color(0xFF303135), surfaceContainer = Color(0xFF27282C),
    surfaceContainerHigh = Color(0xFF303135), surfaceContainerHighest = Color(0xFF303135),
    onPrimary = Color.White, onSecondary = Color.White, onTertiary = Color.White,
    onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0xADFFFFFF),
    outline = Color(0x14FFFFFF), outlineVariant = Color(0x14FFFFFF)
)

private val LightColorScheme = lightColorScheme(
    primary = AccentRed, secondary = AccentRed, tertiary = AccentRed,
    background = Color(0xFFE5E5E8), surface = Color.White,
    surfaceVariant = Color(0xFFF3F3F5), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF3F3F5), surfaceContainerHighest = Color(0xFFF3F3F5),
    onPrimary = Color.White, onSecondary = Color.White, onTertiary = Color.White,
    onBackground = Color(0xFF111113), onSurface = Color(0xFF111113), onSurfaceVariant = Color(0xAD111113),
    outline = Color(0x14000000), outlineVariant = Color(0x14000000)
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
    MaterialTheme(colorScheme = if (dark) DarkColorScheme else LightColorScheme, typography = Typography, shapes = androidx.compose.material3.Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(3.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    ), content = content)
}
