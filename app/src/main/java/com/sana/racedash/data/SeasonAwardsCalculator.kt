package com.sana.racedash.data

import com.sana.racedash.Race

data class SeasonAward(
    val title: String,
    val driverName: String,
    val team: String,
    val raceName: String,
    val flagEmoji: String,
    val statLine: String
)

data class TeamStopSamples(val team: String, val seconds: List<Double>)
data class RoundAwardStats(val telemetry: TelemetryData, val pitCrews: List<TeamStopSamples>)

data class SeasonAwardsData(
    val closestFinish: SeasonAward?,
    val bestSingleWeekend: SeasonAward?,
    val bestSingleRaceClimb: SeasonAward?,
    val biggestPointsSwing: SeasonAward?,
    val mostOvertakes: SeasonAward?,
    val speedKing: SeasonAward?,
    val mostRecordedOvertakes: SeasonAward? = null,
    val fastestPitCrew: SeasonAward? = null,
    val mostLapsLed: SeasonAward? = null,
    val mostLapsDriven: SeasonAward? = null
)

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

private fun parseGapSeconds(time: String): Double? {
    // Typical gap formats: "+1.234", "+1.234s", "+12.345 s". Not parseable: "DNF", "+1 Lap", "1:23:45.678" (leader's absolute time)
    val cleaned = time.trim().removePrefix("+").removeSuffix("s").trim()
    return cleaned.toDoubleOrNull()
}

