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

    @Test fun fanListSharedLinksUseOpaqueIdsAndNoListText() {
        val id = "a".repeat(32)
        val target = DeepLinkTarget.FanList(id)
        assertEquals(target, DeepLink.parse("racedash://list/$id"))
        assertEquals("community_fan_list_detail/$id", DeepLink.route(target, 2026))
        assertEquals("RaceDash Community race list\nracedash://list/$id", DeepLink.shareText(target, "Private title"))
        assertNull(DeepLink.parse("racedash://list/${id.dropLast(1)}"))
        assertNull(DeepLink.parse("racedash://list/$id?preview=true"))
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

    @Test fun seasonLinkBuildsParsesAndRoundTrips() {
        val s2026 = DeepLinkTarget.Season(2026)
        assertEquals("racedash://season/2026", DeepLink.build(s2026))
        assertEquals(s2026, DeepLink.parse("racedash://season/2026"))
        listOf(1950, 2019, 2026, 2100).map(DeepLinkTarget::Season).forEach { assertEquals(it, DeepLink.parse(DeepLink.build(it))) }
        // other targets are unaffected by the new one
        assertEquals(miami, DeepLink.parse("racedash://race/2026-05-gp"))
        assertEquals(verstappen, DeepLink.parse("racedash://driver/max_verstappen"))
        assertEquals(redBull, DeepLink.parse("racedash://team/red_bull"))
    }

    @Test fun malformedSeasonYearsAreRejected() {
        listOf("racedash://season/", "racedash://season", "racedash://season/26", "racedash://season/02026",
            "racedash://season/20x6", "racedash://season/+2026", "racedash://season/-2026", "racedash://season/1949",
            "racedash://season/2101", "racedash://season/0000", "racedash://season/2026/", "racedash://season/2026/extra",
            "racedash://season/2026?x=1", "racedash://season/2026-05-gp", "racedash://season/ 2026", "racedash://season/２０２６",
            "racedash://seasons/2026", "racedash://race/2026"
        ).forEach { assertNull("should reject: $it", DeepLink.parse(it)) }
    }

    @Test fun seasonHasNoNavRouteBecauseItIsARacesTabSelection() {
        assertNull(DeepLink.route(DeepLinkTarget.Season(2026), activeSeason = 2026))
        assertNull(DeepLink.route(DeepLinkTarget.Season(2019), activeSeason = 2026))
        assertEquals(DeepLinkTarget.Season(2019), DeepLink.fromIntentParts(view, "racedash://season/2019"))
        assertNull(DeepLink.fromIntentParts(null, "racedash://season/2019"))
    }

    @Test fun seasonShareTextIsYearContextPlusCanonicalLink() {
        val text = DeepLink.shareText(DeepLinkTarget.Season(2019), "")
        assertEquals("2019 Season — RaceDash season overview\nracedash://season/2019", text)
        assertNoJunk(text)
    }

    @Test fun communityLinkBuildsParsesAndRoundTrips() {
        val community = DeepLinkTarget.Community(RaceIdentity(2026, 5))
        assertEquals("racedash://community/2026-05-gp", DeepLink.build(community))
        assertEquals(community, DeepLink.parse("racedash://community/2026-05-gp"))
        assertEquals(community, DeepLink.fromIntentParts(view, "racedash://community/2026-05-gp"))
        listOf(RaceIdentity(1950, 1), RaceIdentity(2019, 7), RaceIdentity(2026, 24)).map(DeepLinkTarget::Community)
            .forEach { assertEquals(it, DeepLink.parse(DeepLink.build(it))) }
        // a community link is a different target from the race link with the same ID
        assertFalse(DeepLink.parse("racedash://community/2026-05-gp") == miami)
        assertEquals(miami, DeepLink.parse("racedash://race/2026-05-gp"))
        assertEquals(verstappen, DeepLink.parse("racedash://driver/max_verstappen"))
        assertEquals(DeepLinkTarget.Season(2026), DeepLink.parse("racedash://season/2026"))
    }

    @Test fun malformedCommunityIdsAreRejected() {
        listOf("racedash://community/", "racedash://community", "racedash://community/2026-5-gp", "racedash://community/2026-00-gp",
            "racedash://community/1949-01-gp", "racedash://community/2026", "racedash://community/max_verstappen",
            "racedash://community/2026-05-gp/", "racedash://community/2026-05-gp/reviews/abc", "racedash://community/2026-05-gp?x=1",
            "racedash://community/2026-05-gp#c", "racedash://community/ 2026-05-gp", "racedash://communities/2026-05-gp"
        ).forEach { assertNull("should reject: $it", DeepLink.parse(it)) }
    }

    @Test fun canonicalCommunityIdRoutesToExistingCommunityRouteForAnySeason() {
        assertEquals("community_race/2026-05-gp", DeepLink.route(DeepLinkTarget.Community(RaceIdentity(2026, 5)), activeSeason = 2026))
        assertEquals("community_race/2019-07-gp", DeepLink.route(DeepLinkTarget.Community(RaceIdentity(2019, 7)), activeSeason = 2026))
    }

    @Test fun communityShareTextUsesRaceContextAndCanonicalLink() {
        val target = DeepLinkTarget.Community(RaceIdentity(2026, 5))
        assertEquals("Miami Grand Prix — RaceDash Community 2026 Round 5\nracedash://community/2026-05-gp", DeepLink.shareText(target, " Miami Grand Prix "))
        assertEquals("RaceDash Community — 2026 Round 5\nracedash://community/2026-05-gp", DeepLink.shareText(target, ""))
        assertNoJunk(DeepLink.shareText(target, ""))
    }

    private val everyTarget = listOf(
        miami, verstappen, redBull, DeepLinkTarget.Season(2019), DeepLinkTarget.Community(RaceIdentity(2026, 5)),
        DeepLinkTarget.Race(RaceIdentity(2019, 7)), DeepLinkTarget.Community(RaceIdentity(2008, 100))
    )

    @Test fun httpsUrlsBuildAndParseForEveryTarget() {
        assertEquals("https://racedash99.web.app/race/2026-05-gp", DeepLink.buildHttps(miami))
        assertEquals("https://racedash99.web.app/driver/max_verstappen", DeepLink.buildHttps(verstappen))
        assertEquals("https://racedash99.web.app/team/red_bull", DeepLink.buildHttps(redBull))
        assertEquals("https://racedash99.web.app/season/2019", DeepLink.buildHttps(DeepLinkTarget.Season(2019)))
        assertEquals("https://racedash99.web.app/community/2026-05-gp", DeepLink.buildHttps(DeepLinkTarget.Community(RaceIdentity(2026, 5))))
        everyTarget.forEach { assertEquals(it, DeepLink.parse(DeepLink.buildHttps(it))) }
    }

    @Test fun httpsAndCustomSchemeResolveToTheSameInternalTarget() {
        everyTarget.forEach { target ->
            assertEquals(DeepLink.parse(DeepLink.build(target)), DeepLink.parse(DeepLink.buildHttps(target)))
            assertEquals(DeepLink.route(target, 2026), DeepLink.parse(DeepLink.buildHttps(target))?.let { DeepLink.route(it, 2026) })
            assertEquals(target, DeepLink.fromIntentParts(view, DeepLink.buildHttps(target)))
        }
    }

    @Test fun wrongHostSchemeOrPathIsRejectedForHttps() {
        listOf(
            "http://racedash99.web.app/race/2026-05-gp",                 // cleartext
            "https://racedash99.firebaseapp.com/race/2026-05-gp",       // other Firebase domain
            "https://example.com/race/2026-05-gp", "https://racedash99.web.app.evil.com/race/2026-05-gp",
            "https://evil.com/racedash99.web.app/race/2026-05-gp", "https://racedash99.web.app@evil.com/race/2026-05-gp",
            "https://user@racedash99.web.app/race/2026-05-gp", "https://racedash99.web.app:8443/race/2026-05-gp",
            "https://RaceDash99.web.app/race/2026-05-gp", "HTTPS://racedash99.web.app/race/2026-05-gp",
            "https://racedash99.web.app", "https://racedash99.web.app/", "https://racedash99.web.app/race", "https://racedash99.web.app/race/",
            "https://racedash99.web.app/race/2026-5-gp", "https://racedash99.web.app/race/2026-05-gp/",
            "https://racedash99.web.app/race/2026-05-gp/extra", "https://racedash99.web.app/race/2026-05-gp?x=1",
            "https://racedash99.web.app/race/2026-05-gp#f", "https://racedash99.web.app//race/2026-05-gp",
            "https://racedash99.web.app/driver/Max_Verstappen", "https://racedash99.web.app/season/26",
            "https://racedash99.web.app/community/oops", "https://racedash99.web.app/.well-known/assetlinks.json",
            "https://racedash99.web.app/unknown/x", "https://racedash99.web.app/index.html"
        ).forEach { assertNull("should reject: $it", DeepLink.parse(it)) }
    }

    @Test fun customSchemeStillWorksAlongsideHttps() {
        assertEquals(miami, DeepLink.parse("racedash://race/2026-05-gp"))
        assertEquals(DeepLinkTarget.Season(2026), DeepLink.parse("racedash://season/2026"))
    }

    @Test fun shareTextEndsWithExactlyTheCentralShareLinkForEveryTarget() {
        everyTarget.forEach { target ->
            val text = DeepLink.shareText(target, "Name")
            assertEquals(DeepLink.shareLink(target), text.lines().last())
            assertEquals(2, text.lines().size)
            assertEquals(target, DeepLink.parse(text.lines().last())) // the shared link always resolves back to the same target
            assertNoJunk(text)
        }
    }

    @Test fun shareLinkIsOneOfTheTwoCanonicalSpellings() =
        everyTarget.forEach { assertTrue(DeepLink.shareLink(it) in listOf(DeepLink.build(it), DeepLink.buildHttps(it))) }

    private fun assertNoJunk(text: String) {
        assertFalse(text.contains("null"))
        assertFalse(text.contains("{") || text.contains("}"))
    }
}
