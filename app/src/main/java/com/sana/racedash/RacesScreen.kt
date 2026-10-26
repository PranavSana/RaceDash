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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
fun RacesScreen(viewModel: RaceCatalogViewModel, onRaceClick: (CatalogRace) -> Unit, spoilerFreeMode: Boolean) {
    val calendar by viewModel.calendar.collectAsStateWithLifecycle()
    val season by viewModel.selectedSeason.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val seasonError by viewModel.seasonError.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var picker by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("$season Calendar", onTitleClick = { picker = true })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(seasons.take(4), key = { it }) { year ->
                PillButton("$year", { viewModel.select(year) }, primary = season == year, selected = season == year)
            }
        }
        if (seasonError != null) RDState("Season list unavailable", seasonError.orEmpty(), viewModel::loadSeasons)
        val selectedCalendar = calendar
        val contentState = if (selectedCalendar is Result.Success && selectedCalendar.data.season != season) Result.Loading else selectedCalendar
        when (val state = contentState) {
            Result.Loading -> RDState("Loading calendar", "Loading the selected season.")
            is Result.Error -> RDState("Calendar unavailable", state.message, viewModel::retry)
            is Result.Success -> {
                val races = state.data.races
                if (races.isEmpty()) RDState("Calendar not published", "No races are available for this season.", viewModel::retry)
                else {
                    val done = races.count { it.completed }
                    val currentRaces = races.mapNotNull { it.currentRace }
                    val nextId = if (currentRaces.isEmpty()) null else nextHomeRace(currentRaces, LocalDateTime.now())?.id
                    val visible = races.filter { filter == 0 || if (filter == 1) !it.completed else it.completed }
                    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                        item {
                            RDLabel("Season progress")
                            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                                RDDisplay("$done", size = 62); Text("/${races.size}", color = RD.tertiary, fontSize = 48.sp)
                                Text(" rounds", color = RD.secondary, fontSize = 20.sp)
                            }
                            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                races.forEach { race ->
                                    Box(Modifier.weight(1f).height(18.dp).background(when {
                                        race.completed -> RD.ink
                                        nextId != null && race.currentRace?.id == nextId -> RD.Red
                                        else -> RD.hair
                                    }, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Caption(races.first().circuit.location.ifBlank { races.first().circuit.name }, Modifier.weight(1f))
                                Caption(races.last().circuit.location.ifBlank { races.last().circuit.name })
                            }
                            ScrollablePills(listOf("All", "Upcoming", "Results"), filter, { filter = it }, Modifier.padding(vertical = 16.dp))
                        }
                        if (visible.isEmpty()) item {
                            RDState(if (filter == 1) "No upcoming races" else "No results yet",
                                if (filter == 1 && done == races.size) "This season is complete. Browse All or Results." else "No races match this filter yet.")
                        }
                        items(visible, key = { it.id }) { race ->
                            CatalogRaceCard(race, nextId != null && race.currentRace?.id == nextId, spoilerFreeMode) { onRaceClick(race) }
                        }
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
    if (picker) SeasonPicker(seasons, season, viewModel::select) { picker = false }
}

@Composable
private fun CatalogRaceCard(race: CatalogRace, next: Boolean, spoilerFreeMode: Boolean, onClick: () -> Unit) {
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
                race.completed -> StatusPill(if (spoilerFreeMode) "Done" else race.winnerCode ?: "Done")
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
