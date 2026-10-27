package com.sana.racedash.ui.theme

import androidx.compose.ui.graphics.Color

// RaceDash-style colors (dark, premium, F1-inspired)
val DarkBackground = Color(0xFF000000)
val DarkSurface = Color(0xFF1C1C1E)
val DarkSurfaceHigh = Color(0xFF2C2C2E)
val Hairline = Color(0x1FFFFFFF)
val TextSecondary = Color(0x99FFFFFF)

// 🔴 RaceDash Red (replaces orange)
val AccentRed = Color(0xFFE10600)

// Text actions must contrast with both cards and the shell gradient.
val ActionRedLight = Color(0xFFC70000)
val ActionRedDark = Color(0xFFFF9A90)

// Text colors
val TextPrimary = Color(0xFFFFFFFF)

fun getTeamColorById(constructorId: String): Color =
    com.sana.racedash.ConstructorBrand.resolve(constructorId).color
