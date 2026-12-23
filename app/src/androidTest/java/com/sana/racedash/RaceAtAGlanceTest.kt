package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDateTime

class RaceAtAGlanceTest {
    @get:Rule val ui = createComposeRule()
    private val race = Race(1, "British Grand Prix", "Britain", "UK", "Silverstone", "Silverstone", 52, 5.89, 1950,
        LocalDateTime.of(2099, 7, 5, 14, 0), 0, "", false, "", 0, "", 1, SessionStatus.COMPLETED)
    private val results = RoundResults(raceResults = listOf(
        RaceResult(1, "ANT", "Andrea Kimi Antonelli", "Mercedes", "", "25", 4, "Finished"),
        RaceResult(2, "RUS", "George Russell", "Mercedes", "", "18", 2, "Finished"),
        RaceResult(3, "HAM", "Lewis Hamilton", "Ferrari", "", "15", 3, "Finished")))

    private fun enrichedRecap() = requireNotNull(computeRaceRecap(race, results.copy(
        qualiResults = listOf(QualiResult(1, "RUS", "George Russell", "Mercedes")),
        telemetry = TelemetryData(fastestLaps = listOf(FastestLapData(1, "HAM", "Lewis Hamilton", "Ferrari", "1:27.123", 42)),
            overtakes = OvertakesSummary(30, listOf(TopOvertaker("ANT", "Andrea Kimi Antonelli", "Mercedes", 8))),
            weather = WeatherSummary(44.5, wasWetRace = true, hasWetRace = true),
            raceControl = listOf(RaceControlIncident(10, "SafetyCar", "", "SAFETY CAR DEPLOYED"))),
        championshipSwing = ChampionshipSwingData(listOf(ChampionshipSwingEntry("ANT", "Andrea Kimi Antonelli", "Mercedes", 100.0, 125.0, 25.0, true, true))))))

    @Test fun completedRaceShowsGlanceBeforeDetailedClassificationAndKeepsTabs() {
        ui.setContent { RaceDashTheme(ThemeMode.LIGHT) { Surface { RaceDetailScreen(race, results, onBack = {}) } } }
        ui.onNodeWithText("RACE AT A GLANCE").assertIsDisplayed()
        ui.onNodeWithTag("glance-winner", useUnmergedTree = true).assertTextEquals("Andrea Kimi Antonelli")
        ui.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Results"))
        ui.onNodeWithText("Results").assertIsSelected()
        ui.onNodeWithText("Schedule").performClick().assertIsSelected()
        ui.onNodeWithText("Results").performClick().assertIsSelected()
    }

    @Test fun upcomingAndLiveNeverShowFinalRecapEvenWithStaleClassification() {
        var status by mutableStateOf(SessionStatus.SCHEDULED)
        ui.setContent { RaceDashTheme { Surface { RaceDetailScreen(race.copy(status = status), results, onBack = {}) } } }
        ui.onNodeWithTag("race-at-a-glance").assertDoesNotExist()
        ui.runOnIdle { status = SessionStatus.LIVE }
        ui.onNodeWithTag("race-at-a-glance").assertDoesNotExist()
    }

    @Test fun missingOptionalFactsAreOmittedWhileCoreRemains() {
        val recap = requireNotNull(computeRaceRecap(race, results))
        ui.setContent { RaceDashTheme { Surface { RaceAtAGlance(recap) } } }
        ui.onNodeWithText("RACE AT A GLANCE").assertExists()
        ui.onNodeWithText("3 classified finishers", useUnmergedTree = true).assertExists()
        for (label in listOf("Pole", "Fastest lap", "Conditions", "Position changes", "Race control", "CHAMPIONSHIP IMPACT"))
            ui.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
        val announcements = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
        assertEquals("Winner, two podium places, supplied grid-based mover and classification", 5, announcements.size)
        announcements.forEach { node ->
            assertTrue(node.config[SemanticsProperties.ContentDescription].all { it.isNotBlank() && !it.endsWith(", ") })
            assertFalse(node.config.contains(SemanticsProperties.Text))
        }
    }

    @Test fun genuineZeroOvertakesAndDryWeatherAreShown() {
        val recap = requireNotNull(computeRaceRecap(race, results.copy(telemetry = TelemetryData(
            overtakes = OvertakesSummary(0), weather = WeatherSummary(wasWetRace = false, hasWetRace = true)))))
        ui.setContent { RaceDashTheme { Surface { RaceAtAGlance(recap) } } }
        ui.onNodeWithText("Position changes", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("0", useUnmergedTree = true).assertExists()
        ui.onNodeWithText("Dry race", useUnmergedTree = true).assertExists()
        ui.onAllNodes(hasText("°C", substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun completeFactsWrapAt320dpLargeFontAcrossEveryTheme() {
        val recap = enrichedRecap()
        var theme by mutableStateOf(ThemeMode.LIGHT)
        var width by mutableIntStateOf(320)
        var scale by mutableFloatStateOf(1.5f)
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                RaceDashTheme(theme) { Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.width(width.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { RaceAtAGlance(recap) }
                    }
                } }
            }
        }
        for (mode in ThemeMode.entries) for ((size, font) in listOf(320 to 1.5f, 411 to 1f)) {
            ui.runOnIdle { theme = mode; width = size; scale = font }
            ui.waitForIdle()
            ui.onNodeWithTag("race-at-a-glance").assertWidthIsEqualTo((size - 32).dp)
            ui.onNodeWithText("CHAMPIONSHIP IMPACT").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("RACE AT A GLANCE").performScrollTo()
            CommunityNavigationTest.captureScreen("glance-${mode.name}-$size-$font")
            val texts = ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            for (node in texts) {
                val layouts = mutableListOf<TextLayoutResult>()
                node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                layouts.forEach { assertFalse("$mode / ${size}dp / $font: ${it.layoutInput.text}; width=${it.didOverflowWidth}, height=${it.didOverflowHeight}, size=${it.size}, lines=${it.lineCount}", it.hasVisualOverflow) }
            }
        }
    }

    @Test fun factsHaveOneNaturalAnnouncementAndMeaningfulHeadings() {
        val recap = enrichedRecap().copy(dnfCount = 1, dnsCount = 1, dsqCount = 1)
        ui.setContent { RaceDashTheme { Surface { RaceAtAGlance(recap) } } }
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        ui.onNode(hasText("RACE AT A GLANCE") and heading).assertExists()
        ui.onNode(hasText("CHAMPIONSHIP IMPACT") and heading).assertExists()
        for (speech in listOf(
            "Andrea Kimi Antonelli, winner, Mercedes",
            "George Russell, second place, Mercedes",
            "Lewis Hamilton, third place, Ferrari",
            "Pole, George Russell, Mercedes",
            "Fastest lap, Lewis Hamilton, 1 minute 27.123 seconds, lap 42",
            "Biggest mover, Andrea Kimi Antonelli, gained 3 positions, from position 4 to position 1",
            "Race, 3 classified finishers, 1 did not finish, 1 did not start, 1 disqualified",
            "Andrea Kimi Antonelli, gained 25 championship points"
        )) {
            ui.onAllNodesWithContentDescription(speech).assertCountEquals(1)
            ui.onNodeWithContentDescription(speech).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        }
    }
}
