package com.sana.racedash.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sana.racedash.data.CircuitMapPhase
import com.sana.racedash.data.CircuitMedia
import com.sana.racedash.data.CircuitMediaRepository
import com.sana.racedash.data.circuitMapPhase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Static source artwork: never inherits hero animation, glow, tint or perspective. */
@Composable
fun CircuitInfoMap(circuit: String, year: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    // null = source index still resolving (loading), not "unavailable".
    val media by produceState<CircuitMedia?>(null, circuit, year) {
        value = withContext(Dispatchers.IO) {
            runCatching { CircuitMediaRepository.resolve(CircuitMediaRepository.load(context), year, circuit) }
                .getOrDefault(CircuitMedia(null))
        }
    }
    val resolved = media
    val request = remember(resolved?.imageUrl) {
        ImageRequest.Builder(context).data(resolved?.imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED).memoryCachePolicy(CachePolicy.ENABLED).build()
    }
    val frame = Modifier.fillMaxWidth().aspectRatio(4f / 3f).padding(8.dp)
    Surface(modifier.fillMaxWidth(), shape = RD.Shape, color = MaterialTheme.colorScheme.surfaceVariant) {
        when (circuitMapPhase(resolved)) {
            CircuitMapPhase.UNAVAILABLE -> Box(frame) { CircuitMapFallback(circuit) }
            CircuitMapPhase.LOADING, CircuitMapPhase.IMAGE -> if (resolved == null) {
                Box(frame) { CircuitMapLoading(circuit) }
            } else {
                SubcomposeAsyncImage(
                    model = request, contentDescription = "$circuit · $year circuit map",
                    contentScale = ContentScale.Fit, modifier = frame
                ) {
                    val state = painter.state
                    when (circuitMapPhase(resolved, imageSucceeded = state is AsyncImagePainter.State.Success, imageFailed = state is AsyncImagePainter.State.Error)) {
                        CircuitMapPhase.IMAGE -> SubcomposeAsyncImageContent()
                        CircuitMapPhase.LOADING -> CircuitMapLoading(circuit)
                        CircuitMapPhase.UNAVAILABLE -> CircuitMapFallback(circuit)
                    }
                }
            }
        }
    }
}

/** Static and quiet: same panel and size as the map, no error copy, no animation. */
@Composable
private fun CircuitMapLoading(circuit: String) {
    Box(Modifier.fillMaxSize().semantics { contentDescription = "Loading $circuit circuit map" }, contentAlignment = Alignment.Center) {
        Caption("Loading circuit map…")
    }
}

@Composable
private fun CircuitMapFallback(circuit: String) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        RDCircuit(circuit, Modifier.fillMaxWidth().weight(1f))
        Caption("Detailed circuit map unavailable", Modifier.padding(8.dp))
    }
}
