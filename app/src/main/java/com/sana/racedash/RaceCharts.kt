package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlin.math.sqrt

internal fun lapLabel(seconds: Double): String {
    val ms = kotlin.math.round(seconds * 1000).toLong() // round first, or 119.9996 reads 1:60.000
    return "%d:%02d.%03d".fmt(ms / 60_000, ms / 1000 % 60, ms % 1000)
}

/** Median-based "racing" laps: drops lap 1, pit in/out laps and safety-car laps that would flatten the chart. */
internal fun cleanLaps(laps: List<Double>, cutoff: Double): List<Pair<Int, Double>> =
    laps.withIndex().filter { (i, v) -> i > 0 && v > 0 && v <= cutoff }.map { (i, v) -> (i + 1) to v }

private fun median(v: List<Double>): Double =
    v.sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/** Team colour that stays legible as a line on the current surface; the second car of a team is dashed. */
@Composable
internal fun teamSeries(entries: List<Triple<String, String, List<ChartPoint>>>): List<ChartSeries> {
    val seen = mutableSetOf<String>()
    return entries.map { (code, team, points) ->
        ChartSeries(code, markTeamColor(getTeamColor(team)), points, dashed = team.isNotBlank() && !seen.add(teamNameToConstructorId(team)))
    }
}

/** Picked drivers in finishing order, top five by default. */
@Composable
private fun rememberDriverSelection(codes: List<String>, results: List<RaceResult>): Pair<List<String>, MutableState<List<String>>> {
    val order = remember(results, codes) {
        results.sortedBy { it.position }.map { it.driverCode }.filter { it in codes } + codes.filter { c -> results.none { it.driverCode == c } }
    }
    return order to rememberSaveable(order) { mutableStateOf(order.take(5)) }
}

@Composable
private fun DriverChipRow(order: List<String>, teamOf: (String) -> String, selected: MutableState<List<String>>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(order, key = { it }) { code ->
            val on = code in selected.value
            FilterChip(
                selected = on,
                onClick = rememberHapticClick(RDHaptic.Tick) { selected.value = if (on) selected.value - code else order.filter { it in selected.value || it == code } },
                label = { Text(code, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) },
                leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(getTeamColor(teamOf(code)).copy(alpha = if (on) 1f else .45f))) },
                shape = RD.Shape,
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.surface, selectedLabelColor = RD.ink, labelColor = RD.secondary),
                border = FilterChipDefaults.filterChipBorder(true, on, borderColor = RD.hair, selectedBorderColor = RD.ink.copy(alpha = .5f))
            )
        }
    }
}

@Composable
private fun ChartCard(title: String, caption: String, content: @Composable ColumnScope.() -> Unit) {
    RDCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, Modifier.semantics { heading() }, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Caption(caption, Modifier.padding(top = 2.dp, bottom = 12.dp), maxLines = 3)
            content()
        }
    }
}

/** Gap, position and pace for the same drivers, all inspected with one lap crosshair. */
@Composable
fun RaceStoryCharts(telemetry: TelemetryData, results: List<RaceResult>) {
    val teams = remember(telemetry, results) {
        (results.map { it.driverCode to it.team } + telemetry.positions.map { it.driverCode to it.team } +
            telemetry.lapTimes.map { it.driverCode to it.team }).filter { it.second.isNotBlank() }.toMap()
    }
    val codes = remember(telemetry) {
        (telemetry.positions.map { it.driverCode } + telemetry.gapToLeader.map { it.driverCode } + telemetry.lapTimes.map { it.driverCode }).distinct()
    }
    if (codes.isEmpty()) return
    val (order, selected) = rememberDriverSelection(codes, results)
    var lap by remember { mutableStateOf<Float?>(null) }
    val picked = selected.value
    Column {
        DriverChipRow(order, { teams[it].orEmpty() }, selected)
        if (picked.isEmpty()) { EmptyHint("Pick a driver to see their race"); return@Column }
        if (telemetry.gapToLeader.isNotEmpty()) GapToLeaderChart(telemetry.gapToLeader.filter { it.driverCode in picked }.sortedBy { picked.indexOf(it.driverCode) }, teams, telemetry.positions, lap) { lap = it }
        if (telemetry.positions.isNotEmpty()) PositionTraceChart(telemetry.positions.filter { it.driverCode in picked }.sortedBy { picked.indexOf(it.driverCode) }, telemetry.positions.size, lap) { lap = it }
        if (telemetry.lapTimes.isNotEmpty()) LapPaceChart(telemetry.lapTimes.filter { it.driverCode in picked }.sortedBy { picked.indexOf(it.driverCode) }, lap, { lap = it })
    }
}

