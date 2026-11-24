package com.sana.racedash

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*
import com.sana.racedash.widget.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PendingPin(val kind: WidgetKind, val before: Int)

/**
 * Release widget gallery: every catalogue widget with its name, description, size and preview, plus "Add to home screen" via the
 * launcher pin dialog. One destination (`widget_gallery`) opened from Home → Explore and from Settings.
 * Launchers give no cancel callback, so the outcome is decided when the app resumes by comparing placed-instance counts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetGalleryScreen(viewModel: DashboardViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val cachedSnapshots = remember(context) { WidgetData.observe(context.applicationContext) }
    val snapshot by cachedSnapshots.collectAsStateWithLifecycle(WidgetSnapshot())
    var configuring by rememberSaveable { mutableStateOf<WidgetKind?>(null) }
    DisposableEffect(viewModel) {
        viewModel.setWidgetGalleryOpen(true)
        onDispose { viewModel.setWidgetGalleryOpen(false) }
    }
    val supported = remember { WidgetPinning.isSupported(context) }
    var counts by remember { mutableStateOf(emptyMap<WidgetKind, Int>()) }
    var pending by remember { mutableStateOf<PendingPin?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun recount() { counts = WidgetKind.entries.associateWith { WidgetPinning.placedCount(context, it) } }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            recount()
            pending?.let { p ->
                val after = WidgetPinning.placedCount(context, p.kind)
                message = when (pinStatusAfterResume(requested = true, before = p.before, after = after)) {
                    PinStatus.ADDED -> "Added ${p.kind.title} to your home screen."
                    PinStatus.NOT_ADDED -> "Nothing was added. You can try again whenever you like."
                    PinStatus.IDLE -> null
                }
                pending = null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Opportunistic: refresh Android 15+ picker previews from cached data (throttled and rate-limit aware inside).
    LaunchedEffect(snapshot.updatedAt) { withContext(Dispatchers.Default) { runCatching { WidgetPreviews.publishPending(context) } } }

    fun add(kind: WidgetKind, selection: String? = null) {
        val before = WidgetPinning.placedCount(context, kind)
        when (WidgetPinning.request(context, kind, selection)) {
            PinOutcome.REQUESTED -> { pending = PendingPin(kind, before); message = "Confirm ${kind.title} on your home screen." }
            PinOutcome.UNSUPPORTED -> message = "Your launcher can't add widgets from apps. Touch and hold the home screen, choose Widgets, then find RaceDash."
            PinOutcome.REJECTED -> message = "The launcher didn't accept the request. Touch and hold the home screen, choose Widgets, then find RaceDash."
        }
    }

    configuring?.let { kind ->
        val options = remember(kind, snapshot) { widgetOptions(kind, snapshot, System.currentTimeMillis()) }
        val initial = defaultSelectionFor(kind, favorites, snapshot) ?: options.firstOrNull { it.id.isEmpty() }?.id
        var selected by rememberSaveable(kind) { mutableStateOf<String?>(null) }
        val choice = (selected ?: initial)?.takeIf { id -> options.any { it.id == id } }

        ModalBottomSheet(
            onDismissRequest = { configuring = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(kind.title)
                if (options.isEmpty()) {
                    Caption("Selections are unavailable. Try again after the published data loads.", maxLines = 3)
                } else {
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(options, key = { it.id }) { option ->
                            Column(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .selectable(choice == option.id, role = Role.RadioButton, onClick = { selected = option.id })
                                .padding(vertical = 8.dp)) {
                                Text(option.name, color = RD.ink)
                                Caption(option.detail)
                            }
                        }
                    }
                    choice?.let { selection ->
                        PillButton("Add to home screen", {
                            configuring = null
                            add(kind, selection)
                        }, Modifier.fillMaxWidth().heightIn(min = 48.dp))
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        RDTopBar("Widgets", onBack, onSettings = null)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "intro") {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    RDLabel("Home screen widgets")
                    Text("Widgets", Modifier.padding(top = 6.dp).semantics { heading() }, color = RD.ink, fontSize = 28.sp, fontWeight = FontWeight.Medium)
                    Caption(
                        if (supported) "Pick a widget and add it to your home screen. Driver and team widgets start from your favourites."
                        else "Your launcher can't add widgets from inside apps. Touch and hold the home screen, choose Widgets, then find RaceDash.",
                        Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE
                    )
                }
            }
            message?.let { text ->
                item(key = "status") {
                    RDCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
                        Text(text, Modifier.padding(14.dp), color = RD.ink, fontSize = 13.sp)
                    }
                }
            }
            widgetGalleryGroups().forEach { (group, rows) ->
                item(key = "group-${group.name}") { SectionHeader(group.title) }
                items(rows, key = { it.kind.key }) { item ->
                    WidgetGalleryCard(item, counts[item.kind] ?: 0, supported, favorites.takeUnless { it.isEmpty }?.let { defaultSelectionFor(item.kind, it, snapshot) } != null) {
                        if (item.kind.selection == null) add(item.kind) else configuring = item.kind
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetGalleryCard(item: WidgetGalleryItem, placed: Int, supported: Boolean, startsFromFavorite: Boolean, onAdd: () -> Unit) {
    val context = LocalContext.current
    val preview = remember(item.kind) { context.resources.getIdentifier("widget_preview_${item.kind.key}", "drawable", context.packageName) }
    RDCard(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth()) {
        if (preview != 0) Box(Modifier.fillMaxWidth().background(RD.ink.copy(alpha = .05f)).padding(12.dp), contentAlignment = Alignment.Center) {
            Image(painterResource(preview), "${item.kind.title} widget preview", Modifier.fillMaxWidth().heightIn(max = 150.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.kind.title, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Caption(item.kind.description, maxLines = 3)
            Caption("${item.sizeLabel} cells" + (item.setupHint?.let { " · $it" } ?: "") + if (startsFromFavorite) " · starts from your favourite" else "", maxLines = 3)
            if (placed > 0) Caption("On your home screen: $placed", maxLines = 1)
            if (supported) PillButton(if (placed > 0) "Add another" else "Add to home screen", onAdd, Modifier.padding(top = 8.dp).heightIn(min = 48.dp), primary = placed == 0)
        }
    }
}
