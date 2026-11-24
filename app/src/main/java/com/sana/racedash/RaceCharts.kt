package com.sana.racedash

import com.sana.racedash.ui.components.RDHaptic
import com.sana.racedash.ui.components.rememberHapticClick
import com.sana.racedash.ui.components.readableTeamColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import com.sana.racedash.ui.components.Caption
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

/** Shared driver picker: top five finishers selected by default, one chip per driver in finishing order. */
@Composable
internal fun rememberDriverSelection(codes: List<String>, results: List<RaceResult>): Pair<List<String>, MutableState<Set<String>>> {
    val finishOrder = remember(results, codes) {
        results.sortedBy { it.position }.map { it.driverCode }.filter { it in codes } + codes.filter { c -> results.none { it.driverCode == c } }
    }
    return finishOrder to remember(finishOrder) { mutableStateOf(finishOrder.take(5).toSet()) }
}

@Composable
internal fun DriverChipRow(order: List<String>, teamOf: (String) -> String, selected: MutableState<Set<String>>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(order) { code ->
            val color = getTeamColor(teamOf(code))
            FilterChip(
                selected = code in selected.value,
                onClick = rememberHapticClick(RDHaptic.Tick) { selected.value = if (code in selected.value) selected.value - code else selected.value + code },
                label = { Text(code, fontWeight = FontWeight.Bold, fontSize = 13.sp) },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = color.copy(alpha = 0.25f), selectedLabelColor = color)
            )
        }
    }
}

/** Lap pace for the picked drivers (telemetry). */
@Composable
fun RaceAnalysisSection(lapTimes: List<DriverLapTimes>, results: List<RaceResult>) {
    if (lapTimes.isEmpty()) return
    val (order, selected) = rememberDriverSelection(remember(lapTimes) { lapTimes.map { it.driverCode } }, results)
    TelemetrySectionHeader("📈 LAP PACE")
    DriverChipRow(order, { c -> lapTimes.firstOrNull { it.driverCode == c }?.team.orEmpty() }, selected)
    Spacer(Modifier.height(8.dp))
    LapPaceChart(lapTimes.filter { it.driverCode in selected.value })
}

/** Position trace + biggest movers for the picked drivers (timeline > overtakes). */
@Composable
fun PositionSection(positions: List<DriverPositions>, results: List<RaceResult>) {
    if (positions.isEmpty()) { BiggestMovers(results); return }
    val (order, selected) = rememberDriverSelection(remember(positions) { positions.map { it.driverCode } }, results)
    TelemetrySectionHeader("📍 POSITION TRACE")
    DriverChipRow(order, { c -> positions.firstOrNull { it.driverCode == c }?.team.orEmpty() }, selected)
    Spacer(Modifier.height(8.dp))
    PositionTraceChart(positions.filter { it.driverCode in selected.value }, field = positions.size)
    BiggestMovers(results)
}

