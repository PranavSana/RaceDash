package com.sana.racedash

import com.sana.racedash.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadToHeadComparisonTest {
    private val a = H2HDriver("a", "Alpha Driver", "ALP", "red_bull")
    private val b = H2HDriver("b", "Bravo Driver", "BRA", "mercedes")
    private fun fin(p: Int, grid: Int? = null) = H2HEntry(H2HOutcome.CLASSIFIED, p, grid)
    private fun out(o: H2HOutcome, grid: Int? = null) = H2HEntry(o, null, grid)
    private fun races(n: Int) = (1..n).map { H2HRace(it, "Race $it") }

    private fun season(
        a: Map<Int, H2HEntry>, b: Map<Int, H2HEntry>, rounds: Int = 3,
        quali: Map<String, Map<Int, Int>>? = null, standings: Map<String, H2HStanding>? = null
    ) = H2HSeason(2024, listOf(this.a, this.b), races(rounds), mapOf("a" to a, "b" to b), quali, standings)

    private fun compare(s: H2HSeason) = requireNotNull(compareHeadToHead(s, "a", "b"))

    private val complete = season(
        a = mapOf(1 to fin(1, 2), 2 to fin(3, 1), 3 to fin(2, 3)),
        b = mapOf(1 to fin(2, 1), 2 to fin(1, 2), 3 to fin(5, 4))
    )

    @Test fun completeSeasonStats() {
        val c = compare(complete)
        assertEquals(H2HScore(2, 1, 3), c.raceScore)
        assertEquals(3, c.leftStats.starts); assertEquals(3, c.rightStats.starts)
        assertEquals(1, c.leftStats.wins); assertEquals(1, c.rightStats.wins)
        assertEquals(3, c.leftStats.podiums); assertEquals(2, c.rightStats.podiums)
        assertEquals(1, c.leftStats.bestFinish); assertEquals(1, c.rightStats.bestFinish)
        assertEquals(2.0, c.leftStats.averageFinish!!, 1e-9); assertEquals(8.0 / 3, c.rightStats.averageFinish!!, 1e-9)
        assertEquals(2.0, c.leftStats.averageGrid!!, 1e-9); assertEquals(7.0 / 3, c.rightStats.averageGrid!!, 1e-9)
        assertEquals(listOf(H2HSide.LEFT, H2HSide.RIGHT, H2HSide.LEFT), c.rounds.map { it.winner })
    }

    @Test fun raceH2HPicksTheBetterClassifiedFinisher() {
        val c = compare(season(mapOf(1 to fin(4)), mapOf(1 to fin(3)), rounds = 1))
        assertEquals(H2HScore(0, 1, 1), c.raceScore)
        assertEquals(H2HSide.RIGHT, c.rounds.single().winner)
    }

    @Test fun classifiedFinisherBeatsRetirementButTwoNonClassifiedAreADraw() {
        val s = season(
            a = mapOf(1 to fin(15), 2 to out(H2HOutcome.RETIRED), 3 to out(H2HOutcome.RETIRED), 4 to fin(12)),
            b = mapOf(1 to out(H2HOutcome.RETIRED), 2 to fin(9), 3 to out(H2HOutcome.RETIRED), 4 to out(H2HOutcome.DISQUALIFIED)), rounds = 4)
        val c = compare(s)
        assertEquals(listOf(H2HSide.LEFT, H2HSide.RIGHT, null, H2HSide.LEFT), c.rounds.map { it.winner })
        assertEquals(H2HScore(2, 1, 4), c.raceScore) // the R-vs-R draw is compared but decided for nobody
    }

    @Test fun retiredVersusDisqualifiedCannotBeOrdered() {
        val c = compare(season(mapOf(1 to out(H2HOutcome.RETIRED)), mapOf(1 to out(H2HOutcome.DISQUALIFIED)), rounds = 1))
        assertNull(c.rounds.single().winner)
    }

    @Test fun missingRaceResultNeverAwardsTheOpponentAnH2HWin() {
        val c = compare(season(mapOf(1 to fin(1), 2 to fin(2)), mapOf(1 to fin(3)), rounds = 2))
        assertEquals(H2HScore(1, 0, 1), c.raceScore)             // only round 1 had both
        assertNull(c.rounds.single { it.round == 2 }.winner)   // left alone in round 2 -> no decision
        assertEquals(2, c.leftStats.starts); assertEquals(1, c.rightStats.starts)
    }

    @Test fun noSharedRoundMeansNoRaceH2HRatherThanZeroZero() {
        assertNull(compare(season(mapOf(1 to fin(1)), mapOf(2 to fin(1)), rounds = 2)).raceScore)
    }

    @Test fun didNotStartIsNotAStartAndGivesNoDecision() {
        val c = compare(season(mapOf(1 to out(H2HOutcome.DID_NOT_START, grid = 5), 2 to fin(3)), mapOf(1 to fin(2), 2 to fin(4)), rounds = 2))
        assertEquals(1, c.leftStats.starts)
        assertEquals(2, c.rightStats.starts)
        assertNull(c.rounds.single { it.round == 1 }.winner)
        assertEquals(H2HScore(1, 0, 1), c.raceScore)
        assertNull(c.leftStats.averageGrid) // the DNS slot (grid 5) never feeds the grid average and no other grid is known
    }

    @Test fun dnfCountsOnlyRetirements() {
        val c = compare(season(
            mapOf(1 to out(H2HOutcome.RETIRED), 2 to out(H2HOutcome.DISQUALIFIED), 3 to out(H2HOutcome.DID_NOT_START), 4 to out(H2HOutcome.NOT_CLASSIFIED), 5 to out(H2HOutcome.RETIRED)),
            mapOf(1 to fin(1)), rounds = 5))
        assertEquals(2, c.leftStats.dnfs)
        assertEquals(0, c.rightStats.dnfs)
        assertEquals(4, c.leftStats.starts) // DNS excluded; DSQ and NC did start
    }

    @Test fun winsAndPodiumsIgnoreNonClassifiedAndDisqualifiedResults() {
        val c = compare(season(
            mapOf(1 to fin(1), 2 to out(H2HOutcome.DISQUALIFIED), 3 to fin(3), 4 to fin(4)), mapOf(1 to fin(2)), rounds = 4))
        assertEquals(1, c.leftStats.wins); assertEquals(2, c.leftStats.podiums)
    }

    @Test fun qualifyingH2HOnlyCountsRoundsWhereBothHaveValidResults() {
        val s = season(complete.results.getValue("a"), complete.results.getValue("b"),
            quali = mapOf("a" to mapOf(1 to 1, 2 to 3, 3 to 2), "b" to mapOf(1 to 2, 2 to 1)))
        val c = compare(s)
        assertEquals(H2HScore(1, 1, 2), c.qualifyingScore) // round 3: b has no qualifying -> no decision, no free win for a
        assertFalse(c.qualifyingUnavailable)
    }

    @Test fun missingQualifyingProducesNoDecisionNotALoss() {
        val c = compare(season(complete.results.getValue("a"), complete.results.getValue("b"),
            quali = mapOf("a" to mapOf(1 to 1), "b" to mapOf(2 to 1))))
        assertNull(c.qualifyingScore)
        assertNull(compare(complete).qualifyingScore)
        assertTrue(compare(complete).qualifyingUnavailable)
    }

    @Test fun polesAreOnlyReportedWhenEveryRacedRoundHasAPoleSitter() {
        val full = season(complete.results.getValue("a"), complete.results.getValue("b"),
            quali = mapOf("a" to mapOf(1 to 1, 2 to 3, 3 to 1), "b" to mapOf(1 to 2, 2 to 1, 3 to 2)))
        assertEquals(2, compare(full).leftStats.poles); assertEquals(1, compare(full).rightStats.poles)
        val gap = season(complete.results.getValue("a"), complete.results.getValue("b"),
            quali = mapOf("a" to mapOf(1 to 1, 2 to 3), "b" to mapOf(1 to 2, 2 to 1))) // round 3 has no quali at all
        assertNull(compare(gap).leftStats.poles)
        assertNull(compare(complete).leftStats.poles)
        assertEquals(0, compare(season(
            mapOf(1 to fin(1)), mapOf(1 to fin(2)), rounds = 1, quali = mapOf("a" to mapOf(1 to 2), "b" to mapOf(1 to 3), "c" to mapOf(1 to 1)))).leftStats.poles)
    }

    @Test fun unavailableMetricsStayNullInsteadOfZero() {
        val c = compare(season(mapOf(1 to out(H2HOutcome.RETIRED, grid = null)), emptyMap(), rounds = 1))
        assertNull(c.leftStats.bestFinish); assertNull(c.leftStats.averageFinish); assertNull(c.leftStats.averageGrid)
        assertEquals(0, c.leftStats.wins) // has race data, genuinely no wins
        // the other driver has no race data at all: unavailable, not 0
        assertNull(c.rightStats.starts); assertNull(c.rightStats.wins); assertNull(c.rightStats.podiums); assertNull(c.rightStats.dnfs)
        assertNull(c.leftStats.position); assertNull(c.leftStats.points) // no standings -> unavailable
    }

    @Test fun pitLaneOrUnknownGridDoesNotBecomeAGridPosition() {
        val c = compare(season(mapOf(1 to fin(1, grid = 0), 2 to fin(2, grid = 4)), mapOf(1 to fin(3, grid = null)), rounds = 2))
        assertEquals(4.0, c.leftStats.averageGrid!!, 1e-9)
        assertNull(c.rightStats.averageGrid)
    }

    @Test fun officialStandingsAreUsedAsPublishedNeverRebuiltFromRaces() {
        // Race points would give a more than b; official (dropped scores / different rules) says otherwise.
        val s = season(complete.results.getValue("a"), complete.results.getValue("b"),
            standings = mapOf("a" to H2HStanding(2, "92"), "b" to H2HStanding(1, "94.5")))
        val c = compare(s)
        assertEquals(2, c.leftStats.position); assertEquals("92", c.leftStats.points)
        assertEquals(1, c.rightStats.position); assertEquals("94.5", c.rightStats.points)
        // a driver missing from official standings has unavailable (not 0 / not P0) championship values
        val partial = compare(season(complete.results.getValue("a"), complete.results.getValue("b"), standings = mapOf("a" to H2HStanding(1, "10"))))
        assertEquals(1, partial.leftStats.position); assertNull(partial.rightStats.position); assertNull(partial.rightStats.points)
    }

    @Test fun onlyRoundsOfTheSelectedSeasonCountEvenIfStrayDataIsPresent() {
        // round 9 is not part of this season's calendar: it must not leak into any stat or H2H
        val s = season(mapOf(1 to fin(5), 9 to fin(1)), mapOf(1 to fin(6), 9 to fin(10)), rounds = 2,
            quali = mapOf("a" to mapOf(1 to 4, 9 to 1), "b" to mapOf(1 to 5, 9 to 2)))
        val c = compare(s)
        assertEquals(1, c.leftStats.starts); assertEquals(0, c.leftStats.wins); assertEquals(5, c.leftStats.bestFinish)
        assertEquals(H2HScore(1, 0, 1), c.raceScore); assertEquals(H2HScore(1, 0, 1), c.qualifyingScore)
        assertEquals(listOf(1), c.rounds.map { it.round })
    }

    @Test fun betterSideDirectionIsCorrectAndNeverHighlightsTiesOrUnavailable() {
        assertEquals(H2HSide.LEFT, betterSide(5, 3, lowerIsBetter = false))
        assertEquals(H2HSide.RIGHT, betterSide(5, 3, lowerIsBetter = true))
        assertEquals(H2HSide.LEFT, betterSide(2.5, 7.0, lowerIsBetter = true))
        assertNull(betterSide(3, 3, lowerIsBetter = true))
        assertNull(betterSide(null, 3, lowerIsBetter = true))
        assertNull(betterSide(3, null, lowerIsBetter = false))
        assertEquals(H2HSide.LEFT, betterPoints("100", "99.5"))
        assertEquals(H2HSide.RIGHT, betterPoints("9", "10")) // numeric, not string, comparison
        assertNull(betterPoints("10", "10.0")); assertNull(betterPoints(null, "10"))
    }

    @Test fun driverListHasNoDuplicatesAndFollowsOfficialStandings() {
        val s = H2HSeason(2024, listOf(b, a, a.copy(name = "Dup")), races(1), emptyMap(), null,
            mapOf("a" to H2HStanding(1, "1"), "b" to H2HStanding(2, "1")))
        assertEquals(listOf("a", "b"), s.ordered.map { it.id })
        assertEquals("a" to "b", defaultPair(s))
    }

    @Test fun withoutOfficialStandingsDefaultsAreTheRaceFrontRunnersButTheListStaysAlphabetical() {
        val c = H2HDriver("c", "Charlie Driver", null, null)
        val s = H2HSeason(2024, listOf(a, b, c), races(3), mapOf(
            "a" to mapOf(1 to fin(5), 2 to fin(6), 3 to fin(7)),
            "b" to mapOf(1 to fin(2), 2 to fin(3), 3 to fin(4)),
            "c" to mapOf(1 to fin(1), 2 to fin(1), 3 to fin(2))), null, null)
        assertEquals(listOf("a", "b", "c"), s.ordered.map { it.id })        // no standings: predictable alphabetical list
        assertEquals("c" to "b", defaultPair(s))                             // wins, then podiums
        assertEquals("c" to "b", reconcilePair(s, null, null))
        assertEquals("a" to "c", reconcilePair(s, "a", "nobody"))            // a valid pick is kept; the gap is filled by the best other driver
    }

    @Test fun selectionResetsInvalidDriversAndNeverProducesTheSameDriverTwice() {
        val s = H2HSeason(2024, listOf(a, b, H2HDriver("c", "Charlie", null, null)), races(1), emptyMap(), null, null)
        assertEquals("a" to "b", reconcilePair(s, "retired_in_this_season", null))
        assertEquals("a" to "b", reconcilePair(s, "a", "a"))
        assertEquals("c" to "a", reconcilePair(s, "c", "zzz"))
        assertEquals("b" to "c", reconcilePair(s, "b", "c"))
        assertEquals("b" to "a", selectDriver(s, H2HSide.LEFT, "b", "a", "b"))   // picking the other side's driver swaps
        assertEquals("b" to "a", selectDriver(s, H2HSide.RIGHT, "a", "a", "b"))
        assertEquals("c" to "b", selectDriver(s, H2HSide.LEFT, "c", "a", "b"))
        assertEquals("a" to "b", selectDriver(s, H2HSide.LEFT, "unknown", "a", "b"))
        assertNull(compareHeadToHead(s, "a", "a")) // same driver on both sides is never compared
        assertNull(compareHeadToHead(s, "a", "nobody"))
    }
}
