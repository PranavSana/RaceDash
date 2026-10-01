package com.sana.racedash.data

import com.sana.racedash.Race
import com.sana.racedash.data.RoundResults

data class RaceRecapData(
    val race: Race,
    val winnerName: String,
    val winnerTeam: String,
    val fastestLapDriver: String,
    val fastestLapTime: String,
    val fastestLapSpeed: Int,
    val biggestMoverName: String,
    val biggestMoverGain: Int,
    val totalOvertakes: Int,
    val incidentCount: Int,
    val wasWetRace: Boolean,
    val maxTrackTemp: Double
)

fun computeRaceRecap(race: Race, results: RoundResults): RaceRecapData? {
    val winner = results.raceResults.firstOrNull { it.position == 1 } ?: return null

    val fastestLap = results.telemetry.fastestLaps.firstOrNull()
    val fastestLapDriver = fastestLap?.driverName ?: "N/A"
    val fastestLapTime = fastestLap?.lapTime ?: "—"
    val fastestLapSpeed = fastestLap?.speedTrap ?: 0

    var biggestMoverName = ""
    var biggestMoverGain = 0
    results.raceResults.forEach { raceResult ->
        val startPosition = startingPosition(raceResult, results) ?: return@forEach
        val gained = startPosition - raceResult.position
        if (gained > biggestMoverGain) {
            biggestMoverGain = gained
            biggestMoverName = raceResult.driverName
        }
    }

    val totalOvertakes = results.telemetry.overtakes?.totalOvertakes ?: 0
    val incidentCount = results.telemetry.raceControl.size
    val wasWetRace = results.telemetry.weather?.wasWetRace ?: false
    val maxTrackTemp = results.telemetry.weather?.maxTrackTemp ?: 0.0

    return RaceRecapData(
        race = race,
        winnerName = winner.driverName,
        winnerTeam = winner.team,
        fastestLapDriver = fastestLapDriver,
        fastestLapTime = fastestLapTime,
        fastestLapSpeed = fastestLapSpeed,
        biggestMoverName = biggestMoverName,
        biggestMoverGain = biggestMoverGain,
        totalOvertakes = totalOvertakes,
        incidentCount = incidentCount,
        wasWetRace = wasWetRace,
        maxTrackTemp = maxTrackTemp
    )
}