/** Position trace + biggest movers (timeline > overtakes). */
@Composable
fun PositionSection(positions: List<DriverPositions>, results: List<RaceResult>) {
    if (positions.isNotEmpty()) {
        val (order, selected) = rememberDriverSelection(remember(positions) { positions.map { it.driverCode } }, results)
        var lap by remember { mutableStateOf<Float?>(null) }
        Column {
            Spacer(Modifier.height(16.dp))
            DriverChipRow(order, { c -> positions.firstOrNull { it.driverCode == c }?.team.orEmpty() }, selected)
            PositionTraceChart(positions.filter { it.driverCode in selected.value }, positions.size, lap) { lap = it }
        }
    }
    BiggestMovers(results)
}

private fun lapText(x: Float) = "${x.toInt()}"

@Composable
internal fun GapToLeaderChart(drivers: List<RaceGapSeries>, teams: Map<String, String>, positions: List<DriverPositions>, lap: Float?, onLap: (Float) -> Unit) {
    val lapped = remember(drivers) { drivers.associate { d -> d.driverCode to d.points.associate { it.lap to it.lapped } } }
    // The feed has no row for the leader's own laps, so those come from the position chart.
    val series = teamSeries(drivers.map { d ->
        val led = positions.firstOrNull { it.driverCode == d.driverCode }?.positions.orEmpty().mapIndexedNotNull { i, p -> (i + 1).takeIf { p == 1 } }
        val points = d.points.associate { it.lap to it.seconds?.toFloat() } + led.associateWith { 0f }
        Triple(d.driverCode, teams[d.driverCode].orEmpty(), points.toSortedMap().map { (n, s) -> ChartPoint(n.toFloat(), s) })
    })
    ChartCard("Gap to leader", "Seconds behind the leader at the end of each lap") {
        RDChart(series, "Gap to leader in seconds, by lap", ::lapText, { "%.0fs".fmt(it) }, xTitle = { "Lap ${it.toInt()}" }, inverted = true,
            value = { s, p -> p.y?.let { if (it < .001f) "Leader" else "+%.1fs".fmt(it) } ?: lapped[s.label]?.get(p.x.toInt()) ?: "—" },
            endLabels = series.size <= 8, noun = "lap", cursor = lap, onCursor = onLap)
    }
}

@Composable
fun PositionTraceChart(drivers: List<DriverPositions>, field: Int, lap: Float?, onLap: (Float) -> Unit) {
    val series = teamSeries(drivers.map { d -> Triple(d.driverCode, d.team, d.positions.mapIndexed { i, p -> ChartPoint(i + 1f, p.takeIf { it > 0 }?.toFloat()) }) })
    ChartCard("Position trace", "Race position at the end of each lap") {
        if (series.isEmpty()) { Caption("Pick a driver to see their race"); return@ChartCard }
        // Only as deep as these drivers ever ran, so a front-runners' battle fills the chart.
        val deepest = (drivers.maxOf { it.positions.maxOrNull() ?: 1 } + 1).coerceIn(3, field.coerceAtLeast(3)).toFloat()
        RDChart(series, "Race position by lap. P1 at top.", ::lapText, { "P${it.toInt()}" }, xTitle = { "Lap ${it.toInt()}" }, inverted = true,
            yRange = 1f..deepest, yTicks = listOf(1f, 5f, 10f, 15f, 20f).filter { it <= deepest },
            endLabels = true, noun = "lap", height = 240.dp, cursor = lap, onCursor = onLap)
    }
}

