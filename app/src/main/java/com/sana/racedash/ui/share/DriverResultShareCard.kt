package com.sana.racedash.ui.share

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sana.racedash.getTeamColor

/** One driver's drive. Fields the source doesn't have (grid, points, fastest lap) are simply not shown. */
@Composable
fun DriverResultShareCard(data: DriverResultShareData) {
    ShareFrame(
        accent = getTeamColor(data.team),
        kicker = data.kicker,
        hero = data.hero,
        title = data.driverName,
        subtitle = data.team
    ) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                data.started?.let { ShareStat("Started", it) }
                ShareStat("Finished", data.finished)
                data.positionsGained?.let { ShareStat("Positions", signed(it)) }
            }
            Column(Modifier.weight(1f)) {
                data.points?.let { ShareStat("Points", com.sana.racedash.data.recapNumber(it)) }
                data.fastestLap?.let { ShareStat("Fastest lap", it) }
            }
        }
    }
}

private fun signed(n: Int) = when { n > 0 -> "+$n"; n < 0 -> "−${-n}"; else -> "0" }
