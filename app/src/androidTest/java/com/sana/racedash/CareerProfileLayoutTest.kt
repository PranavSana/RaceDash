package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Real profile composition; no network, ViewModel, or current-season fixtures required. */
class CareerProfileLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val constructor = ProfileIdentity("maserati", "Officine Alfieri Maserati")
    private val secondTeam = ProfileIdentity("ferrari", "Scuderia Ferrari")
    private fun profile(kind: ProfileKind = ProfileKind.DRIVER) = CareerProfile(
        kind = kind, identity = ProfileIdentity("fangio", "Juan Manuel Fangio"),
        seasons = listOf(
            CareerSeason(1957, 1, "40", 4, 6, null, 7, teams = listOf(constructor)),
            CareerSeason(1956, 1, "30", 3, 5, null, 7, teams = listOf(secondTeam, constructor)),
            CareerSeason(1955, 1, "40", 4, 5, null, 7, teams = listOf(constructor)),
            CareerSeason(1954, 1, "42", 6, 7, null, 8, teams = listOf(constructor)),
            CareerSeason(1953, 2, "28", 1, 4, null, 8, teams = listOf(constructor))
        ), coverageLabel = "1953–1957", complete = true
    )
    private fun facts() = (1..4).map { i -> ProfileFact("fact-$i", "Fact $i", "Verified historical account $i.", "Additional context $i.", listOf(FactSource("Formula 1", "https://www.formula1.com/"))) }
    private fun content(width: Int = 411, scale: Float = 1f, body: @Composable () -> Unit) {
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                RaceDashTheme(theme) { Surface(Modifier.fillMaxSize().systemBarsPadding()) { Box(Modifier.fillMaxSize()) { Box(Modifier.width(width.dp)) { body() } } } }
            }
        }
    }
    private fun scroll(matcher: SemanticsMatcher) = ui.onNodeWithTag("career-content").performScrollToNode(matcher)
    private fun scrollText(text: String) = scroll(hasText(text))

    @Test fun retiredMissingCodeHasCareerAndNoFabricatedCurrentState() {
        content { CareerProfileScreen(profile(), {}) }
        ui.onNodeWithTag("career-name").assertTextEquals("Juan Manuel Fangio")
        ui.onNodeWithTag("career-stat-titles").assertTextContains("4", substring = true)
        ui.onNodeWithText("Unknown Team").assertDoesNotExist()
        ui.onNodeWithText("Season points").assertDoesNotExist()
        ui.onNodeWithText("No race results yet").assertDoesNotExist()
        ui.onNodeWithText("Qualifying P1s").assertDoesNotExist()
        scroll(hasTestTag("season-record-1957"))
        ui.onNodeWithTag("season-record-1957").assertIsDisplayed().assertTextEquals("Champion · 40 pts · 4 wins")
        ui.onNodeWithText("DID YOU KNOW?").assertDoesNotExist()
    }

    @Test fun partialHistoryKeepsKnownTotalsAndIdentifiesTheirCoverage() {
        val record = profile().copy(seasons = listOf(
            CareerSeason(2000, wins = 2),
            CareerSeason(2001, wins = null, qualifyingFirsts = 5)
        ), coverageLabel = "2000–2001")
        content { CareerProfileScreen(record, {}) }
        ui.onNodeWithTag("career-stat-wins").assertTextContains("2").assertTextContains("Wins · 1/2 seasons")
        ui.onNodeWithTag("career-stat-qualifying").assertTextContains("5").assertTextContains("Qualifying P1s · 1/2 seasons")
    }

    @Test fun incompleteCoverageStaysVisibleAndCurrentSlotsOnlyShowForActiveProfiles() {
        val state = mutableStateOf(profile().copy(complete = false, active = true, message = "Recent seasons are offline."))
        var retries = 0
        content { CareerProfileScreen(state.value, {}, onRetry = { retries++ }, currentSummary = { Text("Current championship") }, currentDetails = { Text("Current race detail") }) }
        ui.onNodeWithText("Recorded history").assertIsDisplayed()
        ui.onNodeWithText("1953–1957").assertIsDisplayed()
        scrollText("Current championship"); ui.onNodeWithText("Current championship").assertIsDisplayed()
        scrollText("Retry recent seasons"); ui.onNodeWithText("Retry recent seasons").assertHeightIsAtLeast(48.dp).performClick()
        scrollText("Current race detail"); ui.onNodeWithText("Current race detail").assertIsDisplayed()
        assertEquals(1, retries)
        ui.runOnIdle { state.value = state.value.copy(active = false) }
        ui.onNodeWithText("Current championship").assertDoesNotExist()
        ui.onNodeWithText("Current race detail").assertDoesNotExist()
    }

    @Test fun multipleTeamsWrapAndNavigateByCanonicalIdentity() {
        val clicked = mutableListOf<String>()
        content { CareerProfileScreen(profile(), {}, onConstructor = { clicked += it }) }
        scroll(hasTestTag("season-team-1956-ferrari"))
        ui.onNodeWithTag("season-team-1956-ferrari").assertHeightIsAtLeast(48.dp).performClick()
        scroll(hasTestTag("season-team-1956-maserati"))
        ui.onNodeWithTag("season-team-1956-maserati").performClick()
        assertEquals(listOf("ferrari", "maserati"), clicked)
    }

    @Test fun timelineAndFactExpansionRestoreAndExposeSources() {
        val restoration = StateRestorationTester(ui)
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        restoration.setContent { RaceDashTheme(theme) { CareerProfileScreen(profile().copy(facts = facts()), {}) } }
        scrollText("Show all seasons"); ui.onNodeWithText("Show all seasons").assertHeightIsAtLeast(48.dp).performClick()
        scrollText("1953"); ui.onNodeWithText("1953").assertIsDisplayed()
        scrollText("Fact 1"); ui.onNodeWithText("Fact 1").assertHeightIsAtLeast(48.dp).performClick()
        scrollText("Additional context 1."); ui.onNodeWithText("Additional context 1.").assertIsDisplayed()
        scroll(hasTestTag("fact-source-fact-1-0")); ui.onNodeWithTag("fact-source-fact-1-0").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        scrollText("More facts"); ui.onNodeWithText("More facts").performClick()
        scrollText("Fact 4"); ui.onNodeWithText("Fact 4").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        scrollText("Fact 4"); ui.onNodeWithText("Fact 4").assertIsDisplayed()
        scrollText("Additional context 1."); ui.onNodeWithText("Additional context 1.").assertIsDisplayed()
    }

    @Test fun pre1958ConstructorsHaveParticipationWithoutChampionshipRankOrTitles() {
        val old = profile(ProfileKind.CONSTRUCTOR).copy(identity = constructor, seasons = listOf(CareerSeason(1957, wins = 4, drivers = listOf(ProfileIdentity("fangio", "Juan Manuel Fangio")))))
        var selected = ""
        content { CareerProfileScreen(old, {}, onDriver = { selected = it }) }
        ui.onNodeWithTag("career-stat-titles").assertDoesNotExist()
        scrollText("Championship not contested")
        ui.onNodeWithText("Championship not contested").assertIsDisplayed()
        scroll(hasTestTag("roster-fangio")); ui.onNodeWithTag("roster-fangio").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals("fangio", selected)
    }

    @Test fun currentConstructorCountsOnlyCompletedChampionshipsAndDisplaysKnownQualifying() {
        content { CareerProfileScreen(profile(ProfileKind.CONSTRUCTOR).copy(identity = secondTeam, active = true, seasons = listOf(CareerSeason(2026, 1, "200.5", 5, qualifyingFirsts = 4, completed = false), CareerSeason(2000, 1, "170", 10, qualifyingFirsts = 8))), {}, currentSummary = { Text("Current constructor") }) }
        ui.onNodeWithTag("career-stat-titles").assertTextContains("1", substring = true)
        scrollText("Current constructor"); ui.onNodeWithText("Current constructor").assertIsDisplayed()
        scrollText("P1 · 200.5 pts · 5 wins · In progress")
        ui.onNodeWithText("P1 · 200.5 pts · 5 wins · In progress").assertIsDisplayed()
    }

    private fun readable(tag: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertFalse("Text clipped: $tag", layout.multiParagraph.didExceedMaxLines)
            assertTrue("Height clipped: $tag", layout.multiParagraph.height <= layout.size.height + 1f)
            for (line in 0 until layout.lineCount) assertTrue("Width clipped: $tag", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f)
        }
    }
    private fun layout(width: Int, scale: Float) {
        content(width, scale) { CareerProfileScreen(profile().copy(facts = facts()), {}) }
        readable("career-name")
        readable("career-stat-label-titles")
        CommunityNavigationTest.captureScreen("career-identity-$width-$scale")
        scroll(hasTestTag("season-team-1956-maserati")); readable("season-team-name-1956-maserati")
        CommunityNavigationTest.captureScreen("career-timeline-$width-$scale")
        scrollText("Fact 1"); ui.onNodeWithText("Fact 1").performClick()
        scrollText("Verified historical account 1."); readable("fact-text-fact-1")
        CommunityNavigationTest.captureScreen("career-facts-$width-$scale")
    }
    @Test fun layout411Normal() = layout(411, 1f)
    @Test fun layout320Normal() = layout(320, 1f)
    @Test fun layout411LargeFont() = layout(411, 1.5f)
    @Test fun layout320LargeFont() = layout(320, 1.5f)
}
