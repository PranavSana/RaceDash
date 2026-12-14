package com.sana.racedash.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.RaceSelectionPill
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.ui.components.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private enum class DiarySegment(val label: String) { DIARY("Diary"), QUEUE("Watch later"), SEASONS("Seasons") }
private val watchDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy")

@Composable
internal fun CommunityDiary(onRace: (String) -> Unit, onSeason: (Int) -> Unit, onDiscover: () -> Unit) {
    val ui = LocalTracking.current ?: return
    var segment by rememberSaveable { mutableStateOf(DiarySegment.DIARY) }
    val snapshot = ui.snapshot
    val uid = ui.account.uid
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), Alignment.TopCenter) {
            val tabs = rememberLazyListState()
            LaunchedEffect(segment) {
                val selected = tabs.layoutInfo.visibleItemsInfo.firstOrNull { it.index == segment.ordinal }
                if (selected == null || selected.offset + selected.size > tabs.layoutInfo.viewportEndOffset) {
                    tabs.scrollToItem(segment.ordinal)
                }
            }
            LazyRow(state = tabs, modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().selectableGroup(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DiarySegment.entries, key = { it.name }) { option ->
                    RaceSelectionPill(option.label, option == segment) { segment = option }
                }
            }
        }
        if (uid == null || snapshot == null) {
            TrackingList {
                item {
                    Caption(when (segment) {
                        DiarySegment.DIARY -> "A private record of every Grand Prix you watch."
                        DiarySegment.QUEUE -> "Keep races to watch without revealing their results."
                        DiarySegment.SEASONS -> "See how many completed Grands Prix you’ve watched."
                    }, maxLines = Int.MAX_VALUE)
                }
                item { TrackingAccess(ui) }
            }
        } else key(uid, segment) {
            when (segment) {
                DiarySegment.DIARY -> DiaryEntries(ui, uid, snapshot, onRace, onDiscover)
                DiarySegment.QUEUE -> WatchLater(ui, uid, snapshot, onRace, onDiscover)
                DiarySegment.SEASONS -> SeasonDirectory(ui, snapshot, onSeason)
            }
        }
    }
}

@Composable
private fun DiaryEntries(ui: TrackingUi, uid: String, snapshot: TrackingSnapshot, onRace: (String) -> Unit, onDiscover: () -> Unit) {
    val metadata = trackingMetadata(ui.model, snapshot.diary.map { it.raceId })
    val groups = remember(snapshot.diary) { snapshot.diary.groupBy { YearMonth.from(it.watchedOn) } }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    TrackingList {
        item {
            if (snapshot.diary.isNotEmpty()) {
                Caption("${communityCount(snapshot.diary.size.toLong(), "viewing")} · ${grandPrixCount(snapshot.byRace.size)}",
                    maxLines = Int.MAX_VALUE)
            }
            SyncNotice(ui, snapshot)
        }
        if (snapshot.diary.isEmpty()) item { TrackingEmpty("No viewings yet", "Open a Grand Prix and choose Log to save your first viewing.", StateArtwork.DIARY, onDiscover) }
        groups.forEach { (month, entries) ->
            item("month-$month", "month") {
                CommunityHeading(month.format(monthTitle), Modifier.padding(top = 10.dp), MaterialTheme.typography.titleLarge)
            }
            items(entries, key = { it.id }, contentType = { "viewing" }) { entry ->
                val race = metadata[entry.raceId]
                HorizontalDivider(color = RD.hair)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Row(Modifier.weight(1f).heightIn(min = 56.dp).clickable(role = Role.Button,
                        onClickLabel = "Open Grand Prix", onClick = rememberHapticClick { onRace(entry.raceId) })
                        .padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top) {
                        race?.artworkKey?.let { artwork ->
                            if (LocalDensity.current.fontScale <= 1.4f) {
                                CommunityCircuitPanel(artwork, race.identity.season, Modifier.size(54.dp, 44.dp))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(race?.name ?: raceFallback(entry.raceId), style = MaterialTheme.typography.titleMedium, color = RD.ink)
                            val season = (race?.identity ?: RaceIdentity.parse(entry.raceId))?.season
                            Caption(listOfNotNull(season?.toString(), entry.watchedOn.format(watchDate), entry.mode?.label)
                                .joinToString(" · "), maxLines = Int.MAX_VALUE)
                            if (entry.note.isNotEmpty()) Text(entry.note, color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Outlined.MoreVert, "Viewing options for ${race?.name ?: raceFallback(entry.raceId)}")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit viewing") }, enabled = race != null, onClick = {
                                menu = false
                                race?.let { ui.model.openEditor(uid, it, existing = entry) }
                            }, leadingIcon = { Icon(Icons.Outlined.Edit, null) })
                            DropdownMenuItem(text = { Text("Delete viewing") }, onClick = { menu = false; deleteId = entry.id })
                        }
                    }
                }
            }
        }
    }
    snapshot.viewings.firstOrNull { it.id == deleteId }?.let { entry ->
        AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Delete this viewing?") },
            text = { Text("The date, viewing mode and private note will be removed from your Diary.") },
            confirmButton = { TextButton(onClick = { ui.model.remove(uid, listOf(entry), accountReady = ui.account.trackingReady); deleteId = null }) { Text("Delete viewing") } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } })
    }
}

