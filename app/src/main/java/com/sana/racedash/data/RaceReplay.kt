package com.sana.racedash.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor

/** Linear lookup in ascending [xs], clamped at both ends. */
internal fun interpolate(xs: DoubleArray, ys: DoubleArray, x: Double): Double {
    if (x <= xs.first()) return ys.first()
    if (x >= xs.last()) return ys.last()
    var lo = 0; var hi = xs.lastIndex
    while (hi - lo > 1) { val mid = (lo + hi) ushr 1; if (xs[mid] <= x) lo = mid else hi = mid }
    val span = xs[hi] - xs[lo]
    return if (span <= 0) ys[lo] else ys[lo] + (ys[hi] - ys[lo]) * (x - xs[lo]) / span
}

/**
 * One car's race as laps completed (fractional) against seconds since lights out.
 * Between timing lines the car follows the reference lap, so slow corners take longer than straights.
 */
class ReplayCurve(private val time: DoubleArray, private val laps: DoubleArray) {
    init { require(time.isNotEmpty() && time.size == laps.size) }
    val end: Double get() = time.last()
    val distance: Double get() = laps.last()
    fun lapsAt(t: Double): Double = interpolate(time, laps, t)
    /** When the car first reached [progress]; null when it never got that far. */
    fun timeAt(progress: Double): Double? = if (progress > laps.last()) null else interpolate(laps, time, progress)
}

/** Track outline from real car positions in a unit box, closed on itself. [at] takes a fraction of the reference lap's time. */
class TrackPath(private val u: DoubleArray, val x: DoubleArray, val y: DoubleArray, val aspect: Float) {
    fun at(fraction: Double): Pair<Float, Float> {
        var f = fraction - floor(fraction)
        if (f < u.first()) f += 1.0 // before the first sample means after the last one, across the line
        return interpolate(u, x, f).toFloat() to interpolate(u, y, f).toFloat()
    }
}

data class ReplayStint(val fromLap: Int, val compound: String, val ageAtStart: Int)
data class ReplayPit(val enter: Double, val exit: Double, val lap: Int, val stationary: Double?)
class ReplayCar(
    val number: Int, val code: String, val name: String, val team: String, val grid: Int?, val finish: Int?, val retired: Boolean,
    val curve: ReplayCurve, val stints: List<ReplayStint>, val pits: List<ReplayPit>,
    /** Official gap at the flag, which includes time penalties. */
    val finishGap: String? = null
)
enum class ReplayPhaseKind(val label: String) { SafetyCar("Safety car"), VirtualSafetyCar("Virtual safety car"), RedFlag("Red flag") }
data class ReplayPhase(val from: Double, val to: Double, val kind: ReplayPhaseKind)
enum class ReplayEventKind { Start, Lead, Pit, Caution, Green, Out, Finish }
data class ReplayEvent(val time: Double, val lap: Int, val kind: ReplayEventKind, val text: String, val car: Int? = null)
data class ReplayRow(
    val car: ReplayCar, val position: Int, val gap: String, val laps: Double, val inPit: Boolean, val out: Boolean,
    val compound: String?, val tyreLaps: Int, val stops: Int
)

/** [restarted]: the race was stopped on its first lap, and OpenF1 only times it from the restart. */
class RaceReplay(val cars: List<ReplayCar>, val track: TrackPath, val phases: List<ReplayPhase>, val laps: Int, restarted: Boolean = false) {
    val duration: Double = cars.maxOf { it.curve.end }
    val events: List<ReplayEvent> = buildEvents(if (restarted) "Restart after a lap 1 red flag" else "Lights out")

    fun phaseAt(t: Double): ReplayPhaseKind? = phases.firstOrNull { t >= it.from && t < it.to }?.kind
    fun lapAt(t: Double): Int = (floor(cars.maxOf { it.curve.lapsAt(t) }).toInt() + 1).coerceIn(1, laps)

