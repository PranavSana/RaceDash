package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class HomeChampionshipTest {
    @Test fun driverGapMatchesQaExamples() {
        assertEquals("+102 over Russell", homeDriverGap(340f, 238f, "Russell"))
        assertEquals("+134 over Ferrari", homeConstructorGap("578", "444", "Ferrari"))
    }

    @Test fun fractionalGapIsExactNotFloatNoise() {
        // 340.3f - 238.1f is 102.19998 in float arithmetic; decimal subtraction keeps 102.2.
        assertEquals("+102.2 over Russell", homeDriverGap(340.3f, 238.1f, "Russell"))
        assertEquals("+0.5 over Piastri", homeDriverGap(100.5f, 100f, "Piastri"))
    }

    @Test fun commaGroupedGapIsParsed() {
        assertEquals("+1220 over Ferrari", homeConstructorGap("2,444", "1,224", "Ferrari"))
    }

    @Test fun levelAndUnavailableNeverInventAGap() {
        assertEquals("Level with Norris", homeDriverGap(200f, 200f, "Norris"))
        assertEquals("Gap unavailable", homeDriverGap(Float.NaN, 100f, "Norris"))
        assertEquals("Gap unavailable", homeDriverGap(100f, 101f, "Norris"))
        assertEquals("Gap unavailable", homeConstructorGap("—", "100", "Ferrari"))
        assertEquals("Gap unavailable", homeConstructorGap("100", "", "Ferrari"))
    }

    @Test fun labelStaysOnOneLineWhenItAlreadyFits() {
        val width = { size: Float, spacing: Float -> 12 * (size * .66f + spacing) }
        assertEquals(10f to 1f, fitHomeLabel(width, available = 200f))
    }

    @Test fun labelTightensTrackingBeforeShrinking() {
        val width = { size: Float, spacing: Float -> 12 * (size * .66f + spacing) }
        // 10sp/1sp = 91.2 ; 10sp/.4sp = 84 -> tracking alone is enough.
        assertEquals(10f to .4f, fitHomeLabel(width, available = 85f))
    }

    @Test fun labelShrinksButNeverBelowFloor() {
        val width = { size: Float, spacing: Float -> 12 * (size * .66f + spacing) }
        val (size, _) = fitHomeLabel(width, available = 70f)
        assertTrue(size < 10f && size >= 8f)
        assertEquals(8f to .4f, fitHomeLabel(width, available = 10f))
    }
}
