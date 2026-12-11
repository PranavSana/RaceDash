package com.sana.racedash

import com.sana.racedash.community.LocalTracking
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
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
    onDriverStanding: (ChampionshipStanding) -> Unit = {},
    onConstructorStanding: (ChampionshipStanding) -> Unit = {},
    discovery: HistoricalDiscoveryViewModel? = null,
    onHistoricRace: (String) -> Unit = {}
) {
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val season by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val seasonError by viewModel.seasonError.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var circuitType by rememberSaveable(season) { mutableStateOf("") }
    var wetOnly by rememberSaveable(season) { mutableStateOf(false) }
    val wetRounds by produceState<Set<Int>>(emptySet(), season, wetOnly) {
        value = if (!wetOnly) emptySet() else try {
            viewModel.repository.wetRounds(season)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptySet()
        }
    }
    var picker by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("$season Season", onTitleClick = { picker = true }, onShare = onShare?.let { share -> { share(season) } }, shareLabel = "Share season")
        LazyRow(modifier = Modifier.selectableGroup(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(if (season in seasons.take(4)) seasons.take(4) else seasons.take(3) + season, key = { it }, contentType = { "season-shortcut" }) { year ->
                RaceSelectionPill("$year", season == year, { viewModel.select(year) })
            }
        }
        if (seasonError != null) Column(Modifier.padding(horizontal = ScreenPadding)) {
            CalendarState("Season list unavailable", seasonError.orEmpty(), viewModel::loadSeasons)
        }
        // Only a historical season subscribes to standings; the active season's championship lives on Drivers.
        val heldSeason = com.sana.racedash.community.LocalTracking.current?.heldRaceId?.let(RaceIdentity::parse)?.season
        val championship = if (season < viewModel.repository.activeSeason && season != heldSeason) viewModel.championship.collectAsStateWithLifecycle().value else null
        RacesSeasonContent(season, calendar, filter, { filter = it }, viewModel::retry, onRaceClick,
            championship, viewModel::retryChampionship, onDriverStanding, onConstructorStanding,
            circuitType = circuitType, onCircuitType = { circuitType = it },
            wetOnly = wetOnly, onWetOnly = { wetOnly = !wetOnly }, wetRounds = wetRounds,
            discoverHistory = discovery?.let { vm -> { val archive by vm.archive.collectAsStateWithLifecycle(); DiscoverHistoryRow(archive, vm::open, { vm.randomRaceId()?.let(onHistoricRace) }, vm::load) } })
    }
    if (discovery != null) HistoricalDiscoveryHost(discovery, onHistoricRace)
    if (picker) SeasonPicker(seasons, season, viewModel::select) { picker = false }
}

/**
 * The active season is the race calendar, then history discovery; its championship lives on Drivers. A historical season
 * ([championship] != null) leads with its official final standings, then the calendar, then history discovery.
 * Championship progression is never shown here; it stays under the current Drivers standings.
 */
