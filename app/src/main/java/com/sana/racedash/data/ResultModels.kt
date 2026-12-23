package com.sana.racedash.data

data class DriverStanding(
    val position: Int,
    val driverCode: String,
    val driverName: String,
    val team: String,
    val points: String,
    val wins: String,
    /** Championship position before this round; 0 if unknown. */
    val positionStart: Int = 0
) {
    /** Places gained (+) or lost (-) at the latest round. */
    val movement: Int get() = if (positionStart > 0 && position > 0) positionStart - position else 0
}

data class ConstructorStanding(
    val position: Int,
    val teamName: String,
    val nationality: String,
    val points: String,
    val wins: String,
    val positionStart: Int = 0
) {
    val movement: Int get() = if (positionStart > 0 && position > 0) positionStart - position else 0
}

data class RaceResult(
    val position: Int,
    val driverCode: String,
    val driverName: String,
    val team: String,
    val time: String,
    val points: String,
    val grid: Int,
    /** "Finished", "DNF", "DNS", "DSQ" or "NC" (running but not classified). */
    val status: String,
    /** Points awarded by the FIA as reported by OpenF1; null if the backend hasn't supplied them. */
    val officialPoints: Double? = null,
    val laps: Int? = null
) {
    val isClassifiedFinish: Boolean get() = status == "Finished"
    val started: Boolean get() = status != "DNS"
}
