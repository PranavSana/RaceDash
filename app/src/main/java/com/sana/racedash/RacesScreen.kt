package com.sana.racedash

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
fun RacesScreen(viewModel: DashboardViewModel, onRaceClick: (Int) -> Unit, spoilerFreeMode: Boolean, onHistoricalRaceClick: (HistMeeting, Int) -> Unit = { _, _ -> }) {
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val results by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val calendar by viewModel.calendarResult.collectAsStateWithLifecycle()
    val year = races.firstOrNull()?.raceDateTime?.year ?: LocalDate.now().year
    var season by rememberSaveable(year) { mutableIntStateOf(year) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val done = races.count { it.status == SessionStatus.COMPLETED }
    val next = nextHomeRace(races, LocalDateTime.now())
    Column(Modifier.fillMaxSize()) {
        RDTopBar("$season Calendar")
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(HistoricalRepository.seasons(year)) { y -> PillButton("$y", { season = y }, primary = season == y, selected = season == y) }
        }
        if (season != year) { HistoricalSeason(season) { onHistoricalRaceClick(it, season) }; return@Column }
        if (races.isEmpty()) {
            when (val state = calendar) {
                is Result.Error -> RDState("Calendar unavailable", state.message, viewModel::refresh)
                is Result.Success -> RDState("Calendar not published", "The season schedule has not been published yet.")
                else -> RDState("Loading calendar", "Waiting for the season schedule.")
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            item {
                RDLabel("Season progress")
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) { RDDisplay("$done", size = 62); Text("/${races.size}", color = RD.tertiary, fontSize = 48.sp); Text(" rounds", color = RD.secondary, fontSize = 20.sp) }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    races.sortedBy { it.round }.forEach { r -> Box(Modifier.weight(1f).height(18.dp).background(when { r.status == SessionStatus.COMPLETED -> RD.ink; r.id == next?.id -> RD.Red; else -> RD.hair }, androidx.compose.foundation.shape.RoundedCornerShape(2.dp))) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) { Caption(races.firstOrNull()?.city.orEmpty()); Caption(races.lastOrNull()?.city.orEmpty()) }
                ScrollablePills(listOf("All", "Upcoming", "Results"), filter, { filter = it }, Modifier.padding(vertical = 16.dp))
            }
            val visible = races.filter { filter == 0 || if (filter == 1) it.status != SessionStatus.COMPLETED else it.status == SessionStatus.COMPLETED }
            items(visible, key = { it.id }) { r ->
                val winner = results[r.round]?.raceResults?.firstOrNull { it.position == 1 }
                RDCard(Modifier.fillMaxWidth().clickable(onClick = rememberHapticClick { onRaceClick(r.id) })) {
                    Row(Modifier.fillMaxWidth().background(if (r.id == next?.id) RD.Red.copy(alpha = .08f) else androidx.compose.ui.graphics.Color.Transparent).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RDCircuit(r.circuitName, Modifier.size(46.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            RDLabel("R${r.round.toString().padStart(2, '0')} · ${r.raceDateTime.format(DateTimeFormatter.ofPattern("d MMM"))}${if (r.isSprintWeekend) " · Sprint" else ""}")
                            Text("${r.flagEmoji} ${r.shortName}", color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Caption(r.circuitName)
                        }
                        when {
                            r.status == SessionStatus.COMPLETED -> StatusPill(if (spoilerFreeMode) "Done" else winner?.driverCode ?: "Done")
                            r.id == next?.id -> StatusPill("Next", highlighted = true)
                            else -> Caption(r.raceDateTime.format(DateTimeFormatter.ofPattern("d MMM")))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

internal fun daysAway(race: Race, now: LocalDateTime): String {
    val duration = Duration.between(now, race.raceDateTime)
    return when {
        duration.toDays() >= 1 -> "in ${duration.toDays()}d"
        duration.toHours() >= 1 -> "in ${duration.toHours()}h"
        else -> "soon"
    }
}
