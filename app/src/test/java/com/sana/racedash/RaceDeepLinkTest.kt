package com.sana.racedash

import com.sana.racedash.data.RaceIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RaceDeepLinkTest {
    private val miami = RaceIdentity(2026, 5)
    private val view = "android.intent.action.VIEW"

    @Test fun buildsCanonicalUri() = assertEquals("racedash://race/2026-05-gp", RaceDeepLink.build(miami))

    @Test fun parsesValidLinkAndRoundTrips() {
        assertEquals(miami, RaceDeepLink.parse("racedash://race/2026-05-gp"))
        listOf(RaceIdentity(1950, 1), RaceIdentity(2026, 24), RaceIdentity(2008, 100))
            .forEach { assertEquals(it, RaceDeepLink.parse(RaceDeepLink.build(it))) }
    }

    @Test fun rejectsEverythingThatIsNotExactlyTheContract() {
        listOf(
            null, "", "racedash://race/", "racedash://race",                  // missing id
            "https://race/2026-05-gp", "RaceDash://race/2026-05-gp",          // wrong scheme
            "racedash://driver/2026-05-gp", "racedash://team/2026-05-gp",     // unsupported targets
            "racedash://season/2026", "racedash://races/2026-05-gp",          // wrong host
            "racedash://race/2026-5-gp", "racedash://race/26-05-gp",          // malformed ids
            "racedash://race/2026-00-gp", "racedash://race/1949-01-gp",
            "racedash://race/2026-005-gp", "racedash://race/2026-05",
            "racedash://race/2026-05-gp/", "racedash://race/2026-05-gp/extra", // extra path
            "racedash://race/2026-05-gp?x=1", "racedash://race/2026-05-gp#f",  // query / fragment
            "racedash://race/2026-05-gp ", " racedash://race/2026-05-gp",
            "racedash://race//2026-05-gp", "racedash://race/../2026-05-gp",
            "racedash://user@race/2026-05-gp", "racedash://race:80/2026-05-gp",
            "racedash://race/VER", "racedash://race/5"                        // driver-code / integer identities
        ).forEach { assertNull("should reject: $it", RaceDeepLink.parse(it)) }
    }

    @Test fun activeSeasonRoutesToExistingRaceDetail() =
        assertEquals("race_detail/5", raceRoute(RaceIdentity(2026, 5), activeSeason = 2026))

    @Test fun historicalRoutesToCatalogRace() =
        assertEquals("catalog_race/2019-07-gp", raceRoute(RaceIdentity(2019, 7), activeSeason = 2026))

    @Test fun invalidInputHasNoDestination() {
        val route = RaceDeepLink.parse("racedash://race/2026-00-gp")?.let { raceRoute(it, 2026) }
        assertNull(route)
    }

    @Test fun intentDecisionRecognizesViewLinkOnly() {
        assertEquals(miami, RaceDeepLink.fromIntentParts(view, "racedash://race/2026-05-gp"))
        assertNull(RaceDeepLink.fromIntentParts(view, "racedash://race/2026-05-gp/extra"))
        assertNull(RaceDeepLink.fromIntentParts(view, null))
        assertNull(RaceDeepLink.fromIntentParts("android.intent.action.SEND", "racedash://race/2026-05-gp"))
        assertNull(RaceDeepLink.fromIntentParts(null, "racedash://race/2026-05-gp"))
    }

    @Test fun widgetIntentsAreNotDeepLinks() {
        // Widget PendingIntents carry no VIEW action/data (only extras), so they never resolve as links.
        assertNull(RaceDeepLink.fromIntentParts("android.intent.action.MAIN", null))
        assertNull(RaceDeepLink.fromIntentParts(null, null))
    }

    @Test fun laterIntentResolvesIndependentlyOfEarlierOne() {
        val first = RaceDeepLink.fromIntentParts(view, "racedash://race/2026-05-gp")
        val second = RaceDeepLink.fromIntentParts(view, "racedash://race/2019-07-gp")
        val malformed = RaceDeepLink.fromIntentParts(view, "racedash://race/oops")
        assertEquals(RaceIdentity(2026, 5), first)
        assertEquals(RaceIdentity(2019, 7), second)
        assertNull(malformed)
    }

    @Test fun shareTextIsNameContextPlusExactlyTheCanonicalLink() {
        val text = RaceDeepLink.shareText(miami, " Miami Grand Prix ")
        assertEquals("Miami Grand Prix — RaceDash 2026 Round 5\nracedash://race/2026-05-gp", text)
        assertEquals(RaceDeepLink.build(miami), text.lines().last())
        assertEquals(1, Regex("racedash://").findAll(text).count())
        assertFalse(text.contains("null"))
    }

    @Test fun shareTextFallsBackToRoundWhenNameBlank() {
        val text = RaceDeepLink.shareText(miami, "  ")
        assertTrue(text.startsWith("Round 5 — RaceDash 2026 Round 5"))
        assertFalse(text.contains("null"))
    }
}