@Composable
private fun WatchLater(ui: TrackingUi, uid: String, snapshot: TrackingSnapshot, onRace: (String) -> Unit, onDiscover: () -> Unit) {
    val metadata = trackingMetadata(ui.model, snapshot.queue.map { it.raceId })
    TrackingList {
        item {
            if (snapshot.queue.isNotEmpty()) Caption(grandPrixCount(snapshot.queue.size), maxLines = Int.MAX_VALUE)
            SyncNotice(ui, snapshot)
        }
        if (snapshot.queue.isEmpty()) item { TrackingEmpty("Your queue is empty", "Choose Watch later on a Grand Prix to save it here.", StateArtwork.WATCH_LATER, onDiscover) }
        items(snapshot.queue, key = { it.raceId }, contentType = { "queue" }) { queued ->
            val race = metadata[queued.raceId]
            HorizontalDivider(color = RD.hair)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackingRaceRow(queued.raceId, race, if (snapshot.shielded(queued.raceId)) "Spoiler shield on" else "Watched",
                        onClick = { onRace(queued.raceId) })
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Outlined.MoreVert, "Watch later options for ${race?.name ?: raceFallback(queued.raceId)}")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Remove from Watch later") }, onClick = {
                            menu = false
                            ui.model.setQueued(uid, queued.raceId, false, accountReady = ui.account.trackingReady)
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonDirectory(ui: TrackingUi, snapshot: TrackingSnapshot, onSeason: (Int) -> Unit) {
    val years by ui.model.years.collectAsStateWithLifecycle()
    val seasons by ui.model.seasons.collectAsStateWithLifecycle()
    val watchedYears = remember(snapshot.byRace) { snapshot.byRace.keys.mapNotNull { RaceIdentity.parse(it)?.season }.toSet() }
    val tracked = (years.take(1) + watchedYears.sortedDescending()).distinct()
    LaunchedEffect(tracked) { tracked.forEach { ui.model.loadSeason(it) } }
    TrackingList {
        item {
            Caption("Progress is based on completed Grands Prix.", maxLines = Int.MAX_VALUE)
            SyncNotice(ui, snapshot)
        }
        items(years, key = { it }, contentType = { "season" }) { year ->
            HorizontalDivider(color = RD.hair)
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = "Open $year checklist",
                onClick = rememberHapticClick { onSeason(year) }).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(year.toString(), style = MaterialTheme.typography.titleLarge, color = RD.ink)
                val ready = seasons[year] as? CommunityLoad.Ready
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (ready != null && !ready.fromCache) ProgressMeter(snapshot.progress(ready.value.map { it.id }))
                    else Caption("Season checklist", maxLines = Int.MAX_VALUE)
                }
                CommunityArrow()
            }
        }
    }
}

