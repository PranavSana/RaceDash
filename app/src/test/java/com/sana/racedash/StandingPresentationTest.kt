package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class StandingPresentationTest {
    @Test fun missingAndInvalidPointsNeverBecomeZero() {
        listOf(null, "", "—", "NaN", "Infinity", "unknown").forEach {
            assertEquals("—", standingPointsLabel(it))
            assertNull(standingGapLabel(it, "100"))
            assertNull(standingGapLabel("10", it))
        }
        assertEquals("0", standingPointsLabel("0"))
    }

    @Test fun officialPointsKeepFractionsAndLargeValues() {
        assertEquals("1234.5", standingPointsLabel(" 1,234.50 "))
        assertEquals("1000", standingPointsLabel("1000.0"))
        assertEquals("-0.5", standingPointsLabel("-0.5"))
    }

    @Test fun gapsDistinguishTiesAndNeverShowNegativeDeficits() {
        assertEquals("Level on points", standingGapLabel("100.0", "100"))
        assertEquals("0.3 behind", standingGapLabel("100.1", "100.4"))
        assertEquals("1000 behind", standingGapLabel("0", "1,000"))
        assertNull(standingGapLabel("101", "100"))
    }
}
