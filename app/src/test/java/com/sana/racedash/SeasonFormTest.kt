package com.sana.racedash

import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult
import org.junit.Assert.*
import org.junit.Test

class SeasonFormTest {
    private fun race(code: String, pos: Int, points: Int?, status: String = "Finished") =
        RaceResult(pos, code, "Driver $code", "Team $code", "", "0", pos, status, officialPoints = points)
    private fun quali(code: String, q1: String = "—", q2: String = "—", q3: String = "—") =
        QualiResult(0, code, "Driver $code", "Team $code", q1, q2, q3)
    private fun round(n: Int, race: List<RaceResult> = emptyList(), sprint: List<RaceResult> = emptyList(), quali: List<QualiResult> = emptyList()) =
        FormInput(n, "Round $n", race, sprint, quali)

    @Test fun parsesBffAndPlainLapTimesAndRejectsNonNumeric() {
        assertEquals(89.123, parseLapSeconds("1:29.123")!!, 1e-9)
        assertEquals(59.5, parseLapSeconds("59.500")!!, 1e-9)
        listOf("—", "", "DNS", "NaN", "0:00.000", "1:xx.000", null).forEach { assertNull(it, parseLapSeconds(it)) }
    }

    @Test fun qualifyingGapIsDriverBestMinusRoundBestOverUsableTimes() {
        val gaps = qualiGaps(listOf(
            quali("AAA", "1:30.500", "1:30.100", "1:29.900"),  // pole: best of three
            quali("BBB", "1:30.800", "1:30.400"),             // out in Q2
            quali("CCC", "1:31.200"),                          // out in Q1
            quali("DDD")                                       // no usable time at all
        ))
        assertEquals(0.0, gaps.getValue("AAA"), 1e-9)
        assertEquals(0.5, gaps.getValue("BBB"), 1e-9)
        assertEquals(1.3, gaps.getValue("CCC"), 1e-9)
        assertFalse("DDD" in gaps)
    }

    @Test fun noUsableQualifyingTimeMeansNoGapsNotZeros() {
        assertTrue(qualiGaps(listOf(quali("AAA"), quali("BBB", "—", "DNS"))).isEmpty())
        val form = buildSeasonForm(listOf(round(1, listOf(race("AAA", 1, 25)), quali = listOf(quali("AAA")))))
        assertNull(form.drivers.single().points.single().qualiGap)
        assertNull(form.drivers.single().avgQualiGap)
    }

    @Test fun pointsAreSuppliedNotRecomputedSoHistoricScoringSurvives() {
        // 1950s style: 8 points for a win, no sprint
        val form = buildSeasonForm(listOf(round(1, listOf(race("FAN", 1, 8), race("FAR", 2, 6))), round(2, listOf(race("FAN", 2, 6), race("FAR", 1, 8)))))
        assertEquals(14, form.drivers.first { it.code == "FAN" }.totalPoints)
        assertEquals(listOf(8, 14), form.drivers.first { it.code == "FAN" }.points.map { it.cumulative })
    }

    @Test fun sprintPointsAreAddedWhenSprintHeldAndUnknownWhenDriverMissingFromIt() {
        val form = buildSeasonForm(listOf(round(1,
            race = listOf(race("AAA", 1, 25), race("BBB", 2, 18)),
            sprint = listOf(race("AAA", 3, 6)))))
        val a = form.drivers.first { it.code == "AAA" }.points.single()
        val b = form.drivers.first { it.code == "BBB" }.points.single()
        assertEquals(31, a.scored)
        assertNull("sprint was held but BBB has no sprint row: unknown, not zero", b.scored)
        assertEquals(18, b.race)
        assertEquals(1, form.drivers.first { it.code == "BBB" }.unknownRounds)
    }

    @Test fun roundsWithoutRaceResultsAreOmittedAndMissingPointsStayUnknown() {
        val form = buildSeasonForm(listOf(
            round(1, listOf(race("AAA", 1, 25))),
            round(2),                                         // not run / not published yet
            round(3, listOf(race("AAA", 1, null)))           // result row without published points
        ))
        assertEquals(listOf(1, 3), form.rounds.map { it.round })
        val a = form.drivers.single()
        assertEquals(25, a.totalPoints)
        assertEquals(1, a.unknownRounds)
        assertNull(a.points.last().scored)
    }

    @Test fun driversRankByTotalWithTiesKeptInStableCodeOrder() {
        val form = buildSeasonForm(listOf(round(1, listOf(race("ZZZ", 1, 10), race("AAA", 2, 10), race("MMM", 3, 12)))))
        assertEquals(listOf("MMM", "AAA", "ZZZ"), form.drivers.map { it.code })
    }

    @Test fun averageGapAndTrendUseOnlyRoundsWithSamples() {
        val rounds = (1..5).map { n ->
            round(n, listOf(race("AAA", 1, 25), race("BBB", 2, 18)),
                quali = if (n == 3) emptyList() else listOf(quali("AAA", q3 = "1:30.000"), quali("BBB", q3 = "1:30.%03d".format(100 * n))))
        }
        val b = buildSeasonForm(rounds).drivers.first { it.code == "BBB" }
        assertEquals(4, b.qualiSamples)
        assertEquals((0.1 + 0.2 + 0.4 + 0.5) / 4, b.avgQualiGap!!, 1e-9)
        assertNull("fewer than 4 samples gives no trend", buildSeasonForm(rounds.take(3)).drivers.first { it.code == "BBB" }.qualiTrend)
        assertTrue("gap grows round by round: positive slope", b.qualiTrend!! > 0)
    }

    @Test fun emptySeasonIsEmpty() {
        val form = buildSeasonForm(emptyList())
        assertTrue(form.rounds.isEmpty() && form.drivers.isEmpty())
    }
}
