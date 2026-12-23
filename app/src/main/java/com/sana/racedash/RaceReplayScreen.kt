package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import kotlin.math.floor
import kotlin.math.hypot

/** Track maps always sit on a dark plate, like a timing screen, so team colours read the same on every theme. */
internal val TrackPlate = Color(0xFF17181C)
private val Amber = Color(0xFFFFC400)
private val replaySpeeds = listOf(10, 30, 60)

private fun ReplayPhaseKind.tint() = if (this == ReplayPhaseKind.RedFlag) Color(0xFFFF4336) else Amber

/** Playback position. Lives outside the race so scrubbing never rebuilds it. */
@Stable
private class Playback(val replay: RaceReplay, start: Double) {
    var time by mutableDoubleStateOf(start.coerceIn(0.0, replay.duration))
    var playing by mutableStateOf(false)
    var speed by mutableIntStateOf(replaySpeeds[1])
    var following by mutableStateOf<Int?>(null)
    val ended get() = time >= replay.duration
    /** The order is recalculated four times a second of real time; the map moves every frame. */
    val rows by derivedStateOf { val step = speed / 4.0; replay.standings(if (ended) time else floor(time / step) * step) }
    val lap by derivedStateOf { replay.lapAt(time) }
    val phase by derivedStateOf { replay.phaseAt(time) }
    val event by derivedStateOf { replay.events.lastOrNull { it.time <= time } }
    fun toggle() { if (ended) time = 0.0; playing = !playing }
    fun jump(to: Double) { time = to.coerceIn(0.0, replay.duration) }
    fun skipLap(by: Int) {
        val target = (lap - 1 + by).coerceIn(0, replay.laps)
        jump(if (target == 0) 0.0 else replay.cars.mapNotNull { it.curve.timeAt(target.toDouble()) }.minOrNull() ?: replay.duration)
    }
}

@Composable
fun RaceReplayScreen(repository: HistoricalRepository, meetingKey: Int, title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (title.isBlank()) "Race replay" else "Replay · $title", onBack)
        Loaded(meetingKey, { refresh -> repository.sessions(meetingKey, refresh) }, "Finding the race") { sessions ->
            val races = sessions.filter { it.name == "Race" || it.name == "Sprint" }.sortedBy { it.name != "Race" }
            if (races.isEmpty()) { RDState("No race to replay", "Lap timing starts with the 2023 season."); return@Loaded }
            var chosen by rememberSaveable(meetingKey) { mutableIntStateOf(races.first().key) }
            val race = races.firstOrNull { it.key == chosen } ?: races.first()
            if (races.size > 1) ScrollablePills(races.map { it.name }, races.indexOf(race), { chosen = races[it].key }, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
            Loaded(race.key, { refresh -> repository.replay(meetingKey, race, sessions, refresh) }, "Rebuilding every lap") { ReplayPlayer(it) }
        }
    }
}

@Composable
private fun ReplayPlayer(replay: RaceReplay) {
    var saved by rememberSaveable { mutableDoubleStateOf(0.0) }
    val play = remember(replay) { Playback(replay, saved) }
    LaunchedEffect(play, play.playing) {
        if (!play.playing) { saved = play.time; return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (play.playing) withFrameNanos { now ->
            // A long pause (app in the background) must not skip laps.
            play.jump(play.time + ((now - last) / 1e9).coerceAtMost(.1) * play.speed)
            last = now
            if (play.ended) play.playing = false
        }
    }
    val view = LocalView.current
    DisposableEffect(view, play.playing) { view.keepScreenOn = play.playing; onDispose { view.keepScreenOn = false; saved = play.time } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        when {
            maxWidth >= 640.dp -> Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.weight(1.2f)) { item { ReplayPanel(play) } }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) { runningOrder(play) }
            }
            maxHeight < 620.dp -> LazyColumn(Modifier.padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 24.dp)) { item { ReplayPanel(play) }; runningOrder(play) }
            else -> Column(Modifier.padding(horizontal = 16.dp)) {
                ReplayPanel(play)
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) { runningOrder(play) }
            }
        }
    }
}

