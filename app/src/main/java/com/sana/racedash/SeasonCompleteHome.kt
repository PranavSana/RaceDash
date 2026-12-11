package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sana.racedash.community.LocalTracking
import com.sana.racedash.community.trackingRace
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.share.ChampionshipShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.share.driversChampionshipShareData
import com.sana.racedash.ui.theme.getTeamColorById
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeasonCompleteHome(
    year: Int, held: Boolean, drivers: List<DashboardStanding>, teams: List<ConstructorStanding>,
    profiles: Map<String, DriverProfile>, results: Map<Int, RoundResults>, races: List<Race>,
    nextCalendarYear: Int?, onAwards: () -> Unit, onRecap: (() -> Unit)?
) {
    var sharing by remember { mutableStateOf(false) }
    val champion = drivers.firstOrNull { it.position == 1 }
    val winningTeam = teams.firstOrNull { it.position == 1 }
    val share = if (held) null else driversChampionshipShareData(year, drivers, races.size, races.size)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RDLabel("Season complete")
        if (held) RDState("Results held", "Reveal the final race to see the champions.")
        else if (champion != null && winningTeam != null) {
            RDLabel("$year World Champion")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RDPortrait(profiles[champion.driverCode]?.headshots.orEmpty(), champion.driverCode,
                    getTeamColorById(champion.constructorId), Modifier.size(96.dp))
                RDDisplay(listOf(champion.firstName, champion.lastName).joinToString(" "), Modifier.weight(1f), size = 34)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TeamLogo(ConstructorBrand.resolve(winningTeam.teamName), Modifier.size(48.dp))
                Column {
                    RDLabel("Constructors’ champion")
                    Text(winningTeam.teamName, color = RD.ink, fontWeight = FontWeight.Medium)
                }
            }
            SectionHeader("Season in numbers", onClick = onAwards)
            val wins = remember(results) {
                results.values.mapNotNull { data -> data.raceResults.firstOrNull { it.position == 1 }?.driverCode }
                    .groupingBy { it }.eachCount().maxByOrNull { it.value }
            }
            val poles = remember(results) {
                results.values.mapNotNull { data -> data.qualiResults.firstOrNull { it.position == 1 }?.driverCode }
                    .groupingBy { it }.eachCount().maxByOrNull { it.value }
            }
            val mover = remember(results, races) { computeSeasonAwards(results, races).bestSingleRaceClimb }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wins?.let { PillButton("Most wins · ${it.key}", onAwards, primary = false) }
                poles?.let { PillButton("Most poles · ${it.key}", onAwards, primary = false) }
                mover?.let { PillButton("Biggest mover · ${it.driverName}", onAwards, primary = false, wrapText = true) }
            }
            if (share != null) PillButton("Share the season", { sharing = true }, accent = true)
        } else RDState("Championship pending", "The champions appear when final standings are published.")
        if (onRecap != null) PillButton("Your $year in review", onRecap, primary = false)
        RDLabel("Next season")
        Caption(if (nextCalendarYear != null) "$nextCalendarYear calendar published" else "${year + 1} calendar not yet published", maxLines = 3)
    }
    if (sharing && share != null) SharePreviewDialog("championship_$year", { sharing = false }) { ChampionshipShareCard(share) }
}

@Composable
internal fun TestingHome(testing: List<TestingSession>, roundOne: Race?) {
    val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm")
    RDCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RDLabel("Pre-season testing")
            testing.forEach { session ->
                Text(session.name, color = RD.ink, fontWeight = FontWeight.Medium)
                Caption(session.start.format(dateFormat))
                session.results.take(5).forEach { result ->
                    Caption(listOfNotNull(result.code, result.time,
                        result.laps?.let { plural(it, "lap") }).joinToString(" · "), maxLines = 2)
                }
            }
            roundOne?.let {
                val days = Duration.between(LocalDateTime.now(), it.raceDateTime).toDays().coerceAtLeast(0)
                Caption("Round 1 · ${it.shortName} · ${if (days > 0) plural(days.toInt(), "day") else "Today"}", maxLines = 2)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeRaceActions(race: Race, year: Int, onRate: (String) -> Unit) {
    val tracking = LocalTracking.current ?: return
    val uid = tracking.account.uid ?: return
    val row = race.trackingRace(year)
    val watched = tracking.snapshot?.byRace?.get(row.id).orEmpty().isNotEmpty()
    FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!watched && tracking.account.trackingReady && tracking.snapshot != null) {
            PillButton("Watched", { tracking.model.quickWatch(uid, row, true) }, primary = false)
        }
        PillButton("Rate", { onRate(row.id) }, primary = false)
    }
}
