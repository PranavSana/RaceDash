package com.sana.racedash.ui.share

import androidx.compose.runtime.Composable
import com.sana.racedash.data.RaceRecapData
import com.sana.racedash.getTeamColor

@Composable
fun RaceRecapShareCard(recap: RaceRecapData) {
    ShareFrame(
        accent = getTeamColor(recap.winnerTeam),
        kicker = "${recap.race.shortName} · Round ${recap.race.round}",
        hero = "P1",
        title = recap.winnerName,
        subtitle = recap.winnerTeam
    ) {
        ShareStat("Fastest lap", "${recap.fastestLapDriver} · ${recap.fastestLapTime}")
        if (recap.biggestMoverGain > 0) ShareStat("Biggest mover", "${recap.biggestMoverName} +${recap.biggestMoverGain}")
        if (recap.totalOvertakes > 0) ShareStat("Overtakes", "${recap.totalOvertakes}")
        if (recap.maxTrackTemp > 0) ShareStat("Conditions", "${if (recap.wasWetRace) "Wet" else "Dry"} · ${"%.0f".format(recap.maxTrackTemp)}°C track")
    }
}
