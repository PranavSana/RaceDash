package com.sana.racedash.widget

import com.sana.racedash.SessionStatus
import com.sana.racedash.data.QualiResult
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults
import org.junit.Assert.*
import org.junit.Test

class LastRaceWidgetTest {
    private val now = 10_000_000_000L
    private val hour = 3_600_000L

    private fun race(id: Int, round: Int, start: Long, status: SessionStatus = SessionStatus.COMPLETED, raceSessionStatus: SessionStatus = SessionStatus.COMPLETED) =
        WidgetRace(id, round, "GP $round", "GP$round", "Venue", start, status, listOf(
            WidgetSession("Qualifying", start - 24 * hour, 60, SessionStatus.COMPLETED),
            WidgetSession("Race", start, 120, raceSessionStatus)
        ))
    private fun row(code: String, pos: Int, time: String = "+1.0", status: String = "Finished") =
        RaceResult(pos, code, "Driver $code", "Team $code", time, "0", pos, status)
    private fun results(vararg rows: RaceResult) = RoundResults(raceResults = rows.toList())

    @Test fun picksTheLatestCompletedGrandPrixWithResults() {
        val races = listOf(race(1, 1, now - 400 * hour), race(2, 2, now - 200 * hour), race(3, 3, now - 10 * hour))
        val last = latestWidgetRace(races, mapOf(1 to results(row("AAA", 1)), 2 to results(row("BBB", 1)), 3 to results(row("CCC", 1))), now)!!
        assertEquals(3, last.round)
        assertEquals("CCC", last.rows.first().code)
    }

    @Test fun skipsRacesWhoseResultsAreNotPublishedAndFallsBackToTheNewestPublished() {
        val races = listOf(race(1, 1, now - 400 * hour), race(2, 2, now - 10 * hour))
        val last = latestWidgetRace(races, mapOf(1 to results(row("AAA", 1))), now)!!
        assertEquals(1, last.round)
    }

    @Test fun qualifyingOnlyOrPracticeOnlyDataIsNeverTheLastRace() {
        val races = listOf(race(1, 1, now - 10 * hour))
        val quali = RoundResults(qualiResults = listOf(QualiResult(1, "AAA", "A", "T", "1:30.000")))
        assertNull(latestWidgetRace(races, mapOf(1 to quali), now))
    }

    @Test fun cancelledPostponedAndFutureRacesAreExcluded() {
        val races = listOf(
            race(1, 1, now - 10 * hour, status = SessionStatus.CANCELLED),
            race(2, 2, now - 8 * hour, status = SessionStatus.POSTPONED),
            race(3, 3, now + 50 * hour, status = SessionStatus.SCHEDULED, raceSessionStatus = SessionStatus.SCHEDULED)
        )
        val all = (1..3).associateWith { results(row("AAA", 1)) }
        assertNull(latestWidgetRace(races, all, now))
    }

    @Test fun aRaceWithoutAWinnerRowIsTreatedAsProvisionalNotTrusted() {
        val races = listOf(race(1, 1, now - 10 * hour))
        assertNull(latestWidgetRace(races, mapOf(1 to results(row("BBB", 2), row("CCC", 3))), now))
    }

    @Test fun syntheticRanksNeverSupplyAWinnerOrPodiumFinish() {
        val races = listOf(race(1, 1, now - 400 * hour), race(2, 2, now - 10 * hour))
        val previous = results(row("WIN", 1), row("RET", 2, status = "DNF"), row("DNS", 3, status = "DNS"))
        for (status in listOf("NC", "DNF", "DNS", "DSQ")) {
            val provisional = results(row("BAD", 1, status = status))
            val last = latestWidgetRace(races, mapOf(1 to previous, 2 to provisional), now)!!
            assertEquals(1, last.round)
            assertEquals(listOf("WIN"), last.podium().map { it.code })
            assertEquals(listOf("DNF", "DNS"), last.topResults(3).drop(1).map { it.value })
            assertTrue(last.topResults(3).drop(1).all { it.rank == null })
        }
    }

