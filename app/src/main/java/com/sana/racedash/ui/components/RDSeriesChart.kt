package com.sana.racedash.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sana.racedash.RaceSeriesPoint

/** One driver's or team's season on the shared chart: a line of finishing positions, or bars of points per round. */
@Composable
fun RDSeriesChart(points: List<RaceSeriesPoint>, color: Color, description: String, inverted: Boolean = false, bars: Boolean = false) {
    RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        if (points.isEmpty()) {
            Caption("No results published yet", Modifier.padding(16.dp))
            return@RDCard
        }
        val byRound = remember(points) { points.associateBy { it.round } }
        val line = markTeamColor(color)
        val series = remember(points, line) { listOf(ChartSeries("", line, points.map { ChartPoint(it.round.toFloat(), it.value) })) }
        val worst = maxOf(20f, points.mapNotNull { it.value }.maxOrNull() ?: 20f)
        RDChart(
            series, description + if (inverted) ". P1 at top." else "",
            xLabel = { "R${it.toInt()}" }, yLabel = { if (inverted) "P${it.toInt()}" else "${it.toInt()}" },
            modifier = Modifier.padding(16.dp),
            xTitle = { byRound[it.toInt()]?.title.orEmpty() },
            value = { _, p -> byRound[p.x.toInt()]?.valueLabel ?: "—" },
            inverted = inverted, bars = bars, dots = !bars, noun = "round", height = 184.dp,
            yRange = if (inverted) 1f..worst else null,
            yTicks = if (inverted) listOf(1f, 5f, 10f, 15f, 20f) else null
        )
    }
}
