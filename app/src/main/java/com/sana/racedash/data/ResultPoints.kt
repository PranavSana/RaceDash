package com.sana.racedash.data

private val GRAND_PRIX = listOf(25, 18, 15, 12, 10, 8, 6, 4, 2, 1)
private val SPRINT = listOf(8, 7, 6, 5, 4, 3, 2, 1)

private fun RaceResult.points(table: List<Int>): Double =
    officialPoints ?: if (isClassifiedFinish) (table.getOrNull(position - 1) ?: 0).toDouble() else 0.0

/** Official points when published (a shortened race can award halves), otherwise the standard table. */
fun racePoints(result: RaceResult): Double = result.points(GRAND_PRIX)
fun sprintPoints(result: RaceResult): Double = result.points(SPRINT)
