package com.sana.racedash

import com.sana.racedash.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class RaceRecapCalculatorTest {
    private val race = Race(1, "British Grand Prix", "Britain", "UK", "Silverstone", "Silverstone", 52, 5.89, 1950,
        LocalDateTime.of(2026, 7, 5, 14, 0), 0, "", false, "", 0, "", 1, SessionStatus.COMPLETED)
    private fun result(position: Int, code: String = "D$position", grid: Int = 0, status: String = "Finished") =
        RaceResult(position, code, "Driver $code", "Team $code", "", "0", grid, status)
    private val core = RoundResults(raceResults = listOf(result(3), result(1), result(2)))
    private fun recap(results: RoundResults = core) = requireNotNull(computeRaceRecap(race, results))

    @Test fun outcomeUsesOfficialPositionsRatherThanInputOrder() {
        val data = recap()
        assertEquals("Driver D1", data.winner.driverName)
        assertEquals("Team D1", data.winner.team)
        assertEquals(listOf(1, 2, 3), data.podium.map { it.position })
        assertEquals(3, data.classifiedFinishers)
    }

    @Test fun upcomingAndLiveAreNeverFinalEvenWithResults() {
        for (status in listOf(SessionStatus.SCHEDULED, SessionStatus.LIVE, SessionStatus.DELAYED))
            assertNull(computeRaceRecap(race.copy(status = status), core))
        assertNull(computeRaceRecap(race, RoundResults()))
        assertNull(computeRaceRecap(race, core.copy(raceResults = listOf(result(1, status = "DSQ")))))
    }

    @Test fun podiumDoesNotInventMissingOrDisqualifiedPlaces() {
        val data = recap(core.copy(raceResults = listOf(result(1), result(2, status = "DSQ"), result(4))))
        assertEquals(listOf(1), data.podium.map { it.position })
    }

    @Test fun poleRequiresQualifyingP1NotGridOrSprintQualifying() {
        assertNull(recap().pole)
        val pole = QualiResult(1, "POLE", "Pole Driver", "Pole Team")
        assertEquals(pole, recap(core.copy(qualiResults = listOf(QualiResult(2), pole))).pole)
        assertNull(recap(core.copy(sprintQualiResults = listOf(pole))).pole)
    }

    @Test fun fastestLapRequiresPublishedRankOneAndValidTime() {
        assertNull(recap().fastestLap)
        val lap = FastestLapData(1, "LAP", "Lap Driver", "Lap Team", "1:27.123", 42)
        assertEquals(lap, recap(core.copy(telemetry = TelemetryData(fastestLaps = listOf(lap.copy(rank = 2), lap)))).fastestLap)
        for (invalid in listOf("", "—", "N/A", "0:00.000", "1:99.000"))
            assertNull(recap(core.copy(telemetry = TelemetryData(fastestLaps = listOf(lap.copy(lapTime = invalid))))).fastestLap)
    }

    @Test fun biggestMoverUsesActualGridAndOnlyClassifiedFinishers() {
        val data = recap(core.copy(raceResults = listOf(result(1, grid = 2), result(2, grid = 12), result(3, grid = 22, status = "DNF"))))
        assertEquals("D2", data.biggestMover?.result?.driverCode)
        assertEquals(10, data.biggestMover?.positionsGained)
    }

    @Test fun qualifyingWithoutGridDoesNotInventAMoverAndLossesAreOmitted() {
        assertNull(recap(core.copy(qualiResults = listOf(QualiResult(20, "D1")))).biggestMover)
        assertNull(recap(core.copy(raceResults = listOf(result(1, grid = 1), result(2, grid = 1)))).biggestMover)
    }

    @Test fun classificationKeepsDnfDnsDsqAndRunningUnclassifiedSeparate() {
        val data = recap(core.copy(raceResults = listOf(result(1), result(2, status = "DNF"), result(3, status = "DNS"),
            result(4, status = "DSQ"), result(5, status = "NC"))))
        assertEquals(1, data.classifiedFinishers)
        assertEquals(1, data.dnfCount)
        assertEquals(1, data.dnsCount)
        assertEquals(1, data.dsqCount)
        assertEquals(1, data.notClassifiedCount)
    }

    @Test fun overtakesMissingAndPublishedZeroAreDifferent() {
        assertNull(recap().totalOvertakes)
        assertEquals(0, recap(core.copy(telemetry = TelemetryData(overtakes = OvertakesSummary(0)))).totalOvertakes)
        val top = TopOvertaker("OVR", "Overtaker", "Team", 8)
        val data = recap(core.copy(telemetry = TelemetryData(overtakes = OvertakesSummary(30, listOf(top)))))
        assertEquals(30, data.totalOvertakes)
        assertEquals(top, data.topOvertaker)
        assertNull(recap(core.copy(telemetry = TelemetryData(overtakes = OvertakesSummary(-1)))).totalOvertakes)
    }

    @Test fun weatherMissingAndUnreportedValuesStayUnknown() {
        assertNull(recap().wasWetRace)
        assertNull(recap().maxTrackTemp)
        val missing = recap(core.copy(telemetry = TelemetryData(weather = WeatherSummary())))
        assertNull(missing.wasWetRace)
        assertNull(missing.maxTrackTemp)
        for (wet in listOf(false, true)) {
            val data = recap(core.copy(telemetry = TelemetryData(weather = WeatherSummary(maxTrackTemp = 44.5, wasWetRace = wet, hasWetRace = true))))
            assertEquals(wet, data.wasWetRace)
            assertEquals(44.5, data.maxTrackTemp!!, 0.0)
        }
    }

    @Test fun raceControlUsesConfirmedEventsNotPayloadLengthOrEndingMessages() {
        fun incident(message: String, flag: String = "") = RaceControlIncident(10, "SafetyCar", flag, message)
        val events = listOf(incident("SAFETY CAR DEPLOYED"), incident("SAFETY CAR DEPLOYED"), incident("VIRTUAL SAFETY CAR DEPLOYED"),
            incident("RED FLAG", "RED"), incident("SAFETY CAR IN THIS LAP"), incident("VIRTUAL SAFETY CAR ENDING"), incident("POSSIBLE SAFETY CAR"))
        assertEquals(listOf("Safety Car deployed", "Virtual Safety Car deployed", "Red flag"),
            recap(core.copy(telemetry = TelemetryData(raceControl = events))).raceControl)
        assertTrue(recap().raceControl.isEmpty())
        assertTrue(recap(core.copy(telemetry = TelemetryData(raceControl = events.takeLast(3)))).raceControl.isEmpty())
    }

    @Test fun championshipUsesOnlyValidReportedSnapshotGainsAndTakesTopThree() {
        fun gain(code: String, points: Double) = ChampionshipSwingEntry(code, "Driver $code", "Team", 100.0, 100 + points, points,
            hasSnapshot = true, hasPointsGain = true)
        val data = recap(core.copy(championshipSwing = ChampionshipSwingData(listOf(gain("A", 10.0), gain("B", 25.0), gain("C", 18.0),
            gain("D", 12.0), gain("ZERO", 0.0), gain("BAD", 99.0).copy(hasSnapshot = false),
            gain("MISSING", 99.0).copy(hasPointsGain = false), gain("NAN", Double.NaN), gain("WRONG", 99.0).copy(pointsCurrent = 101.0)))))
        assertEquals(listOf("B", "C", "D"), data.championshipImpact.map { it.driverCode })
        assertTrue(recap().championshipImpact.isEmpty())
    }

    @Test fun missingEnrichmentStillHasUsefulCoreWithoutFabricatedDefaults() {
        val data = recap()
        assertNotNull(data.winner)
        assertEquals(3, data.podium.size)
        assertNull(data.pole)
        assertNull(data.fastestLap)
        assertNull(data.biggestMover)
        assertNull(data.totalOvertakes)
        assertNull(data.wasWetRace)
        assertNull(data.maxTrackTemp)
        assertTrue(data.raceControl.isEmpty())
        assertTrue(data.championshipImpact.isEmpty())
    }
}
