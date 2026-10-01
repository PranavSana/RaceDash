package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.DriverPositions
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.WeatherSummary
import kotlin.math.sqrt

private val AirColor = Color(0xFF64C4FF)
private val TrackColor = Color(0xFFFF8000)

internal fun lapLabel(seconds: Double): String {
    val m = (seconds / 60).toInt()
    return "%d:%06.3f".format(m, seconds - m * 60)
}

/** Median-based "racing" laps: drops lap 1, pit in/out laps and safety-car laps that would flatten the chart. */
internal fun cleanLaps(laps: List<Double>, cutoff: Double): List<Pair<Int, Double>> =
    laps.withIndex().filter { (i, v) -> i > 0 && v > 0 && v <= cutoff }.map { (i, v) -> (i + 1) to v }

private fun median(v: List<Double>): Double =
    v.sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/** Pace + position trace for the drivers picked in one shared chip row (top 5 finishers by default). */
@Composable
fun RaceAnalysisSection(
    lapTimes: List<DriverLapTimes>,
    positions: List<DriverPositions>,
    results: List<RaceResult>
) {
    val codes = remember(lapTimes, positions) { (lapTimes.map { it.driverCode } + positions.map { it.driverCode }).distinct() }
    val finishOrder = remember(results, codes) {
        results.sortedBy { it.position }.map { it.driverCode }.filter { it in codes } + codes.filter { c -> results.none { it.driverCode == c } }
    }
    var selected by remember(finishOrder) { mutableStateOf(finishOrder.take(5).toSet()) }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(finishOrder) { code ->
            val team = (lapTimes.firstOrNull { it.driverCode == code }?.team ?: positions.firstOrNull { it.driverCode == code }?.team).orEmpty()
            val color = getTeamColor(team)
            FilterChip(
                selected = code in selected,
                onClick = { selected = if (code in selected) selected - code else selected + code },
                label = { Text(code, fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = color.copy(alpha = 0.25f),
                    selectedLabelColor = color
                )
            )
        }
    }
    Spacer(Modifier.height(8.dp))

    if (lapTimes.isNotEmpty()) {
        TelemetrySectionHeader("📈 LAP PACE")
        LapPaceChart(lapTimes.filter { it.driverCode in selected })
    }
    if (positions.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        TelemetrySectionHeader("🔀 POSITION TRACE")
        PositionTraceChart(positions.filter { it.driverCode in selected }, field = positions.size)
    }
    BiggestMovers(results)
}

