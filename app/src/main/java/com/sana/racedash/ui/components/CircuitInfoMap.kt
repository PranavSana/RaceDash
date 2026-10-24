package com.sana.racedash.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.sana.racedash.data.CircuitMedia
import com.sana.racedash.data.CircuitMediaRepository
import com.sana.racedash.data.CircuitMediaState
import com.sana.racedash.data.circuitMediaState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Static source artwork: never inherits hero animation, glow, tint or perspective. */
@Composable
fun CircuitInfoMap(circuit: String, year: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val media by produceState(CircuitMedia(null), circuit, year) {
        value = withContext(Dispatchers.IO) {
            runCatching { CircuitMediaRepository.resolve(CircuitMediaRepository.load(context), year, circuit) }
                .getOrDefault(CircuitMedia(null))
        }
    }
    val request = remember(media.imageUrl) {
        ImageRequest.Builder(context).data(media.imageUrl)
            .diskCachePolicy(CachePolicy.ENABLED).memoryCachePolicy(CachePolicy.ENABLED).build()
    }
    Surface(modifier.fillMaxWidth(), shape = RD.Shape, color = MaterialTheme.colorScheme.surfaceVariant) {
        if (circuitMediaState(media.imageUrl) == CircuitMediaState.IMAGE) {
            SubcomposeAsyncImage(
                model = request, contentDescription = "$circuit · $year circuit map",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).padding(8.dp),
                loading = { CircuitMapFallback(circuit) },
                error = { CircuitMapFallback(circuit) }
            )
        } else Box(Modifier.fillMaxWidth().aspectRatio(4f / 3f).padding(8.dp)) { CircuitMapFallback(circuit) }
    }
}

@Composable
private fun CircuitMapFallback(circuit: String) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        RDCircuit(circuit, Modifier.fillMaxWidth().weight(1f))
        Caption("Detailed circuit map unavailable", Modifier.padding(8.dp))
    }
}
