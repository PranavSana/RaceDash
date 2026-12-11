package com.sana.racedash

import com.sana.racedash.community.LocalTracking
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** What is open: today's moment, or one of the three browsable collections. Random Race navigates directly, so it is never a sheet. */
sealed interface DiscoverySheet {
    data object Moment : DiscoverySheet
    data class Collection(val category: DiscoveryCategory) : DiscoverySheet
}

/** One archive load shared by Home and Races; both screens render the same sheets from this state. */
class HistoricalDiscoveryViewModel(private val repository: RaceCatalogRepository, private val clock: () -> LocalDate = { LocalDate.now() }) : ViewModel() {
    private val archiveState = MutableStateFlow<Result<List<ArchiveRace>>>(Result.Loading)
    val archive = archiveState.asStateFlow()
    private val dayState = MutableStateFlow<DiscoveryDay?>(null)
    val day = dayState.asStateFlow()
    private val sheetState = MutableStateFlow<DiscoverySheet?>(null)
    val sheet = sheetState.asStateFlow()
    private val indexState = MutableStateFlow(0)
    val index = indexState.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            archiveState.value = Result.Loading
            try {
                val races = repository.archive()
                dayState.value = discoveryForDay(races, clock())
                archiveState.value = Result.Success(races)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { archiveState.value = Result.Error("The history archive couldn’t be loaded.") }
        }
    }

    fun randomClassic(): String? {
        val archive = (archiveState.value as? Result.Success)?.data ?: return null
        val classics = com.sana.racedash.data.discoveryCollection(archive, DiscoveryCategory.CLASSIC).map { it.raceId }.toSet()
        return com.sana.racedash.data.randomRace(archive.filter { it.id in classics }, clock())
    }

    fun open(sheet: DiscoverySheet) {
        val races = (archiveState.value as? Result.Success)?.data ?: return
        if (sheet == DiscoverySheet.Moment) {
            // The app can stay open past midnight; re-derive the day when the card is opened.
            if (dayState.value?.today != clock()) dayState.value = discoveryForDay(races, clock())
            indexState.value = 0
        }
        sheetState.value = sheet
    }

    fun another() { dayState.value?.items?.size?.takeIf { it > 0 }?.let { indexState.value = (indexState.value + 1) % it } }
    fun close() { sheetState.value = null }
    fun randomRaceId(): String? = (archiveState.value as? Result.Success)?.data?.let { randomRace(it, clock()) }
}

/** Renders whichever discovery sheet is open. [onRace] receives a canonical catalog race id and the sheet closes first. */
@Composable
fun HistoricalDiscoveryHost(viewModel: HistoricalDiscoveryViewModel, onRace: (String) -> Unit) {
    val sheet by viewModel.sheet.collectAsStateWithLifecycle()
    val archive by viewModel.archive.collectAsStateWithLifecycle()
    val day by viewModel.day.collectAsStateWithLifecycle()
    val index by viewModel.index.collectAsStateWithLifecycle()
    val open: (String) -> Unit = { id -> viewModel.close(); onRace(id) }
    when (val current = sheet) {
        null -> Unit
        DiscoverySheet.Moment -> day?.takeIf { it.items.isNotEmpty() }?.let { HistoricalMomentSheet(it, index, viewModel::another, open, viewModel::close) }
        is DiscoverySheet.Collection -> (archive as? Result.Success)?.let { loaded ->
            val items = remember(loaded.data, current.category) { discoveryCollection(loaded.data, current.category) }
            HistoricalCollectionSheet(current.category, items, open, viewModel::close)
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMMM")
private val longDate = DateTimeFormatter.ofPattern("d MMMM yyyy")

/** Exact matches show today's month/day; the fallback shows the event's own full date so it never implies "today". */
internal fun DiscoveryDay.dateLine(item: DiscoveryItem): String = (if (exact) today.format(shortDate) else item.date.format(longDate)).uppercase()

/** Slim Home entry in the Explore area. Only shown once the archive is loaded, so its label is never wrong. */
@Composable
fun HistoryEntryRow(day: DiscoveryDay, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val item = day.items.firstOrNull() ?: return
    RDCard(modifier.fillMaxWidth().testTag("history-entry")
        .clickable(role = Role.Button, onClickLabel = "Open history card", onClick = rememberHapticClick(onClick = onClick))) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                RDLabel(day.kicker)
                Text("${item.year} · ${item.title}", color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp), tint = RD.secondary)
        }
    }
}