    /** Live running order. Finished cars settle into the official classification, which includes time penalties. */
    fun standings(t: Double): List<ReplayRow> {
        class Live(val car: ReplayCar, val laps: Double, val out: Boolean, val done: Boolean)
        val order = cars.map { Live(it, it.curve.lapsAt(t), it.retired && t >= it.curve.end, !it.retired && t >= it.curve.end) }.sortedWith(
            compareBy<Live> { it.out }.thenByDescending { it.laps }.thenBy { it.car.grid ?: 99 }).toMutableList()
        // Penalties only reorder cars that have already taken the flag.
        val done = order.indices.filter { order[it].done && order[it].car.finish != null }
        done.map { order[it] }.sortedBy { it.car.finish }.forEachIndexed { i, car -> order[done[i]] = car }
        val leader = order.maxBy { it.laps }
        return order.mapIndexed { i, row ->
            val behind = leader.laps - row.laps
            val gap = when {
                row.out -> "Out"
                i == 0 -> if (row.done) "Winner" else "Leader"
                row.done && leader.done && row.car.finishGap != null -> row.car.finishGap
                row.laps < 0 -> "" // still on the grid
                behind >= 1 -> floor(behind + 1e-6).toInt().let { if (it == 1) "+1 lap" else "+$it laps" }
                else -> leader.car.curve.timeAt(row.laps)?.let { "+%.1f".fmt((minOf(t, row.car.curve.end) - it).coerceAtLeast(0.0)) }.orEmpty()
            }
            val lap = floor(row.laps).toInt().coerceAtLeast(0) + 1
            val stint = row.car.stints.lastOrNull { it.fromLap <= lap } ?: row.car.stints.firstOrNull()
            ReplayRow(row.car, i + 1, gap, row.laps, !row.out && row.car.pits.any { t >= it.enter && t < it.exit }, row.out,
                stint?.compound, stint?.let { it.ageAtStart + (lap - it.fromLap).coerceAtLeast(0) } ?: 0, row.car.pits.count { it.exit <= t })
        }
    }

    private fun buildEvents(start: String): List<ReplayEvent> {
        val events = mutableListOf(ReplayEvent(0.0, 1, ReplayEventKind.Start, start))
        cars.forEach { car ->
            car.pits.forEach { pit ->
                val tyre = car.stints.firstOrNull { it.fromLap == pit.lap + 1 }?.compound?.lowercase()
                events += ReplayEvent(pit.enter, pit.lap, ReplayEventKind.Pit, "${car.code} pits" + tyre?.let { " for ${it}s" }.orEmpty() +
                    pit.stationary?.let { " · %.1fs stop".fmt(it) }.orEmpty(), car.number)
            }
            if (car.retired) events += ReplayEvent(car.curve.end.coerceAtLeast(5.0), floor(car.curve.distance).toInt().coerceAtLeast(0) + 1, ReplayEventKind.Out, "${car.code} is out", car.number)
        }
        phases.forEach { phase ->
            events += ReplayEvent(phase.from, lapAt(phase.from), ReplayEventKind.Caution, phase.kind.label)
            if (phase.to < duration) events += ReplayEvent(phase.to, lapAt(phase.to), ReplayEventKind.Green, "Racing again")
        }
        // Lead changes are read at the line, where the official lap chart records them.
        var leader = cars.minByOrNull { it.grid ?: 99 }
        for (lap in 1..laps) {
            val (car, time) = cars.mapNotNull { car -> car.curve.timeAt(lap.toDouble())?.let { car to it } }.minByOrNull { it.second } ?: break
            if (lap == laps) events += ReplayEvent(time, lap, ReplayEventKind.Finish, "${car.code} takes the chequered flag", car.number)
            else if (car !== leader) events += ReplayEvent(time, lap, ReplayEventKind.Lead, "${car.code} leads", car.number)
            leader = car
        }
        return events.sortedBy { it.time }
    }
}

internal class LapRow(val number: Int, val start: Double?, val duration: Double?, val s1: Double?, val s2: Double?)

/** About eight metres of a five kilometre lap. */
private const val GRID_SLOT_LAPS = .0016

/** [r1] and [r2] are the reference lap's sector lines as fractions of its lap time. */
internal fun replayCurve(laps: List<LapRow>, grid: Int, r1: Double, r2: Double): ReplayCurve {
    val t = ArrayList<Double>(); val p = ArrayList<Double>()
    fun add(time: Double, progress: Double) {
        if (t.isNotEmpty() && (time <= t.last() || progress <= p.last())) return
        t += time; p += progress
    }
    add(0.0, -grid * GRID_SLOT_LAPS)
    val rows = laps.sortedBy { it.number }
    var clock = 0.0
    rows.forEachIndexed { i, lap ->
        // Summed lap times are exact; published start times jitter, so they only re-anchor after a real gap (red flag, missing lap).
        val start = lap.start?.takeIf { i > 0 && (abs(it - clock) > 2.0 || rows[i - 1].duration == null) }?.coerceAtLeast(clock) ?: clock
        val done = (lap.number - 1).toDouble()
        if (lap.number > 1) add(start, done)
        val end = lap.duration?.let { start + it } ?: rows.getOrNull(i + 1)?.start?.takeIf { it > start }
        val limit = end ?: Double.MAX_VALUE
        if (lap.s1 != null && start + lap.s1 < limit) {
            add(start + lap.s1, done + r1)
            if (lap.s2 != null && start + lap.s1 + lap.s2 < limit) add(start + lap.s1 + lap.s2, done + r2)
        }
        if (end != null) { add(end, done + 1); clock = end } else clock = maxOf(start, t.last())
    }
    return ReplayCurve(t.toDoubleArray(), p.toDoubleArray())
}

