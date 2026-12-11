package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GapToLeaderChart(drivers: List<RaceGapSeries>) {
    val maximumLap = drivers.maxOfOrNull { it.points.maxOfOrNull(RaceGapPoint::lap) ?: 0 } ?: 0
    val maximumGap = drivers.flatMap { it.points }.mapNotNull { it.seconds }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    if (maximumLap == 0) return
    val palette = listOf(RD.Red, Color(0xFF39AFCB), Color(0xFFEAB44C), Color(0xFF8958C6), Color(0xFF40996D),
        Color(0xFFE365A3), Color(0xFF5F86EF), Color(0xFFD9774D), Color(0xFF858894), Color(0xFF9DA744))
    val grid = RD.hair
    RDCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RDLabel("Gap to leader")
            Caption("Seconds behind the leader · one observation per lap", maxLines = 3)
            Caption(String.format(Locale.ROOT, "%.1f s", maximumGap))
            Canvas(Modifier.fillMaxWidth().height(172.dp).semantics {
                contentDescription = "Gap to leader in seconds, for laps 1 through $maximumLap"
            }) {
                repeat(5) { row ->
                    val y = size.height * row / 4f
                    drawLine(grid, Offset(0f, y), Offset(size.width, y))
                }
                drivers.forEachIndexed { index, driver ->
                    val color = palette[index % palette.size]
                    fun point(row: RaceGapPoint): Offset? = row.seconds?.let { gap ->
                        Offset(size.width * (row.lap - 1) / (maximumLap - 1).coerceAtLeast(1),
                            size.height * (1 - (gap / maximumGap).toFloat()))
                    }
                    driver.points.zipWithNext().forEach { (left, right) ->
                        val from = point(left)
                        val to = point(right)
                        if (right.lap == left.lap + 1 && from != null && to != null) {
                            drawLine(color, from, to, 2.dp.toPx())
                        }
                    }
                    driver.points.forEach { row -> point(row)?.let { drawCircle(color, 1.6.dp.toPx(), it) } }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Caption("0 s · Lap 1")
                Caption("Lap $maximumLap")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                drivers.forEachIndexed { index, row ->
                    val last = row.points.last()
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.padding(top = 4.dp).size(8.dp).background(palette[index % palette.size], RoundedCornerShape(50)))
                        Caption("${row.driverCode} ${last.lapped ?: last.seconds?.let { String.format(Locale.ROOT, "%.1f s", it) }.orEmpty()}")
                    }
                }
            }
        }
    }
}

@Composable
internal fun PenaltyDigestCard(digest: PenaltyDigest) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    RDCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            RDLabel("Penalties and track limits")
            Caption("${plural(digest.timePenalties, "time penalty", "time penalties")} · ${plural(digest.lapDeletions, "lap deletion")}", maxLines = 3)
            if (digest.events.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide decisions" else "Show decisions") }
                if (expanded) digest.events.forEach { event ->
                    RaceIncidentRow(RaceControlIncident(event.lap ?: 0, event.kind, "", event.message))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QualifyingDeepDive(analysis: QualifyingAnalysis) {
    val phases = analysis.phaseLaps.map { it.phase }.distinct().sorted()
    var selectedPhase by rememberSaveable { mutableIntStateOf(phases.lastOrNull() ?: 3) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    RDCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RDLabel("Qualifying")
            val weather = listOfNotNull(analysis.trackTemperature?.let { "Track up to ${it}°C" },
                analysis.wasWet?.let { if (it) "Rain recorded" else "No rain recorded" })
            if (weather.isNotEmpty()) Caption(weather.joinToString(" · "), maxLines = 3)
            if (analysis.poleSectors.isNotEmpty()) {
                Caption("Pole lap mini-sectors · purple fastest, green personal best")
                analysis.poleSectors.forEach { sector ->
                    Row(Modifier.fillMaxWidth().semantics {
                        contentDescription = "Sector ${sector.sector}: ${sector.segments.count { it == 2051 }} purple, ${sector.segments.count { it == 2049 }} green"
                    }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        sector.segments.forEach { value ->
                            val color = when (value) {
                                2051 -> Color(0xFF9E50DA)
                                2049 -> Color(0xFF39895E)
                                else -> RD.hair
                            }
                            Box(Modifier.weight(1f).height(5.dp).background(color, RoundedCornerShape(2.dp)))
                        }
                    }
                }
            }
            if (phases.isNotEmpty() || analysis.speedTraces.isNotEmpty() || analysis.sectorBests.isNotEmpty()) {
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide lap analysis" else "See lap analysis") }
            }
            if (!expanded) return@Column
            if (phases.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    phases.forEach { phase ->
                        PillButton("Q$phase", { selectedPhase = phase }, selected = selectedPhase == phase,
                            primary = selectedPhase == phase)
                    }
                }
                Caption("Sector deltas to the pole sitter’s best lap in each phase", maxLines = 3)
                analysis.phaseLaps.filter { it.phase == selectedPhase }.sortedBy { it.duration }.forEach { lap ->
                    val deltas = lap.sectors.joinToString(" · ") { String.format(Locale.ROOT, "S%d %+.3fs", it.sector, it.seconds) }
                    Caption(String.format(Locale.ROOT, "%s · %.3fs", lap.driverCode, lap.duration) +
                        deltas.takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty(), maxLines = 4)
                }
            }
            if (analysis.sectorBests.isNotEmpty()) {
                RDLabel("Sector bests and theoretical lap")
                SectorBestsCard(analysis.sectorBests)
            }
            if (analysis.topSpeeds.isNotEmpty()) {
                RDLabel("Qualifying top speeds")
                TopSpeedsCard(analysis.topSpeeds)
            }
            analysis.speedTraces.forEach { trace ->
                RDLabel("${trace.driverCode} · fastest qualifying lap")
                RDSeriesChart(trace.points.map { RaceSeriesPoint(it.metres, trace.driverCode, it.speed,
                    String.format(Locale.ROOT, "%.0f km/h", it.speed)) }, RD.Red, "Speed versus distance",
                    axisUnit = "m")
                if (trace.points.any { it.throttle != null }) {
                    RDSeriesChart(trace.points.map { RaceSeriesPoint(it.metres, trace.driverCode, it.throttle,
                        it.throttle?.let { value -> String.format(Locale.ROOT, "%.0f%%", value) } ?: "Unavailable") },
                        RD.secondary, "Throttle versus distance", axisUnit = "m")
                }
            }
        }
    }
}

@Composable
internal fun PracticePaceCard(pace: PracticePace) {
    RDCard(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RDLabel("Race pace preview")
            Caption("${pace.session} · median of six or more consecutive non-pit laps. Fuel loads are unknown.", maxLines = 4)
            pace.drivers.forEach { row ->
                Caption(String.format(Locale.ROOT, "%s · %.3fs · %d laps", row.driverCode, row.medianSeconds, row.laps) +
                    row.compound.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(), maxLines = 3)
            }
            val lapTimes = pace.drivers.take(3).filter { it.lapTimes.isNotEmpty() }
            if (lapTimes.isNotEmpty()) LapPaceChart(lapTimes.map { DriverLapTimes(it.driverCode, "", it.lapTimes) })
        }
    }
}
