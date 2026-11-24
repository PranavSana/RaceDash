package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.RoundResults
import com.sana.racedash.ui.components.Caption
import com.sana.racedash.ui.components.readableTeamColor

/**
 * Race Story for Race detail → Telemetry, directly under lap pace. Everything shown is derived from lap times, stints,
 * pit stops and the classification; no events, overtakes or strategies are inferred.
 */
@Composable
fun RaceStorySection(round: RoundResults) {
    val t = round.telemetry
    val story = remember(round) { buildRaceStory(t.lapTimes, t.stints, t.pitStops, round.raceResults) }
    TelemetrySectionHeader("📖 RACE STORY")
    if (story == null) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Text("Not enough clean laps to tell this race's pace story.", Modifier.padding(14.dp), fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
        }
        return
    }
    val codes = remember(story) { story.drivers.map { it.driverCode } }
    val (order, selected) = rememberDriverSelection(codes, round.raceResults)
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Caption("Clean-lap pace: the opening lap, pit laps, the lap after each stop and unusually slow laps are left out.", maxLines = 3, modifier = Modifier.padding(bottom = 8.dp))
    PaceRanking(story)
    Spacer(Modifier.height(12.dp))
    DriverChipRow(order, { c -> story.drivers.firstOrNull { it.driverCode == c }?.team.orEmpty() }, selected)
    Spacer(Modifier.height(8.dp))
    val shown = story.drivers.filter { it.driverCode in selected.value }
    RollingPaceChart(shown)
    shown.forEach { DriverStoryCard(it) }
    Text("Rolling pace is the mean of the last ${ROLLING_WINDOW} clean laps, so it can span more than $ROLLING_WINDOW race laps around pit stops.",
        fontSize = 10.sp, color = muted, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun PaceRanking(story: RaceStory) {
    val ranked = story.drivers.filter { it.cleanLaps >= MIN_STORY_LAPS && it.meanPace != null }.sortedBy { it.meanPace }
    if (ranked.isEmpty()) return
    val best = ranked.first().meanPace!!
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("RACE PACE RANKING", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            ranked.take(10).forEachIndexed { index, d ->
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "Pace rank ${index + 1}, ${d.driverCode}, average ${lapLabel(d.meanPace!!)}, ${"%.3f".format(d.meanPace - best)} seconds off the fastest"
                }, verticalAlignment = Alignment.CenterVertically) {
                    Text("${index + 1}", Modifier.width(24.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                    Text(d.driverCode, Modifier.width(52.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(d.team)))
                    Text(lapLabel(d.meanPace!!), Modifier.weight(1f), fontSize = 12.sp)
                    Text(if (index == 0) "fastest" else "+%.3f".format(d.meanPace - best), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Text("  ${d.cleanLaps} laps", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun RollingPaceChart(drivers: List<DriverStory>) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            val points = drivers.flatMap { it.rolling }
            if (points.isEmpty()) {
                Text("Pick a driver to see their rolling pace", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                return@Column
            }
            val minT = points.minOf { it.pace }
            val maxT = points.maxOf { it.pace }
            val firstLap = points.minOf { it.lap }
            val lastLap = points.maxOf { it.lap }
            val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                val span = (maxT - minT).coerceAtLeast(0.5)
                val lapSpan = (lastLap - firstLap).coerceAtLeast(1)
                listOf(0f, .5f, 1f).forEach { f -> drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f)) }
                drivers.forEach { d ->
                    val path = Path()
                    d.rolling.forEachIndexed { i, p ->
                        val x = size.width * (p.lap - firstLap) / lapSpan
                        val y = size.height * ((p.pace - minT) / span).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, getTeamColor(d.team), style = Stroke(width = 3f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Lap $firstLap", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("${lapLabel(minT)} – ${lapLabel(maxT)} · rolling pace", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("Lap $lastLap", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun DriverStoryCard(d: DriverStory) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.driverCode, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = readableTeamColor(getTeamColor(d.team)))
                Text(d.finishPosition?.let { "  ·  finished P$it" } ?: "  ·  ${d.resultStatus ?: "finish unavailable"}", fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                Text("${d.cleanLaps} clean laps", fontSize = 11.sp, color = muted)
            }
            if (d.stints.isEmpty()) Text("Stint data unavailable for this driver.", fontSize = 12.sp, color = muted)
            d.stints.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = compoundColor(s.compound)) {
                        Text(compoundInitial(s.compound), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                    Text("  Laps ${s.lapStart}–${s.lapEnd}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text(s.mean?.let { "avg ${lapLabel(it)}" } ?: "no clean laps", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("  · ${s.cleanLaps}", fontSize = 11.sp, color = muted)
                }
            }
            d.biggestChange?.let { c ->
                HorizontalDivider(color = muted.copy(alpha = 0.2f))
                Text(
                    "Stint ${c.fromStint} → ${c.toStint}: ${if (c.delta < 0) "%.2f s/lap faster".format(-c.delta) else "%.2f s/lap slower".format(c.delta)} on average " +
                        "(tyre, fuel and traffic all contribute).",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