/** [rows] are lap-time fraction, x and y. */
internal fun trackPath(rows: List<Triple<Double, Double, Double>>): TrackPath {
    val points = rows.filter { it.first >= 0 && it.first < 1 && (it.second != 0.0 || it.third != 0.0) }.sortedBy { it.first }.distinctBy { it.first }
    require(points.size >= 40) { "No track positions were published for this session" }
    var xs = points.map { it.second }; var ys = points.map { -it.third }
    if (ys.max() - ys.min() > xs.max() - xs.min()) { val old = xs; xs = ys.map { -it }; ys = old } // lay tall circuits on their side
    val left = xs.min(); val top = ys.min()
    val w = (xs.max() - left).coerceAtLeast(1.0); val h = (ys.max() - top).coerceAtLeast(1.0)
    fun closed(values: List<Double>) = (values + values.first()).toDoubleArray()
    return TrackPath((points.map { it.first } + (points.first().first + 1)).toDoubleArray(),
        closed(xs.map { (it - left) / w }), closed(ys.map { (it - top) / h }), (w / h).toFloat())
}

/** Neutralised spells from race control (time, track-wide flag, message). Each ends when the track is declared clear again. */
internal fun replayPhases(messages: List<Triple<Double, String, String>>, end: Double): List<ReplayPhase> {
    val phases = mutableListOf<ReplayPhase>()
    var from = 0.0
    var kind: ReplayPhaseKind? = null
    fun switch(at: Double, next: ReplayPhaseKind?) {
        kind?.let { if (at > from) phases += ReplayPhase(from, at, it) }
        from = at; kind = next
    }
    messages.sortedBy { it.first }.filter { it.first >= 0 }.forEach { (time, flag, raw) ->
        val text = raw.uppercase()
        when {
            flag == "RED" -> if (kind != ReplayPhaseKind.RedFlag) switch(time, ReplayPhaseKind.RedFlag)
            "DEPLOYED" in text && ("VSC" in text || "VIRTUAL SAFETY CAR" in text) -> switch(time, ReplayPhaseKind.VirtualSafetyCar)
            "DEPLOYED" in text && "SAFETY CAR" in text -> switch(time, ReplayPhaseKind.SafetyCar)
            flag == "CLEAR" && kind == ReplayPhaseKind.RedFlag -> Unit // the track is clear, but the race is still stopped
            kind != null && (flag in setOf("GREEN", "CLEAR", "CHEQUERED") || "RESUMED" in text || "SESSION STARTED" in text) -> switch(time, null)
        }
    }
    switch(end, null)
    return phases
}

private val queryTime = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS")

/** OpenF1 range filters carry < and > in the parameter name, so they are percent-encoded. */
internal fun openF1Window(start: OffsetDateTime, seconds: Double): String {
    val from = start.withOffsetSameInstant(ZoneOffset.UTC)
    return "date%3E=${queryTime.format(from)}&date%3C=${queryTime.format(from.plusNanos((seconds * 1e9).toLong()))}"
}

