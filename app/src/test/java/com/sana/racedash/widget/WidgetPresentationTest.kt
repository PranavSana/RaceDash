package com.sana.racedash.widget

import org.junit.Assert.*
import org.junit.Test

class WidgetPresentationTest {
    @Test fun countdownNeverSuggestsMinutePrecisionOrGoesNegative() {
        assertEquals("2 days", widgetCountdown(172800000, 0))
        assertEquals("Under 1 day", widgetCountdown(3599999, 0))
        assertEquals("Start time reached", widgetCountdown(0, 1))
    }
    @Test fun officialPointsKeepFractionsAndMissingStaysUnavailable() {
        assertEquals("12.5", widgetPoints("12.50"))
        assertEquals("0", widgetPoints("0"))
        assertEquals("-15", widgetPoints("-15"))
        assertEquals("—", widgetPoints(null))
        assertEquals("—", widgetPoints("NaN"))
    }
    @Test fun largeFontsAndSmallHostsReduceRows() {
        assertTrue(widgetRowCount(180f, 1f, true) > widgetRowCount(180f, 1.5f, true))
        assertEquals(1, widgetRowCount(80f, 1.5f, false))
        assertEquals(5, widgetRowCount(300f, 1f, false))
        assertEquals(4, widgetRowCount(224f, 1f, false, secondary = true))
    }
}
