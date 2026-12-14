package com.sana.racedash.community

import com.sana.racedash.data.CatalogCircuit
import com.sana.racedash.data.CatalogRace
import com.sana.racedash.data.RaceCatalogSource
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.utcRaceDate
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CommunityTrackingTest {
    private val first = LocalDate.of(2024, 3, 2)
    private val replay = Viewing("replay", "2024-01-gp", first.plusDays(28), ViewingMode.REPLAY, "")
    private val live = Viewing("live", "2024-01-gp", first, ViewingMode.LIVE, "")
    private val attended = Viewing("attended", "2024-02-gp", first.plusMonths(1), ViewingMode.ATTENDED, "")

    @Test fun diaryRetryPreservesHistoryAndShieldUntilTheServerConfirmsEmpty() {
        val saved = TrackingSnapshot(listOf(live), listOf(QueuedRace(attended.raceId, 1)))
        val existing = TrackingState(uid = "viewer", snapshot = saved)
        val denied = existing.withRead("viewer", CommunityLoad.Failed("Denied"))
        assertEquals("Denied", denied.readError)
        assertSame(saved, denied.snapshot)
        val retry = denied.withRead("viewer", CommunityLoad.Loading)
        assertNull(retry.readError)
        val cache = retry.withRead("viewer", CommunityLoad.Ready(TrackingSnapshot(fromCache = true)))
        assertSame(saved, cache.snapshot)
        assertTrue(cache.obscured(attended.raceId))
        val confirmed = cache.withRead("viewer", CommunityLoad.Ready(TrackingSnapshot()))
        assertFalse(confirmed.obscured(attended.raceId))
        assertTrue(confirmed.snapshot!!.viewings.isEmpty())
    }

    @Test fun staleAccountCannotSupplyDiaryOrErrorsAndLateConnectionRecovers() {
        val empty = TrackingState(uid = "viewer")
        val ready = CommunityLoad.Ready(TrackingSnapshot(listOf(live)))
        assertSame(empty, empty.withRead("previous", ready))
        assertSame(empty, empty.withRead("previous", CommunityLoad.Failed("Denied")))
        val waiting = empty.withRead("viewer", CommunityLoad.Failed("Waiting"))
        assertSame(waiting, waiting.withRead("viewer", CommunityLoad.Ready(TrackingSnapshot(fromCache = true))))
        val confirmed = waiting.withRead("viewer", ready)
        assertNull(confirmed.readError)
        assertEquals(listOf(live), confirmed.snapshot?.diary)
        val deleted = confirmed.withRead("viewer", CommunityLoad.Ready(TrackingSnapshot(fromCache = true, pending = true)))
        assertTrue(deleted.snapshot!!.viewings.isEmpty())
    }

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

    @Test fun cachedSnapshotProtectsOnlyUnwatchedQueuedRaces() {
        val snapshot = TrackingSnapshot(
            viewings = listOf(live),
            queue = listOf(QueuedRace(live.raceId, 1), QueuedRace(attended.raceId, 2)),
            fromCache = true
        )
        val state = TrackingState(uid = "viewer", snapshot = snapshot, showUnconfirmed = true)
        assertTrue(state.obscured(attended.raceId, protectUnknown = false))
        assertFalse(state.obscured(live.raceId))
        assertFalse(state.obscured("2024-03-gp"))
        val revealed = state.copy(revealed = setOf(attended.raceId))
        assertTrue(revealed.obscured(attended.raceId))
        assertFalse(revealed.obscured(attended.raceId, allowReveal = true))
        assertFalse(state.copy(snapshot = TrackingSnapshot(fromCache = true)).obscured(attended.raceId))
    }

    @Test fun loadingOnlyProtectsCommunityAndOffersAnExplicitBypass() {
        val state = TrackingState(uid = "viewer")
        assertTrue(state.obscured(live.raceId))
        assertFalse(state.obscured(live.raceId, protectUnknown = false))
        assertFalse(state.copy(showUnconfirmed = true).obscured(live.raceId))
        assertFalse(TrackingState().obscured(live.raceId))
    }

    @Test fun viewingDateAllowsPreviousLocalDayAndBoundsLiveAndAttended() {
        val today = first.plusDays(30)
        for (mode in listOf(ViewingMode.LIVE, ViewingMode.ATTENDED)) {
            assertNull(viewingDateError(first, first.minusDays(1), mode, today))
            assertNull(viewingDateError(first, first.plusDays(1), mode, today))
            assertEquals(ViewingDateError.DATE, viewingDateError(first, first.minusDays(2), mode, today))
            assertEquals(ViewingDateError.MODE, viewingDateError(first, first.plusDays(2), mode, today))
        }
        assertNull(viewingDateError(first, today, ViewingMode.REPLAY, today))
        assertEquals(ViewingDateError.DATE, viewingDateError(first, today.plusDays(1), ViewingMode.REPLAY, today))
        val oldEntry = live.copy(watchedOn = today)
        assertNull(viewingDateError(first, today, ViewingMode.LIVE, today, oldEntry))
        assertEquals(ViewingDateError.MODE, viewingDateError(first, today.minusDays(1), ViewingMode.LIVE, today, oldEntry))
    }

    @Test fun rawRaceStartPreservesCanonicalUtcDay() {
        val raceDate = LocalDate.of(2024, 11, 24)
        assertEquals(raceDate, utcRaceDate("2024-11-23T22:00:00-08:00"))
        assertEquals(raceDate, utcRaceDate("2024-11-24T06:00:00"))
        assertEquals(raceDate, utcRaceDate("2024-11-24T16:00:00+10:00"))
        assertNull(viewingDateError(raceDate, raceDate.minusDays(1), ViewingMode.ATTENDED, raceDate.minusDays(1)))
    }

    @Test fun hiddenRankKeepsItsSlotWithoutRaceDetails() {
        fun race(round: Int) = CommunityRace(
            CatalogRace(RaceIdentity(2024, round), "Race $round", first,
                CatalogCircuit(null, "Circuit $round", "", ""), RaceCatalogSource.OPENF1, true),
            0, 4.5, 3, 1
        )
        val races = (1..3).map(::race)
        val ranks = rankingSlots(races) { it == races[1].id }
        assertEquals(listOf(1, 2, 3), ranks.map { it.rank })
        assertEquals(listOf(races[0], null, races[2]), ranks.map { it.race })
    }
}
