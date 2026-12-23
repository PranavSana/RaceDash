package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

internal fun LazyListScope.raceTelemetryTab(telemetry: TelemetryData, results: List<RaceResult>, raceIsCompleted: Boolean) {
    // Performance data: how the race unfolded, then who was fastest, sectors and top speed.
    val teams = (results.map { it.driverCode to it.team } + telemetry.positions.map { it.driverCode to it.team }).filter { it.second.isNotBlank() }.toMap()
    if (telemetry.gapToLeader.isNotEmpty() || telemetry.positions.isNotEmpty() || telemetry.lapTimes.isNotEmpty()) item(key = "race-story") { RaceStoryCharts(telemetry, results) }
    if (telemetry.lapsLed.isNotEmpty()) item(key = "laps-led") { LapsLedCard(telemetry.lapsLed, teams) }
    if (telemetry.fastestLaps.isNotEmpty()) {
        item { TelemetrySectionHeader("Fastest laps") }
        items(telemetry.fastestLaps) { lap -> FastestLapCard(lap = lap) }
    }
    if (telemetry.sectorBests.isNotEmpty()) {
        item { TelemetrySectionHeader("Sector bests and ideal lap") }
        item { SectorBestsCard(telemetry.sectorBests) }
    }
    if (telemetry.topSpeeds.isNotEmpty()) {
        item { TelemetrySectionHeader("Top speeds") }
        item { TopSpeedsCard(telemetry.topSpeeds) }
    }
    if (telemetry.fastestLaps.isEmpty() && telemetry.lapTimes.isEmpty() &&
        telemetry.sectorBests.isEmpty() && telemetry.topSpeeds.isEmpty() && telemetry.gapToLeader.isEmpty() && telemetry.positions.isEmpty()) {
        item { EmptyHint(if (!raceIsCompleted) "Telemetry available after the race" else "Telemetry data not available for this race") }
    }
}
