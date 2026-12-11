package com.sana.racedash

import com.sana.racedash.community.rewindThroughRound
import com.sana.racedash.community.throughRound
import com.sana.racedash.data.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ReadyFor2027Test {
    @Test fun pointerSupportsPreviousCacheAndStructuredPublication() {
        assertEquals(2026, resolveActiveSeason(null, null))
        assertEquals(2027, resolveActiveSeason(null, 2027))
        assertEquals(2027, resolveActiveSeason(mapOf("schemaVersion" to 1L, "year" to 2027L), 2026))
        assertEquals(2027, resolveActiveSeason(mapOf("schemaVersion" to 2L, "year" to 2026L), 2027))
        assertEquals(2027, resolveActiveSeason(mapOf("schemaVersion" to 1L, "year" to 2027.5), 2027))
    }

    @Test fun rolloverUsesFrozenSeasonWithoutChangingCommunityIdentity() {
        val retained = RaceIdentity(2026, 14)
        assertEquals(RaceCatalogSource.BFF, raceCatalogSource(retained.season, 2026, 2022))
        assertEquals(RaceCatalogSource.RTDB_ARCHIVE, raceCatalogSource(retained.season, 2027, 2022))
        assertEquals("2026-14-gp", retained.id)
        assertEquals(retained, RaceIdentity.parse(retained.id))
    }

    @Test fun holdExpiryAndDeliveryGateAreIndependentOfSignIn() {
        val held = UserSettings(spoilerHoldRaceId = "2027-02-gp", heldUntil = 1000)
        assertEquals("2027-02-gp", held.heldRace(999))
        assertNull(held.heldRace(1000))
        assertFalse(allowResultsReady("2027-02-gp", held.heldRace(999), false, signedIn = false))
        assertFalse(allowResultsReady("2027-02-gp", null, true, signedIn = true))
        assertFalse(allowResultsReady("2027-02-gp", null, null, signedIn = true))
        assertTrue(allowResultsReady("2027-02-gp", null, false, signedIn = true))
        assertTrue(allowResultsReady("2027-02-gp", null, false, signedIn = false))
    }

    @Test fun rewindExcludesFutureOutcomesAndRespectsTheFirstHeldRace() {
        val round = rewindThroughRound(1998, listOf("1998-01-gp", "1998-05-gp", "1999-12-gp"), listOf("1998-04-gp"))
        assertEquals(3, round)
        val progression = ChampionshipProgression(1998, ProgressionCategory.DRIVERS,
            (1..5).map { ProgressionRound(it, "Grand Prix") }, listOf(
                ProgressionSeries(ProfileIdentity("late", "Late entrant"), listOf(ProgressionPoint(5, "5", 1))),
                ProgressionSeries(ProfileIdentity("known", "Early entrant"), listOf(ProgressionPoint(3, "4", 2), ProgressionPoint(5, "8", 1)))
            ), true)
        val safe = progression.throughRound(round)
        assertEquals(listOf(1, 2, 3), safe.rounds.map { it.round })
        assertEquals(listOf("known"), safe.series.map { it.identity.id })
        assertEquals(listOf(ProgressionPoint(3, "4", 2)), safe.series.single().points)
        assertFalse(safe.completed)
    }

    @Test fun circuitEraLookupMatchesOnlySupportedLayouts() {
        val table = CircuitIdentities.parse(File("src/main/assets/circuit_identity.json").readText())
        assertNull(table.find("monza")?.outline(1999))
        assertEquals("Monza", table.find("monza")?.outline(2010))
        assertNull(table.find(2)?.outline(2010))
        assertEquals("Silverstone", table.find(2)?.outline(2015))
        assertNull(table.find("albert_park")?.outline(1998))
        assertEquals("Melbourne", table.find("albert_park")?.outline(2022))
    }
}
