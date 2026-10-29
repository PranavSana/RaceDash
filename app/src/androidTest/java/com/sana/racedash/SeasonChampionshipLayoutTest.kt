package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/** Deterministic production season content; theme/visual arguments use the existing runner. */
class SeasonChampionshipLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val tabRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private fun tab(label: String) = ui.onNode(hasText(label) and tabRole)
    private fun scrollTo(matcher: SemanticsMatcher) = ui.onNodeWithTag("season-content").performScrollToNode(matcher)
    private fun championship(year: Int = 2013, completed: Boolean = true) = SeasonChampionship(
        year, completed,
        listOf("Sebastian Vettel", "Fernando Alonso", "Mark Webber", "Lewis Hamilton", "Kimi Räikkönen", "Nico Hülkenberg").mapIndexed { index, name ->
            ChampionshipStanding("driver-$index", index + 1, name, team = if (index == 0) "Red Bull Racing" else "Scuderia Ferrari", points = "${397 - index * 35}", wins = 13 - index)
        },
        listOf("Red Bull Racing", "Mercedes", "Scuderia Ferrari", "Lotus F1 Team", "McLaren", "Sahara Force India F1 Team").mapIndexed { index, name ->
            ChampionshipStanding("team-$index", index + 1, name, points = "${596 - index * 60}")
        }, constructorsContested = year >= 1958, snapshotRound = 19)
    private fun calendar(year: Int = 2013) = CatalogSeason(year, listOf(CatalogRace(
        RaceIdentity(year, 1), "Australian Grand Prix", LocalDate.of(year, 3, 17),
        CatalogCircuit("albert_park", "Albert Park", "Melbourne", "Australia"), RaceCatalogSource.KAGGLE_LEGACY, true)))

    private fun content(width: Int = 411, scale: Float = 1f, body: @Composable () -> Unit) {
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                RaceDashTheme(mode) { Surface(Modifier.fillMaxSize().systemBarsPadding()) { Box(Modifier.fillMaxSize()) { Box(Modifier.width(width.dp)) { body() } } } }
            }
        }
    }
    private fun seasonContent(year: Int = 2013, standings: Result<SeasonChampionship> = Result.Success(championship(year)), retry: () -> Unit = {}, raceClick: (CatalogRace) -> Unit = {}) {
        content { RacesSeasonContent(year, Result.Success(calendar(year)), standings, 0, {}, {}, retry, raceClick) }
    }

    @Test fun completedChampionLeadsStandingsAndCalendar() {
        seasonContent()
        ui.onNodeWithText("DRIVERS' WORLD CHAMPION").assertIsDisplayed()
        ui.onNodeWithTag("driver-champion").assertTextEquals("Sebastian Vettel")
        ui.onNodeWithText("CONSTRUCTORS' WORLD CHAMPION").assertIsDisplayed()
        val champion = ui.onNodeWithTag("driver-champion").getBoundsInRoot()
        val standings = tab("Drivers").getBoundsInRoot()
        assertTrue(champion.bottom <= standings.top)
        CommunityNavigationTest.captureScreen("season-completed")
        tab("Drivers").assertIsSelected().assertHeightIsAtLeast(48.dp)
        scrollTo(hasText("RACE CALENDAR"))
        ui.onNodeWithText("1 / 1 rounds complete").assertIsDisplayed()
        ui.onNodeWithText("Season progress", ignoreCase = true).assertDoesNotExist()
    }

    @Test fun activeSeasonUsesLeaderAndPreseasonUsesNotStarted() {
        val state = mutableStateOf<Result<SeasonChampionship>>(Result.Success(championship(2026, false)))
        content { RacesSeasonContent(2026, Result.Success(calendar(2026)), state.value, 0, {}, {}, {}, {}) }
        ui.onNodeWithText("DRIVERS' CHAMPIONSHIP LEADER").assertIsDisplayed()
        ui.onAllNodes(hasText("WORLD CHAMPION", substring = true)).assertCountEquals(0)
        CommunityNavigationTest.captureScreen("season-active")
        ui.runOnIdle { state.value = Result.Success(SeasonChampionship(2026, false, emptyList(), emptyList())) }
        ui.onNodeWithText("Championship not started").assertIsDisplayed()
        ui.onNodeWithText("Standings appear after the first completed Grand Prix.").assertIsDisplayed()
        CommunityNavigationTest.captureScreen("season-preseason")
        scrollTo(hasText("Australian", substring = true))
        ui.onNodeWithText("Australian", substring = true).assertIsDisplayed()
    }

    @Test fun tabsExpandInPlaceAndRestoreSelectionAndExpansion() {
        val restoration = StateRestorationTester(ui)
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        restoration.setContent { RaceDashTheme(mode) { Surface { RacesSeasonContent(2013, Result.Success(calendar()), Result.Success(championship()), 0, {}, {}, {}, {}) } } }
        tab("Drivers").assertIsSelected()
        scrollTo(hasText("Show all drivers")); ui.onNodeWithText("Show all drivers").assertHeightIsAtLeast(48.dp).performClick()
        scrollTo(hasText("Nico Hülkenberg")); ui.onNodeWithText("Nico Hülkenberg").assertIsDisplayed()
        scrollTo(hasText("Constructors") and tabRole); tab("Constructors").performClick().assertIsSelected().assertHeightIsAtLeast(48.dp)
        scrollTo(hasText("Show all constructors")); ui.onNodeWithText("Show all constructors").performClick()
        scrollTo(hasText("Sahara Force India F1 Team")); ui.onNodeWithText("Sahara Force India F1 Team").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        scrollTo(hasText("Constructors") and tabRole); tab("Constructors").assertIsSelected()
        scrollTo(hasText("Show less")); ui.onNodeWithText("Show less").performClick()
        ui.onNodeWithText("Sahara Force India F1 Team").assertDoesNotExist()
        scrollTo(hasText("Drivers") and tabRole); tab("Drivers").performClick()
        scrollTo(hasText("Nico Hülkenberg")); ui.onNodeWithText("Nico Hülkenberg").assertIsDisplayed()
    }

    @Test fun pre1958ConstructorStateIsIntentional() {
        seasonContent(1957, Result.Success(championship(1957).copy(constructors = emptyList())))
        ui.onNodeWithText("Constructors' Championship not contested").assertIsDisplayed()
        tab("Constructors").performClick()
        scrollTo(hasTestTag("constructors-not-contested"))
        ui.onAllNodesWithText("Introduced in 1958").onLast().assertIsDisplayed()
        ui.onNodeWithText("Championship unavailable").assertDoesNotExist()
        CommunityNavigationTest.captureScreen("season-pre1958")
    }

    @Test fun localizedErrorRetriesWithoutBlockingCalendarOrRaceClick() {
        var retries = 0; var clicks = 0
        seasonContent(standings = Result.Error("Standings are offline."), retry = { retries++ }, raceClick = { clicks++ })
        ui.onNodeWithText("Championship unavailable").assertIsDisplayed()
        CommunityNavigationTest.captureScreen("season-error")
        ui.onNodeWithText("Retry championship").assertHeightIsAtLeast(48.dp).performClick()
        scrollTo(hasText("Australian", substring = true)); ui.onNodeWithText("Australian", substring = true).performClick()
        assertEquals(1, retries); assertEquals(1, clicks)
    }

    @Test fun staleSeasonNeverFlashesPreviousChampionAndResetsTableState() {
        val selected = mutableIntStateOf(2013)
        val standings = mutableStateOf<Result<SeasonChampionship>>(Result.Success(championship()))
        content { RacesSeasonContent(selected.intValue, Result.Success(calendar(selected.intValue)), standings.value, 0, {}, {}, {}, {}) }
        tab("Constructors").performClick()
        ui.runOnIdle { selected.intValue = 1993 }
        ui.onNodeWithTag("driver-champion").assertDoesNotExist()
        ui.onNodeWithText("Loading championship").assertIsDisplayed()
        scrollTo(hasText("Australian", substring = true)); ui.onNodeWithText("Australian", substring = true).assertIsDisplayed()
        ui.runOnIdle { standings.value = Result.Success(championship(1993)) }
        scrollTo(hasText("Drivers") and tabRole); tab("Drivers").assertIsSelected()
    }

    @Test fun bundled1993And2013OutcomesLeadTheirRealCalendar() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        val manifest = assets.open("historical/seasons.json").bufferedReader().use { JSONObject(it.readText()) }
        val data = listOf(1993, 2013).associateWith { year ->
            val json = assets.open("historical/$year.json").bufferedReader().use { JSONObject(it.readText()) }
            parseLegacySeason(year, manifest, json) to parseLegacyChampionship(year, json)
        }
        val selected = mutableIntStateOf(1993)
        content {
            val (calendar, standings) = data.getValue(selected.intValue)
            RacesSeasonContent(selected.intValue, Result.Success(calendar), Result.Success(standings), 0, {}, {}, {}, {})
        }
        for ((year, name) in listOf(1993 to "Alain Prost", 2013 to "Sebastian Vettel")) {
            ui.runOnIdle { selected.intValue = year }
            ui.onNodeWithTag("driver-champion").assertIsDisplayed().assertTextEquals(name)
            val standings = data.getValue(year).second
            ui.onNodeWithTag("constructor-champion").assertTextEquals(standings.constructorChampion!!.name)
            CommunityNavigationTest.captureScreen("archive-$year-summary")
            scrollTo(hasTestTag("standing-drivers-${standings.driverChampion!!.id}"))
            ui.onNodeWithTag("standing-drivers-${standings.driverChampion!!.id}").assertTextContains(name).assertTextContains("${standings.driverChampion!!.points} pts")
            CommunityNavigationTest.captureScreen("archive-$year-drivers")
            scrollTo(hasText("Constructors") and tabRole); tab("Constructors").performClick()
            scrollTo(hasTestTag("standing-constructors-${standings.constructorChampion!!.id}"))
            CommunityNavigationTest.captureScreen("archive-$year-constructors")
            scrollTo(hasText("RACE CALENDAR"))
            ui.onNodeWithText("${data.getValue(year).first.races.size} / ${data.getValue(year).first.races.size} rounds complete").assertIsDisplayed()
            CommunityNavigationTest.captureScreen("archive-$year-calendar")
        }
    }

    private fun readable(tag: String, label: String) {
        val node = ui.onNodeWithTag(tag, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertFalse("Clipped lines: $label", layout.multiParagraph.didExceedMaxLines)
            assertTrue("Clipped height: $label", layout.multiParagraph.height <= layout.size.height + 1f)
            for (line in 0 until layout.lineCount) assertTrue("Clipped width: $label", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f)
        }
    }
    private fun layout(width: Int, scale: Float) {
        val standings = championship().copy(drivers = championship().drivers.map { if (it.position == 1) it.copy(name = "Juan Manuel Fangio", team = "Officine Alfieri Maserati") else it })
        content(width, scale) { RacesSeasonContent(2013, Result.Success(calendar()), Result.Success(standings), 0, {}, {}, {}, {}) }
        readable("driver-champion", "Juan Manuel Fangio")
        readable("constructor-champion", "Red Bull Racing")
        CommunityNavigationTest.captureScreen("season-summary-$width-$scale")
        scrollTo(hasTestTag("standing-drivers-driver-0"))
        val row = ui.onNodeWithTag("standing-drivers-driver-0").getBoundsInRoot()
        readable("standing-name-drivers-driver-0", "Juan Manuel Fangio")
        readable("standing-team-drivers-driver-0", "Officine Alfieri Maserati")
        readable("standing-points-drivers-driver-0", "397 pts")
        val name = ui.onNodeWithTag("standing-name-drivers-driver-0", useUnmergedTree = true).getBoundsInRoot()
        val points = ui.onNodeWithTag("standing-points-drivers-driver-0", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("Identity and points must not overlap", name.right < points.left)
        assertTrue("Points stay in the row", points.right <= row.right)
        assertTrue("Row stays inside the viewport", row.left >= 0.dp && row.right <= width.dp)
        CommunityNavigationTest.captureScreen("season-standings-$width-$scale")
        scrollTo(hasText("RACE CALENDAR")); ui.onNodeWithText("RACE CALENDAR").assertIsDisplayed()
        CommunityNavigationTest.captureScreen("season-calendar-$width-$scale")
    }
    @Test fun layout411Normal() = layout(411, 1f)
    @Test fun layout320Normal() = layout(320, 1f)
    @Test fun layout411LargeFont() = layout(411, 1.5f)
    @Test fun layout320LargeFont() = layout(320, 1.5f)
}
