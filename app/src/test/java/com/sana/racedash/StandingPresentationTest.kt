package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class StandingPresentationTest {
    @Test fun missingAndInvalidPointsNeverBecomeZero() {
        listOf(null, "", "—", "NaN", "Infinity", "unknown").forEach {
            assertEquals("—", standingPointsLabel(it))
        }
        assertEquals("0", standingPointsLabel("0"))
    }

    @Test fun officialPointsKeepFractionsAndLargeValues() {
        assertEquals("1234.5", standingPointsLabel(" 1,234.50 "))
        assertEquals("1000", standingPointsLabel("1000.0"))
        assertEquals("-0.5", standingPointsLabel("-0.5"))
    }

}
