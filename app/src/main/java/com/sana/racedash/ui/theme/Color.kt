package com.sana.racedash.ui.theme

import androidx.compose.ui.graphics.Color

// RaceDash-style colors (dark, premium, F1-inspired)
val DarkBackground = Color(0xFF1A1B1E)
val DarkSurface = Color(0xFF27282C)
val DarkSurfaceHigh = Color(0xFF303135)
val Hairline = Color(0x14FFFFFF)
val TextSecondary = Color(0x99FFFFFF)

// 🔴 RaceDash Red (replaces orange)
val AccentRed = Color(0xFFE10600)

// Text colors
val TextPrimary = Color(0xFFFFFFFF)

fun getTeamColorById(constructorId: String): Color {
    return when (constructorId.lowercase()) {
        "mclaren" -> Color(0xFFFF8000)
        "red_bull_racing" -> Color(0xFF3671C6)
        "ferrari" -> Color(0xFFE80020)
        "mercedes" -> Color(0xFF27F4D2)
        "aston_martin" -> Color(0xFF229971)
        "alpine" -> Color(0xFFFF87BC)
        "haas" -> Color(0xFFB6BABD)
        "rb" -> Color(0xFF6692FF)
        "williams" -> Color(0xFF64C4FF)
        "kick_sauber" -> Color(0xFF52E252)
        "audi"      -> Color(0xFF999999)
        "cadillac"  -> Color(0xFFFFFFFF)
        else -> Color(0xFFE10600) // Default F1 Red
    }
}

