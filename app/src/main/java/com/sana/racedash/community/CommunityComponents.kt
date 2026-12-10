package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.Alignment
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
    if (message != null) Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (retry != null) {
            RDStateIllustration(StateArtwork.OFFLINE, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
        }
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        if (retry != null) TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 0.dp)) { Text("Try again") }
    }
}

@Composable
internal fun CommunityLoading() {
    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp)) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary) }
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

/** A score is data, not a second row of decorative stars. */
@Composable
internal fun CommunityScore(value: Double, prominent: Boolean = false) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "${starsLabel(value)} out of 5" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Filled.Star, null, Modifier.size(if (prominent) 20.dp else 14.dp), tint = MaterialTheme.colorScheme.primary)
        Text(starsLabel(value), color = RD.ink,
            style = if (prominent) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall)
    }
}

/** The writing area scrolls; submit and cancel remain above the keyboard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityComposerSheet(
    title: String, context: String?, submit: String, busy: Boolean, valid: Boolean, error: String?,
    onSubmit: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RDDisplay(title, size = 28)
                    if (!context.isNullOrBlank()) Caption(context, maxLines = Int.MAX_VALUE)
                }
                content()
                CommunityError(error)
            }
            HorizontalDivider(color = RD.hair)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                Button(onClick = rememberHapticClick(onClick = onSubmit), enabled = valid && !busy, shape = RD.Shape,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(if (busy) "Saving…" else submit)
                }
            }
        }
    }
}
