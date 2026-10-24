package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class ConstructorBrandTest {
    @Test fun currentCatalogHasElevenDistinctBrandsWithBothLogoVariants() {
        assertEquals(11, ConstructorBrand.current.size)
        assertEquals(11, ConstructorBrand.current.map { it.id }.distinct().size)
        get2026Teams().forEach { team ->
            val brand = ConstructorBrand.resolve(team.id)
            assertTrue(team.id, brand.lightLogo != 0 && brand.darkLogo != 0)
            assertEquals(brand, ConstructorBrand.resolve(team.name))
            assertEquals(brand.color, team.color)
        }
    }

    @Test fun aliasesResolveAcrossIdsAndSponsoredNames() {
        val aliases = mapOf(
            "red_bull" to "red_bull_racing", "Oracle Red Bull Racing" to "red_bull_racing",
            "RED_BULL_RACING" to "red_bull_racing", "racing_bulls" to "rb",
            "Visa Cash App Racing Bulls" to "rb", "Visa Cash App RB Formula One Team" to "rb",
            "RB F1 Team" to "rb", "Mercedes-AMG Petronas" to "mercedes",
            "Audi Revolut F1 Team" to "audi", "Cadillac F1 Team" to "cadillac",
            "BWT Alpine F1 Team" to "alpine", "Aston Martin Aramco" to "aston_martin"
        )
        aliases.forEach { (name, expected) ->
            assertEquals(name, expected, ConstructorBrand.resolve(name).id)
            assertEquals(expected, mapConstructorId(name))
            assertEquals(expected, teamNameToConstructorId(name))
        }
    }

    @Test fun historicalIdentitiesDoNotBecomeTheirSuccessors() {
        assertEquals("kick_sauber", ConstructorBrand.resolve("Stake F1 Team Kick Sauber").id)
        assertEquals("alphatauri", ConstructorBrand.resolve("Scuderia AlphaTauri").id)
        assertEquals("alfa", ConstructorBrand.resolve("Alfa Romeo").id)
        assertNotEquals(ConstructorBrand.resolve("Audi"), ConstructorBrand.resolve("Sauber"))
    }

    @Test fun unknownAndEmptyNamesRemainNeutral() {
        val unknown = ConstructorBrand.resolve("Urban Racing")
        assertEquals("urban_racing", unknown.id)
        assertEquals("Urban Racing", unknown.displayName)
        assertEquals(0, unknown.darkLogo)
        assertEquals("—", unknown.shortCode)
        assertEquals("unknown", ConstructorBrand.resolve(" ").id)
        assertEquals("Unknown constructor", ConstructorBrand.resolve("").displayName)
    }

    @Test fun homeUsesConstructorIdentityRatherThanDriverOrSponsorInitials() {
        val brand = homeConstructorBrand("Oracle Red Bull Racing")
        assertEquals("Red Bull", brand.displayName)
        assertEquals("RBR", brand.shortCode)
        assertEquals(ConstructorBrand.resolve("red_bull"), brand)
        assertTrue(brand.darkLogo != 0)
    }
    @Test fun homeGapPreservesGroupedAndFractionalPointsWithoutInventingMissingValues() {
        assertEquals("+20.5 over Red Bull", homeConstructorGap("1,024.5", "1,004", "Oracle Red Bull Racing"))
        assertEquals("Level with Ferrari", homeConstructorGap("100.0", "100", "Ferrari"))
        assertEquals("Gap unavailable", homeConstructorGap("—", "100", "Ferrari"))
        assertEquals("Gap unavailable", homeConstructorGap("100", "", "Ferrari"))
        assertEquals("Gap unavailable", homeConstructorGap("100", "101", "Ferrari"))
        assertEquals("Gap unavailable", homeConstructorGap("NaN", "100", "Ferrari"))
    }

}
