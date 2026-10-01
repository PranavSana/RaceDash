package com.sana.racedash.data

import com.sana.racedash.DashboardStanding

data class SeasonRecapData(
    val leaderName: String,
    val leaderTeam: String,
    val leaderPoints: String,
    val leaderConstructorId: String,
    val pointsGapToSecond: Int,
    val mostWinsDriverName: String,
    val mostWinsCount: Int,
    val biggestMoverDriverName: String,
    val biggestMoverPositionsGained: Int,
    val completedRounds: Int,
    val totalRounds: Int
)

/** Grand Prix wins per driver code (sprints excluded, classified winners only). */
fun computeWinsByDriver(resultsByRound: Map<Int, RoundResults>): Map<String, Int> {
    val wins = mutableMapOf<String, Int>()
    resultsByRound.values.forEach { round ->
        round.raceResults.firstOrNull { it.position == 1 && it.isClassifiedFinish }?.let { winner ->
            wins[winner.driverCode] = (wins[winner.driverCode] ?: 0) + 1
        }
    }
    return wins
}

/** Grand Prix wins per constructor name. */
fun computeWinsByTeam(resultsByRound: Map<Int, RoundResults>): Map<String, Int> {
    val wins = mutableMapOf<String, Int>()
    resultsByRound.values.forEach { round ->
        round.raceResults.firstOrNull { it.position == 1 && it.isClassifiedFinish }?.let { winner ->
            wins[winner.team] = (wins[winner.team] ?: 0) + 1
        }
    }
    return wins
}

fun computeSeasonRecap(
    standings: List<DashboardStanding>,
    resultsByRound: Map<Int, RoundResults>,
    totalRounds: Int
): SeasonRecapData? {
    if (standings.isEmpty()) return null
    val sorted = standings.sortedBy { it.position }
    val leader = sorted.firstOrNull() ?: return null
    val second = sorted.getOrNull(1)
    val gap = if (second != null) (leader.points - second.points).toInt() else 0

    // Most wins: count P1 finishes across all completed rounds
    val winCounts = computeWinsByDriver(resultsByRound)
    val nameByCode = mutableMapOf<String, String>()
    resultsByRound.values.forEach { round ->
        round.raceResults.forEach { nameByCode[it.driverCode] = it.driverName }
    }
    val mostWinsEntry = winCounts.maxByOrNull { it.value }
    val mostWinsName = mostWinsEntry?.let { nameByCode[it.key] } ?: "—"
    val mostWinsCount = mostWinsEntry?.value ?: 0

    // Biggest mover: sum of (qualifying position - race position) per driver across all rounds
    val positionsGained = mutableMapOf<String, Int>()
    resultsByRound.values.forEach { round ->
        round.raceResults.forEach { raceResult ->
            val startPosition = startingPosition(raceResult, round) ?: return@forEach
            val gained = startPosition - raceResult.position
            positionsGained[raceResult.driverCode] = (positionsGained[raceResult.driverCode] ?: 0) + gained
        }
    }
    val biggestMoverEntry = positionsGained.maxByOrNull { it.value }
    val biggestMoverName = biggestMoverEntry?.let { nameByCode[it.key] } ?: "—"
    val biggestMoverGained = biggestMoverEntry?.value ?: 0

    val completedRounds = resultsByRound.values.count { it.raceResults.isNotEmpty() }

    return SeasonRecapData(
        leaderName = leader.firstName + " " + leader.lastName,
        leaderTeam = leader.constructorName,
        leaderPoints = leader.points.toInt().toString(),
        leaderConstructorId = leader.constructorId,
        pointsGapToSecond = gap,
        mostWinsDriverName = mostWinsName,
        mostWinsCount = mostWinsCount,
        biggestMoverDriverName = biggestMoverName,
        biggestMoverPositionsGained = biggestMoverGained,
        completedRounds = completedRounds,
        totalRounds = totalRounds
    )
}
