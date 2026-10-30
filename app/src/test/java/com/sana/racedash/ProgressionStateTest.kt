package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class ProgressionStateTest {
    @Test fun progressionFailureRemainsLocalizedAndDoesNotChangeCalendar() = runBlocking {
        val season=CatalogSeason(1993,emptyList())
        val calendar: Result<CatalogSeason> = Result.Success(season)
        val states=progressionStates(flowOf(calendar),flowOf(1993),flowOf(ProgressionCategory.DRIVERS),flowOf(0),
            flowOf(emptyMap<Int,RoundResults>() to Result.Loading),2026) { _,_,_,_,_ -> error("beta unavailable") }.toList()
        assertSame(Result.Loading,states.first())
        assertTrue(states.last() is Result.Error)
        assertEquals(season,(calendar as Result.Success).data)
    }
    @Test fun staleSeasonNeverLoadsAndExplicitRetryBypassesCache() = runBlocking {
        var calls=0
        progressionStates(flowOf(Result.Success(CatalogSeason(2013,emptyList()))),flowOf(1993),flowOf(ProgressionCategory.CONSTRUCTORS),flowOf(0),
            flowOf(emptyMap<Int,RoundResults>() to Result.Loading),2026) { _,_,_,_,_ -> calls++; error("must not load") }.toList()
        assertEquals(0,calls)
        var refresh=false
        val states=progressionStates(flowOf(Result.Success(CatalogSeason(1993,emptyList()))),flowOf(1993),flowOf(ProgressionCategory.CONSTRUCTORS),flowOf(1),
            flowOf(emptyMap<Int,RoundResults>() to Result.Loading),2026) { season,category,_,_,force ->
            refresh=force; ChampionshipProgression(season.season,category,emptyList(),emptyList(),true)
        }.toList()
        assertTrue(refresh)
        assertTrue(states.last() is Result.Success)
    }
}
