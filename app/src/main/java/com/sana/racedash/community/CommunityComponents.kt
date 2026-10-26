package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.awaitCancellation
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun CommunityLifecycle(start: () -> Unit, stop: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val currentStart by rememberUpdatedState(start)
    val currentStop by rememberUpdatedState(stop)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            currentStart()
            try { awaitCancellation() } finally { currentStop() }
        }
    }
}

internal fun communityDate(millis: Long): String = if (millis == 0L) "Just now" else
    DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis))

@Composable
internal fun CommunityError(message: String?, retry: (() -> Unit)? = null) {
    if (message != null) Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        RDState("Couldn’t load Race Ratings", message, retry)
    }
}

@Composable
internal fun CommunityLoading() {
    Box(Modifier.fillMaxWidth().padding(24.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = RD.Red) }
}

@Composable
internal fun CacheNotice(fromCache: Boolean) {
    if (fromCache) Caption("Saved data · waiting for connection", Modifier.padding(vertical = 8.dp), maxLines = 2)
}

@Composable
internal fun CommunityDeleteDialog(title: String, busy: Boolean, error: String?, onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() }, shape = RD.Shape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title) },
        text = { Column { Text("Your content will be removed. Replies will remain in the discussion."); CommunityError(error) } },
        confirmButton = { TextButton(onClick = onDelete, enabled = !busy) { Text(if (busy) "Deleting…" else "Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } }
    )
}
