package com.sana.racedash.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.SeasonRecapData
import com.sana.racedash.ui.components.RDCircuit
import com.sana.racedash.ui.components.seasonBackdropPainter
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
internal fun SeasonRecapShareCard(
    season: Int, watched: Int, completed: Int, viewings: Int, modes: List<Pair<String, Int>>, outline: String?
) {
    ShareFrame(
        accent = com.sana.racedash.ui.theme.AccentRed,
        kicker = "$season · Season in review",
        hero = "$watched / $completed",
        title = "Grands Prix watched",
        subtitle = if (viewings == 1) "1 viewing logged" else "$viewings viewings logged",
        showAppLabel = false,
        backdrop = seasonBackdropPainter()
    ) {
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val spacing = if (outline == null) 0.dp else if (modes.size == 4) 5.dp else 12.dp
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing)) {
                modes.forEach { (mode, count) ->
                    ShareStat(mode, count.toString(), compact = modes.size >= 3, labelColor = Color.White.copy(alpha = 0.78f))
                }
            }
            if (outline != null) {
                RDCircuit(outline, Modifier.size(100.dp, 62.dp).clearAndSetSemantics {},
                    outlineTint = Color.White, placeholder = {})
            }
        }
    }
}
