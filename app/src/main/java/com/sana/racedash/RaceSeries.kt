package com.sana.racedash

import com.sana.racedash.data.RaceResult

data class RaceSeriesPoint(val round: Int, val raceName: String, val value: Float?, val valueLabel: String) {
    val title: String get() = "R$round · $raceName"
    val description: String get() = "Round $round · $raceName · $valueLabel"
}

internal fun driverSeriesPoint(round: Int, raceName: String, result: RaceResult): RaceSeriesPoint {
    val position = result.position.takeIf { result.isClassifiedFinish && it > 0 }
    return RaceSeriesPoint(round, raceName, position?.toFloat(), position?.let { "P$it" } ?: result.status.ifBlank { "Not classified" })
}

internal fun teamSeriesPoint(round: Int, raceName: String, points: Double?): RaceSeriesPoint {
    val valid = points?.takeIf { it.isFinite() && it >= 0 }
    val label = valid?.let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }
    return RaceSeriesPoint(round, raceName, valid?.toFloat(), label?.let { "$it pts" } ?: "No result published")
}

/** Keep missing rounds as gaps rather than connecting unrelated results. */
internal fun orderedSeriesPoints(points: List<RaceSeriesPoint>, completedRounds: Map<Int, String>): List<RaceSeriesPoint> {
    val byRound = points.associateBy { it.round }
    val rounds = (byRound.keys + completedRounds.keys).filter { it > 0 }
    if (rounds.isEmpty()) return emptyList()
    return (rounds.min()..rounds.max()).map { round ->
        byRound[round] ?: RaceSeriesPoint(round, completedRounds[round] ?: "Round $round", null, "No result published")
    }
}