    @Test fun podiumKeepsOnlyNumericPositionsOneToThreeSortedAscending() {
        val last = latestWidgetRace(listOf(race(1, 1, now - hour)), mapOf(1 to results(
            row("CCC", 3), row("EEE", 5), row("AAA", 1), row("ZZZ", 0, status = "DNS"), row("BBB", 2), row("DDD", 4)
        )), now)!!
        assertEquals(listOf("AAA", "BBB", "CCC"), last.podium().map { it.code })
    }

    @Test fun incompletePodiumIsReportedNotPadded() {
        val last = latestWidgetRace(listOf(race(1, 1, now - hour)), mapOf(1 to results(row("AAA", 1), row("BBB", 2))), now)!!
        assertEquals(2, last.podium().size)
        assertFalse(last.hasFullPodium())
    }

    @Test fun topResultsSortNumericallyWithUnrankedLastAndRespectCount() {
        val last = latestWidgetRace(listOf(race(1, 1, now - hour)), mapOf(1 to results(
            row("E", 5), row("X", 0, status = "DNF"), row("A", 1), row("C", 3), row("B", 2), row("D", 4), row("F", 6)
        )), now)!!
        assertEquals(listOf("A", "B", "C", "D", "E"), last.topResults(5).map { it.code })
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "X"), last.topResults(10).map { it.code })
    }

    @Test fun lastSessionKeepsItsOwnSemanticsWhenQualifyingIsNewerThanTheRace() {
        // Qualifying finished after the previous race: Last Session = qualifying, Last Race = the earlier Grand Prix.
        val earlier = race(1, 1, now - 100 * hour)
        val next = WidgetRace(2, 2, "GP 2", "GP2", "V", now + 20 * hour, SessionStatus.SCHEDULED, listOf(
            WidgetSession("Qualifying", now - 2 * hour, 60, SessionStatus.COMPLETED),
            WidgetSession("Race", now + 20 * hour, 120, SessionStatus.SCHEDULED)
        ))
        val data = mapOf(
            1 to results(row("RAC", 1)),
            2 to RoundResults(qualiResults = listOf(QualiResult(1, "POL", "Pole", "T", "1:29.000")))
        )
        assertEquals("Qualifying", latestWidgetSession(listOf(earlier, next), data, now)!!.session)
        assertEquals(1, latestWidgetRace(listOf(earlier, next), data, now)!!.round)
    }

    @Test fun snapshotRoundTripKeepsLastRaceAndOldSnapshotsStillDecode() {
        val last = latestWidgetRace(listOf(race(1, 1, now - hour)), mapOf(1 to results(row("AAA", 1), row("BBB", 2))), now)!!
        val snapshot = WidgetSnapshot(updatedAt = 5, lastRace = last)
        assertEquals(last, decodeWidgetSnapshot(encodeWidgetSnapshot(snapshot)).lastRace)
        val legacy = org.json.JSONObject(encodeWidgetSnapshot(WidgetSnapshot())).apply { remove("lastRace") }.toString()
        assertNull(decodeWidgetSnapshot(legacy).lastRace)
    }

    @Test fun newKindsTargetTheRaceDeepLinkNotAHomeFallback() {
        val last = latestWidgetRace(listOf(race(1, 7, now - hour)), mapOf(7 to results(row("AAA", 1))), now)!!
        listOf(WidgetKind.LAST_RACE_PODIUM, WidgetKind.LAST_RACE_TOP_RESULTS).forEach {
            assertEquals(com.sana.racedash.DeepLinkTarget.Race(com.sana.racedash.data.RaceIdentity(2026, 7)), lastRaceTarget(it, 2026, last))
        }
        assertNull(lastRaceTarget(WidgetKind.LAST_SESSION, 2026, last))
        assertNull(lastRaceTarget(WidgetKind.LAST_RACE_PODIUM, 2026, null))
    }
}
