package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

class HomeSelectionTest {
    private val now = LocalDateTime.of(2026, 10, 23, 12, 0)
    private fun race(id: Int, time: LocalDateTime, status: SessionStatus = SessionStatus.SCHEDULED, sessions: List<Session> = emptyList()) = Race(
        id, "Race $id", "Race", "Country", "City", "Austin", 56, 5.5, 2012,
        time, 0, "", false, "", 0, "", id, status, sessions
    )

    @Test fun upcomingSelectionSkipsCancelledAndCompletedRounds() {
        val done = race(1, now.minusDays(2), SessionStatus.COMPLETED)
        val cancelled = race(2, now.plusDays(1), SessionStatus.CANCELLED)
        val next = race(3, now.plusDays(3))
        assertEquals(next, nextHomeRace(listOf(next, cancelled, done), now))
    }
    @Test fun seasonEndShowsLastNonCancelledRound() {
        val done = race(1, now.minusDays(2), SessionStatus.COMPLETED)
        assertEquals(done, nextHomeRace(listOf(done, race(2, now.plusDays(1), SessionStatus.CANCELLED)), now))
        assertNull(nextHomeRace(emptyList(), now))
        assertNull(nextHomeRace(listOf(race(1, now, SessionStatus.CANCELLED)), now))
    }
    @Test fun sessionSelectionUsesClockAndExcludesCancellation() {
        val old = Session("Practice 1", now.minusHours(3))
        val cancelled = Session("Practice 2", now.minusMinutes(10), status = SessionStatus.CANCELLED)
        val live = Session("Qualifying", now.minusMinutes(5))
        val future = Session("Race", now.plusDays(1))
        val weekend = race(1, now.plusDays(1), sessions = listOf(future, cancelled, live, old))
        assertEquals(live, nextHomeSession(weekend, now))
        assertEquals(future, nextHomeSession(weekend, now.plusHours(2)))
        assertNull(nextHomeSession(weekend, now.plusDays(2)))
    }
}
