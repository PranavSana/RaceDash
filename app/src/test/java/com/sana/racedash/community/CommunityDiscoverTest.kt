package com.sana.racedash.community

import com.sana.racedash.data.ArchiveRace
import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class CommunityDiscoverTest {
    private val today = LocalDate.of(2026, 9, 5)
    private val italian = race(1971, 9, LocalDate.of(1971, 9, 5))
    private val british = race(1950, 1, LocalDate.of(1950, 5, 13))
    private val regular = race(2000, 2, LocalDate.of(2000, 9, 5))

    @Test fun anniversaryKeepsEveryMatchingCompletedRaceAndFallbackHasItsOwnDate() {
        val races = listOf(italian, british, regular, regular.copy(identity = RaceIdentity(2001, 2), completed = false))
        val anniversary = communityArchive(races, today)
        assertTrue(anniversary.anniversary)
        assertEquals(setOf(italian.id, regular.id), anniversary.daily.map { it.id }.toSet())
        val fallback = communityArchive(races, today.plusDays(1))
        assertFalse(fallback.anniversary)
        assertTrue(fallback.daily.isNotEmpty())
        assertTrue(fallback.daily.all { it.date.dayOfMonth != 6 })
    }

    @Test fun collectionsResolveCanonicalIdsAndSurpriseStaysInTheCompletedClassics() {
        val incompleteClassic = race(1982, 13, LocalDate.of(1982, 8, 15), completed = false)
        val collections = communityArchive(listOf(italian, british, regular, incompleteClassic), today).collections
        val classics = collections.single { it.editorial == CommunityEditorial.CLASSICS }
        assertEquals(listOf(british.id, italian.id), classics.races.map { it.id })
        assertEquals(italian.id, classics.randomClassic(today, british.id, Random(7)))
        assertEquals(british.id, classics.randomClassic(today, italian.id, Random(7)))
        assertTrue(communityArchive(emptyList(), today).collections.isEmpty())
    }

    private fun race(year: Int, round: Int, date: LocalDate, completed: Boolean = true) = ArchiveRace(
        RaceIdentity(year, round), "Grand Prix $year", date, "Circuit", "Location", completed, emptyList()
    )
}
