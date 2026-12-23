package com.sana.racedash.data

import com.sana.racedash.Race

/** [value] is the headline figure; [detail] says where it happened or what it counts. */
data class SeasonAward(val title: String, val name: String, val team: String, val value: String, val detail: String)

data class TeamStopSamples(val team: String, val seconds: List<Double>)
data class RoundAwardStats(val telemetry: TelemetryData, val pitCrews: List<TeamStopSamples>)

/**
 * Where a driver actually lined up: the official starting grid when the backend
 * supplied it (it reflects penalties), otherwise their qualifying position.
 * Null for anyone who didn't finish the race — a DNF/DNS says nothing about racecraft.
 */
internal fun startingPosition(raceResult: RaceResult, round: RoundResults): Int? {
    if (!raceResult.isClassifiedFinish) return null
    if (raceResult.grid > 0) return raceResult.grid
    return round.qualiResults.firstOrNull { it.driverCode == raceResult.driverCode }
        ?.position?.takeIf { it > 0 }
}

/** Typical gaps: "+1.234", "+12.345 s". Lapped cars and the leader's absolute time do not parse. */
private fun gapSeconds(time: String): Double? = time.trim().removePrefix("+").removeSuffix("s").trim().toDoubleOrNull()

/** The largest single-race climb from the grid, also shown on the season-complete Home. */
fun bestClimb(resultsByRound: Map<Int, RoundResults>, races: List<Race>): SeasonAward? =
    resultsByRound.flatMap { (round, results) ->
        results.raceResults.mapNotNull { row -> startingPosition(row, results)?.let { Triple(round, row, it - row.position) } }
    }.filter { it.third > 0 }.maxByOrNull { it.third }?.let { (round, row, gained) ->
        SeasonAward("Biggest climb", row.driverName, row.team, "+$gained", "P${row.position + gained} to P${row.position} · ${raceLabel(races, round)}")
    }

private fun raceLabel(races: List<Race>, round: Int) =
    races.firstOrNull { it.round == round }?.let { "${it.flagEmoji} ${it.shortName}" } ?: "Round $round"

fun computeSeasonAwards(resultsByRound: Map<Int, RoundResults>, races: List<Race>): List<SeasonAward> {
    val telemetry = resultsByRound.mapValues { (_, round) -> round.awardStats?.telemetry ?: round.telemetry }
    val roster = resultsByRound.toSortedMap().values.flatMap { it.raceResults }.associateBy { it.driverCode } - "UNK"
    fun label(round: Int) = raceLabel(races, round)

    val closest = resultsByRound.mapNotNull { (round, results) ->
        val winner = results.raceResults.firstOrNull { it.position == 1 } ?: return@mapNotNull null
        val second = results.raceResults.firstOrNull { it.position == 2 } ?: return@mapNotNull null
        gapSeconds(second.time)?.let { Triple(round, winner to second, it) }
    }.minByOrNull { it.third }?.let { (round, pair, gap) ->
        SeasonAward("Closest finish", pair.first.driverName, pair.first.team, "%.3fs".fmt(gap), "Ahead of ${pair.second.driverName} · ${label(round)}")
    }

    val weekend = resultsByRound.mapNotNull { (round, results) ->
        (results.raceResults.map { it to racePoints(it) } + results.sprintResults.map { it to sprintPoints(it) })
            .groupBy { it.first.driverCode }.maxByOrNull { (_, rows) -> rows.sumOf { it.second } }
            ?.value?.let { rows -> Triple(round, rows.first().first, rows.sumOf { it.second }) }
    }.filter { it.third > 0 }.maxByOrNull { it.third }?.let { (round, row, points) ->
        SeasonAward("Best weekend", row.driverName, row.team, "${recapNumber(points)} pts", label(round))
    }

    val busiest = telemetry.mapNotNull { (round, data) -> data.overtakes?.takeIf { it.totalOvertakes > 0 }?.let { round to it } }
        .maxByOrNull { it.second.totalOvertakes }?.let { (round, changes) ->
            val top = changes.topOvertakers.firstOrNull()
            SeasonAward("Busiest race", label(round), top?.team.orEmpty(), changes.totalOvertakes.toString(),
                "Recorded position changes" + top?.let { " · ${it.driverName} made ${it.count}" }.orEmpty())
        }

    val speed = telemetry.flatMap { (round, data) ->
        data.fastestLaps.map { Triple(round, it.driverCode, it.speedTrap) } + data.topSpeeds.map { Triple(round, it.driverCode, it.speedTrap) }
    }.filter { it.third > 0 && it.second in roster }.maxByOrNull { it.third }?.let { (round, code, kmh) ->
        val driver = roster.getValue(code)
        SeasonAward("Speed king", driver.driverName, driver.team, "$kmh km/h", "Through the speed trap · ${label(round)}")
    }

    fun total(title: String, values: List<Pair<String, Int>>, detail: String): SeasonAward? =
        values.filter { it.first in roster }.groupingBy { it.first }.fold(0) { sum, row -> sum + row.second }
            .filterValues { it > 0 }.maxByOrNull { it.value }?.let { (code, count) ->
                val driver = roster.getValue(code)
                SeasonAward(title, driver.driverName, driver.team, "%,d".fmt(count), detail)
            }

    val crew = resultsByRound.values.flatMap { round ->
        round.awardStats?.pitCrews ?: round.telemetry.pitStops.map { TeamStopSamples(it.team, listOf(it.stopDuration)) }
    }.groupBy({ it.team }, { it.seconds }).mapNotNull { (team, samples) ->
        val stops = samples.flatten().filter { it.isFinite() && it > 0 }.sorted()
        if (team.isBlank() || team == "Unknown" || stops.size < 3) null
        else Triple(team, (stops[stops.size / 2] + stops[(stops.size - 1) / 2]) / 2, stops.size)
    }.minByOrNull { it.second }?.let { (team, seconds, stops) ->
        SeasonAward("Fastest pit crew", team, team, "%.2fs".fmt(seconds), "Median of $stops timed stops")
    }

    return listOfNotNull(
        closest, weekend, bestClimb(resultsByRound, races),
        total("Most laps led", telemetry.values.flatMap { it.lapsLed }.map { it.driverCode to it.laps }, "Laps in front, all season"),
        total("Most places gained", telemetry.values.flatMap { it.overtakes?.breakdown.orEmpty() }.map { it.driverCode to it.gained },
            "Recorded gains on track, in the pits and at restarts"),
        busiest, speed, crew,
        total("Most laps driven", resultsByRound.values.flatMap { data ->
            (data.raceResults + data.sprintResults).mapNotNull { row -> row.laps?.let { row.driverCode to it } } +
                data.practiceResults.values.flatten().map { it.driverCode to it.laps }
        }, "Practice, sprints and Grands Prix")
    )
}