@Composable
internal fun RacesSeasonContent(
    season: Int,
    calendar: Result<CatalogSeason>,
    filter: Int,
    onFilterChange: (Int) -> Unit,
    retryCalendar: () -> Unit,
    onRaceClick: (CatalogRace) -> Unit,
    championship: Result<SeasonChampionship>? = null,
    retryChampionship: () -> Unit = {},
    onDriverStanding: (ChampionshipStanding) -> Unit = {},
    onConstructorStanding: (ChampionshipStanding) -> Unit = {},
    discoverHistory: (@Composable () -> Unit)? = null,
    circuitType: String = "", onCircuitType: (String) -> Unit = {},
    wetOnly: Boolean = false, onWetOnly: () -> Unit = {}, wetRounds: Set<Int> = emptySet()
) {
    var selectedTab by rememberSaveable(season) { mutableIntStateOf(0) }
    var driversExpanded by rememberSaveable(season) { mutableStateOf(false) }
    var constructorsExpanded by rememberSaveable(season) { mutableStateOf(false) }
    val tracking = com.sana.racedash.community.LocalTracking.current
    val selectedCalendar = if (calendar is Result.Success && calendar.data.season != season) Result.Loading else calendar
    val selectedChampionship = if (championship is Result.Success && championship.data.season != season) Result.Loading else championship
    val listState = key(season) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().testTag("season-content"), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        when (val state = selectedChampionship) {
            null -> Unit
            Result.Loading -> item(key = "championship-loading", contentType = "championship-message") {
                ChampionshipStatus("Loading championship", "Loading the selected season's standings.")
            }
            is Result.Error -> item(key = "championship-error", contentType = "championship-message") {
                ChampionshipStatus("Championship unavailable", state.message, retryChampionship)
            }
            is Result.Success -> seasonChampionshipItems(state.data, selectedTab,
                if (selectedTab == 0) driversExpanded else constructorsExpanded,
                { selectedTab = it }, { if (selectedTab == 0) driversExpanded = it else constructorsExpanded = it },
                onDriverStanding, onConstructorStanding)
        }
        when (val state = selectedCalendar) {
            Result.Loading -> item(key = "calendar-loading", contentType = "calendar-state") { CalendarState("Loading calendar", "Loading the selected season.", loading = true) }
            is Result.Error -> item(key = "calendar-error", contentType = "calendar-state") { CalendarState("Calendar unavailable", state.message, retryCalendar) }
            is Result.Success -> {
                val races = state.data.races
                if (races.isEmpty()) item(key = "calendar-empty", contentType = "calendar-state") { CalendarState("Calendar not published", "No races are available for this season.", retryCalendar) }
                else {
                    val eligible = races.filter { it.currentRace?.status != SessionStatus.CANCELLED }
                    val done = eligible.count { it.completed }
                    val currentRaces = races.mapNotNull { it.currentRace }
                    val nextId = if (currentRaces.isEmpty()) null else nextHomeRace(currentRaces, LocalDateTime.now())?.id
                    val visible = races.filter { race ->
                        (filter == 0 || if (filter == 1) !race.completed && race.currentRace?.status != SessionStatus.CANCELLED else race.completed) &&
                            (circuitType.isEmpty() || race.circuit.type == circuitType) &&
                            (!wetOnly || (race.round in wetRounds && tracking?.obscured(race.id, protectUnknown = false) != true))
                    }
                    item(key = "calendar-heading", contentType = "calendar-heading") {
                        // Under a historical championship the calendar is separated by a hairline; otherwise it opens the screen.
                        Column(Modifier.padding(top = if (championship != null) 24.dp else 8.dp)) {
                            if (championship != null) HorizontalDivider(color = RD.hair)
                            if (season < OPENF1_FIRST_SEASON && LocalEraPlatesEnabled.current &&
                                LocalDensity.current.fontScale < 1.5f
                            ) {
                                RDEraPlate(season, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp)
                                    .aspectRatio(3f))
                            }
                            Text("RACE CALENDAR", Modifier.padding(top = if (championship != null) 16.dp else 0.dp).semantics { heading() },
                                color = RD.ink, style = MaterialTheme.typography.titleLarge)
                            Caption("$done / ${eligible.size} rounds complete", Modifier.padding(top = 5.dp))
                            Row(Modifier.fillMaxWidth().padding(top = 10.dp).clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                eligible.forEach { race ->
                                    Box(Modifier.weight(1f).height(4.dp).background(when {
                                        race.completed -> RD.ink
                                        nextId != null && race.currentRace?.id == nextId -> RD.Red
                                        else -> RD.hair
                                    }, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                                }
                            }
                            RaceCalendarFilters(filter, onFilterChange)
                            if (season >= OPENF1_FIRST_SEASON) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (races.any { it.circuit.type == "Temporary - Street" }) item {
                                    RaceSelectionPill("Street", circuitType == "Temporary - Street",
                                        { onCircuitType(if (circuitType == "Temporary - Street") "" else "Temporary - Street") })
                                }
                                if (races.any { it.circuit.type == "Permanent" }) item {
                                    RaceSelectionPill("Permanent", circuitType == "Permanent",
                                        { onCircuitType(if (circuitType == "Permanent") "" else "Permanent") })
                                }
                                item { RaceSelectionPill("Wet races", wetOnly, onWetOnly) }
                            }
                        }
                    }
                    if (visible.isEmpty()) item(key = "calendar-filter-empty", contentType = "calendar-state") {
                        CalendarState(if (filter == 1) "No upcoming races" else "No results yet",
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
internal fun RaceSelectionPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) RD.ink.copy(alpha = .10f) else androidx.compose.ui.graphics.Color.Transparent, tween(160), label = "race selection")
    Box(Modifier.background(fill, RD.Shape).selectable(selected, role = Role.Tab, onClick = rememberHapticSelect(selected, onClick))
        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, color = RD.ink, style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
internal fun RaceCalendarFilters(selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 12.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(listOf("All", "Upcoming", "Results"), key = { _, label -> label }) { index, label ->
            RaceSelectionPill(label, selected == index, { onSelect(index) })
        }
    }
}

@Composable
internal fun CalendarState(title: String, detail: String, retry: (() -> Unit)? = null, loading: Boolean = false) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 16.dp), color = RD.ink, trackColor = RD.hair)
        Text(title, color = RD.ink, style = MaterialTheme.typography.titleLarge)
        Text(detail, Modifier.padding(top = 6.dp), color = RD.secondary, style = MaterialTheme.typography.bodyLarge)
        if (retry != null) TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again", color = RD.ink) }
    }
}