@Composable
private fun ReplayPanel(play: Playback) {
    val replay = play.replay
    Column {
        Column(Modifier.fillMaxWidth().clip(RD.Shape).background(TrackPlate)) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 12.dp).heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Lap ${play.lap}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(" / ${replay.laps}", Modifier.weight(1f), color = Color.White.copy(.6f), fontSize = 14.sp)
                play.phase?.let {
                    Text(it.label, Modifier.clip(RD.Shape).background(it.tint()).padding(horizontal = 10.dp, vertical = 5.dp), color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            ReplayMap(play, Modifier.fillMaxWidth().height(204.dp))
            Text(play.event?.let { "Lap ${it.lap} · ${it.text}" }.orEmpty(), Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 12.dp),
                color = Color.White.copy(.86f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ReplayScrubber(play)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ReplayButton(Icons.Filled.SkipPrevious, "Previous lap") { play.skipLap(-1) }
            Box(Modifier.padding(horizontal = 6.dp).size(56.dp).clip(RD.Shape).background(RD.Red).clickable(role = Role.Button, onClick = rememberHapticClick { play.toggle() }), Alignment.Center) {
                Icon(if (play.playing) Icons.Filled.Pause else if (play.ended) Icons.Filled.Replay else Icons.Filled.PlayArrow,
                    if (play.playing) "Pause" else if (play.ended) "Watch again" else "Play", Modifier.size(28.dp), tint = Color.White)
            }
            ReplayButton(Icons.Filled.SkipNext, "Next lap") { play.skipLap(1) }
            Spacer(Modifier.weight(1f))
            replaySpeeds.forEach { speed ->
                val on = play.speed == speed
                Box(Modifier.size(48.dp).clip(RD.Shape).semantics { selected = on; contentDescription = "$speed times speed" }
                    .clickable(role = Role.RadioButton, onClick = rememberHapticSelect(on) { play.speed = speed }), Alignment.Center) {
                    Text("$speed×", color = if (on) RD.ink else RD.tertiary, fontSize = 14.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        val moments = remember(replay) { replay.events.filter { it.kind != ReplayEventKind.Pit && it.kind != ReplayEventKind.Green && it.kind != ReplayEventKind.Start } }
        if (moments.isNotEmpty()) LazyRow(Modifier.padding(top = 4.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(moments) { moment ->
                // Land a few seconds early so the moment is seen, not just its aftermath.
                PillButton("L${moment.lap} · ${moment.text}", { play.jump(moment.time - 8) }, primary = false, horizontalPadding = 14.dp)
            }
        }
    }
}

@Composable
private fun ReplayButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RD.Shape).clickable(role = Role.Button, onClick = rememberHapticClick(RDHaptic.Tick, onClick)), Alignment.Center) { Icon(icon, label, Modifier.size(26.dp), tint = RD.ink) }
}

/** The whole race on one line: safety cars and red flags as bands, lead changes as ticks, the followed driver's stops as dots. */
@Composable
private fun ReplayScrubber(play: Playback) {
    val ink = RD.ink; val rail = RD.ink.copy(.16f); val surface = MaterialTheme.colorScheme.background
    val replay = play.replay
    Canvas(Modifier.fillMaxWidth().height(48.dp)
        .semantics {
            contentDescription = "Race timeline"; stateDescription = "Lap ${play.lap} of ${replay.laps}"
            progressBarRangeInfo = ProgressBarRangeInfo(play.time.toFloat(), 0f..replay.duration.toFloat(), (replay.laps - 1).coerceAtLeast(0))
            setProgress { play.jump(it.toDouble()); true }
        }
        .pointerInput(replay) { detectTapGestures { play.jump(it.x / size.width * replay.duration) } }
        .pointerInput(replay) { detectHorizontalDragGestures { change, _ -> change.consume(); play.jump(change.position.x.toDouble() / size.width * replay.duration) } }) {
        fun x(t: Double) = (t / replay.duration * size.width).toFloat()
        val h = 4.dp.toPx(); val top = center.y - h / 2; val round = CornerRadius(h / 2)
        drawRoundRect(rail, Offset(0f, top), Size(size.width, h), round)
        drawRoundRect(RD.Red, Offset(0f, top), Size(x(play.time), h), round)
        replay.phases.forEach { drawRoundRect(it.kind.tint(), Offset(x(it.from), center.y - 6.dp.toPx()), Size((x(it.to) - x(it.from)).coerceAtLeast(3.dp.toPx()), 12.dp.toPx()), CornerRadius(2.dp.toPx())) }
        replay.events.filter { it.kind == ReplayEventKind.Lead }.forEach { drawRect(ink, Offset(x(it.time) - .75.dp.toPx(), center.y - 7.dp.toPx()), Size(1.5.dp.toPx(), 14.dp.toPx())) }
        replay.cars.firstOrNull { it.number == play.following }?.pits?.forEach { drawCircle(surface, 5.dp.toPx(), Offset(x(it.enter), center.y)); drawCircle(ink, 3.5.dp.toPx(), Offset(x(it.enter), center.y)) }
        val thumb = Offset(x(play.time).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), center.y)
        drawCircle(surface, 11.dp.toPx(), thumb); drawCircle(RD.Red, 9.dp.toPx(), thumb)
    }
}

/** Maps the unit-box track into a padded canvas, keeping its real proportions. */
internal class TrackFrame(private val track: TrackPath, size: Size, padding: Float) {
    private val room = Size(size.width - 2 * padding, size.height - 2 * padding)
    private val width = minOf(room.width, room.height * track.aspect)
    private val height = width / track.aspect
    private val origin = Offset((size.width - width) / 2, (size.height - height) / 2)
    fun place(x: Float, y: Float) = Offset(origin.x + x * width, origin.y + y * height)
    fun at(fraction: Double) = track.at(fraction).let { (x, y) -> place(x, y) }
    fun outline(from: Double = 0.0, to: Double = 1.0, steps: Int = 300) = Path().apply {
        for (i in 0..steps) at(from + (to - from) * i / steps).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
    }
}

/** Short bar across the track at the start line. */
internal fun DrawScope.startLine(frame: TrackFrame) {
    val a = frame.at(.997); val b = frame.at(.003)
    val length = hypot(b.x - a.x, b.y - a.y).takeIf { it > 0f } ?: return
    val n = Offset(-(b.y - a.y) / length, (b.x - a.x) / length) * 8.dp.toPx()
    val at = frame.at(0.0)
    drawLine(Color.White, at - n, at + n, 2.dp.toPx())
}

@Composable
private fun ReplayMap(play: Playback, modifier: Modifier) {
    val replay = play.replay
    val measurer = rememberTextMeasurer()
    val label = TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    val colors = remember(replay) { replay.cars.associate { it.number to getTeamColor(it.team) } }
    Canvas(modifier.semantics {
        val order = play.rows
        contentDescription = "Track map. Lap ${play.lap} of ${replay.laps}. " + order.take(3).joinToString { "${it.position} ${it.car.code}" }
    }) {
        val frame = TrackFrame(replay.track, size, 26.dp.toPx())
        val outline = frame.outline()
        drawPath(outline, Color(0xFF3B3E47), style = Stroke(9.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round))
        drawPath(outline, play.phase?.tint() ?: Color.White.copy(.28f), style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        startLine(frame)
        val rows = play.rows
        rows.asReversed().forEach { row ->
            if (row.out) return@forEach
            val at = frame.at(row.car.curve.lapsAt(play.time))
            val followed = row.car.number == play.following
            val quiet = play.following != null && !followed
            val radius = (if (followed) 8 else if (row.position == 1) 7 else 5).dp.toPx() * if (row.inPit) .7f else 1f
            drawCircle(if (followed) Color.White else TrackPlate, radius + 2.dp.toPx(), at)
            drawCircle(colors.getValue(row.car.number).copy(alpha = if (quiet) .55f else 1f), radius, at)
            if (followed || (row.position == 1 && play.following == null)) {
                val text = measurer.measure(row.car.code, label)
                val box = Size(text.size.width + 10.dp.toPx(), text.size.height + 4.dp.toPx())
                val x = (at.x - box.width / 2).coerceIn(0f, size.width - box.width)
                val y = (at.y - radius - box.height - 5.dp.toPx()).let { if (it < 0) at.y + radius + 5.dp.toPx() else it }
                drawRoundRect(Color.Black.copy(.78f), Offset(x, y), box, CornerRadius(4.dp.toPx()))
                drawText(text, topLeft = Offset(x + 5.dp.toPx(), y + 2.dp.toPx()))
            }
        }
    }
}

private fun LazyListScope.runningOrder(play: Playback) {
    item(key = "order-header") {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Caption("Running order", Modifier.weight(1f)); Caption("Tyre age"); Caption("Gap", Modifier.width(84.dp).wrapContentWidth(Alignment.End))
        }
    }
    items(play.rows, key = { it.car.number }) { row ->
        val on = play.following == row.car.number
        Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 48.dp).clip(RD.Shape).background(if (on) RD.ink.copy(.08f) else Color.Transparent)
            .semantics { selected = on }
            .clickable(onClickLabel = if (on) "Stop following" else "Follow on the map", onClick = rememberHapticClick(RDHaptic.Tick) { play.following = if (on) null else row.car.number })
            .padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = if (row.out) RD.tertiary else RD.ink
            Text(if (row.out) "–" else "${row.position}", Modifier.width(26.dp), color = RD.secondary, fontSize = 14.sp)
            Box(Modifier.size(4.dp, 22.dp).clip(RD.Shape).background(getTeamColor(row.car.team)))
            Text(row.car.code, Modifier.padding(start = 10.dp).widthIn(min = 44.dp), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(if (row.inPit) "In pit" else if (row.stops > 0 && !row.out) plural(row.stops, "stop") else "", Modifier.weight(1f).padding(start = 8.dp),
                color = if (row.inPit) RD.ink else RD.tertiary, fontSize = 12.sp, maxLines = 1)
            row.compound?.takeIf { !row.out }?.let {
                Row(Modifier.semantics(mergeDescendants = true) { contentDescription = "${it.lowercase()} tyres, ${row.tyreLaps} laps old" }, verticalAlignment = Alignment.CenterVertically) {
                    CompoundDot(it, 12.dp)
                    Text("${row.tyreLaps}", Modifier.width(26.dp).padding(start = 5.dp).clearAndSetSemantics {}, color = RD.secondary, fontSize = 13.sp)
                }
            }
            Text(row.gap, Modifier.width(76.dp), color = ink, fontSize = 13.sp, textAlign = TextAlign.End, maxLines = 1)
        }
        HorizontalDivider(color = RD.hair)
    }
}

/** Entry points to the two interactive features, shown wherever a finished race from 2023 on is on screen. */
@Composable
fun RaceExtras(meetingKey: Int, title: String, onFeature: OpenFeature, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("Race replay", "Every car, every lap", REPLAY_ROUTE), Triple("Lap duel", "Two fastest laps, corner by corner", DUEL_ROUTE)).forEachIndexed { i, (name, detail, route) ->
            RDCard(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button, onClick = rememberHapticClick { onFeature(route, meetingKey, title) })) {
                Column(Modifier.padding(14.dp)) {
                    val ink = RD.ink; val red = RD.Red
                    Canvas(Modifier.size(40.dp, 22.dp)) {
                        if (i == 0) { // cars running along a line
                            drawLine(ink.copy(.25f), Offset(0f, center.y), Offset(size.width, center.y), 3.dp.toPx(), StrokeCap.Round)
                            listOf(.12f to ink.copy(.55f), .45f to ink, .85f to red).forEach { (x, c) -> drawCircle(c, 4.5.dp.toPx(), Offset(size.width * x, center.y)) }
                        } else listOf(red to 0f, ink to .28f).forEach { (c, shift) -> // two speed traces
                            drawPath(Path().apply {
                                moveTo(0f, size.height * .15f); cubicTo(size.width * .3f, size.height * (.1f + shift), size.width * .3f, size.height * .95f, size.width * (.5f + shift * .3f), size.height * .85f)
                                cubicTo(size.width * .7f, size.height * .75f, size.width * .7f, size.height * (.1f + shift), size.width, size.height * (.1f + shift))
                            }, c, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                    Text(name, Modifier.padding(top = 10.dp), color = RD.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Caption(detail, Modifier.padding(top = 2.dp), maxLines = 3)
                }
            }
        }
    }
}
