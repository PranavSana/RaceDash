package com.sana.racedash.data

import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import java.util.Locale
import kotlin.math.abs

data class RaceMover(val result: RaceResult, val positionsGained: Int)

data class RaceRecapData(
    val race: Race,
    val winner: RaceResult,
    val podium: List<RaceResult>,
    val pole: QualiResult?,
    val fastestLap: FastestLapData?,
    val biggestMover: RaceMover?,
    val classifiedFinishers: Int,
    val dnfCount: Int,
    val dnsCount: Int,
    val dsqCount: Int,
    val notClassifiedCount: Int,
    val totalOvertakes: Int?,
    val topOvertaker: TopOvertaker?,
    val wasWetRace: Boolean?,
    val maxTrackTemp: Double?,
    val raceControl: List<String>,
    val championshipImpact: List<ChampionshipSwingEntry>
)

fun computeRaceRecap(race: Race, results: RoundResults): RaceRecapData? {
    if (race.status != SessionStatus.COMPLETED) return null
    val classified = results.raceResults.filter { it.isClassifiedFinish && it.position > 0 }.sortedBy { it.position }
    val winner = classified.firstOrNull { it.position == 1 && it.driverName.isNotBlank() } ?: return null
    val fastest = results.telemetry.fastestLaps.firstOrNull {
        it.rank == 1 && it.driverName.isNotBlank() && validRecapLapTime(it.lapTime)
    }
    // Qualifying order alone cannot account for penalties or pit-lane starts.
    val mover = classified.filter { it.grid > 0 && it.grid > it.position }
        .map { RaceMover(it, it.grid - it.position) }.maxByOrNull { it.positionsGained }
    val overtakes = results.telemetry.overtakes
    val weather = results.telemetry.weather
    val messages = results.telemetry.raceControl.map { it.message.trim().uppercase(Locale.ROOT) }
    // The BFF caps race-control messages; confirm event presence, never claim complete counts.
    val control = buildList {
        if ("SAFETY CAR DEPLOYED" in messages) add("Safety Car deployed")
        if ("VIRTUAL SAFETY CAR DEPLOYED" in messages) add("Virtual Safety Car deployed")
        if (results.telemetry.raceControl.any { it.flag.equals("RED", ignoreCase = true) }) add("Red flag")
    }
    return RaceRecapData(
        race = race,
        winner = winner,
        podium = classified.filter { it.position in 1..3 }.distinctBy { it.position },
        pole = results.qualiResults.firstOrNull { it.position == 1 && it.driverName.isNotBlank() },
        fastestLap = fastest,
        biggestMover = mover,
        classifiedFinishers = classified.size,
        dnfCount = results.raceResults.count { it.status == "DNF" },
        dnsCount = results.raceResults.count { it.status == "DNS" },
        dsqCount = results.raceResults.count { it.status == "DSQ" },
        notClassifiedCount = results.raceResults.count { it.status == "NC" },
        totalOvertakes = overtakes?.totalOvertakes?.takeIf { it >= 0 },
        topOvertaker = overtakes?.topOvertakers?.filter { it.count > 0 && it.driverName.isNotBlank() }
            ?.maxByOrNull { it.count },
        wasWetRace = weather?.takeIf { it.hasWetRace }?.wasWetRace,
        // The BFF uses zero as its missing-track-temperature sentinel.
        maxTrackTemp = weather?.maxTrackTemp?.takeIf { it.isFinite() && it > 0 },
        raceControl = control,
        championshipImpact = results.championshipSwing?.drivers.orEmpty().filter {
            it.hasSnapshot && it.hasPointsGain && it.driverName.isNotBlank() &&
                it.pointsStart.isFinite() && it.pointsCurrent.isFinite() && it.pointsGained.isFinite() &&
                it.pointsGained > 0 && abs((it.pointsCurrent - it.pointsStart) - it.pointsGained) <= .11
        }.sortedByDescending { it.pointsGained }.distinctBy { it.driverCode }.take(3)
    )
}

private fun validRecapLapTime(value: String): Boolean {
    if (!value.matches(Regex("\\d+:\\d{2}\\.\\d{3}"))) return false
    val parts = value.split(':')
    val minutes = parts[0].toIntOrNull() ?: return false
    val seconds = parts[1].toDoubleOrNull() ?: return false
    return seconds < 60 && minutes * 60.0 + seconds > 0
}
