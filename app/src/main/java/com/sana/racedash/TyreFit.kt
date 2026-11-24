package com.sana.racedash

import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.StintData
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Fuel- and compound-adjusted tyre pace model, after the recovered P1T `_TyreFit` structure (REA 2 / phase2-analytics-and-archive.md):
 *
 *   lapTime = car[driver] + compound[c] + fuel · (raceLap − raceLapCenter) + wear[c] · (tyreAge − tyreAgeCenter)
 *
 * Recovered upstream (VERIFIED_STATIC): the additive terms, centred race-lap / tyre-age inputs, squared-residual accumulation
 * and an absolute-residual filter with cutoff `max(1.0, 2.5 · fitScale)`.
 * RaceDash choices where the evidence is silent (documented, not claimed as upstream):
 *  - fitScale = residual standard deviation sqrt(SSE / (n − p));
 *  - filter once, then refit; ordinary least squares via normal equations (Gauss-Jordan, pivot tolerance → null on rank deficiency);
 *  - samples = racing laps of [racingLaps] (lap 1, pit laps and the lap after them dropped) on dry compounds only;
 *  - compounds with < [MIN_COMPOUND_SAMPLES] samples and drivers with < [MIN_DRIVER_SAMPLES] are dropped before fitting;
 *  - fit needs ≥ [MIN_FIT_SAMPLES] samples, otherwise null (never an invented estimate).
 */
internal const val MIN_FIT_SAMPLES = 30
internal const val MIN_COMPOUND_SAMPLES = 10
internal const val MIN_DRIVER_SAMPLES = 5
private const val PIVOT_TOLERANCE = 1e-9

data class CompoundFit(val compound: String, val samples: Int, val offset: Double, val wearPerLap: Double, val wearError: Double)
data class TyreFit(
    val reference: String, val fuelPerLap: Double, val fuelError: Double, val compounds: List<CompoundFit>,
    val samples: Int, val dropped: Int, val drivers: Int, val scale: Double,
    /** Mean tyre age of the samples: [CompoundFit.offset] is the pace gap to [reference] evaluated at this age (inputs are centred). */
    val tyreAgeCenter: Double
)

/** Dry slick compounds only; INTERMEDIATE / WET / UNKNOWN never enter the dry-pace fit. */
internal fun normalizeCompound(raw: String?): String? = raw?.trim()?.uppercase()?.takeIf { it in setOf("SOFT", "MEDIUM", "HARD") }

private class Sample(val driver: String, val compound: String, val lap: Int, val age: Int, val seconds: Double)

private class Solution(val beta: DoubleArray, val inverseDiagonal: DoubleArray, val sse: Double, val residuals: DoubleArray)

private fun solve(rows: List<DoubleArray>, y: DoubleArray): Solution? {
    val n = rows.size
    val p = rows.first().size
    val a = Array(p) { DoubleArray(2 * p) }
    val b = DoubleArray(p)
    for (r in 0 until n) for (i in 0 until p) {
        b[i] += rows[r][i] * y[r]
        for (j in 0 until p) a[i][j] += rows[r][i] * rows[r][j]
    }
    val scale = (0 until p).maxOf { abs(a[it][it]) }.takeIf { it > 0 } ?: return null
    for (i in 0 until p) a[i][p + i] = 1.0
    for (col in 0 until p) {
        val pivot = (col until p).maxByOrNull { abs(a[it][col]) }!!
        if (abs(a[pivot][col]) < PIVOT_TOLERANCE * scale) return null
        val swap = a[col]; a[col] = a[pivot]; a[pivot] = swap
        val d = a[col][col]
        for (j in 0 until 2 * p) a[col][j] /= d
        for (r in 0 until p) if (r != col) {
            val f = a[r][col]
            if (f != 0.0) for (j in 0 until 2 * p) a[r][j] -= f * a[col][j]
        }
    }
    val beta = DoubleArray(p) { i -> (0 until p).sumOf { j -> a[i][p + j] * b[j] } }
    val residuals = DoubleArray(n) { r -> y[r] - (0 until p).sumOf { rows[r][it] * beta[it] } }
    return Solution(beta, DoubleArray(p) { a[it][p + it] }, residuals.sumOf { it * it }, residuals)
}

