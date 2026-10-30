package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProfileRepositoryTest {
    private fun asset(path: String) = File("src/main/assets/$path").readText()
    @Test fun constructionIsLazyAndRetiredCodeLessProfileIsCompleteOffline() = runBlocking {
        var reads = 0
        var network = 0
        val repo = ProfileRepository({ reads++; asset(it) }, { _, _, _ -> network++; error("offline") })
        assertEquals(0, reads)
        val states = repo.profile(ProfileKind.DRIVER, "prost").toList()
        val prost = states.last()
        assertTrue(prost.complete)
        assertEquals(4, prost.championships)
        assertEquals(51, prost.wins)
        assertEquals(106, prost.podiums)
        assertEquals(13, prost.seasons.size)
        assertEquals(0, network)
        assertEquals("prost", repo.resolveDriver("Alain PROST").id)
        assertEquals("prost", repo.resolveDriver("A source display alias", "prost").id)
    }
    @Test fun modernFailureRetainsBundledHistoryAndIsExplicitlyPartial() = runBlocking {
        var calls = 0
        val repo = ProfileRepository(::asset, { _, _, _ -> calls++; error("offline") })
        val states = repo.profile(ProfileKind.DRIVER, "max_verstappen").toList()
        assertTrue(states.first().loading)
        assertFalse(states.last().complete)
        assertFalse(states.last().loading)
        assertNotNull(states.last().message)
        assertEquals(2022, states.last().seasons.maxOf { it.year })
        assertEquals(2, states.last().championships)
        assertEquals(1, calls)
    }
    @Test fun progressiveSeasonsAreSharedAcrossProfilesAndNeverFetchedAtStartup() = runBlocking {
        var calls = 0
        val repo = ProfileRepository(::asset, { year, _, _ ->
            calls++
            val record = CareerSeason(year, 1, "100.5", wins=1, podiums=2, qualifyingFirsts=1, entries=3, source="openf1")
            ModernCareerSeason(year, mapOf("max_verstappen" to record), mapOf("red_bull" to record), emptyMap(), emptyMap())
        })
        assertEquals(0, calls)
        val max = repo.profile(ProfileKind.DRIVER, "max_verstappen").toList()
        assertEquals(listOf(8,9,10,11), max.map { it.seasons.size })
        assertTrue(max.last().complete)
        assertEquals(3, calls)
        assertTrue(repo.profile(ProfileKind.CONSTRUCTOR, "red_bull").toList().last().complete)
        assertEquals(3, calls)
    }
    @Test fun earlyConstructorParticipationHasNoChampionshipAndFactsAreContextual() = runBlocking {
        val repo = ProfileRepository(::asset, { _, _, _ -> error("no network") })
        val profile = repo.profile(ProfileKind.CONSTRUCTOR, "alta").toList().last()
        assertTrue(profile.complete)
        assertEquals(0, profile.championships)
        assertNull(profile.bestChampionshipPosition)
        assertTrue(profile.seasons.all { it.year < 1958 && it.position == null })
        val tyrrell = repo.profile(ProfileKind.CONSTRUCTOR, "tyrrell").toList().last()
        assertTrue(tyrrell.facts.isNotEmpty())
        assertTrue(tyrrell.facts.flatMap { it.sources }.all { it.url.startsWith("https://") })
    }
    @Test fun activeSeasonUsesBffAndOngoingP1IsNotAnExtraTitle() = runBlocking {
        var calls = 0
        val repo = ProfileRepository(::asset, { _, _, _ -> calls++; error("offline") })
        val baseline = repo.profile(ProfileKind.DRIVER, "hamilton").toList().last()
        val driver = DashboardStanding(1, 100.5f, "Lewis", "Hamilton", "ferrari", "Ferrari", "HAM")
        val result = RaceResult(1, "HAM", "Lewis Hamilton", "Ferrari", "1:00", "25", 1, "Finished")
        val race = Race(1, "Test GP", "Test", "UK", "Test", "Test", 50, 5.0, 1950,
            java.time.LocalDateTime.of(2026, 1, 1, 12, 0), 0, "1 Jan", false, "", 2025, "", 1,
            SessionStatus.COMPLETED)
        val scheduled = race.copy(id = 2, round = 2, status = SessionStatus.SCHEDULED)
        val enriched = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race, scheduled),
            mapOf(1 to RoundResults(raceResults = listOf(result), qualiResults = listOf(QualiResult(1, "HAM", "Lewis Hamilton", "Ferrari")))))
        assertTrue(enriched.active)
        assertEquals(baseline.championships, enriched.championships)
        assertEquals("100.5", enriched.seasons.last().points)
        assertEquals("bff", enriched.seasons.last().source)
        assertFalse(enriched.seasons.last().completed)
        assertEquals("ferrari", enriched.seasons.last().teams.single().id)
        assertEquals(1, enriched.seasons.last().wins)
        assertEquals(1, calls)
        val missing = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race, scheduled), emptyMap())
        assertNull(missing.seasons.last().wins)
        assertNotNull(missing.message)
        val final = repo.withCurrent(baseline, listOf(driver), emptyList(), listOf(race), mapOf(1 to RoundResults(raceResults = listOf(result))))
        assertEquals(baseline.championships + 1, final.championships)
    }

    @Test fun unavailableCurrentCalendarNeverCreatesZeroCareerMetricsAndMissingStandingKeepsCurrentSurface() = runBlocking {
        val repo = ProfileRepository(::asset, { _, _, _ -> error("offline") })
        val baseline = repo.profile(ProfileKind.DRIVER, "hamilton").toList().last()
        val standing = DashboardStanding(1, 100.5f, "Lewis", "Hamilton", "ferrari", "Ferrari", "HAM")
        val withoutCalendar = repo.withCurrent(baseline, listOf(standing), emptyList(), emptyList(), emptyMap())
        assertNull(withoutCalendar.seasons.last().wins)
        assertNull(withoutCalendar.seasons.last().podiums)
        assertNull(withoutCalendar.seasons.last().qualifyingFirsts)
        val withoutStanding = repo.withCurrent(baseline, emptyList(), emptyList(), emptyList(), emptyMap())
        assertTrue(withoutStanding.active)
        assertNull(withoutStanding.seasons.last().position)
        assertNull(withoutStanding.seasons.last().points)
        assertNull(withoutStanding.seasons.last().wins)
        val retired = repo.profile(ProfileKind.DRIVER, "prost").toList().last()
        assertFalse(repo.withCurrent(retired, emptyList(), emptyList(), emptyList(), emptyMap()).active)
    }
    @Test fun partialRefreshDoesNotReplacePreviouslyCompleteSharedCareerAggregate() = runBlocking {
        var partial = false
        val repo = ProfileRepository(::asset, { year, _, _ ->
            val record = CareerSeason(year, 1, "100", wins = if (partial) null else 1, source = "openf1")
            ModernCareerSeason(year, mapOf("max_verstappen" to record), mapOf("red_bull" to record), emptyMap(), emptyMap(), if(partial) "Incomplete result coverage" else null)
        })
        assertEquals(38, repo.profile(ProfileKind.DRIVER, "max_verstappen").toList().last().wins)
        partial = true
        repo.profile(ProfileKind.DRIVER, "max_verstappen", refresh=true).toList()
        assertEquals(38, repo.profile(ProfileKind.DRIVER, "max_verstappen").toList().last().wins)
    }

}
