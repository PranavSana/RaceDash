package com.sana.racedash

import com.sana.racedash.data.*
import com.sana.racedash.ui.share.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ShareCardDataTest {
    private val race = Race(
        id = 3, name = "Japanese Grand Prix", shortName = "Japan", country = "Japan", city = "Suzuka", circuitName = "Suzuka Circuit",
        laps = 53, circuitLengthKm = 5.8, firstRaceYear = 1987, raceDateTime = LocalDateTime.of(2026, 4, 5, 14, 0), imageRes = 0,
        displayDate = "", isSprintWeekend = false, previousWinner = "", previousWinnerYear = 0, flagEmoji = "🇯🇵", round = 3)

    private fun rr(pos: Int, code: String, name: String, status: String = "Finished", grid: Int = 0) =
        RaceResult(pos, code, name, "Team $code", "", "0", grid, status)

    @Test fun racePodiumIsTheActualClassifiedTopThreeInOrderAndOptionalDataStaysAbsent() {
        val results = listOf(rr(4, "PIA", "Oscar Piastri"), rr(2, "NOR", "Lando Norris"), rr(0, "HAM", "Lewis Hamilton", "DSQ"),
            rr(3, "LEC", "Charles Leclerc"), rr(1, "VER", "Max Verstappen"), rr(2, "RUS", "George Russell", "DNF"))
        val data = requireNotNull(raceResultShareData(race, results, FastestLapData(1, "VER", "Max Verstappen", "Team VER", "1:27.123")))
        assertEquals(listOf("VER", "NOR", "LEC"), data.podium.map { it.code })           // not P4, not the DSQ, not the DNF listed as P2
        assertEquals("Max Verstappen · 1:27.123", data.fastestLap)
        assertEquals("2026 · Round 3", data.kicker)
        assertNull(raceResultShareData(race, results, FastestLapData(1, "VER", "Max Verstappen", "Team VER", ""))!!.fastestLap) // no lap time: omitted, not a placeholder
        assertNull(raceResultShareData(race, listOf(rr(0, "HAM", "Lewis Hamilton", "DNF")), null)) // nothing classified: no card offered
    }

    @Test fun driverResultShowsRealGridGainAndTheirOwnFastestLap() {
        val laps = listOf(FastestLapData(1, "VER", "Max Verstappen", "Team VER", "1:27.1"), FastestLapData(2, "NOR", "Lando Norris", "Team NOR", "1:27.4"))
        val data = driverResultShareData(race, rr(2, "NOR", "Lando Norris", grid = 5), points = 18.0, fastestLaps = laps)
        assertEquals("P2", data.hero); assertEquals("P5", data.started); assertEquals("P2", data.finished)
        assertEquals(3, data.positionsGained); assertEquals(18.0, data.points!!, 0.0); assertEquals("1:27.4", data.fastestLap)
        assertNull(driverResultShareData(race, rr(5, "LEC", "Charles Leclerc", grid = 5), 10.0, laps).fastestLap) // another driver's lap is never borrowed
    }

    @Test fun retiredOrUnknownGridDriversKeepStatusSemantics() {
        val dnf = driverResultShareData(race, rr(0, "NOR", "Lando Norris", "DNF", grid = 4), points = 0.0, fastestLaps = emptyList())
        assertEquals("DNF", dnf.hero); assertEquals("DNF", dnf.finished)       // the real status, never an invented finishing position
        assertNull(dnf.positionsGained); assertEquals("P4", dnf.started)
        val noGrid = driverResultShareData(race, rr(3, "LEC", "Charles Leclerc", grid = 0), points = 15.0, fastestLaps = emptyList())
        assertNull(noGrid.started); assertNull(noGrid.positionsGained)         // unknown grid is omitted, not P0 or +3
        assertNull(noGrid.fastestLap)
    }

    @Test fun headToHeadCardConsumesTheComparisonAndKeepsUnavailableValuesUnavailable() {
        val a = H2HDriver("a", "Alpha Driver", "ALP", "Red Bull"); val b = H2HDriver("b", "Bravo Driver", "BRA", "Mercedes")
        fun fin(p: Int) = H2HEntry(H2HOutcome.CLASSIFIED, p)
        val season = H2HSeason(2026, listOf(a, b), listOf(H2HRace(1, "R1"), H2HRace(2, "R2")),
            mapOf("a" to mapOf(1 to fin(1), 2 to fin(2)), "b" to mapOf(1 to fin(2), 2 to fin(1))), null,
            standings = mapOf("a" to H2HStanding(1, "50"))) // only Alpha has an official standing
        val comparison = requireNotNull(compareHeadToHead(season, "a", "b"))
        val card = headToHeadShareData(comparison)
        assertEquals(1 to 1, card.raceScore)
        assertEquals("Race H2H · 2 races", card.raceScoreCaption)
        val position = card.metrics.first { it.label == "Championship" }
        assertEquals("P1", position.left); assertNull(position.right); assertNull(position.better) // unavailable stays null, no highlight
        assertEquals(listOf("Championship", "Points", "Wins", "Podiums", "Avg finish"), card.metrics.map { it.label }) // no qualifying data: that row is omitted
        assertEquals("ALP", card.left.code); assertEquals("Bravo Driver", card.right.name)
    }

    @Test fun championshipSnapshotUsesOfficialOrderPointsAndGapsOnly() {
        fun s(pos: Int, pts: Float, last: String) = DashboardStanding(pos, pts, "First", last, "id$pos", "Team$pos", last.take(3).uppercase())
        val data = requireNotNull(driversChampionshipShareData(2026, listOf(s(3, 80f, "Three"), s(1, 100f, "One"), s(4, 70f, "Four"), s(2, 90.5f, "Two")), 18, 23))
        assertEquals(listOf("First One", "First Two", "First Three"), data.rows.map { it.name }) // official order, top three only
        assertEquals(listOf("100", "90.5", "80"), data.rows.map { it.points })
        assertEquals(listOf(null, "−9.5", "−20"), data.rows.map { it.gap })                       // plain arithmetic on official totals
        assertEquals("After round 18 of 23", data.footer)
        assertNull(driversChampionshipShareData(2026, emptyList(), 0, 0))
        assertNull(driversChampionshipShareData(2026, listOf(s(1, 10f, "One")), 1, 0)!!.footer)    // unknown round total is not invented
    }

    @Test fun raceCardCaptionIsTheExistingCanonicalRaceLink() {
        val caption = raceShareCaption(race)
        assertEquals(DeepLink.shareLink(DeepLinkTarget.Race(RaceIdentity(2026, 3))), caption.lines().last())
        assertTrue(caption.startsWith("Japanese Grand Prix — RaceDash 2026 Round 3"))
        assertFalse(caption.contains("null"))
    }
}
