package com.sana.racedash

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
fun RacesScreen(
    viewModel: RaceCatalogViewModel,
    onRaceClick: (CatalogRace) -> Unit,
    onShare: ((Int) -> Unit)? = null,
    discovery: HistoricalDiscoveryViewModel? = null,
    onHistoricRace: (String) -> Unit = {}
) {
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val season by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val seasonError by viewModel.seasonError.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("$season Season", onTitleClick = { picker = true }, onShare = onShare?.let { share -> { share(season) } }, shareLabel = "Share season")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(seasons.take(4), key = { it }, contentType = { "season-shortcut" }) { year ->
                PillButton("$year", { viewModel.select(year) }, primary = season == year, selected = season == year)
            }
        }
        if (seasonError != null) RDState("Season list unavailable", seasonError.orEmpty(), viewModel::loadSeasons)
        RacesSeasonContent(season, calendar, filter, { filter = it }, viewModel::retry, onRaceClick,
            discoverHistory = discovery?.let { vm -> { val archive by vm.archive.collectAsStateWithLifecycle(); DiscoverHistoryRow(archive, vm::open, { vm.randomRaceId()?.let(onHistoricRace) }, vm::load) } })
    }
    if (discovery != null) HistoricalDiscoveryHost(discovery, onHistoricRace)
    if (picker) SeasonPicker(seasons, season, viewModel::select) { picker = false }
}

/** The Races tab is the race calendar (then history discovery). Championship standings and progression live on Drivers. */
@Composable
internal fun RacesSeasonContent(
    season: Int,
    calendar: Result<CatalogSeason>,
    filter: Int,
    onFilterChange: (Int) -> Unit,
    retryCalendar: () -> Unit,
    onRaceClick: (CatalogRace) -> Unit,
    discoverHistory: (@Composable () -> Unit)? = null
) {
    val selectedCalendar = if (calendar is Result.Success && calendar.data.season != season) Result.Loading else calendar
    val listState = key(season) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().testTag("season-content"), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        when (val state = selectedCalendar) {
            Result.Loading -> item(key = "calendar-loading", contentType = "calendar-state") { RDState("Loading calendar", "Loading the selected season.") }
            is Result.Error -> item(key = "calendar-error", contentType = "calendar-state") { RDState("Calendar unavailable", state.message, retryCalendar) }
            is Result.Success -> {
                val races = state.data.races
                if (races.isEmpty()) item(key = "calendar-empty", contentType = "calendar-state") { RDState("Calendar not published", "No races are available for this season.", retryCalendar) }
                else {
                    val done = races.count { it.completed }
                    val currentRaces = races.mapNotNull { it.currentRace }
                    val nextId = if (currentRaces.isEmpty()) null else nextHomeRace(currentRaces, LocalDateTime.now())?.id
                    val visible = races.filter { filter == 0 || if (filter == 1) !it.completed else it.completed }
                    item(key = "calendar-heading", contentType = "calendar-heading") {
                        Column(Modifier.padding(top = 8.dp)) {
                            RDLabel("Race calendar", Modifier.semantics { heading() })
                            Caption("$done / ${races.size} rounds complete", Modifier.padding(top = 5.dp))
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                races.forEach { race ->
                                    Box(Modifier.weight(1f).height(4.dp).background(when {
                                        race.completed -> RD.ink
                                        nextId != null && race.currentRace?.id == nextId -> RD.Red
                                        else -> RD.hair
                                    }, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                                }
                            }
                            ScrollablePills(listOf("All", "Upcoming", "Results"), filter, onFilterChange, Modifier.padding(vertical = 12.dp))
                        }
                    }
                    if (visible.isEmpty()) item(key = "calendar-filter-empty", contentType = "calendar-state") {
                        RDState(if (filter == 1) "No upcoming races" else "No results yet",
                            if (filter == 1 && done == races.size) "This season is complete. Browse All or Results." else "No races match this filter yet.")
                    }
                    items(visible, key = { it.id }, contentType = { "calendar-race" }) { race ->
                        CatalogRaceCard(race, nextId != null && race.currentRace?.id == nextId) { onRaceClick(race) }
                    }
                }
            }
        }
        // History discovery follows the calendar; it never sits above it.
        if (discoverHistory != null) item(key = "discover-history", contentType = "discover-history") {
            Column(Modifier.padding(top = 16.dp)) { HorizontalDivider(color = RD.hair, modifier = Modifier.padding(bottom = 12.dp)); discoverHistory() }
        }
        item(key = "season-bottom-space", contentType = "spacer") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CatalogRaceCard(race: CatalogRace, next: Boolean, onClick: () -> Unit) {
    val date = race.date.format(DateTimeFormatter.ofPattern("d MMM"))
    RDCard(Modifier.fillMaxWidth().clickable(onClick = rememberHapticClick(onClick = onClick))) {
        Row(Modifier.fillMaxWidth().background(if (next) RD.Red.copy(alpha = .08f) else androidx.compose.ui.graphics.Color.Transparent).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CatalogCircuitThumbnail(race, Modifier.size(46.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                RDLabel("R${race.round.toString().padStart(2, '0')} · $date${if (race.isSprintWeekend) " · Sprint" else ""}")
                Text("${race.currentRace?.flagEmoji ?: RaceCountryFlags.flag(race.circuit.country)} ${race.shortName}", color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Caption(if (race.currentRace != null) race.circuit.name else listOf(race.circuit.name, race.circuit.country).filter { it.isNotBlank() }.joinToString(" · "))
            }
            when {
                race.completed -> StatusPill(race.winnerCode ?: "Done")
                next -> StatusPill("Next", highlighted = true)
                else -> Caption(date)
            }
        }
    }
}

@Composable
internal fun CatalogCircuitThumbnail(race: CatalogRace, modifier: Modifier = Modifier) {
    val outline = race.circuit.outlineKey
    if (outline != null) RDCircuit(outline, modifier)
    else Box(modifier, Alignment.Center) { Icon(Icons.Outlined.Flag, "Circuit layout unavailable", Modifier.size(24.dp), tint = RD.tertiary) }
}

internal fun daysAway(race: Race, now: LocalDateTime): String {
    val duration = Duration.between(now, race.raceDateTime)
    return when {
        duration.toDays() >= 1 -> "in ${duration.toDays()}d"
        duration.toHours() >= 1 -> "in ${duration.toHours()}h"
        else -> "soon"
    }
}