/** The five Races entry points as one restrained, horizontally scrolling row of text pills (never colour-only). */
@Composable
fun DiscoverHistoryRow(archive: Result<List<ArchiveRace>>, onOpen: (DiscoverySheet) -> Unit, onRandom: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("discover-history")) {
        RDLabel("Discover history", Modifier.semantics { heading() })
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            when (archive) {
                Result.Loading -> Caption("Loading the archive…")
                is Result.Error -> {
                    Caption(archive.message, Modifier.weight(1f, fill = false), maxLines = Int.MAX_VALUE)
                    TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry", color = RD.ink) }
                }
                is Result.Success -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("On This Day", { onOpen(DiscoverySheet.Moment) }, primary = false)
                    PillButton("Classic Races", { onOpen(DiscoverySheet.Collection(DiscoveryCategory.CLASSIC)) }, primary = false)
                    PillButton("Title Deciders", { onOpen(DiscoverySheet.Collection(DiscoveryCategory.TITLE)) }, primary = false)
                    PillButton("Maiden Wins", { onOpen(DiscoverySheet.Collection(DiscoveryCategory.MAIDEN)) }, primary = false)
                    PillButton("Random Race", onRandom, primary = false)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HistoricalMomentSheet(day: DiscoveryDay, index: Int, onAnother: () -> Unit, onRace: (String) -> Unit, onDismiss: () -> Unit) {
    val item = day.items[index.coerceIn(day.items.indices)]
    val tracking = LocalTracking.current
    val hidden = item.raceId?.let { tracking?.obscured(it, protectUnknown = false) } == true
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 8.dp, bottom = 20.dp)
            .semantics { paneTitle = day.kicker }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RDLabel(day.kicker, Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = onDismiss, Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Close", Modifier.size(20.dp), tint = RD.ink) }
            }
            // One live region: Another swaps year, title and context together and is announced as one change.
            Column(Modifier.padding(end = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                RDLabel(day.dateLine(item))
                Box(Modifier.padding(top = 12.dp).width(28.dp).height(3.dp).background(RD.Red))
                Text("${item.year}", Modifier.padding(top = 8.dp).testTag("history-year"), color = RD.ink, fontSize = 72.sp, lineHeight = 76.sp, fontWeight = FontWeight.Medium, letterSpacing = (-3).sp, maxLines = 1, softWrap = false)
                Text(item.title.uppercase(), color = RD.ink, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .5.sp)
                if (!hidden) Text(item.context, Modifier.padding(top = 10.dp), color = RD.secondary, fontSize = 16.sp, lineHeight = 22.sp)
                Caption(item.detail, Modifier.padding(top = 10.dp), maxLines = 2)
            }
            FlowRow(Modifier.padding(top = 20.dp, end = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item.raceId?.let { id -> PillButton("View race", { onRace(id) }, Modifier.semantics { contentDescription = "View race: ${item.title} ${item.year}" }) }
                if (day.items.size > 1) PillButton("Another", onAnother, Modifier.semantics { contentDescription = "Show another event, ${index.coerceIn(day.items.indices) + 1} of ${day.items.size}" }, primary = false)
            }
            if (day.items.size > 1) Caption("${index.coerceIn(day.items.indices) + 1} of ${day.items.size}${if (day.exact) " on this day" else ""}", Modifier.padding(top = 12.dp))
        }
    }
}

private const val MAIDEN_PREVIEW = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoricalCollectionSheet(category: DiscoveryCategory, items: List<DiscoveryItem>, onRace: (String) -> Unit, onDismiss: () -> Unit) {
    var showAll by rememberSaveable(category) { mutableStateOf(false) }
    val title = when (category) { DiscoveryCategory.CLASSIC -> "Classic races"; DiscoveryCategory.TITLE -> "Title deciders"; else -> "Maiden wins" }
    val about = when (category) {
        DiscoveryCategory.CLASSIC -> "A small hand-picked set. Each note is a fact from the archive."
        DiscoveryCategory.TITLE -> "Races where the Drivers’ Championship was settled."
        else -> "Each driver’s first Grand Prix win in the 1950–2022 archive, newest first."
    }
    val tracking = LocalTracking.current
    val safe = if (category == DiscoveryCategory.CLASSIC) items else items.filterNot { item ->
        item.raceId?.let { tracking?.obscured(it, protectUnknown = false) } == true
    }
    val shown = if (category == DiscoveryCategory.MAIDEN && !showAll) safe.take(MAIDEN_PREVIEW) else safe
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)) {
        LazyColumn(Modifier.fillMaxWidth().navigationBarsPadding().semantics { paneTitle = title }.testTag("history-collection"), contentPadding = PaddingValues(start = 20.dp, end = 8.dp, bottom = 16.dp)) {
            item(key = "header") {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 8.dp)) {
                        RDDisplay(title, size = 28)
                        Caption(about, Modifier.padding(top = 6.dp), maxLines = 3)
                    }
                    IconButton(onClick = onDismiss, Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Close", Modifier.size(20.dp), tint = RD.ink) }
                }
                Spacer(Modifier.height(8.dp))
            }
            items(shown, key = { it.id }) { item ->
                val hidden = item.raceId?.let { tracking?.obscured(it, protectUnknown = false) } == true
                HorizontalDivider(color = RD.hair)
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).semantics(mergeDescendants = true) {
                    contentDescription = if (hidden) "${item.year}, ${item.title}" else "${item.year}, ${item.title}. ${item.context}"
                }.clickable(role = Role.Button, onClickLabel = "View race", onClick = rememberHapticClick { item.raceId?.let(onRace) }).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${item.year}", Modifier.widthIn(min = 56.dp).padding(end = 12.dp), color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium, softWrap = false)
                    Column(Modifier.weight(1f)) {
                        Text(item.title, color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                        if (!hidden) Text(item.context, color = RD.secondary, fontSize = 13.sp, maxLines = 3, modifier = Modifier.padding(top = 2.dp))
                        Caption(item.detail, Modifier.padding(top = 2.dp), color = RD.tertiary, maxLines = 2)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(24.dp), tint = RD.secondary)
                }
            }
            if (category == DiscoveryCategory.MAIDEN && !showAll && safe.size > MAIDEN_PREVIEW) item(key = "show-all") {
                HorizontalDivider(color = RD.hair)
                PillButton("Show all ${safe.size}", { showAll = true }, Modifier.padding(top = 12.dp), primary = false)
            }
        }
    }
}
