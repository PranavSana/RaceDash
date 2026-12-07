package com.sana.racedash.community

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CommunityTrackingTest {
    private val first = LocalDate.of(2024, 3, 2)
    private val replay = Viewing("replay", "2024-01-gp", first.plusDays(28), ViewingMode.REPLAY, "")
    private val live = Viewing("live", "2024-01-gp", first, ViewingMode.LIVE, "")
    private val attended = Viewing("attended", "2024-02-gp", first.plusMonths(1), ViewingMode.ATTENDED, "")

    @Test fun repeatsRemainInDiaryButCountOnceInProgress() {
        val tracking = TrackingSnapshot(listOf(live, attended, replay))
        assertEquals(listOf(attended, replay, live), tracking.diary)
        assertEquals(TrackingProgress(1, 2), tracking.progress(listOf("2024-01-gp", "2024-03-gp", "2024-01-gp")))
        assertEquals(mapOf(2024 to 2), tracking.stats(emptyMap()).seasons)
    }

    @Test fun statsUseViewingAndRaceDenominatorsSeparately() {
        val stats = TrackingSnapshot(listOf(live, attended, replay)).stats(mapOf(live.raceId to "Bahrain", attended.raceId to "Suzuka"))
        assertEquals(first, stats.first)
        assertEquals("Bahrain" to 2, stats.circuit)
        assertEquals(3, stats.total)
        assertEquals(1, stats.modes[ViewingMode.LIVE])
        assertEquals(1, stats.modes[ViewingMode.REPLAY])
        assertEquals(1, stats.modes[ViewingMode.ATTENDED])
    }

    @Test fun queueRequiresShieldUntilThatRaceIsLoggedOrRevealed() {
        val queue = listOf(QueuedRace(live.raceId, 1), QueuedRace(attended.raceId, 2))
        val tracking = TrackingSnapshot(listOf(live), queue)
        assertFalse(tracking.shielded(live.raceId))
        assertTrue(tracking.shielded(attended.raceId))
        assertFalse(tracking.shielded("2024-03-gp"))
        assertFalse(tracking.shielded(attended.raceId, setOf(attended.raceId)))
        assertTrue(tracking.shielded(attended.raceId, setOf(live.raceId)))
    }
}
