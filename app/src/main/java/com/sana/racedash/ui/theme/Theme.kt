package com.sana.racedash.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = AccentRed,
    secondary = AccentRed,
    tertiary = AccentRed,

    background = DarkBackground,
    surface = DarkSurface,

    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,

    onBackground = TextPrimary,
    onSurface = TextPrimary,
)

@Composable
fun RaceDashTheme(
    dynamicPrimaryColor: Color = AccentRed,
    content: @Composable () -> Unit
) {
    val animatedPrimary by animateColorAsState(
        targetValue = dynamicPrimaryColor,
        animationSpec = tween(500),
        label = "ThemeAccentTransition"
    )

    val colorScheme = DarkColorScheme.copy(
        primary = animatedPrimary,
        secondary = animatedPrimary,
        tertiary = animatedPrimary
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
