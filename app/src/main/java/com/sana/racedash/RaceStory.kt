package com.sana.racedash

import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.StintData
import kotlin.math.abs

/**
 * Race Story pace analysis. Reproduces the recovered P1T `RaceStory` pace rules (REA 2 / phase2-analytics-and-archive.md):
 *  - lap 1 is never a racing lap; every pit lap is excluded and so is the lap after it;
 *  - a further story-level exclusion set is merged in (provenance unresolved upstream — RaceDash uses non-final stint
 *    boundary laps plus laps slower than [SLOW_LAP_FACTOR] × field median, the same cutoff the lap-pace chart uses);
 *  - stint pace = arithmetic mean of the stint's racing laps, null when it has none;
 *  - rolling pace = mean of a trailing window of at most [ROLLING_WINDOW] racing-lap *observations* (it may span more
 *    than five numbered laps when observations are missing). The upstream "pit check inside the window" is not
 *    recoverable; pit laps are simply never observations here, so a window cannot contain one.
 * Nothing is inferred beyond lap times, stints, pit stops and classification.
 */
const val ROLLING_WINDOW = 5
const val SLOW_LAP_FACTOR = 1.07
internal const val MIN_STORY_LAPS = 5
internal const val MIN_STINT_LAPS = 3

data class StintPace(val stintNumber: Int, val compound: String, val lapStart: Int, val lapEnd: Int, val cleanLaps: Int, val mean: Double?)
data class RollingPoint(val lap: Int, val pace: Double)
data class PaceChange(val fromStint: Int, val toStint: Int, val delta: Double)
data class DriverStory(
    val driverCode: String, val team: String, val finishPosition: Int?, val stints: List<StintPace>,
    val rolling: List<RollingPoint>, val cleanLaps: Int, val meanPace: Double?, val bestClean: Double?, val biggestChange: PaceChange?,
    val resultStatus: String? = null
)
data class RaceStory(val drivers: List<DriverStory>, val cutoff: Double)

internal fun median(values: List<Double>): Double =
    values.sorted().let { if (it.isEmpty()) 0.0 else if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/** Pit laps plus the lap that follows each one. */
internal fun excludedAroundPits(pitLaps: Set<Int>): Set<Int> = pitLaps + pitLaps.map { it + 1 }

/** `laps` index 0 = lap 1; 0.0 means "no time". Returns (lap, seconds) racing laps in lap order. */
internal fun racingLaps(laps: List<Double>, pitLaps: Set<Int>, cutoff: Double): List<Pair<Int, Double>> {
    val excluded = excludedAroundPits(pitLaps)
    return laps.withIndex().mapNotNull { (index, seconds) ->
        val lap = index + 1
        if (lap <= 1 || lap in excluded || !seconds.isFinite() || seconds <= 0.0 || seconds > cutoff) null else lap to seconds
    }
}

internal fun rollingPace(observations: List<Pair<Int, Double>>, window: Int = ROLLING_WINDOW): List<RollingPoint> {
    val sorted = observations.sortedBy { it.first }
    return sorted.indices.map { i ->
        val slice = sorted.subList(maxOf(0, i - window + 1), i + 1)
        RollingPoint(sorted[i].first, slice.sumOf { it.second } / slice.size)
    }
}

internal fun fieldCutoff(lapTimes: List<DriverLapTimes>): Double? =
    lapTimes.flatMap { it.laps.drop(1).filter { v -> v.isFinite() && v > 0 } }.takeIf { it.isNotEmpty() }?.let { median(it) * SLOW_LAP_FACTOR }

internal fun pitLapsFor(code: String, stints: List<StintData>, pitStops: List<PitStopData>): Set<Int> {
    val ordered = stints.filter { it.driverCode == code }.sortedBy { it.lapStart }
    return (pitStops.filter { it.driverCode == code && it.lap > 0 }.map { it.lap } + ordered.dropLast(1).map { it.lapEnd }).toSet()
}

/** Null when no driver has at least [MIN_STORY_LAPS] racing laps — a story needs a real sample. */
fun buildRaceStory(lapTimes: List<DriverLapTimes>, stints: List<StintData>, pitStops: List<PitStopData>, results: List<RaceResult>): RaceStory? {
    val cutoff = fieldCutoff(lapTimes) ?: return null
    val byDriver = results.associateBy { it.driverCode }
    val drivers = lapTimes.mapNotNull { driver ->
        val observations = racingLaps(driver.laps, pitLapsFor(driver.driverCode, stints, pitStops), cutoff)
        if (observations.isEmpty()) return@mapNotNull null
        val stintPaces = stints.filter { it.driverCode == driver.driverCode }.sortedBy { it.lapStart }.map { st ->
            val inStint = observations.filter { it.first in st.lapStart..st.lapEnd }
            StintPace(st.stintNumber, st.compound.uppercase(), st.lapStart, st.lapEnd, inStint.size,
                inStint.takeIf { it.isNotEmpty() }?.let { rows -> rows.sumOf { it.second } / rows.size })
        }
        val change = stintPaces.zipWithNext().mapNotNull { (a, b) ->
            if (a.mean != null && b.mean != null && a.cleanLaps >= MIN_STINT_LAPS && b.cleanLaps >= MIN_STINT_LAPS)
                PaceChange(a.stintNumber, b.stintNumber, b.mean - a.mean) else null
        }.maxByOrNull { abs(it.delta) }
        val result = byDriver[driver.driverCode]
        val position = result?.position?.takeIf { it > 0 && result.isClassifiedFinish }
        DriverStory(driver.driverCode, driver.team, position, stintPaces, rollingPace(observations), observations.size,
            observations.sumOf { it.second } / observations.size, observations.minOf { it.second }, change,
            result?.takeUnless { it.isClassifiedFinish }?.status)
    }
    if (drivers.none { it.cleanLaps >= MIN_STORY_LAPS }) return null
    return RaceStory(drivers.sortedWith(compareBy<DriverStory> { it.finishPosition ?: Int.MAX_VALUE }.thenBy { it.driverCode }), cutoff)
}
