package com.sana.racedash

import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.data.StintData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RaceChartsTest {
    @Test fun movement_isPlacesGainedSinceLastRound() {
        assertEquals(2, DriverStanding(3, "HAM", "", "", "0", "0", positionStart = 5).movement)
        assertEquals(-1, DriverStanding(4, "NOR", "", "", "0", "0", positionStart = 3).movement)
        assertEquals(0, DriverStanding(4, "NOR", "", "", "0", "0").movement) // unknown start
    }

    @Test fun compoundTrend_slopeMatchesSyntheticDegradation() {
        // 20 laps, +0.1 s per lap into the stint, plus a slow pit lap that must be ignored
        val laps = List(20) { 90.0 + 0.1 * (it % 20) }.toMutableList().also { it[9] = 130.0 }
        val stint = StintData(driverCode = "VER", compound = "MEDIUM", lapStart = 2, lapEnd = 20)
        val trend = compoundTrends(listOf(stint), listOf(DriverLapTimes("VER", "Red Bull Racing", laps))).single()
        assertEquals("MEDIUM", trend.first)
        assertTrue("slope ${trend.second}", kotlin.math.abs(trend.second - 0.1) < 0.02)
    }

    @Test fun lapLabel_formatsMinutes() {
        assertEquals("1:31.743", lapLabel(91.743))
        assertEquals("2:00.000", lapLabel(119.9996)) // rounds up into the next minute
    }
}
