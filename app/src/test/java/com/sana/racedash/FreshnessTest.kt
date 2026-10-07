package com.sana.racedash

import com.sana.racedash.ui.components.Freshness
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class FreshnessTest {
    private val now = Instant.parse("2026-10-07T12:00:00Z")

    @Test fun minutesSince_parsesNaiveUtcTimestamp() {
        assertEquals(12L, Freshness.minutesSince("2026-10-07T11:48:00.123456", now))
        assertEquals(0L, Freshness.minutesSince("2026-10-07T12:30:00", now)) // clock skew never goes negative
        assertNull(Freshness.minutesSince("", now))
        assertNull(Freshness.minutesSince("garbage", now))
    }

    @Test fun delayed_onlyAfterEightHours() {
        assertFalse(Freshness.isDelayed(6 * 60 + 30)) // the longest normal GitHub schedule gap seen
        assertTrue(Freshness.isDelayed(8 * 60))
    }

    @Test fun ago_formatting() {
        assertEquals("just now", Freshness.ago(1))
        assertEquals("45 min ago", Freshness.ago(45))
        assertEquals("5h ago", Freshness.ago(5 * 60 + 10))
        assertEquals("2d ago", Freshness.ago(2 * 24 * 60))
    }
}
