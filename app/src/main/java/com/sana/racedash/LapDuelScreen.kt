package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlin.math.abs
import kotlin.math.roundToInt

/** Two drivers' fastest laps of a session, overlaid by track position. */
@Composable
fun LapDuelScreen(repository: HistoricalRepository, meetingKey: Int, title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (title.isBlank()) "Lap duel" else "Lap duel · $title", onBack)
        Loaded(meetingKey, { refresh -> repository.sessions(meetingKey, refresh) }, "Finding the sessions") { sessions ->
            val order = listOf("Qualifying", "Race", "Sprint Qualifying", "Sprint Shootout", "Sprint")
            val shown = sessions.sortedBy { s -> order.indexOf(s.name).let { if (it < 0) order.size else it } }
            if (shown.isEmpty()) { RDState("No laps to compare", "Lap data starts with the 2023 season."); return@Loaded }
            var chosen by rememberSaveable(meetingKey) { mutableIntStateOf(shown.first().key) }
            val session = shown.firstOrNull { it.key == chosen } ?: shown.first()
            ScrollablePills(shown.map { it.name }, shown.indexOf(session), { chosen = shown[it].key }, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
            Loaded(session.key, { refresh -> repository.duelEntries(session, refresh) }, "Loading fastest laps") { entries ->
                if (entries.size < 2) { RDState("No laps to compare", "Two timed laps are needed, and this session has ${entries.size}."); return@Loaded }
                DuelContent(repository, session, entries)
            }
        }
    }
}

@Composable
private fun DuelContent(repository: HistoricalRepository, session: HistSession, entries: List<DuelEntry>) {
    var first by rememberSaveable(session.key) { mutableIntStateOf(entries[0].number) }
    var second by rememberSaveable(session.key) { mutableIntStateOf(entries[1].number) }
    val a = entries.firstOrNull { it.number == first } ?: entries[0]
    val b = entries.firstOrNull { it.number == second && it.number != a.number } ?: entries.first { it.number != a.number }
    // The pair is compared by slot, not by team, so team-mates stay distinguishable.
    val slots = chartSlots
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        item(key = "pick") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DuelPicker(a, entries, slots[0], Modifier.weight(1f)) { if (it == b.number) second = a.number; first = it }
                DuelPicker(b, entries, slots[1], Modifier.weight(1f)) { if (it == a.number) first = b.number; second = it }
            }
        }
        item(key = "duel") {
            Loaded(Triple(session.key, a.number, b.number), { refresh -> repository.duel(session, a, b, refresh) }, "Lining up both laps") { DuelCharts(it, slots[0], slots[1]) }
        }
    }
}

@Composable
private fun DuelPicker(entry: DuelEntry, entries: List<DuelEntry>, color: Color, modifier: Modifier, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        RDCard(Modifier.fillMaxWidth().clickable(role = Role.DropdownList, onClickLabel = "Change driver", onClick = rememberHapticClick(RDHaptic.Tick) { open = true })) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(color))
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(entry.code, color = RD.ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(lapLabel(entry.seconds), color = RD.ink, fontSize = 14.sp)
                    Caption(entry.team)
                }
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp), tint = RD.secondary)
            }
        }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp)) {
            entries.forEachIndexed { i, e ->
                DropdownMenuItem(text = { Text("${i + 1}  ${e.code}", fontWeight = if (e == entry) FontWeight.SemiBold else FontWeight.Normal) },
                    trailingIcon = { Text(lapLabel(e.seconds), color = RD.secondary, fontSize = 13.sp) }, onClick = { open = false; onPick(e.number) })
            }
        }
    }
}

@Composable
private fun DuelCharts(duel: LapDuel, colorA: Color, colorB: Color) {
    val a = duel.a.entry; val b = duel.b.entry
    var cursor by remember(duel) { mutableStateOf<Float?>(null) }
    val gap = b.seconds - a.seconds
    val step = (duel.metres / duel.steps).toFloat()
    fun line(entry: DuelEntry, color: Color, values: (Int) -> Double) = ChartSeries(entry.code, color, List(duel.steps + 1) { ChartPoint(it * step, values(it).toFloat()) })
    val km: (Float) -> String = { "%.1f km".fmt(it / 1000) }
    val metres: (Float) -> String = { "${it.roundToInt()} m into the lap" }
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (abs(gap) < .0005) "Dead level" else "${if (gap > 0) a.code else b.code} quicker by %.3fs".fmt(abs(gap)), Modifier.semantics { heading() }, color = RD.ink, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = (-.8).sp)
        duel.track?.let { DuelMap(duel, it, colorA, colorB) { cursor?.let { x -> x / duel.metres } } }
        DuelTable(duel)
        DuelCard("Time gap", "Below zero, ${b.code} is ahead at that point of the lap. Above it, ${a.code} is.") {
            val gaps = remember(duel) { listOf(ChartSeries("", colorB, List(duel.steps + 1) { ChartPoint(it * step, duel.delta[it].toFloat()) })) }
            RDChart(gaps, "Time gap between ${a.code} and ${b.code} around the lap", km, { if (abs(it) < .0005f) "Level" else "%+.2fs".fmt(it) }, xTitle = metres, baseline = 0f, height = 150.dp, noun = "step",
                value = { _, p -> p.y?.let { if (abs(it) < .0005f) "Level" else "${if (it > 0) a.code else b.code} ahead by %.3fs".fmt(abs(it)) } ?: "—" }, cursor = cursor, onCursor = { cursor = it })
        }
        DuelCard("Speed", "Where each driver carries more pace") {
            RDChart(remember(duel) { listOf(line(a, colorA) { duel.a.speed[it] }, line(b, colorB) { duel.b.speed[it] }) }, "Speed around the lap for ${a.code} and ${b.code}", km, { "${it.toInt()}" }, xTitle = metres, noun = "step",
                value = { _, p -> "${p.y?.roundToInt()} km/h" }, cursor = cursor, onCursor = { cursor = it })
        }
        DuelCard("Throttle", "How early each driver is back to full power") {
            RDChart(remember(duel) { listOf(line(a, colorA) { duel.a.throttle[it] }, line(b, colorB) { duel.b.throttle[it] }) }, "Throttle around the lap for ${a.code} and ${b.code}", km, { "${it.toInt()}%" }, xTitle = metres, noun = "step",
                value = { _, p -> "${p.y?.roundToInt()}%" }, yRange = 0f..100f, yTicks = listOf(0f, 50f, 100f), height = 140.dp, cursor = cursor, onCursor = { cursor = it })
        }
        DuelCard("Gear", "Gear used at each point of the lap") {
            RDChart(remember(duel) { listOf(line(a, colorA) { duel.a.gear[it].toDouble() }, line(b, colorB) { duel.b.gear[it].toDouble() }) }, "Gear around the lap for ${a.code} and ${b.code}", km, { "${it.toInt()}" }, xTitle = metres, noun = "step",
                value = { _, p -> "${p.y?.toInt()}" }, yRange = 1f..8f, yTicks = listOf(2f, 4f, 6f, 8f), height = 140.dp, cursor = cursor, onCursor = { cursor = it })
        }
        Caption("Car data is sampled about four times a second, so gaps inside a sector are close estimates. Sector and lap times are exact.", maxLines = 4)
    }
}

