package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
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
import java.time.LocalDate
import java.time.LocalDateTime

class HomeRacesRefinementTest {
    @get:Rule val ui = createComposeRule()

    private fun content(body: @Composable () -> Unit) {
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, 1.5f)) {
                RaceDashTheme(theme) { Surface(Modifier.systemBarsPadding()) { Column(Modifier.width(320.dp)) { body() } } }
            }
        }
    }

    private fun readable(node: SemanticsNodeInteraction) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertFalse(layout.multiParagraph.didExceedMaxLines)
            assertTrue(layout.multiParagraph.height <= layout.size.height + 1f)
            for (line in 0 until layout.lineCount) assertTrue(layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f)
        }
    }

    private fun race() = Race(1, "United States Grand Prix", "United States", "United States", "Austin", "Austin",
        56, 5.5, 2012, LocalDateTime.now().minusDays(2), 0, "", false, "", 0, "", 1, SessionStatus.COMPLETED)

    @Test fun longCalendarIdentityWrapsAndWholeRowOpensRace() {
        var clicks = 0
        val race = CatalogRace(RaceIdentity(2025, 1), "Emilia Romagna International Grand Prix", LocalDate.of(2025, 5, 18),
            CatalogCircuit("imola", "Autodromo Internazionale Enzo e Dino Ferrari", "Imola", "Italy"), RaceCatalogSource.KAGGLE_LEGACY, true, winnerCode = "VER")
        content { CatalogRaceCard(race, false) { clicks++ } }
        readable(ui.onNodeWithTag("calendar-name-${race.id}", useUnmergedTree = true))
        readable(ui.onNodeWithText("Autodromo Internazionale Enzo e Dino Ferrari · Italy", useUnmergedTree = true))
        ui.onNodeWithTag("calendar-race-${race.id}").assertHeightIsAtLeast(48.dp).performClick()
        ui.runOnIdle { assertEquals(1, clicks) }
        CommunityNavigationTest.captureScreen("refined-calendar-long-320-large")
    }

    @Test fun filtersExposeSelectionAndKeepHistoricalUpcoming() {
        content {
            var filter by remember { mutableIntStateOf(0) }
            RaceCalendarFilters(filter) { filter = it }
        }
        ui.onNodeWithText("All").assertIsSelected().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithText("Upcoming").performClick().assertIsSelected()
        ui.onNodeWithText("All").assertIsNotSelected()
        ui.onNodeWithText("Results").performScrollTo().performClick().assertIsSelected()
    }

    @Test fun sessionNameAndTimeZoneWrapWithoutStatusCollision() {
        val name = "Sprint qualifying session with an extended label"
        val race = race().copy(sessions = listOf(Session(name, LocalDateTime.now().plusDays(2))))
        content { HomeSchedule(race, false) {} }
        readable(ui.onNodeWithText(name, useUnmergedTree = true))
        ui.onNodeWithText("your time", substring = true, useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Next", useUnmergedTree = true).assertIsDisplayed()
        CommunityNavigationTest.captureScreen("refined-session-320-large")
    }

    @Test fun completedRaceHasResultActionInsteadOfZeroCountdown() {
        content { HomeCountdown(race(), true) {} }
        ui.onNodeWithText("View race results").assertHasClickAction()
        ui.onNodeWithText("0d", substring = true).assertDoesNotExist()
    }

    @Test fun loadingCalendarDoesNotInventProgress() {
        content { RacesSeasonContent(2026, Result.Loading, 0, {}, {}, {}) }
        ui.onNodeWithText("Loading calendar").assertIsDisplayed()
        ui.onNodeWithText("0 / 0", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("championship-progression").assertDoesNotExist()
    }

    @Test fun absentPublishedPointsNeverRenderDerivedZero() {
        content {
            HomeChampionship(listOf(DashboardStanding(1, 0f, "Kimi", "Antonelli", "mercedes", "Mercedes", "ANT")),
                emptyList(), emptyMap(), {}, {}, publishedDriverPoints = emptyMap())
        }
        ui.onNodeWithText("— pts", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("0 pts", useUnmergedTree = true).assertDoesNotExist()
    }
}