@Composable
fun LapPaceChart(drivers: List<DriverLapTimes>) {
    val allValid = drivers.flatMap { d -> d.laps.drop(1).filter { it > 0 } }
    val cutoff = median(allValid) * 1.07
    val series = drivers.map { it to cleanLaps(it.laps, cutoff) }.filter { it.second.isNotEmpty() }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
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
            series.forEachIndexed { si, (d, pts) ->
                val dashed = series.take(si).any { it.first.team == d.team }
                val times = pts.map { it.second }
                val mean = times.average()
                val sd = sqrt(times.sumOf { (it - mean) * (it - mean) } / times.size)
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.driverCode + if (dashed) " ┄" else "", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = readableTeamColor(getTeamColor(d.team)), modifier = Modifier.width(52.dp))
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
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            val maxLap = drivers.maxOfOrNull { it.positions.size } ?: 0
            if (maxLap < 2) {
                Text("Pick a driver to see their race", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                return@Column
            }
            val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            val rows = (field - 1).coerceAtLeast(1)
            val labelPaint = remember { android.graphics.Paint().apply { isAntiAlias = true; textSize = 30f; isFakeBoldText = true } }
            Canvas(Modifier.fillMaxWidth().height(220.dp)) {
                val plotW = size.width - 64f   // right gutter holds the driver labels
                listOf(1, 5, 10, 15, 20).filter { it <= field }.forEach { p ->
                    val y = size.height * (p - 1f) / rows
                    drawLine(gridColor, Offset(0f, y), Offset(plotW, y))
                }
                drivers.forEachIndexed { di, d ->
                    val dashed = drivers.take(di).any { it.team == d.team }
                    val path = Path()
                    var started = false
                    d.positions.forEachIndexed { i, p ->
                        if (p <= 0) { started = false; return@forEachIndexed }
                        val x = plotW * i / (maxLap - 1)
                        val y = size.height * (p - 1f) / rows
                        if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
                    }
                    d.positions.lastOrNull { it > 0 }?.let { last ->
                        labelPaint.color = getTeamColor(d.team).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(d.driverCode, plotW + 8f, size.height * (last - 1f) / rows + 10f, labelPaint)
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
    TelemetrySectionHeader("↕ BIGGEST MOVERS")
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Caption("Grid → finish (includes pit-strategy and penalty effects)", maxLines = 2)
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
        modifier = Modifier.fillMaxWidth()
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

/** Per-driver best sectors and ideal (sum-of-bests) lap. Purple = best in the field for that sector. */
@Composable
fun SectorBestsCard(bests: List<com.sana.racedash.data.SectorBest>) {
    val purple = Color(0xFFB36BFF)
    val b1 = bests.minOf { it.s1 }; val b2 = bests.minOf { it.s2 }; val b3 = bests.minOf { it.s3 }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth()) {
                listOf("" to 0.9f, "S1" to 1f, "S2" to 1f, "S3" to 1f, "IDEAL" to 1.3f).forEach { (t, w) ->
                    Text(t, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), modifier = Modifier.weight(w))
                }
            }
            bests.forEach { b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(b.team)), modifier = Modifier.weight(0.9f))
                    listOf(b.s1 to b1, b.s2 to b2, b.s3 to b3).forEach { (v, best) ->
                        Text("%.3f".format(v), fontSize = 12.sp, fontWeight = if (v == best) FontWeight.Bold else FontWeight.Normal,
                            color = if (v == best) purple else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    }
                    Text(lapLabel(b.ideal), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.3f))
                }
            }
        }
    }
}

/** Speed-trap ranking with bars scaled between the slowest and fastest trap speed. */
@Composable
fun TopSpeedsCard(speeds: List<com.sana.racedash.data.TopSpeed>) {
    val lo = speeds.minOf { it.speedTrap } - 5; val hi = speeds.maxOf { it.speedTrap }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            speeds.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(s.team)), modifier = Modifier.width(40.dp))
                    Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
                        Box(Modifier.fillMaxWidth(((s.speedTrap - lo).toFloat() / (hi - lo).coerceAtLeast(1)).coerceIn(0.05f, 1f)).fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp)).background(getTeamColor(s.team)))
                    }
                    Text("${s.speedTrap} km/h", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(76.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
        }
    }
}

/**
 * Raw lap-time change per lap on each compound (least-squares slope of lap time vs. laps into the stint, median over stints).
 * Includes fuel burn-off, which makes cars faster as the race goes on, so treat it as a trend, not pure tyre wear.
 */
