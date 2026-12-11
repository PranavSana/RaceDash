package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

internal fun LazyListScope.raceTelemetryTab(telemetry: TelemetryData, results: List<RaceResult>, raceIsCompleted: Boolean) {
    // Performance data: who was fastest, how the pace evolved, sectors and top speed.
    if (telemetry.gapToLeader.isNotEmpty()) item { GapToLeaderChart(telemetry.gapToLeader) }
    if (telemetry.positions.isNotEmpty()) item { PositionSection(telemetry.positions, results) }
    if (telemetry.lapsLed.isNotEmpty()) item {
        Caption(telemetry.lapsLed.joinToString(" · ") { "${it.driverCode} ${it.laps}" },
            Modifier.padding(vertical = 8.dp), maxLines = 4)
    }
    if (telemetry.fastestLaps.isNotEmpty()) {
        item { TelemetrySectionHeader(title = "⚡ FASTEST LAPS") }
        items(telemetry.fastestLaps) { lap -> FastestLapCard(lap = lap) }
    }
    if (telemetry.lapTimes.isNotEmpty()) {
        item { RaceAnalysisSection(lapTimes = telemetry.lapTimes, results = results) }
    }
    if (telemetry.sectorBests.isNotEmpty()) {
        item { TelemetrySectionHeader(title = "⏱ SECTOR BESTS & IDEAL LAP") }
        item { SectorBestsCard(telemetry.sectorBests) }
    }
    if (telemetry.topSpeeds.isNotEmpty()) {
        item { TelemetrySectionHeader(title = "💨 TOP SPEEDS") }
        item { TopSpeedsCard(telemetry.topSpeeds) }
    }
    if (telemetry.fastestLaps.isEmpty() && telemetry.lapTimes.isEmpty() &&
        telemetry.sectorBests.isEmpty() && telemetry.topSpeeds.isEmpty() && telemetry.gapToLeader.isEmpty()) {
        item { EmptyHint(if (!raceIsCompleted) "Telemetry available after the race" else "Telemetry data not available for this race") }
    }
}
