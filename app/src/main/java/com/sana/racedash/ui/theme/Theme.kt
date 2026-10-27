package com.sana.racedash.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.remember
import android.content.res.Configuration
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.dp
import com.sana.racedash.ThemeMode

// Keep painted brand accents fixed; text actions need separate contrast-safe tones.
private val GreyColorScheme = darkColorScheme(
    primary = ActionRedDark, secondary = ActionRedDark, tertiary = ActionRedDark,
    background = Color(0xFF161719), surface = Color(0xFF27282C),
    surfaceVariant = Color(0xFF303135), surfaceContainer = Color(0xFF27282C),
    surfaceContainerHigh = Color(0xFF303135), surfaceContainerHighest = Color(0xFF303135),
    onPrimary = Color(0xFF300000), onSecondary = Color(0xFF300000), onTertiary = Color(0xFF300000),
    onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0xADFFFFFF),
    outline = Color(0x14FFFFFF), outlineVariant = Color(0x14FFFFFF)
)

private val LightColorScheme = lightColorScheme(
    primary = ActionRedLight, secondary = ActionRedLight, tertiary = ActionRedLight,
    background = Color(0xFFE5E5E8), surface = Color.White,
    surfaceVariant = Color(0xFFF3F3F5), surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF3F3F5), surfaceContainerHighest = Color(0xFFF3F3F5),
    onPrimary = Color.White, onSecondary = Color.White, onTertiary = Color.White,
    onBackground = Color(0xFF111113), onSurface = Color(0xFF111113), onSurfaceVariant = Color(0xAD111113),
    outline = Color(0x14000000), outlineVariant = Color(0x14000000)
)

// True-black OLED variant: same tokens as Grey, near-black elevation steps instead of charcoal.
private val AmoledColorScheme = GreyColorScheme.copy(
    background = Color.Black, surface = Color(0xFF0A0A0A),
    surfaceVariant = Color(0xFF111111), surfaceContainer = Color(0xFF0A0A0A),
    surfaceContainerHigh = Color(0xFF111111), surfaceContainerHighest = Color(0xFF111111)
)

/** Shell-gradient stops and hairline strength that differ per theme; screens read these via [RD]. */
@Immutable
class RDPalette(val top: Color, val mid: Color, val hairAlpha: Float)

private val LightPalette = RDPalette(Color(0xFFF6F6F7), Color(0xFFEDEDEF), .08f)
private val GreyPalette = RDPalette(Color(0xFF404247), Color(0xFF25262A), .08f)
private val AmoledPalette = RDPalette(Color.Black, Color.Black, .14f)

val LocalRDPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun RaceDashTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val resolved = themeMode.resolve(isSystemInDarkTheme())
    val dark = resolved != ThemeMode.LIGHT
    val scheme = when (resolved) {
        ThemeMode.AMOLED -> AmoledColorScheme
        ThemeMode.GREY -> GreyColorScheme
        else -> LightColorScheme
    }
    val palette = when (resolved) {
        ThemeMode.AMOLED -> AmoledPalette
        ThemeMode.GREY -> GreyPalette
        else -> LightPalette
    }
    val configuration = LocalConfiguration.current
    // Material 3 1.3.x reads this night flag for dialog system bars instead of the color scheme.
    val themedConfiguration = remember(configuration, dark) {
        Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark
        }
    }
    CompositionLocalProvider(LocalRDPalette provides palette, LocalConfiguration provides themedConfiguration) {
    MaterialTheme(colorScheme = scheme, typography = Typography, shapes = androidx.compose.material3.Shapes(
        extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(3.dp),
        small = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
        medium = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
        large = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
        extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    ), content = content)
    }
}
