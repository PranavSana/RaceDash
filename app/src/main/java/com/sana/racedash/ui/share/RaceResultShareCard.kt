package com.sana.racedash.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.sana.racedash.Race
import com.sana.racedash.data.RaceResult
import com.sana.racedash.getTeamColor

@Composable
fun RaceResultShareCard(race: Race, result: RaceResult, points: Int, hasFastestLapBonus: Boolean) {
    ShareFrame(
        accent = getTeamColor(result.team),
        kicker = "${race.shortName} · Round ${race.round}",
        hero = if (result.isClassifiedFinish) "P${result.position}" else result.status,
        title = result.driverName,
        subtitle = result.team
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            ShareStat("Points", "$points")
            if (result.grid > 0) ShareStat("Grid", "P${result.grid}")
            if (hasFastestLapBonus) ShareStat("Bonus", "Fastest lap")
        }
    }
}
