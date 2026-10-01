package com.sana.racedash.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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

/** OpenF1 serves 93px "1col" headshots; the same asset is available at 319px as "3col". */
internal fun sharpHeadshotUrl(url: String): String = url.replace("/1col/", "/3col/")

/**
 * Circular driver headshot. Falls back to the driver code on the team colour when there is no URL,
 * while loading, on error, or when [showPhoto] is false (spoiler-free mode), so the layout never shifts.
 */
@Composable
fun DriverAvatar(
    headshotUrl: String?,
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
        shape = CircleShape,
        color = teamColor.copy(alpha = 0.18f),
        border = BorderStroke(1.5.dp, teamColor.copy(alpha = 0.6f)),
        modifier = modifier.size(size)
    ) {
        if (showPhoto && !headshotUrl.isNullOrBlank()) {
            val context = LocalContext.current
            val request = remember(headshotUrl) {
                ImageRequest.Builder(context).data(sharpHeadshotUrl(headshotUrl)).crossfade(true).build()
            }
            SubcomposeAsyncImage(
                model = request,
                contentDescription = code,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                loading = { fallback() },
                error = { fallback() },
                modifier = Modifier.size(size)
            )
        } else fallback()
    }
}
