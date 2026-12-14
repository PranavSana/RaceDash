package com.sana.racedash

import androidx.compose.ui.graphics.Color
import com.sana.racedash.data.*
import org.junit.Assert.*
import org.junit.Test

class LiveProfileNavigationTest {
    private val resolver = ProfileIdentityResolver(emptyList(), emptyList())
    private fun row(code: String, first: String, last: String) =
        DashboardStanding(1, 0f, first, last, "haas", "Haas F1 Team", code)

    @Test fun standingTapsResolveEntrantsEvenBeforeProfilePublication() {
        val rows = listOf(row("HIR", "Ryo", "Hirakawa"), row("CAM", "Rafael", "Camara"),
            row("NEW", "Jane", "Newcomer"))
        for ((code, id) in mapOf("HIR" to "modern-ryo-hirakawa", "CAM" to "modern-rafael-camara",
            "NEW" to "modern-jane-newcomer")) {
            val entry = resolver.driver(driverRouteName(code, 2026, rows, emptyMap()))
            assertEquals(id, entry.id)
            val live = resolver.liveProfile(ProfileKind.DRIVER, id, rows, emptyList(), emptyList(), emptyList())
            assertEquals(entry.copy(code = code), live)
        }
        assertEquals("Rafael Câmara", resolver.driver("Rafael CAMARA").name)
    }

    @Test fun aReusedAcronymNeverWinsOverThePublishedDriverName() {
        val rows = listOf(row("VER", "Future", "Rookie"))
        assertEquals("Future Rookie", driverRouteName("ver", 2029, rows, emptyMap()))
        assertEquals("VER", driverRouteName("VER", 2029, emptyList(), emptyMap()))
        assertEquals("Max Verstappen", driverRouteName("VER", 2026, emptyList(), emptyMap()))
    }

    @Test fun firstAppearanceInResultsAloneSuppliesTheSubstitute() {
        val result = RaceResult(10, "FUT", "Future Rookie", "Haas F1 Team", "", "1", 11, "Finished")
        val rounds = listOf(RoundResults(raceResults = listOf(result)))
        val live = resolver.liveProfile(ProfileKind.DRIVER, "modern-future-rookie",
            emptyList(), emptyList(), emptyList(), rounds)
        assertEquals(ProfileIdentity("modern-future-rookie", "Future Rookie", "FUT"), live)
        assertNull(resolver.liveProfile(ProfileKind.DRIVER, "modern-fut",
            emptyList(), emptyList(), emptyList(), rounds))
    }

    @Test fun portraitAndColorUseThePublishedSeasonAndExactDriver() {
        val profile = DriverProfile("CAM", 51, "Haas F1 Team", "", "Rafael CÂMARA", "#9C9FA2", 2026)
        assertTrue(profile.headshots.first().contains("/2026/haasf1team/rafcam01/"))
        assertTrue(profile.copy(fullName = "Ryo Hirakawa").headshots.first().contains("/ryohir01/"))
        assertTrue(profile.copy(fullName = "Unknown Rookie").headshots.isEmpty())
        assertEquals(Color(0xFF9C9FA2), profile.teamColorOrDefault("Haas"))
        assertEquals(ConstructorBrand.resolve("Alpine").color, profile.teamColorOrDefault("Alpine"))
    }

    @Test fun seasonPointsAreNumericAndPluralized() {
        assertEquals("1 point", pointsWithUnit("1.0"))
        assertEquals("0 points", pointsWithUnit("0.0"))
        assertEquals("1023.5 points", pointsWithUnit("1,023.50"))
        assertEquals("Points pending", pointsWithUnit("—"))
    }
}
