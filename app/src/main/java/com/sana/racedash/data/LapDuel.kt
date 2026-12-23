package com.sana.racedash.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import java.time.OffsetDateTime

/** A driver's best lap of a session, ready to be compared. */
data class DuelEntry(
    val number: Int, val code: String, val name: String, val team: String,
    val lap: Int, val seconds: Double, val sectors: List<Double>, val start: OffsetDateTime
)

data class DuelSample(val time: Double, val speed: Double, val throttle: Double, val brake: Double, val gear: Int)

/** One lap resampled at even steps of track distance, so two laps can be compared corner by corner. */
class DuelTrace(val entry: DuelEntry, val time: DoubleArray, val speed: DoubleArray, val throttle: DoubleArray, val brake: DoubleArray, val gear: IntArray) {
    val topSpeed: Int get() = speed.max().toInt()
    val slowest: Int get() = speed.min().toInt()
    val fullThrottle: Int get() = share { throttle[it] >= 95 }
    val braking: Int get() = share { brake[it] > 0 }
    /** Share of lap time, not of distance. */
    private fun share(on: (Int) -> Boolean): Int = ((1 until time.size).sumOf { if (on(it)) time[it] - time[it - 1] else 0.0 } / time.last() * 100).toInt()
}

class LapDuel(val a: DuelTrace, val b: DuelTrace, val metres: Double, val track: TrackPath?) {
    val steps: Int get() = a.time.lastIndex
    /** Seconds [b] is behind [a] at each step; negative when [b] is ahead. */
    val delta: DoubleArray = DoubleArray(a.time.size) { b.time[it] - a.time[it] }
    /** Time [b] loses in each of [SEGMENTS] equal stretches of track. */
    val segments: List<Double> = (0 until SEGMENTS).map { i -> delta[(i + 1) * steps / SEGMENTS] - delta[i * steps / SEGMENTS] }
    companion object { const val SEGMENTS = 25; const val STEPS = 250 }
}

/** Each driver's distance is integrated from speed, then pinned to the sector lines, which both cars cross at the same place. */
internal fun duelTraces(a: DuelEntry, samplesA: List<DuelSample>, b: DuelEntry, samplesB: List<DuelSample>): Triple<DuelTrace, DuelTrace, Double> {
    val rawA = LapDistance(a, samplesA); val rawB = LapDistance(b, samplesB)
    val lines = if (a.sectors.size == 3 && b.sectors.size == 3) (0..1).map { (rawA.lines[it] + rawB.lines[it]) / 2 } else emptyList()
    return Triple(rawA.resample(lines), rawB.resample(lines), (rawA.metres + rawB.metres) / 2)
}

private class LapDistance(val entry: DuelEntry, samples: List<DuelSample>) {
    val rows = samples.filter { it.time >= 0 && it.time <= entry.seconds }.sortedBy { it.time }.distinctBy { it.time }.also {
        require(it.size >= 60) { "Car data was not published for ${entry.code}'s lap" }
    }.let { r -> // hold the first and last reading to the timing line
        (if (r.first().time > 0) listOf(r.first().copy(time = 0.0)) else emptyList()) + r + (if (r.last().time < entry.seconds) listOf(r.last().copy(time = entry.seconds)) else emptyList())
    }
    val times = DoubleArray(rows.size) { rows[it].time }
    val run = DoubleArray(rows.size).also { d -> for (i in 1 until d.size) d[i] = d[i - 1] + (rows[i].speed + rows[i - 1].speed) / 7.2 * (rows[i].time - rows[i - 1].time) }
    val metres = run.last().also { require(it > 0) { "Car data was not published for ${entry.code}'s lap" } }
    /** Sector lines as fractions of this car's own distance. */
    val lines: List<Double> = entry.sectors.take(2).runningReduce { x, y -> x + y }.map { interpolate(times, run, it) / metres }

    fun resample(common: List<Double>): DuelTrace {
        val own = (listOf(0.0) + (if (common.isEmpty()) emptyList() else lines) + 1.0).toDoubleArray()
        val shared = (listOf(0.0) + common + 1.0).toDoubleArray()
        val fraction = DoubleArray(run.size) { interpolate(own, shared, run[it] / metres) }
        fun at(values: (DuelSample) -> Double) = DoubleArray(rows.size) { values(rows[it]) }.let { ys -> DoubleArray(LapDuel.STEPS + 1) { interpolate(fraction, ys, it.toDouble() / LapDuel.STEPS) } }
        return DuelTrace(entry, at { it.time }, at { it.speed }, at { it.throttle }, at { it.brake }, at { it.gear.toDouble() }.let { g -> IntArray(g.size) { Math.round(g[it]).toInt() } })
    }
}

/** Best lap per driver, quickest first. */
internal suspend fun loadDuelEntries(session: Int, fetch: suspend (String) -> JSONArray): List<DuelEntry> = coroutineScope {
    val driverCall = async { fetch("drivers?session_key=$session").rows().associateBy { it.getInt("driver_number") } }
    val laps = fetch("laps?session_key=$session").rows()
    val drivers = driverCall.await()
    laps.filter { it.isTimedLap() }.groupBy { it.getInt("driver_number") }.mapNotNull { (number, rows) ->
        val best = rows.minBy { it.getDouble("lap_duration") }
        val driver = drivers[number] ?: return@mapNotNull null
        DuelEntry(number, driver.optString("name_acronym"), driverDisplayName(driver.optString("full_name")), driver.optString("team_name"), best.getInt("lap_number"),
            best.getDouble("lap_duration"), (1..3).mapNotNull { best.decimalOrNull("duration_sector_$it") }, best.timeOrNull("date_start")!!)
    }.sortedBy { it.seconds }
}

internal suspend fun loadLapDuel(session: Int, a: DuelEntry, b: DuelEntry, fetch: suspend (String) -> JSONArray): LapDuel = coroutineScope {
    fun path(kind: String, e: DuelEntry) = "$kind?session_key=$session&driver_number=${e.number}&${openF1Window(e.start, e.seconds)}"
    suspend fun samples(e: DuelEntry) = fetch(path("car_data", e)).rows().mapNotNull { row ->
        DuelSample(secondsBetween(e.start, row.timeOrNull("date") ?: return@mapNotNull null), row.decimalOrNull("speed") ?: return@mapNotNull null,
            (row.decimalOrNull("throttle") ?: 0.0).coerceIn(0.0, 100.0), row.decimalOrNull("brake") ?: 0.0, row.optInt("n_gear"))
    }
    val callA = async { samples(a) }
    val callB = async { samples(b) }
    val positions = async { fetch(path("location", a)).rows() }
    val (traceA, traceB, metres) = duelTraces(a, callA.await(), b, callB.await())
    val fractions = DoubleArray(LapDuel.STEPS + 1) { it.toDouble() / LapDuel.STEPS }
    val points = positions.await().mapNotNull { row ->
        row.timeOrNull("date")?.let { Triple(interpolate(traceA.time, fractions, secondsBetween(a.start, it)), row.optDouble("x", 0.0), row.optDouble("y", 0.0)) }
    }
    // The map is a bonus; the comparison stands without it.
    LapDuel(traceA, traceB, metres, runCatching { trackPath(points) }.getOrNull())
}
