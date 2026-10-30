package com.sana.racedash

import com.sana.racedash.data.*
import org.junit.Assert.*
import org.junit.Test

class CareerIdentityTest {
    private fun resolver() = ProfileIdentityResolver(
        listOf(ProfileIdentity("prost", "Alain Prost"), ProfileIdentity("max_verstappen", "Max Verstappen", "VER"),
            ProfileIdentity("albon", "Alexander Albon", "ALB"), ProfileIdentity("zhou", "Guanyu Zhou", "ZHO"), ProfileIdentity("hulkenberg", "Nico Hülkenberg", "HUL")),
        listOf(ProfileIdentity("red_bull", "Red Bull"), ProfileIdentity("renault", "Renault"), ProfileIdentity("alpine", "Alpine"),
            ProfileIdentity("force_india", "Force India"), ProfileIdentity("racing_point", "Racing Point"), ProfileIdentity("aston_martin", "Aston Martin")))

    @Test fun historicalNamesWithoutCodesRemainCanonicalAcrossModernFormatting() {
        assertEquals("prost", resolver().driver("Alain PROST").id)
        assertEquals("max_verstappen", resolver().driver("Max VERSTAPPEN").id)
        assertEquals("albon", resolver().driver("Alex Albon").id)
        assertEquals("zhou", resolver().driver("ZHOU Guanyu").id)
        assertEquals("hulkenberg", resolver().driver("Nico Hulkenberg").id)
    }
    @Test fun newEntrantsUseNameIdentityNotNumberAndKnownAliasesRemainStable() {
        assertEquals("modern-oscar-piastri", resolver().driver("Oscar PIASTRI").id)
        assertEquals(resolver().driver("Andrea Kimi Antonelli").id, resolver().driver("Kimi ANTONELLI").id)
        assertThrows(IllegalArgumentException::class.java) { resolver().driver("  ") }
    }
    @Test fun constructorBrandAliasesNeverCollapseFactoryLineages() {
        assertEquals("red_bull", resolver().constructor("Red Bull Racing").id)
        assertEquals("aston_martin", resolver().constructor("Aston Martin").id)
        assertEquals("force_india", resolver().constructor("Force India").id)
        assertEquals("racing_point", resolver().constructor("Racing Point").id)
        assertNotEquals(resolver().constructor("Renault").id, resolver().constructor("Alpine").id)
        assertNotEquals(resolver().constructor("Sauber").id, resolver().constructor("Audi").id)
        assertNotEquals(resolver().constructor("AlphaTauri").id, resolver().constructor("Racing Bulls").id)
    }
    @Test fun incompleteMetricsAreNotPresentedAsCompleteAndOnlyCompletedChampionshipsCount() {
        val profile = CareerProfile(ProfileKind.DRIVER, ProfileIdentity("prost", "Alain Prost"), listOf(
            CareerSeason(1993, position = 1, points = "99", wins = 7, podiums = 12, qualifyingFirsts = null),
            CareerSeason(1994, position = 1, points = "25.5", wins = null, podiums = null, completed = false)),
            coverageLabel = "Recorded through 1993", complete = false)
        assertEquals(1, profile.championships)
        assertNull(profile.wins)
        assertNull(profile.podiums)
        assertNull(profile.qualifyingFirsts)
        assertEquals(1, profile.bestChampionshipPosition)
        val early = profile.copy(kind = ProfileKind.CONSTRUCTOR, seasons = listOf(CareerSeason(1950, position = 1)))
        assertEquals(0, early.championships)
        assertNull(early.bestChampionshipPosition)
    }
}
