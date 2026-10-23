package com.sana.racedash.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sana.racedash.R

val InterTight = FontFamily(Font(R.font.inter_tight))
private fun type(size: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = InterTight, fontSize = size.sp, lineHeight = (size * 1.25).sp,
    fontWeight = weight, letterSpacing = (-0.01 * size).sp, fontFeatureSettings = "tnum"
)
val Typography = Typography(
    displayLarge = type(58, FontWeight.Medium), displayMedium = type(56, FontWeight.Medium), displaySmall = type(46, FontWeight.Medium),
    headlineLarge = type(28, FontWeight.Medium), headlineMedium = type(24, FontWeight.Medium), headlineSmall = type(20, FontWeight.Medium),
    titleLarge = type(16, FontWeight.SemiBold), titleMedium = type(15, FontWeight.Medium), titleSmall = type(14, FontWeight.Medium),
    bodyLarge = type(14), bodyMedium = type(13), bodySmall = type(12),
    labelLarge = type(12, FontWeight.Medium), labelMedium = type(11, FontWeight.Medium), labelSmall = type(10, FontWeight.Medium)
)