@Composable
private fun DuelCard(title: String, caption: String, content: @Composable () -> Unit) {
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, Modifier.semantics { heading() }, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Caption(caption, Modifier.padding(top = 2.dp, bottom = 12.dp), maxLines = 3)
            content()
        }
    }
}

/** Each stretch of track takes the colour of whoever was quicker through it. */
@Composable
private fun DuelMap(duel: LapDuel, track: TrackPath, colorA: Color, colorB: Color, marker: () -> Double?) {
    val aWins = duel.segments.count { it > 0 }
    // The plate is dark on every theme, so the map uses the dark-surface steps of the same two colours.
    val onPlateA = ChartSlotsDark[0]; val onPlateB = ChartSlotsDark[1]
    Column(Modifier.fillMaxWidth().clip(RD.Shape).background(TrackPlate)) {
        Canvas(Modifier.fillMaxWidth().height(220.dp).semantics {
            contentDescription = "Track map. ${duel.a.entry.code} is quicker in $aWins of ${duel.segments.size} stretches, ${duel.b.entry.code} in ${duel.segments.size - aWins}."
        }) {
            val frame = TrackFrame(track, size, 24.dp.toPx())
            val n = duel.segments.size
            duel.segments.forEachIndexed { i, lost ->
                drawPath(frame.outline(i.toDouble() / n, (i + 1.0) / n, 14), if (lost > 0) onPlateA else onPlateB, style = Stroke(6.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round))
            }
            startLine(frame)
            marker()?.let { val at = frame.at(it.coerceIn(0.0, .9999)); drawCircle(TrackPlate, 9.dp.toPx(), at); drawCircle(Color.White, 6.dp.toPx(), at) }
        }
        Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            listOf(Triple(duel.a.entry.code, onPlateA, aWins), Triple(duel.b.entry.code, onPlateB, duel.segments.size - aWins)).forEach { (code, color, wins) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChartSwatch(color)
                    Text("$code quicker in $wins", color = Color.White.copy(.86f), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun DuelTable(duel: LapDuel) {
    val a = duel.a; val b = duel.b
    RDCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Caption("", Modifier.weight(1.2f))
                listOf(a.entry.code, b.entry.code).forEach { Text(it, Modifier.weight(1f), color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End) }
            }
            val sectors = if (a.entry.sectors.size == 3 && b.entry.sectors.size == 3) (0..2).map { Triple("Sector ${it + 1}", a.entry.sectors[it], b.entry.sectors[it]) } else emptyList()
            sectors.forEach { (label, x, y) -> DuelRow(label, "%.3f".fmt(x), "%.3f".fmt(y), x < y, y < x) }
            DuelRow("Top speed", "${a.topSpeed} km/h", "${b.topSpeed} km/h", a.topSpeed > b.topSpeed, b.topSpeed > a.topSpeed)
            DuelRow("Slowest point", "${a.slowest} km/h", "${b.slowest} km/h", a.slowest > b.slowest, b.slowest > a.slowest)
            DuelRow("Full throttle", "${a.fullThrottle}%", "${b.fullThrottle}%")
            DuelRow("Braking", "${a.braking}%", "${b.braking}%")
        }
    }
}

@Composable
private fun DuelRow(label: String, a: String, b: String, aBetter: Boolean = false, bBetter: Boolean = false) {
    HorizontalDivider(color = RD.hair)
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics(mergeDescendants = true) {}) {
        Caption(label, Modifier.weight(1.2f))
        listOf(a to aBetter, b to bBetter).forEach { (text, better) ->
            Text(text, Modifier.weight(1f), color = if (better) RD.ink else RD.secondary, fontSize = 13.sp, fontWeight = if (better) FontWeight.SemiBold else FontWeight.Normal, textAlign = TextAlign.End)
        }
    }
}
