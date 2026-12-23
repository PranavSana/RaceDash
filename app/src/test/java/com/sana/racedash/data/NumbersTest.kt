package com.sana.racedash.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class NumbersTest {
    @Test fun figuresIgnoreThePhoneLocale() {
        val before = Locale.getDefault()
        try {
            listOf("de", "ar-EG", "hi-IN").forEach {
                Locale.setDefault(Locale.forLanguageTag(it))
                assertEquals("1:03.456", com.sana.racedash.lapLabel(63.456))
                assertEquals("12.5", recapNumber(12.5))
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun shortenedRacesKeepHalfPoints() {
        val win = RaceResult(position = 1, driverCode = "VER", driverName = "Max Verstappen", team = "Red Bull", time = "", points = "0", grid = 3, status = "Finished")
        assertEquals(25.0, racePoints(win), 0.0)
        assertEquals(8.0, sprintPoints(win), 0.0)
        assertEquals(12.5, racePoints(win.copy(officialPoints = 12.5)), 0.0)
        assertEquals(0.0, racePoints(win.copy(status = "DNF", position = 20)), 0.0)
    }

    @Test fun awardsPickTheRightWeekend() {
        fun row(position: Int, code: String, time: String, grid: Int) = RaceResult(position, code, "Driver $code", "Ferrari", time, "0", grid, "Finished")
        val awards = computeSeasonAwards(mapOf(
            1 to RoundResults(raceResults = listOf(row(1, "AAA", "WINNER", 1), row(2, "BBB", "+4.200", 9))),
            2 to RoundResults(raceResults = listOf(row(1, "BBB", "WINNER", 2), row(2, "AAA", "+0.250s", 1)), sprintResults = listOf(row(1, "BBB", "WINNER", 1)))
        ), emptyList()).associateBy { it.title }
        assertEquals("0.250s", awards.getValue("Closest finish").value)
        assertEquals("33 pts", awards.getValue("Best weekend").value)
        assertEquals("P9 to P2 · Round 1", awards.getValue("Biggest climb").detail)
        assertEquals(null, awards["Speed king"])
    }
}