private fun fitOnce(samples: List<Sample>): Triple<Solution, List<String>, Pair<List<String>, String>>? {
    val drivers = samples.map { it.driver }.distinct().sorted()
    val counts = samples.groupingBy { it.compound }.eachCount()
    val compounds = counts.keys.sorted()
    val reference = compounds.maxByOrNull { counts.getValue(it) } ?: return null
    val others = compounds.filter { it != reference }
    val lapCenter = samples.map { it.lap }.average()
    val ageCenter = samples.map { it.age }.average()
    // columns: driver dummies | compound offsets (non-reference) | fuel | wear per compound
    val p = drivers.size + others.size + 1 + compounds.size
    val rows = samples.map { s ->
        DoubleArray(p).also { row ->
            row[drivers.indexOf(s.driver)] = 1.0
            others.indexOf(s.compound).takeIf { it >= 0 }?.let { row[drivers.size + it] = 1.0 }
            row[drivers.size + others.size] = s.lap - lapCenter
            row[drivers.size + others.size + 1 + compounds.indexOf(s.compound)] = s.age - ageCenter
        }
    }
    if (samples.size <= p) return null
    val solution = solve(rows, DoubleArray(samples.size) { samples[it].seconds }) ?: return null
    return Triple(solution, drivers, compounds to reference)
}

/** Null whenever the data cannot identify the model; callers show "not enough clean laps", never a number. */
fun fitTyreModel(stints: List<StintData>, lapTimes: List<DriverLapTimes>, pitStops: List<PitStopData> = emptyList()): TyreFit? {
    val cutoff = fieldCutoff(lapTimes) ?: return null
    val lapsByDriver = lapTimes.associateBy { it.driverCode }
    val pitLapsByDriver = lapTimes.associate { it.driverCode to pitLapsFor(it.driverCode, stints, pitStops) }
    var samples = stints.flatMap { st ->
        val compound = normalizeCompound(st.compound) ?: return@flatMap emptyList()
        val laps = lapsByDriver[st.driverCode]?.laps ?: return@flatMap emptyList()
        racingLaps(laps, pitLapsByDriver[st.driverCode].orEmpty(), cutoff)
            .filter { it.first in st.lapStart..st.lapEnd }
            .map { (lap, seconds) -> Sample(st.driverCode, compound, lap, st.tyreAge + (lap - st.lapStart), seconds) }
    }
    // Drop thin compounds and drivers (they add parameters but no information); repeat once since each filter can affect the other.
    repeat(2) {
        val byCompound = samples.groupingBy { it.compound }.eachCount()
        samples = samples.filter { byCompound.getValue(it.compound) >= MIN_COMPOUND_SAMPLES }
        val byDriver = samples.groupingBy { it.driver }.eachCount()
        samples = samples.filter { byDriver.getValue(it.driver) >= MIN_DRIVER_SAMPLES }
    }
    if (samples.size < MIN_FIT_SAMPLES) return null
    var (solution, drivers, compoundInfo) = fitOnce(samples) ?: return null
    val total = samples.size
    var kept = samples
    val p = solution.beta.size
    val fitScale = sqrt(solution.sse / max(1, kept.size - p))
    val limit = max(1.0, 2.5 * fitScale)
    val inliers = kept.filterIndexed { i, _ -> abs(solution.residuals[i]) <= limit }
    if (inliers.size < kept.size) {
        if (inliers.size < MIN_FIT_SAMPLES) return null
        val refit = fitOnce(inliers) ?: return null
        solution = refit.first; drivers = refit.second; compoundInfo = refit.third; kept = inliers
    }
    val (compounds, reference) = compoundInfo
    val others = compounds.filter { it != reference }
    val dof = max(1, kept.size - solution.beta.size)
    val sigma2 = solution.sse / dof
    val fuelIndex = drivers.size + others.size
    val perCompound = compounds.map { c ->
        val wearIndex = fuelIndex + 1 + compounds.indexOf(c)
        CompoundFit(c, kept.count { it.compound == c },
            others.indexOf(c).takeIf { it >= 0 }?.let { solution.beta[drivers.size + it] } ?: 0.0,
            solution.beta[wearIndex], sqrt(sigma2 * solution.inverseDiagonal[wearIndex]))
    }
    return TyreFit(reference, solution.beta[fuelIndex], sqrt(sigma2 * solution.inverseDiagonal[fuelIndex]), perCompound,
        kept.size, total - kept.size, drivers.size, sqrt(sigma2), kept.map { it.age }.average())
}
