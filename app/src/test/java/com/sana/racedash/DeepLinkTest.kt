package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkTest {
    private val miami = DeepLinkTarget.Race(RaceIdentity(2026, 5))
    private val verstappen = DeepLinkTarget.Driver("max_verstappen")
    private val redBull = DeepLinkTarget.Team("red_bull")
    private val view = "android.intent.action.VIEW"

    @Test fun buildsCanonicalUris() {
        assertEquals("racedash://race/2026-05-gp", DeepLink.build(miami))
        assertEquals("racedash://driver/max_verstappen", DeepLink.build(verstappen))
        assertEquals("racedash://team/red_bull", DeepLink.build(redBull))
    }

    @Test fun parsesValidLinksAndRoundTrips() {
        assertEquals(miami, DeepLink.parse("racedash://race/2026-05-gp"))
        assertEquals(verstappen, DeepLink.parse("racedash://driver/max_verstappen"))
        assertEquals(redBull, DeepLink.parse("racedash://team/red_bull"))
        listOf(miami, verstappen, redBull, DeepLinkTarget.Race(RaceIdentity(1950, 1)), DeepLinkTarget.Race(RaceIdentity(2008, 100)),
            DeepLinkTarget.Driver("modern-oliver-bearman"), DeepLinkTarget.Team("aston_martin"))
            .forEach { assertEquals(it, DeepLink.parse(DeepLink.build(it))) }
    }

    @Test fun rejectsEverythingThatIsNotExactlyTheContract() {
        listOf(
            null, "", "racedash://", "racedash://race/", "racedash://race", "racedash://driver/", "racedash://team/",
            "https://race/2026-05-gp", "RaceDash://race/2026-05-gp",                    // wrong scheme
            "racedash://driver", "racedash://races/2026-05-gp", "racedash://unknown/x", // wrong/unsupported target
            "racedash://race/2026-5-gp", "racedash://race/26-05-gp",                    // malformed race ids
            "racedash://race/2026-00-gp", "racedash://race/1949-01-gp",
            "racedash://race/2026-005-gp", "racedash://race/2026-05",
            "racedash://race/2026-05-gp/", "racedash://race/2026-05-gp/extra",
            "racedash://race/2026-05-gp?x=1", "racedash://race/2026-05-gp#f",
            "racedash://race/2026-05-gp ", " racedash://race/2026-05-gp",
            "racedash://race//2026-05-gp", "racedash://race/../2026-05-gp",
            "racedash://user@race/2026-05-gp", "racedash://race:80/2026-05-gp",
            "racedash://race/VER", "racedash://race/5",                                 // code / integer identities
            "racedash://driver/Max_Verstappen", "racedash://driver/max verstappen",     // not canonical form
            "racedash://driver/max_verstappen/", "racedash://driver/max_verstappen?x=1",
            "racedash://driver/../team/red_bull", "racedash://driver/_x", "racedash://driver/%6Dax",
            "racedash://team/red_bull/extra", "racedash://team/red bull", "racedash://team/${"a".repeat(65)}"
        ).forEach { assertNull("should reject: $it", DeepLink.parse(it)) }
    }

    @Test fun crossTargetIdsAreRejected() {
        // A profile ID never becomes a race, and the target kind in the URI is never reinterpreted.
        assertNull(DeepLink.parse("racedash://race/max_verstappen"))
        assertNull(DeepLink.parse("racedash://race/red_bull"))
        assertFalse(DeepLink.parse("racedash://driver/2026-05-gp") is DeepLinkTarget.Race)
        assertEquals(DeepLinkTarget.Driver("red_bull"), DeepLink.parse("racedash://driver/red_bull")) // existence is the profile route's job
        assertFalse(DeepLink.parse("racedash://team/red_bull") is DeepLinkTarget.Driver)
    }

    @Test fun activeSeasonRoutesToExistingRaceDetail() =
        assertEquals("race_detail/5", DeepLink.route(DeepLinkTarget.Race(RaceIdentity(2026, 5)), activeSeason = 2026))

    @Test fun historicalRoutesToCatalogRace() =
        assertEquals("catalog_race/2019-07-gp", DeepLink.route(DeepLinkTarget.Race(RaceIdentity(2019, 7)), activeSeason = 2026))

    @Test fun profilesRouteToCanonicalProfileRoutes() {
        assertEquals("profile_driver/max_verstappen", DeepLink.route(verstappen, 2026))
        assertEquals("profile_constructor/red_bull", DeepLink.route(redBull, 2026))
    }

    @Test fun invalidInputHasNoDestination() {
        assertNull(DeepLink.parse("racedash://race/2026-00-gp")?.let { DeepLink.route(it, 2026) })
        assertNull(DeepLink.parse("racedash://driver/")?.let { DeepLink.route(it, 2026) })
    }

    @Test fun intentDecisionRecognizesViewLinkOnly() {
        assertEquals(miami, DeepLink.fromIntentParts(view, "racedash://race/2026-05-gp"))
        assertEquals(verstappen, DeepLink.fromIntentParts(view, "racedash://driver/max_verstappen"))
        assertEquals(redBull, DeepLink.fromIntentParts(view, "racedash://team/red_bull"))
        assertNull(DeepLink.fromIntentParts(view, "racedash://race/2026-05-gp/extra"))
        assertNull(DeepLink.fromIntentParts(view, null))
        assertNull(DeepLink.fromIntentParts("android.intent.action.SEND", "racedash://race/2026-05-gp"))
        assertNull(DeepLink.fromIntentParts(null, "racedash://race/2026-05-gp"))
    }

    @Test fun widgetIntentsAreNotDeepLinks() {
        assertNull(DeepLink.fromIntentParts("android.intent.action.MAIN", null))
        assertNull(DeepLink.fromIntentParts(null, null))
    }

    @Test fun laterIntentResolvesIndependentlyOfEarlierOne() {
        assertEquals(miami, DeepLink.fromIntentParts(view, "racedash://race/2026-05-gp"))
        assertEquals(verstappen, DeepLink.fromIntentParts(view, "racedash://driver/max_verstappen"))
        assertNull(DeepLink.fromIntentParts(view, "racedash://race/oops"))
    }

    @Test fun raceShareTextIsNameContextPlusExactlyTheCanonicalLink() {
        val text = DeepLink.shareText(miami, " Miami Grand Prix ")
        assertEquals("Miami Grand Prix — RaceDash 2026 Round 5\nracedash://race/2026-05-gp", text)
        assertEquals(DeepLink.build(miami), text.lines().last())
        assertEquals(1, Regex("racedash://").findAll(text).count())
        assertNoJunk(text)
    }

    @Test fun driverAndTeamShareTextUseVisibleNameAndCanonicalLink() {
        assertEquals("Max Verstappen — RaceDash driver profile\nracedash://driver/max_verstappen",
            DeepLink.shareText(verstappen, "Max Verstappen"))
        assertEquals("Red Bull — RaceDash team profile\nracedash://team/red_bull", DeepLink.shareText(redBull, " Red Bull "))
        assertNoJunk(DeepLink.shareText(verstappen, "Max Verstappen"))
    }

    @Test fun shareTextFallsBackWhenNameBlank() {
        assertTrue(DeepLink.shareText(miami, "  ").startsWith("Round 5 — RaceDash 2026 Round 5"))
        assertTrue(DeepLink.shareText(verstappen, "").startsWith("Driver — RaceDash driver profile"))
        assertTrue(DeepLink.shareText(redBull, "").startsWith("Team — RaceDash team profile"))
        listOf(miami, verstappen, redBull).forEach { assertNoJunk(DeepLink.shareText(it, " ")) }
    }

    private fun assertNoJunk(text: String) {
        assertFalse(text.contains("null"))
        assertFalse(text.contains("{") || text.contains("}"))
    }
}