fun computeSeasonAwards(
    resultsByRound: Map<Int, RoundResults>,
    races: List<Race>
): SeasonAwardsData {
    val raceByRound = races.associateBy { it.round }

    // 1. Closest Finish — smallest parseable gap between P1 and P2
    var closestFinish: SeasonAward? = null
    var smallestGap = Double.MAX_VALUE
    resultsByRound.forEach { (round, results) ->
        val p1 = results.raceResults.firstOrNull { it.position == 1 }
        val p2 = results.raceResults.firstOrNull { it.position == 2 }
        if (p1 != null && p2 != null) {
            val gap = parseGapSeconds(p2.time)
            if (gap != null && gap < smallestGap) {
                smallestGap = gap
                val race = raceByRound[round]
                closestFinish = SeasonAward(
                    title = "Closest Finish",
                    driverName = "${p1.driverName} beat ${p2.driverName}",
                    team = p1.team,
                    raceName = race?.shortName ?: "Round $round",
                    flagEmoji = race?.flagEmoji ?: "🏁",
                    statLine = "Won by just ${gap}s"
                )
            }
        }
    }

    // 2. Best Single Weekend — highest total points (race + sprint if present) earned by one driver in one round
    var bestSingleWeekend: SeasonAward? = null
    var highestPoints = -1
    resultsByRound.forEach { (round, results) ->
        val pointsByDriver = mutableMapOf<String, Int>()
        val nameByDriver = mutableMapOf<String, String>()
        val teamByDriver = mutableMapOf<String, String>()
        val fastestLap = (results.awardStats?.telemetry ?: results.telemetry).fastestLaps.firstOrNull()?.driverCode ?: ""

        results.raceResults.forEach { r ->
            val (pts, _) = computeDisplayPoints(r, fastestLap, null)
            pointsByDriver[r.driverCode] = (pointsByDriver[r.driverCode] ?: 0) + pts
            nameByDriver[r.driverCode] = r.driverName
            teamByDriver[r.driverCode] = r.team
        }
        results.sprintResults.forEach { r ->
            val sprintPts = computeSprintDisplayPoints(r)
            pointsByDriver[r.driverCode] = (pointsByDriver[r.driverCode] ?: 0) + sprintPts
            nameByDriver[r.driverCode] = r.driverName
            teamByDriver[r.driverCode] = r.team
        }

        val topEntry = pointsByDriver.maxByOrNull { it.value }
        if (topEntry != null && topEntry.value > highestPoints) {
            highestPoints = topEntry.value
            val race = raceByRound[round]
            bestSingleWeekend = SeasonAward(
                title = "Best Single Weekend",
                driverName = nameByDriver[topEntry.key] ?: "",
                team = teamByDriver[topEntry.key] ?: "",
                raceName = race?.shortName ?: "Round $round",
                flagEmoji = race?.flagEmoji ?: "🏁",
                statLine = "${topEntry.value} points in one weekend"
            )
        }
    }

    // 3. Best Single-Race Climb — largest single-round (qualifying position - race position)
    var bestClimb: SeasonAward? = null
    var largestClimb = 0
    resultsByRound.forEach { (round, results) ->
        results.raceResults.forEach { raceResult ->
            val startPosition = startingPosition(raceResult, results) ?: return@forEach
            val gained = startPosition - raceResult.position
            if (gained > largestClimb) {
                largestClimb = gained
                val race = raceByRound[round]
                bestClimb = SeasonAward(
                    title = "Best Single-Race Climb",
                    driverName = raceResult.driverName,
                    team = raceResult.team,
                    raceName = race?.shortName ?: "Round $round",
                    flagEmoji = race?.flagEmoji ?: "🏁",
                    statLine = "Gained $gained positions (P$startPosition → P${raceResult.position})"
                )
            }
        }
    }

    // 4. Biggest Points Swing — largest single-round points gained by one driver
    var biggestPointsSwing: SeasonAward? = null
    var largestSwing = 0.0
    resultsByRound.forEach { (round, results) ->
        results.championshipSwing?.drivers?.forEach { entry ->
            if (entry.pointsGained > largestSwing) {
                largestSwing = entry.pointsGained
                val race = raceByRound[round]
                biggestPointsSwing = SeasonAward(
                    title = "Biggest Points Swing",
                    driverName = entry.driverName,
                    team = entry.team,
                    raceName = race?.shortName ?: "Round $round",
                    flagEmoji = race?.flagEmoji ?: "🏁",
                    statLine = "+${"%.0f".format(entry.pointsGained)} points in one race"
                )
            }
        }
    }

    // 5. Most Overtakes — race with the highest total overtake count
    var mostOvertakes: SeasonAward? = null
    var highestOvertakeCount = 0
    resultsByRound.forEach { (round, results) ->
        val overtakes = (results.awardStats?.telemetry ?: results.telemetry).overtakes
        if (overtakes != null && overtakes.totalOvertakes > highestOvertakeCount) {
            highestOvertakeCount = overtakes.totalOvertakes
            val topOvertaker = overtakes.topOvertakers.firstOrNull()
            val race = raceByRound[round]
            mostOvertakes = SeasonAward(
                title = "Most Overtakes",
                driverName = topOvertaker?.driverName ?: "Multiple drivers",
                team = topOvertaker?.team ?: "",
                raceName = race?.shortName ?: "Round $round",
                flagEmoji = race?.flagEmoji ?: "🏁",
                statLine = "${overtakes.totalOvertakes} total overtakes" +
                    if (topOvertaker != null) " · ${topOvertaker.driverName} led with ${topOvertaker.count}" else ""
            )
        }
    }

    // 6. Speed King — fastest speed trap reading of the season, across all rounds
    var speedKing: SeasonAward? = null
    var topSpeed = 0
    resultsByRound.forEach { (round, results) ->
        (results.awardStats?.telemetry ?: results.telemetry).fastestLaps.forEach { lap ->
            if (lap.speedTrap > topSpeed) {
                topSpeed = lap.speedTrap
                val race = raceByRound[round]
                speedKing = SeasonAward(
                    title = "Speed King",
                    driverName = lap.driverName,
                    team = lap.team,
                    raceName = race?.shortName ?: "Round $round",
                    flagEmoji = race?.flagEmoji ?: "🏁",
                    statLine = "${lap.speedTrap} km/h at the speed trap"
                )
            }
        }
    }

    val roster = resultsByRound.values.flatMap { it.raceResults }.associateBy { it.driverCode }
    fun driverAward(title: String, values: List<Pair<String, Int>>, suffix: String): SeasonAward? {
        val leader = values.filter { it.first in roster && it.first != "UNK" }.groupingBy { it.first }
            .fold(0) { count, row -> count + row.second }.maxByOrNull { it.value } ?: return null
        val driver = roster.getValue(leader.key)
        return SeasonAward(title, driver.driverName, driver.team, "", "", "${leader.value} $suffix")
    }
    val analytics = resultsByRound.values.map { it.awardStats?.telemetry ?: it.telemetry }
    val overtakes = driverAward("Most recorded overtakes",
        analytics.flatMap { it.overtakes?.breakdown.orEmpty() }.map { it.driverCode to it.gained },
        "position gains · data may be incomplete")
    val lapsLed = driverAward("Most laps led", analytics.flatMap { it.lapsLed }.map { it.driverCode to it.laps },
        "laps led in the published timing data")
    val lapsDriven = driverAward("Most laps driven", resultsByRound.values.flatMap { data ->
        (data.raceResults + data.sprintResults).mapNotNull { row -> row.laps?.let { row.driverCode to it } } +
            data.practiceResults.values.flatten().map { it.driverCode to it.laps }
    }, "laps in published practice, sprint and Grand Prix results")
    val crewMedians = resultsByRound.values.flatMap { data ->
        data.awardStats?.pitCrews ?: data.telemetry.pitStops.groupBy { it.team }.map { (team, stops) ->
            TeamStopSamples(team, stops.map { it.stopDuration }.filter { it > 0 })
        }
    }.groupBy { it.team }.mapNotNull { (team, rows) ->
        val stops = rows.flatMap { it.seconds }.filter { it.isFinite() && it > 0 }.sorted()
        if (team.isBlank() || team == "Unknown" || stops.size < 3) null
        else Triple(team, (stops[stops.size / 2] + stops[(stops.size - 1) / 2]) / 2, stops.size)
    }
    val fastestCrew = crewMedians.minByOrNull { it.second }?.let { (team, seconds, size) ->
        SeasonAward("Fastest pit crew", team, "", "", "",
            String.format(java.util.Locale.ROOT, "%.2fs median over %d measured stationary stops", seconds, size))
    }

    return SeasonAwardsData(
        closestFinish, bestSingleWeekend, bestClimb,
        biggestPointsSwing, mostOvertakes, speedKing, overtakes, fastestCrew, lapsLed, lapsDriven
    )
}