@Composable
fun LapPaceChart(drivers: List<DriverLapTimes>) {
    val allValid = drivers.flatMap { d -> d.laps.drop(1).filter { it > 0 } }
    val cutoff = median(allValid) * 1.07
    val series = drivers.map { it to cleanLaps(it.laps, cutoff) }.filter { it.second.isNotEmpty() }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            if (series.isEmpty()) {
                Text("Pick a driver to see their pace", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                return@Column
            }
            val all = series.flatMap { it.second }
            val minT = all.minOf { it.second }; val maxT = all.maxOf { it.second }
            val maxLap = drivers.maxOf { it.laps.size }
            val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                val span = (maxT - minT).coerceAtLeast(0.5)
                listOf(0f, 0.5f, 1f).forEach { f ->
                    drawLine(gridColor, Offset(0f, size.height * f), Offset(size.width, size.height * f))
                }
                series.forEachIndexed { si, (d, pts) ->
                    val dashed = series.take(si).any { it.first.team == d.team }
                    val path = Path()
                    var prev = -10
                    pts.forEach { (lap, t) ->
                        val x = size.width * (lap - 1f) / (maxLap - 1).coerceAtLeast(1)
                        val y = size.height * ((t - minT) / span).toFloat()
                        if (lap - prev > 1) path.moveTo(x, y) else path.lineTo(x, y)
                        prev = lap
                    }
                    drawPath(path, getTeamColor(d.team), style = Stroke(width = 3f, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Lap 1", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("${lapLabel(minT)} – ${lapLabel(minT + (maxT - minT))} · slow laps hidden", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("Lap $maxLap", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
            Spacer(Modifier.height(8.dp))
            series.forEach { (d, pts) ->
                val times = pts.map { it.second }
                val mean = times.average()
                val sd = sqrt(times.sumOf { (it - mean) * (it - mean) } / times.size)
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.driverCode, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = getTeamColor(d.team), modifier = Modifier.width(40.dp))
                    Text("best ${lapLabel(times.min())}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("avg ${lapLabel(mean)}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("±%.2fs".format(sd), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                }
            }
        }
    }
}

@Composable
fun PositionTraceChart(drivers: List<DriverPositions>, field: Int) {
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            val maxLap = drivers.maxOfOrNull { it.positions.size } ?: 0
            if (maxLap < 2) {
                Text("Pick a driver to see their race", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                return@Column
            }
            val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            val rows = (field - 1).coerceAtLeast(1)
            Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                listOf(1, 5, 10, 15, 20).filter { it <= field }.forEach { p ->
                    val y = size.height * (p - 1f) / rows
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y))
                }
                drivers.forEachIndexed { di, d ->
                    val dashed = drivers.take(di).any { it.team == d.team }
                    val path = Path()
                    var started = false
                    d.positions.forEachIndexed { i, p ->
                        if (p <= 0) { started = false; return@forEachIndexed }
                        val x = size.width * i / (maxLap - 1)
                        val y = size.height * (p - 1f) / rows
                        if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
                    }
                    drawPath(path, getTeamColor(d.team), style = Stroke(width = 3f, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Lap 1", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("P1 top · P$field bottom", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
                Text("Lap $maxLap", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
        }
    }
}

/** Grid → finish deltas for classified finishers. Includes pit-strategy and penalty effects, so it is labelled "places", not "overtakes". */
@Composable
fun BiggestMovers(results: List<RaceResult>) {
    val moves = results.filter { it.isClassifiedFinish && it.grid > 0 }.map { it to it.grid - it.position }
    val gain = moves.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val loss = moves.minByOrNull { it.second }?.takeIf { it.second < 0 }
    if (gain == null && loss == null) return
    Spacer(Modifier.height(8.dp))
    TelemetrySectionHeader("↕ BIGGEST MOVERS (GRID → FINISH)")
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            gain?.let { (r, d) -> Text("▲ ${r.driverCode}  P${r.grid} → P${r.position}  (+$d places)", fontWeight = FontWeight.SemiBold, color = Color(0xFF4CAF50)) }
            loss?.let { (r, d) -> Text("▼ ${r.driverCode}  P${r.grid} → P${r.position}  (${d} places)", fontWeight = FontWeight.SemiBold, color = Color(0xFFE57373)) }
        }
    }
}

@Composable
fun WeatherTimelineCard(weather: WeatherSummary) {
    val pts = weather.timeline
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            if (pts.size >= 2) {
                val temps = pts.flatMap { listOf(it.air, it.track) }.filter { it > 0 }
                val lo = (temps.minOrNull() ?: 0.0) - 1; val hi = (temps.maxOrNull() ?: 1.0) + 1
                val rainColor = AirColor.copy(alpha = 0.18f)
                Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                    val tMax = pts.last().t.coerceAtLeast(1)
                    fun x(t: Int) = size.width * t / tMax
                    fun y(v: Double) = size.height * (1f - ((v - lo) / (hi - lo)).toFloat())
                    pts.zipWithNext().forEach { (a, b) ->
                        if (a.rain) drawRect(rainColor, Offset(x(a.t), 0f), androidx.compose.ui.geometry.Size(x(b.t) - x(a.t), size.height))
                    }
                    listOf<Pair<(com.sana.racedash.data.WeatherPoint) -> Double, Color>>(
                        { p: com.sana.racedash.data.WeatherPoint -> p.track } to TrackColor,
                        { p: com.sana.racedash.data.WeatherPoint -> p.air } to AirColor
                    ).forEach { (f, c) ->
                        val path = Path()
                        pts.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(p.t), y(f(p))) else path.lineTo(x(p.t), y(f(p))) }
                        drawPath(path, c, style = Stroke(width = 4f))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("● Track", color = TrackColor, fontSize = 11.sp)
                    Text("● Air", color = AirColor, fontSize = 11.sp)
                    if (pts.any { it.rain }) Text("▮ Rain", color = AirColor.copy(alpha = 0.6f), fontSize = 11.sp)
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                WeatherStat("TRACK MAX", "%.0f°C".format(weather.maxTrackTemp))
                WeatherStat("AIR AVG", "%.0f°C".format(weather.avgAirTemp))
                if (weather.avgHumidity > 0) WeatherStat("HUMIDITY", "%.0f%%".format(weather.avgHumidity))
                WeatherStat("WIND", "%.1f m/s".format(weather.avgWindSpeed))
                WeatherStat("RAIN", if (weather.wasWetRace) "Yes" else "Dry")
            }
        }
    }
}

@Composable
private fun WeatherStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
    }
}