internal fun compoundTrends(stints: List<com.sana.racedash.data.StintData>, lapTimes: List<DriverLapTimes>): List<Triple<String, Double, Int>> {
    val cutoff = median(lapTimes.flatMap { d -> d.laps.drop(1).filter { it > 0 } }) * 1.07
    val slopes = mutableMapOf<String, MutableList<Double>>()
    stints.forEach { st ->
        val laps = lapTimes.firstOrNull { it.driverCode == st.driverCode }?.laps ?: return@forEach
        // skip the in-lap out of the box (first lap of the stint) and the stint's final lap (in-lap)
        val pts = ((st.lapStart + 1)..(st.lapEnd - 1)).mapNotNull { lap ->
            laps.getOrNull(lap - 1)?.takeIf { it in 1.0..cutoff && lap > 1 }?.let { (lap - st.lapStart).toDouble() to it }
        }
        if (pts.size < 5) return@forEach
        val mx = pts.map { it.first }.average(); val my = pts.map { it.second }.average()
        val slope = pts.sumOf { (it.first - mx) * (it.second - my) } / pts.sumOf { (it.first - mx) * (it.first - mx) }
        slopes.getOrPut(st.compound.uppercase()) { mutableListOf() }.add(slope)
    }
    return slopes.filter { it.key != "UNKNOWN" }.map { (c, v) -> Triple(c, median(v), v.size) }.sortedBy { it.first }
}

@Composable
fun TyreDegradationCard(
    stints: List<com.sana.racedash.data.StintData>, lapTimes: List<DriverLapTimes>,
    pitStops: List<com.sana.racedash.data.PitStopData>
) {
    val trends = remember(stints, lapTimes) { compoundTrends(stints, lapTimes) }
    val fit = remember(stints, lapTimes, pitStops) { fitTyreModel(stints, lapTimes, pitStops) }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("RAW PACE TREND", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            if (trends.isEmpty()) {
                Text("Not enough clean laps to estimate a trend", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
            trends.forEach { (compound, slope, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = compoundColor(compound)) {
                        Text(compoundInitial(compound), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(compound.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("%+.3f s/lap".format(slope), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (slope > 0) Color(0xFFE57373) else Color(0xFF4CAF50))
                    Text("  · $n stints", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                }
            }
            Text("Raw trend over clean laps; includes fuel burn-off, so negative = getting faster.", fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            FuelAdjustedWear(fit)
        }
    }
}

/** Estimated tyre wear with the fuel effect removed (see [fitTyreModel]); says so plainly when the data cannot support a fit. */
@Composable
private fun FuelAdjustedWear(fit: TyreFit?) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
    Text("FUEL-ADJUSTED TYRE WEAR (ESTIMATE)", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = muted)
    if (fit == null) {
        Text("Not enough clean laps to separate fuel burn-off from tyre wear in this race.", fontSize = 12.sp, color = muted)
        return
    }
    fit.compounds.forEach { c ->
        val reliable = kotlin.math.abs(c.wearPerLap) >= 2 * c.wearError
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(50), color = compoundColor(c.compound)) {
                Text(compoundInitial(c.compound), color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(c.compound.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("%+.3f ± %.3f s/lap".format(c.wearPerLap, c.wearError), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("  · ${c.samples} laps", fontSize = 11.sp, color = muted)
        }
        if (c.compound != fit.reference) Text("Pace vs ${fit.reference.lowercase()} at average tyre age (%.0f laps): %+.3f s".format(fit.tyreAgeCenter, c.offset), fontSize = 10.sp, color = muted)
        if (!reliable) Text("Low confidence: the uncertainty is as large as the estimate.", fontSize = 10.sp, color = muted)
    }
    Text("Fuel burn-off %+.3f ± %.3f s/lap · ${fit.samples} clean laps from ${fit.drivers} cars${if (fit.dropped > 0) " · ${fit.dropped} outlier(s) removed" else ""}"
        .format(fit.fuelPerLap, fit.fuelError), fontSize = 11.sp, color = muted)
    Text("Model: lap time = car + compound + fuel × race lap + wear × tyre age. Opening, pit and post-pit laps are excluded; wet tyres are not modelled. " +
        "Positive wear = slower as the tyre ages.", fontSize = 10.sp, color = muted.copy(alpha = 0.8f))
}
