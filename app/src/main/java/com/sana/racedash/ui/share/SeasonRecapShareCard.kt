package com.sana.racedash.ui.share

import androidx.compose.runtime.Composable
import com.sana.racedash.data.SeasonRecapData
import com.sana.racedash.ui.theme.getTeamColorById
import java.time.LocalDate

@Composable
fun SeasonRecapShareCard(recap: SeasonRecapData) {
    ShareFrame(
        accent = getTeamColorById(recap.leaderConstructorId),
        kicker = "${LocalDate.now().year} season · Round ${recap.completedRounds} of ${recap.totalRounds}",
        hero = recap.leaderPoints,
        title = recap.leaderName,
        subtitle = "${recap.leaderTeam} · championship leader" + if (recap.pointsGapToSecond > 0) " · +${recap.pointsGapToSecond}" else ""
    ) {
        ShareStat("Most wins", "${recap.mostWinsDriverName} · ${recap.mostWinsCount}")
        ShareStat("Biggest mover", if (recap.biggestMoverPositionsGained > 0) "${recap.biggestMoverDriverName} +${recap.biggestMoverPositionsGained}" else "No standout mover yet")
    }
}

/** Personal retrospect uses the season share frame and only aggregate viewing information. */
@Composable
internal fun SeasonRecapShareCard(season: Int, watched: Int, completed: Int, viewings: Int, modes: List<Pair<String, Int>>) {
    ShareFrame(
        accent = com.sana.racedash.ui.theme.AccentRed,
        kicker = "$season · Season in review",
        hero = "$watched / $completed",
        title = "Grands Prix watched",
        subtitle = if (viewings == 1) "1 viewing logged" else "$viewings viewings logged",
        showAppLabel = false
    ) {
        modes.forEach { (mode, count) -> ShareStat(mode, count.toString()) }
    }
}