@Composable
internal fun CommunitySeasonScreen(year: Int, onBack: () -> Unit,
                                  dashboard: com.sana.racedash.DashboardViewModel? = null, onRace: (String) -> Unit) {
    val ui = LocalTracking.current ?: return
    val seasons by ui.model.seasons.collectAsStateWithLifecycle()
    val years by ui.model.years.collectAsStateWithLifecycle()
    LaunchedEffect(year) { ui.model.loadSeason(year) }
    val snapshot = ui.snapshot
    var rewind by rememberSaveable(year, ui.account.uid) { mutableStateOf(false) }
    var category by rememberSaveable(year) { mutableStateOf(com.sana.racedash.data.ProgressionCategory.DRIVERS) }
    var expanded by rememberSaveable(year) { mutableStateOf(false) }
    var retries by remember { mutableIntStateOf(0) }
    val held = snapshot?.queued.orEmpty().filter { ui.obscured(it, protectUnknown = false) } + listOfNotNull(ui.heldRaceId)
    val through = rewindThroughRound(year, snapshot?.byRace?.keys.orEmpty(), held)
    val data by produceState<com.sana.racedash.data.Result<RewindData>>(com.sana.racedash.data.Result.Loading, year, through, retries, rewind) {
        value = com.sana.racedash.data.Result.Loading
        if (dashboard == null || !rewind || through <= 0) return@produceState
        value = try {
            val resolver = dashboard.careerProfiles.identityResolver()
            val catalog = dashboard.raceCatalog
            com.sana.racedash.data.Result.Success(RewindData(
                catalog.rewind(year, through, com.sana.racedash.data.ProgressionCategory.DRIVERS, resolver),
                catalog.rewind(year, through, com.sana.racedash.data.ProgressionCategory.CONSTRUCTORS, resolver)
            ))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            com.sana.racedash.data.Result.Error("The official snapshot after round $through is unavailable.")
        }
    }

    Column(Modifier.fillMaxSize()) {
        RDTopBar("Season completion", onBack)
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth >= 700.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f
            TrackingList {
                item { TrackingIntro(year.toString(), "Completed Grands Prix") }
                if (dashboard != null) item("rewind-toggle") { RewindToggle(rewind, snapshot != null) { rewind = it } }
                if (rewind && snapshot != null) rewindItems(year, through, data, category, expanded,
                    { category = it; expanded = false }, { expanded = it }, { retries++ })
                if (snapshot == null) item { TrackingAccess(ui) }
                else item { SyncNotice(ui, snapshot) }
                if (years.isNotEmpty() && year !in years) {
                    item { RDState("Season unavailable", "Choose a season from the checklist.") }
                } else when (val season = seasons[year]) {
                    null, CommunityLoad.Loading -> item { CommunityLoading() }
                    is CommunityLoad.Failed -> item { CommunityError(season.message) { ui.model.loadSeason(year, retry = true) } }
                    is CommunityLoad.Ready -> {
                        if (season.fromCache) item {
                            CommunityError("Showing cached races. Reconnect for the full season count.") { ui.model.loadSeason(year, retry = true) }
                        } else if (snapshot != null) {
                            item {
                                RDCard(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp)) { ProgressMeter(snapshot.progress(season.value.map { it.id })) }
                                }
                            }
                        }
                        if (season.value.isEmpty() && !season.fromCache) item { RDState("No completed Grands Prix", "Completed rounds will appear here.") }
                        if (wide) {
                            items(season.value.chunked(2), key = { it.first().id }, contentType = { "wide-season-races" }) { group ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    group.forEach { race ->
                                        RDCard(Modifier.weight(1f)) {
                                            Box(Modifier.padding(horizontal = 10.dp)) {
                                                SeasonChecklistRow(race, snapshot) { onRace(race.id) }
                                            }
                                        }
                                    }
                                    if (group.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        } else items(season.value, key = { it.id }, contentType = { "season-race" }) { race ->
                            HorizontalDivider(color = RD.hair)
                            SeasonChecklistRow(race, snapshot) { onRace(race.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonChecklistRow(race: TrackingRace, snapshot: TrackingSnapshot?, onRace: () -> Unit) {
    TrackingRaceRow(race.id, race, if (snapshot?.byRace?.containsKey(race.id) == true) "Watched" else null, onClick = onRace)
}

@Composable
internal fun CommunityYou(onDiary: () -> Unit) {
    val ui = LocalTracking.current ?: return
    val data = ui.snapshot
    val metadata = trackingMetadata(ui.model, data?.byRace?.keys.orEmpty())
    val stats = remember(data, metadata) { data?.stats(metadata.mapValues { it.value.circuit }) }
    TrackingList {
        item { TrackingIntro("Your race history", "Private viewing statistics") }
        if (stats == null || data == null) item { TrackingAccess(ui) }
        else {
            item { SyncNotice(ui, data) }
            if (stats.total == 0) item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RDState("No statistics yet", "Log a Grand Prix to start building your race history.")
                    PillButton("Open Diary", onDiary, Modifier.fillMaxWidth(), primary = false)
                }
            } else {
                item {
                    RDCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            RDDisplay(stats.total.toString(), size = 52)
                            Text("${communityCount(stats.total.toLong(), "viewing")} across ${grandPrixCount(data.byRace.size)}",
                                color = RD.ink, style = MaterialTheme.typography.titleMedium)
                            stats.first?.let { Caption("First viewing · ${it.format(watchDate)}", maxLines = Int.MAX_VALUE) }
                        }
                    }
                }
                item {
                    CommunityHeading("How you watched", style = MaterialTheme.typography.titleLarge)
                    ViewingMode.entries.forEach { mode -> StatLine(mode.label, stats.modes[mode] ?: 0, stats.total) }
                    val unspecified = stats.total - stats.modes.values.sum()
                    if (unspecified > 0) StatLine("Mode unspecified", unspecified, stats.total)
                }
                stats.circuit?.takeIf { metadata.keys.containsAll(data.byRace.keys) }?.let { (circuit, count) ->
                    item {
                        CommunityHeading("Most-watched circuit", style = MaterialTheme.typography.titleLarge)
                        StatLine(circuit, count, stats.total)
                    }
                }
                item { CommunityHeading("Grands Prix by season", style = MaterialTheme.typography.titleLarge) }
                items(stats.seasons.toSortedMap(compareByDescending<Int> { it }).entries.toList(), key = { it.key }) { (year, value) ->
                    StatLine(year.toString(), value, data.byRace.size)
                }
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: Int, total: Int) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = RD.ink, style = MaterialTheme.typography.bodyMedium)
            Caption("$value of $total", maxLines = Int.MAX_VALUE)
        }
        LinearProgressIndicator(progress = { if (total == 0) 0f else value.toFloat() / total },
            modifier = Modifier.fillMaxWidth().height(4.dp), trackColor = RD.hair, gapSize = 0.dp, drawStopIndicator = {})
    }
}

@Composable
internal fun ProgressMeter(progress: TrackingProgress) {
    val noun = if (progress.completed == 1) "Grand Prix" else "Grands Prix"
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("${progress.watched} of ${progress.completed} $noun watched", color = RD.ink, style = MaterialTheme.typography.bodyMedium)
        LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth().height(4.dp), trackColor = RD.hair, gapSize = 0.dp, drawStopIndicator = {})
    }
}

@Composable
internal fun TrackingRaceRow(
    raceId: String, race: TrackingRace?, state: String? = null, illustrated: Boolean = false, onClick: () -> Unit
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button,
        onClickLabel = "Open Grand Prix", onClick = rememberHapticClick(onClick = onClick)).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val identity = race?.identity ?: RaceIdentity.parse(raceId)
        identity?.let {
            Column(Modifier.widthIn(min = 46.dp)) {
                Text(it.season.toString(), color = RD.ink, style = MaterialTheme.typography.titleMedium)
                Caption("R${it.round}", Modifier.clearAndSetSemantics { contentDescription = "Round ${it.round}" }, maxLines = Int.MAX_VALUE)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(race?.name ?: raceFallback(raceId), color = RD.ink, style = MaterialTheme.typography.titleMedium)
            race?.circuit?.takeIf(String::isNotBlank)?.let { Caption(it, maxLines = Int.MAX_VALUE) }
            state?.let { label ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (label == "Watched") Icon(Icons.Outlined.CheckCircle, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Caption(label, maxLines = Int.MAX_VALUE)
                }
            }
        }
        if (LocalDensity.current.fontScale <= 1.3f) {
            if (illustrated) CommunityCircuitPanel(race?.artworkKey, identity?.season, Modifier.size(64.dp, 44.dp))
            else if (race?.outlineKey != null) RDCircuit(race.outlineKey, Modifier.size(48.dp, 32.dp).clearAndSetSemantics {})
        }
        CommunityArrow()
    }
}