@Composable
fun LapPaceChart(drivers: List<DriverLapTimes>, lap: Float? = null, onLap: ((Float) -> Unit)? = null) {
    val cutoff = remember(drivers) { median(drivers.flatMap { d -> d.laps.drop(1).filter { it > 0 } }) * 1.07 }
    // Hidden laps stay on the axis as gaps so the crosshair still lines up with the other charts.
    val series = teamSeries(drivers.map { d ->
        val clean = cleanLaps(d.laps, cutoff).toMap()
        Triple(d.driverCode, d.team, d.laps.indices.map { ChartPoint(it + 1f, clean[it + 1]?.toFloat()) })
    })
    ChartCard("Lap pace", "Faster laps sit higher. Pit, safety car and other slow laps are left out.") {
        RDChart(series, "Lap time by lap. Faster laps at top.", ::lapText, { lapLabel(it.toDouble()).dropLast(2) }, xTitle = { "Lap ${it.toInt()}" }, inverted = true,
            value = { _, p -> p.y?.let { lapLabel(it.toDouble()) } ?: "—" }, noun = "lap", cursor = lap, onCursor = onLap)
        HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 8.dp), color = RD.hair)
        StatTable(listOf("Driver", "Best", "Average", "Spread"), drivers.mapNotNull { d ->
            val times = cleanLaps(d.laps, cutoff).map { it.second }
            if (times.isEmpty()) return@mapNotNull null
            val mean = times.average()
            val sd = sqrt(times.sumOf { (it - mean) * (it - mean) } / times.size)
            listOf(d.driverCode, lapLabel(times.min()), lapLabel(mean), "±%.2fs".fmt(sd))
        })
    }
}

/** Share of the race each driver led, as one proportional bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LapsLedCard(led: List<DriverLapLead>, teams: Map<String, String>) {
    val rows = teamSeries(led.map { Triple(it.driverCode, teams[it.driverCode].orEmpty(), emptyList()) }).zip(led)
    ChartCard("Laps led", plural(led.sumOf { it.laps }, "lap") + " across " + plural(led.size, "leader")) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.forEach { (s, lead) -> Box(Modifier.weight(lead.laps.toFloat()).fillMaxHeight().background(if (s.dashed) s.color.copy(alpha = .55f) else s.color)) }
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEach { (s, lead) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (s.dashed) s.color.copy(alpha = .55f) else s.color))
                    Text(s.label, color = RD.secondary, fontSize = 13.sp)
                    Text("${lead.laps}", color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Grid → finish deltas for classified finishers. Includes pit-strategy and penalty effects, so it is labelled "places", not "overtakes". */