internal fun JSONObject.decimalOrNull(name: String): Double? = optDouble(name).takeIf { it.isFinite() }
internal fun JSONObject.textOrNull(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
internal fun JSONObject.timeOrNull(name: String): OffsetDateTime? = textOrNull(name)?.let { runCatching { OffsetDateTime.parse(it) }.getOrNull() }
internal fun JSONObject.isTimedLap(): Boolean = decimalOrNull("lap_duration") != null && timeOrNull("date_start") != null && !optBoolean("is_pit_out_lap")
internal fun secondsBetween(from: OffsetDateTime, to: OffsetDateTime): Double = Duration.between(from, to).toMillis() / 1000.0

/** OpenF1 allows three requests a second, so the calls go out in threes. */
internal suspend fun loadRaceReplay(session: Int, gridSession: Int?, meeting: Int, fetch: suspend (String) -> JSONArray): RaceReplay = coroutineScope {
    val lapCall = async { fetch("laps?session_key=$session").rows() }
    val driverCall = async { fetch("drivers?session_key=$session").rows() }
    val resultCall = async { fetch("session_result?session_key=$session").rows() }
    val lapRows = lapCall.await()
    val drivers = driverCall.await().associateBy { it.getInt("driver_number") }
    val results = resultCall.await().associateBy { it.getInt("driver_number") }
    val reference = lapRows.filter { row -> row.isTimedLap() && (1..3).all { row.decimalOrNull("duration_sector_$it") != null } }.minByOrNull { it.getDouble("lap_duration") }
    require(reference != null && drivers.isNotEmpty()) { "Lap timing was not published for this race" }
    val lightsOut = (lapRows.filter { it.optInt("lap_number") == 1 }.mapNotNull { it.timeOrNull("date_start") }.ifEmpty { lapRows.mapNotNull { it.timeOrNull("date_start") } }).min()
    fun JSONObject.seconds(name: String) = timeOrNull(name)?.let { secondsBetween(lightsOut, it) }

    val stintCall = async { fetch("stints?session_key=$session").rows().groupBy { it.optInt("driver_number") } }
    val pitCall = async { fetch("pit?session_key=$session").rows().groupBy { it.optInt("driver_number") } }
    val controlCall = async { fetch("race_control?session_key=$session").rows() }
    val stints = stintCall.await(); val pits = pitCall.await(); val control = controlCall.await()

    val refStart = reference.timeOrNull("date_start")!!; val refLap = reference.getDouble("lap_duration")
    val r1 = reference.getDouble("duration_sector_1") / refLap
    val r2 = r1 + reference.getDouble("duration_sector_2") / refLap
    val positionCall = async { fetch("location?session_key=$session&driver_number=${reference.getInt("driver_number")}&${openF1Window(refStart, refLap)}").rows() }
    val grid = gridSession?.let { key -> fetch("starting_grid?meeting_key=$meeting").rows().filter { it.optInt("session_key") == key } }.orEmpty()
        .associate { it.getInt("driver_number") to it.optInt("position") }.filterValues { it > 0 }
    val track = trackPath(positionCall.await().mapNotNull { row ->
        row.timeOrNull("date")?.let { Triple(secondsBetween(refStart, it) / refLap, row.optDouble("x", 0.0), row.optDouble("y", 0.0)) }
    })

    val byDriver = lapRows.groupBy { it.getInt("driver_number") }
    val cars = drivers.mapNotNull { (number, driver) ->
        val result = results[number]
        val laps = byDriver[number].orEmpty().map { row ->
            LapRow(row.getInt("lap_number"), row.seconds("date_start"), row.decimalOrNull("lap_duration"), row.decimalOrNull("duration_sector_1"), row.decimalOrNull("duration_sector_2"))
        }
        if (result?.optBoolean("dns") == true || (laps.isEmpty() && result == null)) return@mapNotNull null
        val finish = result?.optInt("position")?.takeIf { it > 0 }
        ReplayCar(number, driver.optString("name_acronym"), driverDisplayName(driver.optString("full_name")), driver.optString("team_name"), grid[number], finish,
            retired = result != null && (result.optBoolean("dnf") || finish == null),
            curve = replayCurve(laps, grid[number] ?: drivers.size, r1, r2),
            stints = stints[number].orEmpty().sortedBy { it.optInt("stint_number") }.map { ReplayStint(it.optInt("lap_start", 1), it.optString("compound", "UNKNOWN"), it.optInt("tyre_age_at_start")) },
            pits = pits[number].orEmpty().mapNotNull { pit ->
                val exit = pit.seconds("date") ?: return@mapNotNull null // OpenF1 stamps the pit exit
                val lane = pit.decimalOrNull("lane_duration") ?: pit.decimalOrNull("pit_duration") ?: 0.0
                if (exit <= 0 || lane > 180) return@mapNotNull null // waiting out a red flag is not a stop
                ReplayPit(exit - lane, exit, pit.optInt("lap_number"), pit.decimalOrNull("stop_duration"))
            }.sortedBy { it.enter },
            finishGap = when (val gap = result?.opt("gap_to_leader")) {
                is Number -> "+%.1f".fmt(gap.toDouble())
                is String -> gap.takeIf { it.isNotBlank() && it != "null" }?.lowercase()
                else -> null
            })
    }
    require(cars.isNotEmpty()) { "Lap timing was not published for this race" }
    val messages = control.mapNotNull { row ->
        val flag = row.textOrNull("flag").orEmpty()
        row.seconds("date")?.let { Triple(it, if (row.textOrNull("scope") == "Track" || flag == "RED") flag else "", row.textOrNull("message").orEmpty()) }
    }
    val firstStart = messages.filter { "SESSION STARTED" in it.third.uppercase() }.minOfOrNull { it.first }
    RaceReplay(cars, track, replayPhases(messages, cars.maxOf { it.curve.end }), cars.maxOf { floor(it.curve.distance + 1e-6).toInt() }.coerceAtLeast(1),
        restarted = firstStart != null && messages.any { it.second == "RED" && it.first > firstStart && it.first < 0 })
}
