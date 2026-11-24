package com.sana.racedash

import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult

/**
 * Season Form: per-round published points (race + sprint) and qualifying pace gaps, per driver.
 *
 * Qualifying gap follows the recovered P1T `SeasonForm.build` (REA 2 / phase2-analytics-and-archive.md, VERIFIED_STATIC):
 * parse each candidate time and skip unparsable ones; driverBest = the driver's minimum usable time; roundBest = the minimum
 * across the round's usable times; gap = driverBest − roundBest, in seconds (no percentage); season value = mean of stored gaps.
 * Points are aggregated as supplied — there is no scoring-rule engine, so historic scoring is never assumed. Unknown values
 * stay null: a missing time is not zero, a missing points figure is not zero.
 * RaceDash choices: only main Qualifying counts for gaps (sprint qualifying is a separate session); the trend is the
 * least-squares slope of gap against round number and needs ≥ [MIN_TREND_SAMPLES] samples.
 */
internal const val MIN_TREND_SAMPLES = 4

data class FormInput(
    val round: Int, val name: String, val race: List<RaceResult>, val sprint: List<RaceResult>, val quali: List<QualiResult>,
    val sprintHeld: Boolean = sprint.isNotEmpty()
)

data class FormRound(val round: Int, val name: String, val sprintHeld: Boolean, val hasQualifyingTimes: Boolean)
data class FormPoint(val round: Int, val race: Double?, val sprint: Double?, val scored: Double?, val cumulative: Double, val qualiGap: Double?) {
    val availablePoints: Double? get() = race?.let { it + (sprint ?: 0.0) } ?: sprint
}
data class FormDriver(
    val code: String, val name: String, val team: String, val points: List<FormPoint>, val totalPoints: Double?, val unknownRounds: Int,
    val avgQualiGap: Double?, val qualiSamples: Int, val qualiTrend: Double?
)
data class SeasonForm(val rounds: List<FormRound>, val drivers: List<FormDriver>)

/** "1:29.123", "89.123" → seconds; anything else (including "—") → null. */
internal fun parseLapSeconds(raw: String?): Double? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val parts = text.split(':')
    val seconds = when (parts.size) {
        1 -> parts[0].toDoubleOrNull()
        2 -> parts[0].toIntOrNull()?.let { m -> parts[1].toDoubleOrNull()?.let { s -> m * 60 + s } }
        else -> null
    } ?: return null
    return seconds.takeIf { it.isFinite() && it > 0 }
}

/** driverCode → gap (s) to the round's best usable time; drivers without a usable time are absent. */
internal fun qualiGaps(quali: List<QualiResult>): Map<String, Double> {
    val bests = quali.filter { it.driverCode.isNotBlank() }.mapNotNull { q ->
        listOf(q.q1, q.q2, q.q3).mapNotNull(::parseLapSeconds).minOrNull()?.let { q.driverCode to it }
    }.toMap()
    val roundBest = bests.values.minOrNull() ?: return emptyMap()
    return bests.mapValues { it.value - roundBest }
}

private fun slope(points: List<Pair<Int, Double>>): Double? {
    if (points.size < MIN_TREND_SAMPLES) return null
    val mx = points.map { it.first.toDouble() }.average()
    val my = points.map { it.second }.average()
    val den = points.sumOf { (it.first - mx) * (it.first - mx) }
    return if (den == 0.0) null else points.sumOf { (it.first - mx) * (it.second - my) } / den
}

fun buildSeasonForm(inputs: List<FormInput>): SeasonForm {
    val rounds = inputs.filter { it.race.isNotEmpty() || it.sprint.isNotEmpty() || it.quali.isNotEmpty() }.sortedBy { it.round }
    val identities = LinkedHashMap<String, Pair<String, String>>()
    val gapsByRound = rounds.associate { it.round to qualiGaps(it.quali) }
    rounds.forEach { round ->
        round.quali.forEach { if (it.driverCode.isNotBlank()) identities[it.driverCode] = it.driverName to it.team }
        (round.sprint + round.race).forEach { if (it.driverCode.isNotBlank()) identities[it.driverCode] = it.driverName to it.team }
    }
    val drivers = identities.map { (code, who) ->
        var running = 0.0
        var hasPoints = false
        var unknown = 0
        val points = rounds.mapNotNull { r ->
            val race = r.race.firstOrNull { it.driverCode == code }
            val sprint = r.sprint.firstOrNull { it.driverCode == code }
            val gap = gapsByRound.getValue(r.round)[code]
            if (race == null && sprint == null && gap == null) return@mapNotNull null
            val racePoints = race?.publishedPoints
            val sprintPoints = sprint?.publishedPoints
            val scored = racePoints?.takeIf { !r.sprintHeld || sprintPoints != null }?.plus(sprintPoints ?: 0.0)
            val available = listOfNotNull(racePoints, sprintPoints)
            if (available.isNotEmpty()) {
                running += available.sum()
                hasPoints = true
            }
            if (scored == null && (race != null || sprint != null)) unknown++
            FormPoint(r.round, racePoints, sprintPoints, scored, running, gap)
        }
        val gaps = points.mapNotNull { p -> p.qualiGap?.let { p.round to it } }
        FormDriver(code, who.first, who.second, points, running.takeIf { hasPoints }, unknown,
            gaps.takeIf { it.isNotEmpty() }?.map { it.second }?.average(), gaps.size, slope(gaps))
    }.sortedWith(compareByDescending<FormDriver> { it.totalPoints }.thenBy { it.code })
    return SeasonForm(rounds.map { FormRound(it.round, it.name, it.sprintHeld, gapsByRound.getValue(it.round).isNotEmpty()) }, drivers)
}

/** Active-season inputs straight from the BFF round map; rounds are labelled by the calendar when known. */
internal fun formInputs(results: Map<Int, com.sana.racedash.data.RoundResults>, calendar: Map<Int, Race>): List<FormInput> =
    results.map { (round, r) ->
        val race = calendar[round]
        FormInput(round, race?.name ?: "Round $round", r.raceResults, r.sprintResults, r.qualiResults,
            race?.isSprintWeekend == true || r.sprintResults.isNotEmpty())
    }
