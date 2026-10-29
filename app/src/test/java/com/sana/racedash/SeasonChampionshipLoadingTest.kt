package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class SeasonChampionshipLoadingTest {
    private fun season(completed: Boolean) = CatalogSeason(2026, listOf(CatalogRace(
        RaceIdentity(2026, 1), "Australian Grand Prix", LocalDate.of(2026, 3, 8),
        CatalogCircuit(null, "Albert Park", "Melbourne", "Australia"), RaceCatalogSource.BFF, completed, meetingKey = 100)))

    @Test fun failedStandingsAreLocalizedAndRetryRefreshesSelectedSnapshot() = runBlocking {
        val calendar = season(true)
        val retries = MutableStateFlow(0)
        var calls = 0
        val states = championshipStates(flowOf(Result.Success(calendar)), flowOf(2026), retries) { selected, refresh ->
            assertSame(calendar, selected)
            calls++
            if (calls == 1) { assertFalse(refresh); throw IOException("beta unavailable") }
            assertTrue(refresh)
            SeasonChampionship(2026, true, emptyList(), emptyList())
        }.onEach { if (it is Result.Error) retries.value = 1 }.take(4).toList()
        assertTrue(states[0] is Result.Loading)
        assertTrue(states[1] is Result.Error)
        assertTrue(states[2] is Result.Loading)
        assertTrue(states[3] is Result.Success)
        assertEquals(2, calls)
        assertEquals("Australian Grand Prix", calendar.races.single().name)
    }

    @Test fun staleSeasonAndUnavailableCalendarNeverLoadWrongChampions() = runBlocking {
        var calls = 0
        val states = championshipStates(flowOf(Result.Success(season(true))), flowOf(2013), flowOf(0)) { _, _ ->
            calls++
            error("stale calendar must not load")
        }.toList()
        assertEquals(0, calls)
        assertEquals(listOf(Result.Loading), states)
    }

    @Test fun retryDoesNotDisableCacheForLaterSeasonSelections() = runBlocking {
        val selected = MutableStateFlow(2026)
        val calendars = MutableStateFlow<Result<CatalogSeason>>(Result.Success(season(true)))
        val retries = MutableStateFlow(0)
        val refreshed = mutableListOf<Boolean>()
        championshipStates(calendars, selected, retries) { value, refresh ->
            refreshed += refresh
            if (refreshed.size == 1) throw IOException("Retry once")
            SeasonChampionship(value.season, true, emptyList(), emptyList())
        }.onEach { state ->
            if (state is Result.Error) retries.value++
            if (state is Result.Success && state.data.season == 2026) {
                selected.value = 2025
                val earlier = season(true)
                calendars.value = Result.Success(earlier.copy(season = 2025, races = earlier.races.map { it.copy(identity = RaceIdentity(2025, it.round)) }))
            }
        }.filterIsInstance<Result.Success<SeasonChampionship>>().take(2).toList()
        assertEquals(listOf(false, true, false), refreshed)
    }

    @Test fun raceCompletionChangeTriggersLatestSnapshotWithoutCalendarMetadataNoise() = runBlocking {
        val calendar = MutableStateFlow<Result<CatalogSeason>>(Result.Success(season(false)))
        var calls = 0
        val states = championshipStates(calendar, flowOf(2026), flowOf(0)) { selected, _ ->
            calls++
            SeasonChampionship(2026, selected.races.all { it.completed }, emptyList(), emptyList())
        }.onEach { state ->
            if (state is Result.Success && !state.data.completed) calendar.value = Result.Success(season(true))
        }.take(4).toList()
        assertEquals(2, calls)
        assertFalse((states[1] as Result.Success).data.completed)
        assertTrue((states[3] as Result.Success).data.completed)
    }
}
