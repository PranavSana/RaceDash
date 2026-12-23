package com.sana.racedash.ui.share

import com.sana.racedash.data.recapNumber
import androidx.compose.runtime.Composable
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.getTeamColor

@Composable
fun RaceRecapShareCard(recap: RaceRecapData) {
    ShareFrame(
        accent = getTeamColor(recap.winner.team),
        kicker = "${recap.race.shortName} · Round ${recap.race.round}",
        hero = "P1",
        title = recap.winner.driverName,
        subtitle = recap.winner.team
    ) {
        recap.fastestLap?.let { ShareStat("Fastest lap", "${it.driverName} · ${it.lapTime}") }
        recap.biggestMover?.let { ShareStat("Biggest mover", "${it.result.driverName} +${it.positionsGained}") }
        recap.totalOvertakes?.let { ShareStat("Position changes", it.toString()) }
        val conditions = listOfNotNull(recap.wasWetRace?.let { if (it) "Wet" else "Dry" },
            recap.maxTrackTemp?.let { "${recapNumber(it)}°C track" })
        if (conditions.isNotEmpty()) ShareStat("Conditions", conditions.joinToString(" · "))
    }
}