@Composable
fun BiggestMovers(results: List<RaceResult>) {
    val moves = results.filter { it.isClassifiedFinish && it.grid > 0 && it.grid != it.position }.map { it to it.grid - it.position }
    val shown = (moves.filter { it.second > 0 }.sortedByDescending { it.second }.take(3) + moves.filter { it.second < 0 }.sortedBy { it.second }.take(3)).distinct()
    if (shown.isEmpty()) return
    ChartCard("Biggest movers", "Grid to finish, including pit strategy and penalties") {
        shown.forEach { (r, d) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(r.driverCode, Modifier.width(48.dp), color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Caption("P${r.grid} → P${r.position}", Modifier.weight(1f))
                Text(if (d > 0) "▲ $d" else "▼ ${-d}", color = if (d > 0) RD.gain else RD.loss, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun WeatherTimelineCard(weather: WeatherSummary) {
    val pts = weather.timeline
    val slots = chartSlots
    ChartCard("Track weather", if (weather.wasWetRace) "Rain was recorded during the race" else if (weather.hasWetRace) "No rain recorded" else "Temperature through the race") {
        if (pts.size >= 2) {
            val series = remember(pts, slots) {
                listOf(ChartSeries("Track", slots[1], pts.map { ChartPoint(it.t.toFloat(), it.track.takeIf { t -> t > 0 }?.toFloat()) }),
                    ChartSeries("Air", slots[0], pts.map { ChartPoint(it.t.toFloat(), it.air.takeIf { t -> t > 0 }?.toFloat()) }))
            }
            val rain = pts.zipWithNext().filter { (a, _) -> a.rain }.map { (a, b) -> ChartBand(a.t.toFloat(), b.t.toFloat(), slots[0], "Rain") }
            RDChart(series, "Track and air temperature during the race", { "${it.toInt()}m" }, { "%.0f°".fmt(it) }, xTitle = { "${it.toInt()} min into the session" },
                value = { _, p -> p.y?.let { "%.1f°C".fmt(it) } ?: "—" }, bands = rain, noun = "sample")
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = RD.hair)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            WeatherStat("Track max", "%.0f°C".fmt(weather.maxTrackTemp))
            WeatherStat("Air avg", "%.0f°C".fmt(weather.avgAirTemp))
            if (weather.avgHumidity > 0) WeatherStat("Humidity", "%.0f%%".fmt(weather.avgHumidity))
            WeatherStat("Wind", "%.1f m/s".fmt(weather.avgWindSpeed))
        }
    }
}

@Composable
private fun WeatherStat(label: String, value: String) {
    Column {
        Text(value, color = RD.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Caption(label)
    }
}

/** The card around a table, left off when the table already sits inside one. */
@Composable
private fun Framed(framed: Boolean, content: @Composable () -> Unit) {
    if (framed) RDCard(Modifier.fillMaxWidth()) { Box(Modifier.padding(16.dp)) { content() } } else content()
}

/** Per-driver best sectors and ideal (sum-of-bests) lap. Purple = best in the field for that sector. */
@Composable
fun SectorBestsCard(bests: List<com.sana.racedash.data.SectorBest>, framed: Boolean = true) {
    if (bests.isEmpty()) return
    val purple = RD.fastest
    val b1 = bests.minOf { it.s1 }; val b2 = bests.minOf { it.s2 }; val b3 = bests.minOf { it.s3 }
    Framed(framed) {
        Column {
            Row(Modifier.fillMaxWidth()) {
                listOf("Driver" to 1.1f, "S1" to 1f, "S2" to 1f, "S3" to 1f, "Ideal lap" to 1.3f).forEach { (t, w) ->
                    Caption(t, Modifier.weight(w))
                }
            }
            bests.forEach { b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b.driverCode, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = readableTeamColor(getTeamColor(b.team)), modifier = Modifier.weight(1.1f))
                    listOf(b.s1 to b1, b.s2 to b2, b.s3 to b3).forEach { (v, best) ->
                        Text("%.3f".fmt(v), fontSize = 12.sp, fontWeight = if (v == best) FontWeight.Bold else FontWeight.Normal,
                            color = if (v == best) purple else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    }
                    Text(lapLabel(b.ideal), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.3f))
                }
            }
        }
    }
}

/** Speed-trap ranking. A dot on a shared scale, because bars that start above zero exaggerate the differences. */
@Composable
fun TopSpeedsCard(speeds: List<com.sana.racedash.data.TopSpeed>, framed: Boolean = true) {
    if (speeds.isEmpty()) return
    val lo = speeds.minOf { it.speedTrap }; val hi = speeds.maxOf { it.speedTrap }
    Framed(framed) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            speeds.forEach { s ->
                val color = markTeamColor(getTeamColor(s.team))
                val rail = RD.hair
                val f = (s.speedTrap - lo).toFloat() / (hi - lo).coerceAtLeast(1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.driverCode, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RD.ink, modifier = Modifier.width(44.dp))
                    Canvas(Modifier.weight(1f).height(12.dp)) {
                        val r = 5.dp.toPx()
                        drawLine(rail, Offset(r, center.y), Offset(size.width - r, center.y), 2.dp.toPx())
                        drawCircle(color, r, Offset(r + (size.width - 2 * r) * f, center.y))
                    }
                    Text("${s.speedTrap} km/h", fontSize = 13.sp, color = RD.ink, modifier = Modifier.width(84.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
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
fun TyreDegradationCard(stints: List<com.sana.racedash.data.StintData>, lapTimes: List<DriverLapTimes>) {
    val trends = remember(stints, lapTimes) { compoundTrends(stints, lapTimes) }
    Surface(
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (trends.isEmpty()) {
                Text("Not enough clean laps to estimate a trend", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
            trends.forEach { (compound, slope, n) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = compoundColor(compound)) {
                        Text(compoundInitial(compound), color = compoundForeground(compound), fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(compound.lowercase().replaceFirstChar { it.uppercase() }, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("%+.3f s/lap".fmt(slope), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (slope > 0) RD.loss else RD.gain)
                    Text("  · ${plural(n, "stint")}", fontSize = 12.sp, color = RD.secondary)
                }
            }
            Text("Lap time change over clean laps. Cars also get faster as fuel burns off, so a minus means the stint sped up overall.", fontSize = 12.sp,
                color = RD.secondary)
        }
    }
}

/** Driver code, then one column of figures per header. Row cells may be blank where a figure was not published. */
@Composable
internal fun StatTable(headers: List<String>, rows: List<List<String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) { headers.forEach { Caption(it, Modifier.weight(1f)) } }
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) {}) {
                row.forEachIndexed { i, cell ->
                    Text(cell, Modifier.weight(1f), color = if (i < 2) RD.ink else RD.secondary, fontSize = 13.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}
