package com.sana.racedash.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
    val backdrop = seasonBackdropPainter()
    ShareFrame(
        accent = com.sana.racedash.ui.theme.AccentRed,
        kicker = "$season · Season in review",
        hero = "$watched / $completed",
        title = "Grands Prix watched",
        subtitle = if (viewings == 1) "1 viewing logged" else "$viewings viewings logged",
        showAppLabel = false,
        backdrop = backdrop
    ) {
        if (modes.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = .55f), RoundedCornerShape(8.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                modes.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { (mode, count) ->
                            ShareStat(mode, count.toString(), Modifier.weight(1f), compact = true,
                                labelColor = Color.White.copy(alpha = .8f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (backdrop == null && outline != null) {
            RDCircuit(outline, Modifier.size(100.dp, 62.dp).clearAndSetSemantics {},
                outlineTint = Color.White, placeholder = {})
        }
    }
}
