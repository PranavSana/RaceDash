package com.sana.racedash

import com.sana.racedash.data.ArchiveRace
import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CircuitSummaryTest {
    private fun race(year: Int, ref: String?, outline: String? = null) =
        ArchiveRace(RaceIdentity(year, 5), "British Grand Prix", LocalDate.of(year, 7, 1), "Circuit $ref", "", true, emptyList(), outline, ref, "UK")

    @Test fun editionsMergeOnceAndKeepTheNewestKnownLayout() {
        val rows = circuitSummaries(listOf(race(1955, "b"), race(1962, "b", "old"), race(1962, "b", "old"), race(2026, "a", "new"), race(1990, null)))
        assertEquals(listOf("a", "b"), rows.map { it.ref })
        assertEquals(listOf(1, 2), rows.map { it.races })
        assertEquals(CircuitSummary("b", "Circuit b", "UK", 2, 1955, 1962, "old"), rows[1])
    }
    @Test fun aRelocatedGrandPrixDoesNotRenameItsHostCountry() =
        assertEquals("Malaysia", circuitSummaries(listOf(race(2016, "s").copy(country = "Malaysia"), race(2017, "s").copy(country = "Malaysia"), race(2026, "s").copy(country = "Bahrain"))).single().country)
}
