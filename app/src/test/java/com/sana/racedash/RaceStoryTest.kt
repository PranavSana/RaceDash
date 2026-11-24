package com.sana.racedash

import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.StintData
import org.junit.Assert.*
import org.junit.Test

class RaceStoryTest {
    /** 20 laps: lap n = 90 + 0.1n, except lap 1 (slow start), pit in/out laps 8/9, a missing lap 15 and a safety-car lap 16. */
    private fun verLaps(): List<Double> = List(20) { i ->
        when (val lap = i + 1) {
            1 -> 100.0; 8 -> 95.0; 9 -> 93.0; 15 -> 0.0; 16 -> 150.0
            else -> 90.0 + 0.1 * lap
        }
    }
    private val pit = PitStopData(driverCode = "VER", lap = 8)
    private val stints = listOf(
        StintData(driverCode = "VER", compound = "MEDIUM", lapStart = 1, lapEnd = 8, stintNumber = 1),
        StintData(driverCode = "VER", compound = "HARD", lapStart = 9, lapEnd = 20, stintNumber = 2)
    )
    private fun result(code: String, pos: Int) = RaceResult(pos, code, code, "T", "", "0", 1, "Finished")

    @Test fun racingLapsDropOpeningPitFollowingMissingAndSlowLaps() {
        val laps = racingLaps(verLaps(), setOf(8), cutoff = 90.0 * 1.07).map { it.first }
        assertEquals((2..7).toList() + (10..14).toList() + (17..20).toList(), laps)
    }

    @Test fun rollingWindowIsTrailingFiveObservationsAndSpansPitGaps() {
        val obs = racingLaps(verLaps(), setOf(8), 96.3)
        val rolling = rollingPace(obs).associate { it.lap to it.pace }
        assertEquals(90.2, rolling.getValue(2), 1e-9)                       // window shorter than 5 at the start
        assertEquals(90.0 + 0.1 * (4 + 5 + 6 + 7 + 10) / 5.0, rolling.getValue(10), 1e-9) // spans the pit gap
        assertEquals(obs.size, rolling.size)
    }

    @Test fun stintPaceIsArithmeticMeanOfCleanLapsAndNullWhenEmpty() {
        val story = buildRaceStory(listOf(DriverLapTimes("VER", "Red Bull Racing", verLaps())), stints, listOf(pit), listOf(result("VER", 1)))!!
        val ver = story.drivers.single()
        assertEquals(90.0 + 0.1 * 4.5, ver.stints[0].mean!!, 1e-9)
        assertEquals(6, ver.stints[0].cleanLaps)
        assertEquals(90.0 + 0.1 * 134 / 9.0, ver.stints[1].mean!!, 1e-9)
        assertEquals(15, ver.cleanLaps)
        assertEquals(90.2, ver.bestClean!!, 1e-9)
        val change = ver.biggestChange!!
        assertEquals(1 to 2, change.fromStint to change.toStint)
        assertTrue(change.delta > 1.0)
    }

    @Test fun stintBoundariesExcludeInAndOutLapsEvenWithoutPitStopRows() {
        val story = buildRaceStory(listOf(DriverLapTimes("VER", "RB", verLaps())), stints, emptyList(), listOf(result("VER", 1)))!!
        // lap 8 (in-lap) and lap 9 (out-lap) come out via the non-final stint boundary
        assertEquals(15, story.drivers.single().cleanLaps)
    }

    @Test fun driversSortByFinishingPositionThenUnknownLast() {
        val laps = List(12) { 90.0 + 0.01 * it }
        val story = buildRaceStory(
            listOf(DriverLapTimes("CCC", "T", laps), DriverLapTimes("AAA", "T", laps), DriverLapTimes("BBB", "T", laps)),
            emptyList(), emptyList(), listOf(result("AAA", 2), result("BBB", 1))
        )!!
        assertEquals(listOf("BBB", "AAA", "CCC"), story.drivers.map { it.driverCode })
        assertNull(story.drivers.last().finishPosition)
    }

    @Test fun aRetiredDriverWithAPositiveFallbackRankDidNotFinish() {
        val laps = listOf(DriverLapTimes("VER", "T", verLaps()))
        val retired = result("VER", 21).copy(status = "DNF")
        val story = buildRaceStory(laps, stints, emptyList(), listOf(retired))!!
        assertNull(story.drivers.single().finishPosition)
    }

    @Test fun incompleteStintsHaveNoMeanAndNoChange() {
        val short = listOf(StintData(driverCode = "VER", compound = "SOFT", lapStart = 1, lapEnd = 4, stintNumber = 1),
            StintData(driverCode = "VER", compound = "HARD", lapStart = 5, lapEnd = 6, stintNumber = 2))
        val laps = List(6) { 90.0 }
        val ver = buildRaceStory(listOf(DriverLapTimes("VER", "T", laps + List(10) { 90.0 })), short, emptyList(), emptyList())!!.drivers.single()
        assertNull(ver.biggestChange)
        assertEquals(listOf(2, 1), ver.stints.map { it.cleanLaps })
    }

    @Test fun insufficientOrEmptyDataGivesNoStory() {
        assertNull(buildRaceStory(emptyList(), emptyList(), emptyList(), emptyList()))
        assertNull(buildRaceStory(listOf(DriverLapTimes("VER", "T", listOf(90.0, 90.0, 90.0))), emptyList(), emptyList(), emptyList()))
        assertNull(buildRaceStory(listOf(DriverLapTimes("VER", "T", List(10) { 0.0 })), emptyList(), emptyList(), emptyList()))
    }

    @Test fun identicalLapsAreNumericallyStable() {
        val story = buildRaceStory(listOf(DriverLapTimes("VER", "T", List(30) { 90.0 })), emptyList(), emptyList(), emptyList())!!
        story.drivers.single().rolling.forEach { assertEquals(90.0, it.pace, 1e-12) }
    }
}
