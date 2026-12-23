package com.sana.racedash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class RaceReplayTest {
    private val circle = trackPath((0 until 100).map { Triple(it / 100.0, 1000 * cos(it * .0628), 500 * sin(it * .0628)) })
    private fun laps(vararg seconds: Double) = seconds.runningFold(0.0) { a, b -> a + b }.zip(seconds.toList()).mapIndexed { i, (start, s) -> LapRow(i + 1, start, s, s * .3, s * .4) }
    private fun car(code: String, grid: Int, finish: Int?, vararg seconds: Double, pits: List<ReplayPit> = emptyList()) =
        ReplayCar(grid, code, code, "", grid, finish, finish == null, replayCurve(laps(*seconds), grid, .3, .7), listOf(ReplayStint(1, "SOFT", 0), ReplayStint(3, "HARD", 2)), pits)

    @Test fun carsStartInGridOrderAndLiveOrderFollowsTheRoad() {
        val replay = RaceReplay(listOf(car("AAA", 1, 1, 100.0, 90.0, 90.0), car("BBB", 2, 2, 98.0, 93.0, 90.0)), circle, emptyList(), 3)
        assertEquals(listOf("AAA", "BBB"), replay.standings(0.0).map { it.car.code })
        assertEquals("BBB", replay.standings(98.5).first().car.code)
        val end = replay.standings(400.0)
        assertEquals(listOf("AAA", "BBB"), end.map { it.car.code })
        assertEquals("+1.0", end[1].gap)
        assertEquals(listOf("BBB leads", "AAA leads"), replay.events.filter { it.kind == ReplayEventKind.Lead }.map { it.text })
    }

    @Test fun lappedAndRetiredCarsAreLabelledAndPenaltiesApplyAtTheFlag() {
        val replay = RaceReplay(listOf(car("WIN", 1, 2, 90.0, 90.0, 90.0), car("PEN", 2, 1, 91.0, 90.0, 90.0), car("LAP", 3, 3, 140.0, 140.0), car("DNF", 4, null, 95.0)), circle, emptyList(), 3)
        assertEquals("+1 lap", replay.standings(260.0).single { it.car.code == "LAP" }.gap)
        assertEquals("WIN", replay.standings(270.2).first().car.code)
        val end = replay.standings(500.0)
        assertEquals(listOf("PEN", "WIN", "LAP", "DNF"), end.map { it.car.code })
        assertTrue(end.last().out); assertEquals("Out", end.last().gap)
    }

    @Test fun pitWindowsTyresAndMissingLapsAreHandled() {
        val replay = RaceReplay(listOf(car("AAA", 1, 1, 90.0, 95.0, 90.0, pits = listOf(ReplayPit(184.0, 206.0, 2, 2.4)))), circle, emptyList(), 3)
        assertTrue(replay.standings(190.0).single().inPit)
        val after = replay.standings(210.0).single()
        assertEquals("HARD", after.compound); assertEquals(1, after.stops); assertEquals(2, after.tyreLaps)
        assertTrue(replay.events.any { it.text == "AAA pits for hards · 2.4s stop" })
        // A red flag: lap 2 has no time and lap 3 starts half an hour later.
        val stopped = replayCurve(listOf(LapRow(1, 0.0, 90.0, 27.0, 36.0), LapRow(2, 90.0, null, 27.0, null), LapRow(3, 1900.0, 90.0, 27.0, 36.0)), 1, .3, .7)
        assertEquals(1990.0, stopped.end, 1e-6); assertEquals(2.0, stopped.lapsAt(1900.0), 1e-6)
        assertNull(stopped.timeAt(3.5))
    }

    @Test fun phasesEndWhenTheTrackIsClearAndRedFlagsWaitForTheRestart() {
        val phases = replayPhases(listOf(Triple(10.0, "", "VIRTUAL SAFETY CAR DEPLOYED"), Triple(20.0, "", "VSC ENDING"), Triple(25.0, "CLEAR", "TRACK CLEAR"),
            Triple(40.0, "", "SAFETY CAR DEPLOYED"), Triple(50.0, "RED", "RED FLAG"), Triple(60.0, "CLEAR", "TRACK CLEAR"), Triple(90.0, "", "SESSION STARTED")), 200.0)
        assertEquals(listOf(ReplayPhase(10.0, 25.0, ReplayPhaseKind.VirtualSafetyCar), ReplayPhase(40.0, 50.0, ReplayPhaseKind.SafetyCar), ReplayPhase(50.0, 90.0, ReplayPhaseKind.RedFlag)), phases)
    }

    @Test fun trackIsClosedAndStaysInTheUnitBox() {
        assertEquals(2f, circle.aspect, .05f)
        val (x0, y0) = circle.at(0.0); val (x1, y1) = circle.at(.9999)
        assertTrue(kotlin.math.hypot(x0 - x1, y0 - y1) < .01f)
        assertTrue((0..50).all { val (x, y) = circle.at(it / 50.0); x in 0f..1f && y in 0f..1f })
    }

    /** Monaco 2024: stopped on lap 1, and OpenF1 stamps lap 1 at the standing restart 40 minutes later. */
    @Test fun aRaceStoppedOnLapOneStartsFromItsRestart() = kotlinx.coroutines.runBlocking {
        val base = java.time.OffsetDateTime.parse("2024-05-26T13:44:00+00:00")
        fun at(seconds: Int) = base.plusSeconds(seconds.toLong()).toString()
        val replies = mapOf(
            "drivers" to """[{"driver_number":16,"name_acronym":"LEC","full_name":"Charles LECLERC","team_name":"Ferrari","team_colour":"E8002D"}]""",
            "session_result" to """[{"driver_number":16,"position":1,"number_of_laps":3}]""",
            "starting_grid" to """[{"driver_number":16,"position":1}]""",
            "laps" to (1..3).joinToString(",", "[", "]") { """{"driver_number":16,"lap_number":$it,"date_start":"${at((it - 1) * 90)}","lap_duration":90,"duration_sector_1":30,"duration_sector_2":30,"duration_sector_3":30}""" },
            "stints" to """[{"driver_number":16,"stint_number":1,"lap_start":1,"compound":"HARD","tyre_age_at_start":0}]""",
            "pit" to """[{"driver_number":16,"lap_number":1,"date":"${at(-60)}","lane_duration":2300}]""",
            "race_control" to """[{"date":"${at(-2449)}","message":"SESSION STARTED"},{"date":"${at(-2392)}","flag":"RED","message":"RED FLAG"},{"date":"${at(0)}","message":"SESSION STARTED"}]""",
            "location" to (0..90).joinToString(",", "[", "]") { """{"driver_number":16,"date":"${at(it)}","x":${(1000 * kotlin.math.cos(it / 90.0 * 6.283)).toInt()},"y":${(1000 * kotlin.math.sin(it / 90.0 * 6.283)).toInt()}}""" })
        val replay = loadRaceReplay(1, 2, 3) { org.json.JSONArray(replies.getValue(it.substringBefore('?'))) }
        assertEquals("Restart after a lap 1 red flag", replay.events.first().text)
        assertEquals(0, replay.standings(200.0).single().stops)
    }
}
