package com.sana.racedash.ui.share

import androidx.compose.runtime.Composable
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.getTeamColor
import com.sana.racedash.recapNumber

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
        recap.totalOvertakes?.let { ShareStat("Overtakes", it.toString()) }
        val conditions = listOfNotNull(recap.wasWetRace?.let { if (it) "Wet" else "Dry" },
            recap.maxTrackTemp?.let { "${recapNumber(it)}°C track" })
        if (conditions.isNotEmpty()) ShareStat("Conditions", conditions.joinToString(" · "))
    }
}
