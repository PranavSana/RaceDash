package com.sana.racedash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Rule
import org.junit.Test

class HeadToHeadScreenTest {
    @get:Rule val ui = createComposeRule()

    private val alpha = H2HDriver("alpha", "Alpha Driver", "ALP", "Red Bull")
    private val bravo = H2HDriver("bravo", "Bravo Driver", "BRA", "Mercedes")
    private val current = H2HSeason(
        2026, listOf(alpha, bravo), listOf(H2HRace(1, "Race 1"), H2HRace(2, "Race 2")),
        results = mapOf(
            "alpha" to mapOf(1 to H2HEntry(H2HOutcome.CLASSIFIED, 1, 2), 2 to H2HEntry(H2HOutcome.RETIRED, null, 1)),
            "bravo" to mapOf(1 to H2HEntry(H2HOutcome.CLASSIFIED, 2, 1), 2 to H2HEntry(H2HOutcome.CLASSIFIED, 2, 3))),
        qualifying = mapOf("alpha" to mapOf(1 to 1, 2 to 3), "bravo" to mapOf(1 to 2, 2 to 1)),
        standings = mapOf("alpha" to H2HStanding(1, "25"), "bravo" to H2HStanding(2, "18")))
    // A historical season: different drivers, no qualifying and no official standings available.
    private val historical = H2HSeason(
        2019, listOf(H2HDriver("charlie", "Charlie Driver", "CHA", "Ferrari"), H2HDriver("delta", "Delta Driver", null, "McLaren")),
        listOf(H2HRace(1, "Race One")),
        results = mapOf("charlie" to mapOf(1 to H2HEntry(H2HOutcome.CLASSIFIED, 1)), "delta" to mapOf(1 to H2HEntry(H2HOutcome.CLASSIFIED, 3))),
        qualifying = null, standings = null)

    @Composable private fun Harness(start: Int) {
        val seasons = mapOf(2026 to current, 2019 to historical)
        var year by remember { mutableIntStateOf(start) }
        var pair by remember { mutableStateOf<Pair<String?, String?>>(null to null) }
        val season = seasons.getValue(year)
        RaceDashTheme { Surface {
            HeadToHeadContent(year, seasons.keys.toList(), Result.Success(season), pair.first, pair.second,
                onSeason = { year = it },
                onPick = { side, id -> val (l, r) = reconcilePair(season, pair.first, pair.second); pair = selectDriver(season, side, id, l, r) },
                onRetry = {}, onBack = {})
        } }
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        ui.onNode(hasScrollAction()).performScrollToNode(matcher)
    }

    @Test fun seasonSelectorAndEverySectionRender() {
        ui.setContent { Harness(2026) }
        ui.onNodeWithTag("h2h-season").assertIsDisplayed()
        ui.onNodeWithText("2026").assertIsDisplayed()
        ui.onNodeWithTag("h2h-section-Championship").assertIsDisplayed()
        scrollTo(hasTestTag("h2h-section-Race")); ui.onNodeWithTag("h2h-section-Race").assertExists()
        scrollTo(hasTestTag("h2h-section-Qualifying")); ui.onNodeWithTag("h2h-section-Qualifying").assertExists()
        scrollTo(hasText("ROUND BY ROUND")); ui.onNodeWithText("ROUND BY ROUND").assertExists()
        ui.onNodeWithContentDescription("Position. Alpha Driver P1. Bravo Driver P2. Alpha Driver is ahead.").assertExists()
    }

    @Test fun unavailableValuesAreSpokenAsUnavailableAndQualifyingCollapsesToOneNote() {
        ui.setContent { Harness(2019) }
        ui.onNodeWithContentDescription("Points. Charlie Driver unavailable. Delta Driver unavailable.").assertExists()
        ui.onNodeWithContentDescription("Position. Charlie Driver unavailable. Delta Driver unavailable.").assertExists()
        scrollTo(hasTestTag("h2h-qualifying-unavailable"))
        ui.onNodeWithTag("h2h-qualifying-unavailable").assertExists()
        ui.onNodeWithText("Qualifying H2H").assertDoesNotExist()
    }

    @Test fun shareCardActionIsLabelledAndOpensThePreviewWithShare() {
        ui.setContent { Harness(2026) }
        ui.onNodeWithContentDescription("Share head to head card").assertIsDisplayed().performClick()
        ui.onNodeWithText("Share").assertIsDisplayed() // the preview dialog's Share button
        ui.onNodeWithText("HEAD TO HEAD · 2026", substring = true).assertExists() // the dedicated card, not a screenshot of the screen
    }

    @Test fun roundRowsSpeakBothResultsAndWhoIsAhead() {
        ui.setContent { Harness(2026) }
        val row = hasContentDescription("Round 2, Race 2. Alpha Driver did not finish. Bravo Driver P2. Bravo Driver is ahead.")
        scrollTo(row); ui.onNode(row).assertExists()
    }

    @Test fun narrowWidthAtDoubleFontScaleStacksSelectorsAndKeepsRowsReachable() {
        ui.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) { Box(Modifier.width(320.dp)) { Harness(2026) } }
        }
        ui.onNodeWithText("DRIVER A").assertIsDisplayed()
        ui.onNodeWithText("DRIVER B").assertIsDisplayed() // stacked, not squeezed side by side
        val wins = hasContentDescription("Wins. Alpha Driver 1. Bravo Driver 0. Alpha Driver is ahead.")
        scrollTo(wins); ui.onNode(wins).assertExists()
        val round = hasContentDescription("Round 1, Race 1. Alpha Driver P1. Bravo Driver P2. Alpha Driver is ahead.")
        scrollTo(round); ui.onNode(round).assertExists()
    }

    @Test fun changingTheSeasonReplacesTheDriverPoolAndTheComparison() {
        ui.setContent { Harness(2026) }
        ui.onAllNodesWithText("Alpha Driver").onFirst().assertExists()
        ui.onNodeWithTag("h2h-season").performClick()
        ui.onNodeWithText("2019").performClick()
        ui.waitForIdle()
        ui.onAllNodesWithText("Alpha Driver").assertCountEquals(0)          // stale 2026 selection is gone
        ui.onAllNodesWithText("Charlie Driver").onFirst().assertExists()    // drivers of the selected season only
        ui.onNodeWithText("2019").assertIsDisplayed()
        ui.onNodeWithContentDescription("Wins. Charlie Driver 1. Delta Driver 0. Charlie Driver is ahead.").assertExists()
    }
}
