package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

internal fun LazyListScope.raceResultsTab(race: Race, isComplete: Boolean, roundResults: RoundResults?,
    telemetry: TelemetryData, onSessionClick: (String) -> Unit) {
    item { ScrollablePills(listOf("Race", "Qualifying") + if (race.isSprintWeekend) listOf("Sprint", "Sprint Qualifying") else emptyList(), 0, { index -> onSessionClick(listOf("Race", "Qualifying", "Sprint", "Sprint Qualifying")[index]) }, navigates = true) }
    if (roundResults?.raceResults.isNullOrEmpty()) item { RDState(if (isComplete) "Results not published" else "Race yet to start", if (isComplete) "Results usually arrive about 75 min after the chequered flag." else "Classification follows the race.") }
    else items(roundResults!!.raceResults.size) { index ->
        val row = roundResults.raceResults[index]
        RaceResultRow(row, index, fastestLapDriverCode = telemetry.fastestLaps.firstOrNull()?.driverCode.orEmpty())
        if (row.driverCode in roundResults.substituteDrivers) Caption("Substitute", Modifier.padding(start = 14.dp))
    }
}