@Composable
private fun ChampionshipStatus(title: String, detail: String, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(title, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Caption(detail, Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE)
        if (retry != null) TextButton(onClick = retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Retry championship", color = RD.ink) }
    }
}

@Composable
internal fun CatalogRaceCard(race: CatalogRace, next: Boolean, onClick: () -> Unit) {
    val date = race.date.format(DateTimeFormatter.ofPattern("d MMM"))
    val winner = race.winnerCode.takeUnless { LocalTracking.current?.obscured(race.id, protectUnknown = false) == true }
    val status = when {
        race.currentRace?.status == SessionStatus.CANCELLED -> "Cancelled"
        race.completed -> winner ?: "Done"
        next -> "Next"
        else -> null
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth / LocalDensity.current.fontScale < 300.dp
        Column(Modifier.fillMaxWidth().background(if (next) RD.ink.copy(alpha = .035f) else androidx.compose.ui.graphics.Color.Transparent)
            .testTag("calendar-race-${race.id}").clickable(role = Role.Button, onClickLabel = "Open race weekend", onClick = rememberHapticClick(onClick = onClick))) {
            Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!compact) CatalogCircuitThumbnail(race, Modifier.size(42.dp).clearAndSetSemantics {})
                Column(Modifier.weight(1f).padding(start = if (compact) 0.dp else 12.dp, end = 12.dp)) {
                    Text("R${race.round.toString().padStart(2, '0')} · $date${if (race.isSprintWeekend) " · Sprint" else ""}", color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                    Text("${race.currentRace?.flagEmoji ?: RaceCountryFlags.flag(race.circuit.country)} ${race.shortName}",
                        Modifier.padding(top = 3.dp).testTag("calendar-name-${race.id}"), color = RD.ink, style = MaterialTheme.typography.titleMedium)
                    Text(if (race.currentRace != null) race.circuit.name else listOf(race.circuit.name, race.circuit.country).filter { it.isNotBlank() }.joinToString(" · "),
                        Modifier.padding(top = 3.dp), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                    if (compact && status != null) Text(if (race.completed && winner != null) "Winner · $status" else status,
                        Modifier.padding(top = 6.dp), color = RD.ink, style = MaterialTheme.typography.labelLarge)
                }
                if (!compact && status != null) StatusPill(status, highlighted = next,
                    modifier = Modifier.semantics { if (race.completed && winner != null) contentDescription = "Winner $status" })
            }
            HorizontalDivider(color = RD.hair)
        }
    }
}

@Composable
internal fun CatalogCircuitThumbnail(race: CatalogRace, modifier: Modifier = Modifier, allowEraPlate: Boolean = true) {
    val outline = race.circuit.outlineKey
    val placeholder: @Composable () -> Unit = {
        Icon(Icons.Outlined.Flag, "Circuit layout unavailable", Modifier.size(24.dp), tint = RD.tertiary)
    }
    val fallback: @Composable () -> Unit = {
        if (allowEraPlate) RDEraPlateOrPlaceholder(race.identity.season, placeholder) else placeholder()
    }
    if (outline != null) RDCircuit(outline, modifier, unavailable = fallback)
    else Box(modifier, Alignment.Center) { fallback() }
}

internal fun daysAway(race: Race, now: LocalDateTime): String {
    val duration = Duration.between(now, race.raceDateTime)
    return when {
        duration.toDays() >= 1 -> "in ${duration.toDays()}d"
        duration.toHours() >= 1 -> "in ${duration.toHours()}h"
        else -> "soon"
    }
}
