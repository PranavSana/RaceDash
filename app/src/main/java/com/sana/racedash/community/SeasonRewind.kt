package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.ChampionshipProgressionSection
import com.sana.racedash.data.*
import com.sana.racedash.seasonChampionshipItems
import com.sana.racedash.ui.components.*

internal fun rewindThroughRound(year: Int, logged: Collection<String>, held: Collection<String>): Int {
    val latest = logged.mapNotNull(RaceIdentity::parse).filter { it.season == year }.maxOfOrNull { it.round } ?: 0
    val firstHeld = held.mapNotNull(RaceIdentity::parse).filter { it.season == year }.minOfOrNull { it.round }
    return firstHeld?.let { minOf(latest, it - 1) } ?: latest
}

internal fun ChampionshipProgression.throughRound(round: Int): ChampionshipProgression =
    copy(rounds = rounds.filter { it.round <= round }, series = series.mapNotNull { driver ->
        val points = driver.points.filter { it.round <= round }
        driver.copy(points = points).takeIf { points.isNotEmpty() }
    }.sortedWith(compareBy<ProgressionSeries> { it.points.lastOrNull { p -> p.round == round }?.position ?: Int.MAX_VALUE }
        .thenBy { it.identity.id }), completed = false)

@Composable
internal fun RewindToggle(enabled: Boolean, available: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Rewind mode", color = RD.ink)
            Caption(if (available) "See the championship through the last round you watched." else "Sign in and log a viewing to rewind.")
        }
        Switch(checked = enabled, onCheckedChange = onChange, enabled = available,
            modifier = Modifier.semantics { contentDescription = "Rewind mode" })
    }
}

internal data class RewindData(val drivers: ChampionshipProgression, val constructors: ChampionshipProgression) {
    fun snapshot(round: Int): SeasonChampionship {
        fun rows(category: ChampionshipProgression) = category.series.mapNotNull { driver ->
            val value = driver.points.firstOrNull { it.round == round } ?: return@mapNotNull null
            val position = value.position ?: return@mapNotNull null
            ChampionshipStanding(driver.identity.id, position, driver.identity.name, driver.identity.code, points = value.points)
        }.sortedBy { it.position }
        return SeasonChampionship(drivers.season, false, rows(drivers), rows(constructors),
            constructorsContested = constructors.contested, snapshotRound = round)
    }
}

internal fun LazyListScope.rewindItems(
    year: Int, round: Int, state: Result<RewindData>, category: ProgressionCategory,
    expanded: Boolean, onCategory: (ProgressionCategory) -> Unit, onExpand: (Boolean) -> Unit, onRetry: () -> Unit
) {
    if (round == 0) {
        item("rewind-empty") { RDState("Ready to rewind", "Log your first race this season to see the championship at that round.") }
        return
    }
    when (state) {
        Result.Loading -> item("rewind-loading") { RDState("Loading standings", "Opening the snapshot after round $round.") }
        is Result.Error -> item("rewind-error") { RDState("Standings unavailable", state.message, onRetry) }
        is Result.Success -> {
            val data = state.data
            val standings = data.snapshot(round)
            item("rewind-round") { RDLabel("Through round $round") }
            seasonChampionshipItems(standings, category.ordinal, expanded,
                { onCategory(ProgressionCategory.entries[it]) }, onExpand)
            item("rewind-chart") {
                val progression = if (category == ProgressionCategory.DRIVERS) data.drivers else data.constructors
                ChampionshipProgressionSection(year, category, Result.Success(progression), onCategory, onRetry)
            }
        }
    }
}
