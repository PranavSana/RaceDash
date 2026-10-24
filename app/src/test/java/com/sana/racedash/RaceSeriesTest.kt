package com.sana.racedash

import com.sana.racedash.data.RaceResult
import org.junit.Assert.*
import org.junit.Test

class RaceSeriesTest {
    private fun result(position: Int, status: String) = RaceResult(position, "VER", "Max", "Red Bull", "", "0", 1, status)

    @Test fun driverStatusesRemainGapsWithTheirMetadata() {
        listOf("DNF", "DNS", "DSQ", "NC").forEach { status ->
            val point = driverSeriesPoint(7, "Monaco", result(20, status))
            assertNull(point.value)
            assertEquals(status, point.valueLabel)
            assertEquals("Round 7 · Monaco · $status", point.description)
        }
        assertNull(driverSeriesPoint(7, "Monaco", result(0, "Finished")).value)
        assertEquals(1f, driverSeriesPoint(7, "Monaco", result(1, "Finished")).value)
        val selected = driverSeriesPoint(12, "Monza", result(3, "Finished"))
        assertEquals("R12 · Monza", selected.title)
        assertEquals("P3", selected.valueLabel)
    }

    @Test fun seriesOrdersRoundsAndKeepsMissingRounds() {
        val series = orderedSeriesPoints(
            listOf(teamSeriesPoint(4, "Japan", 12.0), teamSeriesPoint(2, "China", 0.0)),
            mapOf(2 to "China", 3 to "Australia", 4 to "Japan", 5 to "Bahrain")
        )
        assertEquals(listOf(2, 3, 4, 5), series.map { it.round })
        assertEquals(listOf(0f, null, 12f, null), series.map { it.value })
        assertEquals("Australia", series[1].raceName)
        assertEquals("Bahrain", series.last().raceName)
        assertEquals("0 pts", series.first().valueLabel)
        assertEquals("No result published", series[1].valueLabel)
    }

    @Test fun emptyAndSingleRoundRemainUsable() {
        assertTrue(orderedSeriesPoints(emptyList(), emptyMap()).isEmpty())
        val point = teamSeriesPoint(8, "Monaco", 4.5)
        assertEquals(listOf(point), orderedSeriesPoints(listOf(point), emptyMap()))
        assertEquals("4.5 pts", point.valueLabel)
        assertNull(teamSeriesPoint(8, "Monaco", Double.NaN).value)
        assertNull(teamSeriesPoint(8, "Monaco", null).value)
    }
}