internal fun raceFallback(id: String): String = RaceIdentity.parse(id)?.let { "Grand Prix · Round ${it.round}" } ?: "Grand Prix"

@Composable
internal fun trackingMetadata(model: CommunityTrackingViewModel, ids: Iterable<String>): Map<String, TrackingRace> {
    val years = remember(ids) { ids.mapNotNull { RaceIdentity.parse(it)?.season }.toSet() }
    val seasons by model.seasons.collectAsStateWithLifecycle()
    LaunchedEffect(years) { years.forEach { model.loadSeason(it) } }
    return remember(years, seasons) {
        years.flatMap { year -> (seasons[year] as? CommunityLoad.Ready)?.value.orEmpty() }.associateBy { it.id }
    }
}

@Composable
private fun TrackingAccess(ui: TrackingUi) {
    val uid = ui.account.uid
    val readError = ui.state.readError.takeIf { ui.state.uid == uid }
    when {
        uid == null && !ui.account.loading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            RDStateIllustration(StateArtwork.SIGNED_OUT, Modifier.padding(bottom = 12.dp))
            PillButton("Sign in", ui.signIn, Modifier.fillMaxWidth())
        }
        uid != null && readError != null -> CommunityError(readError) { ui.model.retry(uid) }
        else -> CommunityLoading()
    }
}

@Composable
private fun SyncNotice(ui: TrackingUi, snapshot: TrackingSnapshot) {
    val uid = ui.account.uid
    if (uid != null && uid == ui.state.uid && ui.state.readError != null) {
        CommunityError("Saved history may be out of date. ${ui.state.readError}") { ui.model.retry(uid) }
        return
    }
    val status = if (snapshot.pending) "Changes waiting to sync" else if (snapshot.fromCache) "Showing saved history offline" else return
    Caption(status, Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, maxLines = Int.MAX_VALUE)
}

@Composable
private fun TrackingIntro(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CommunityHeading(title, style = MaterialTheme.typography.displaySmall)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = RD.secondary)
    }
}

@Composable
private fun TrackingEmpty(title: String, detail: String, art: StateArtwork, onDiscover: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RDState(title, detail, art = art)
        PillButton("Explore Discover", onDiscover, Modifier.fillMaxWidth(), primary = false)
    }
}

@Composable
internal fun TrackingList(content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize().testTag("community-tracking-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

private fun grandPrixCount(count: Int) = if (count == 1) "1 Grand Prix" else "$count Grands Prix"
