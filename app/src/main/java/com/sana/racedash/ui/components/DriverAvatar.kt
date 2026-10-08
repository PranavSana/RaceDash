package com.sana.racedash.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

/**
 * Tries each URL in order; a 404/decoding error advances to the next, and when all fail (or while loading)
 * [fallback] is shown, so layout never shifts and a missing photo is never a blank box.
 */
@Composable
fun HeadshotImage(
    urls: List<String>,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopCenter,
    fallback: @Composable () -> Unit
) {
    var index by remember(urls) { mutableIntStateOf(0) }
    val context = LocalContext.current
    if (index >= urls.size) { fallback(); return }
    val request = remember(urls, index) { ImageRequest.Builder(context).data(urls[index]).crossfade(true).build() }
    SubcomposeAsyncImage(
        model = request, contentDescription = contentDescription,
        contentScale = ContentScale.Crop, alignment = alignment,
        onError = { index++ },
        loading = { fallback() }, error = { fallback() },
        modifier = modifier
    )
}

/**
 * Circular driver headshot. Falls back to the driver code on the team colour when no image loads,
 * while loading, or when [showPhoto] is false (spoiler-free mode).
 */
@Composable
fun DriverAvatar(
    headshots: List<String>,
    code: String,
    teamColor: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    showPhoto: Boolean = true
) {
    val fallback: @Composable () -> Unit = {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Text(
                text = if (showPhoto) code else "?",
                fontSize = (size.value * 0.28f).sp,
                fontWeight = FontWeight.Bold,
                color = teamColor
            )
        }
    }
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = teamColor.copy(alpha = 0.18f),
        border = BorderStroke(1.5.dp, teamColor.copy(alpha = 0.6f)),
        modifier = modifier.size(size)
    ) {
        if (showPhoto && headshots.isNotEmpty()) {
            HeadshotImage(headshots, code, Modifier.size(size), fallback = fallback)
        } else fallback()
    }
}
