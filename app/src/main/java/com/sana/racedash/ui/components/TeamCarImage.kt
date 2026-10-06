package com.sana.racedash.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest

// F1's media CDN folder names for the 2026 grid; keyed by Team.id in TeamsScreen.kt.
private val CarSlugs = mapOf(
    "mclaren" to "mclaren", "mercedes" to "mercedes", "ferrari" to "ferrari",
    "red_bull" to "redbullracing", "aston_martin" to "astonmartin", "alpine" to "alpine",
    "williams" to "williams", "haas" to "haasf1team", "racing_bulls" to "racingbulls",
    "audi" to "audi", "cadillac" to "cadillac"
)

fun teamCarUrl(teamId: String): String? = CarSlugs[teamId]?.let {
    "https://media.formula1.com/image/upload/c_lfill,w_440/q_auto/v1740000000/common/f1/2026/$it/2026${it}carright.webp"
}

/** 2026 car side-profile. Shows [fallback] (or nothing) when the team is unknown, while loading, or on error, so layout never shifts. */
@Composable
fun TeamCarImage(teamId: String, modifier: Modifier = Modifier, fallback: @Composable () -> Unit = {}) {
    val url = teamCarUrl(teamId)
    if (url == null) { Box(modifier, Alignment.Center) { fallback() }; return }
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).crossfade(true).build() }
    SubcomposeAsyncImage(
        model = request,
        contentDescription = "$teamId 2026 car",
        contentScale = ContentScale.Fit,
        loading = { Box(Modifier.fillMaxSize(), Alignment.Center) { fallback() } },
        error = { Box(Modifier.fillMaxSize(), Alignment.Center) { fallback() } },
        modifier = modifier
    )
}
