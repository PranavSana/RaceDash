package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

class ChampionshipProgressionLayoutTest {
    @get:Rule val ui = createComposeRule()
    private fun progression(category: ProgressionCategory = ProgressionCategory.DRIVERS, season: Int = 1991) = ChampionshipProgression(
        season, category, listOf(ProgressionRound(1, "Phoenix"), ProgressionRound(3, "San Marino"), ProgressionRound(6, "Mexico")),
        (0..5).map { index -> ProgressionSeries(ProfileIdentity("competitor-$index", listOf("Ayrton Senna", "Alain Prost", "Nigel Mansell", "Gerhard Berger", "Nelson Piquet", "Jean Alesi")[index]),
            listOf(ProgressionPoint(1, "${10 - index}.5", index + 1), ProgressionPoint(3, "${22 - index}.5", if (index == 0) null else 6 - index), ProgressionPoint(6, "${35 - index}.5", index + 1))) }, false)

    private fun content(width: Int = 411, scale: Float = 1f, body: @Composable () -> Unit) {
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                RaceDashTheme(mode) { Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                    Box(Modifier.fillMaxSize()) {
                        Column(Modifier.width(width.dp).verticalScroll(rememberScrollState()).padding(16.dp)) { body() }
                    }
                } }
            }
        }
    }
    private fun tag(name: String) = ui.onNodeWithTag(name)
    private fun scrollText(text: String) = ui.onNodeWithText(text).performScrollTo()

    @Test fun latestRoundUsesExactPointsAndNeverClaimsChampion() {
        content { ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(progression()), {}, {}) }
        tag("progression-round").assertTextContains("Round 6 · Mexico")
        tag("progression-detail-competitor-0").assertTextContains("35.5 points", substring = true)
        ui.onNodeWithText("Current championship").assertExists()
        ui.onAllNodes(hasText("WORLD CHAMPION", substring = true)).assertCountEquals(0)
        tag("progression-detail-competitor-5").assertDoesNotExist()
        tag("progression-drivers").assertIsSelected().assertHeightIsAtLeast(48.dp)
        tag("progression-constructors").assertHeightIsAtLeast(48.dp)
    }

    @Test fun sourceMessageExplainsTheDisplayedSnapshots() {
        val data = progression().copy(message = "Earlier official positions are unavailable.")
        content { ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(data), {}, {}) }
        ui.onNodeWithText("Earlier official positions are unavailable.").assertExists()
    }

    @Test fun roundControlsAndNearestTapKeepMissingRankExplicit() {
        content { ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(progression()), {}, {}) }
        tag("progression-previous").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        tag("progression-round").assertTextContains("Round 3 · San Marino")
        tag("progression-detail-competitor-0").assertTextContains("Position unavailable", substring = true)
        tag("progression-detail-competitor-0").assertTextContains("22.5 points", substring = true)
        tag("progression-plot").performScrollTo().performTouchInput { click(Offset(width.toFloat() - 1f, centerY)) }
        tag("progression-round").assertTextContains("Round 6 · Mexico")
        tag("progression-plot").performTouchInput { click(Offset(width * .4f, centerY)) }
        tag("progression-round").assertTextContains("Round 3 · San Marino")
        tag("progression-plot").performTouchInput { swipe(Offset(width - 1f, centerY), Offset(0f, centerY)) }
        tag("progression-round").assertTextContains("Round 1 · Phoenix")
        tag("progression-plot").assert(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
    }

    @Test fun missingSnapshotIsUnavailableAndDetailsFollowOfficialPosition() {
        val data = progression().let { data -> data.copy(series = data.series.mapIndexed { index, series ->
            if (index == 2) series.copy(points = series.points.filter { it.round != 3 }) else series
        }) }
        content { ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(data), {}, {}) }
        tag("progression-previous").performScrollTo().performClick()
        tag("progression-detail-competitor-2").assertTextContains("No snapshot", substring = true)
        val first = tag("progression-detail-competitor-4").getBoundsInRoot()
        val later = tag("progression-detail-competitor-1").getBoundsInRoot()
        assertTrue("Details use official positions, not a points sort", first.top < later.top)
        CommunityNavigationTest.captureScreen("progression-gap")
    }

    @Test fun selectionIsBoundedAndRestoredAcrossCategories() {
        val category = mutableStateOf(ProgressionCategory.DRIVERS)
        content { ChampionshipProgressionSection(1991, category.value, Result.Success(progression(category.value)), { category.value = it }, {}) }
        tag("progression-choose").performScrollTo().performClick()
        tag("progression-choice-competitor-5").performScrollTo().assertIsNotEnabled()
        tag("progression-choice-competitor-0").performScrollTo().performClick()
        tag("progression-choice-competitor-5").performScrollTo().assertIsEnabled().performClick()
        tag("progression-choose").performScrollTo().performClick()
        tag("progression-detail-competitor-0").assertDoesNotExist()
        tag("progression-detail-competitor-5").assertExists()
        tag("progression-constructors").performScrollTo().performClick()
        tag("progression-detail-competitor-0").assertExists()
        tag("progression-drivers").performScrollTo().performClick()
        tag("progression-detail-competitor-0").assertDoesNotExist()
        tag("progression-detail-competitor-5").assertExists()
    }

    @Test fun notContestedAndRetryStayInsideSection() {
        var retries = 0
        val state = mutableStateOf<Result<ChampionshipProgression>>(Result.Error("Progression is offline."))
        content { ChampionshipProgressionSection(1950, ProgressionCategory.CONSTRUCTORS, state.value, {}, { retries++ }) }
        ui.onNodeWithText("Progression is offline.").assertExists()
        tag("progression-retry").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, retries)
        ui.runOnIdle { state.value = Result.Success(progression(ProgressionCategory.CONSTRUCTORS, 1950).copy(contested = false, series = emptyList())) }
        ui.onNodeWithText("Not contested · introduced in 1958").assertExists()
        tag("progression-plot").assertDoesNotExist()
    }

    private fun layout(width: Int, scale: Float) {
        content(width = width, scale = scale) { ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(progression()), {}, {}) }
        for (index in 0..4) {
            tag("progression-detail-competitor-$index").performScrollTo().assertTextContains("${35 - index}.5 points", substring = true)
            val bounds = tag("progression-detail-competitor-$index").getBoundsInRoot()
            assertTrue(bounds.right - bounds.left <= (width - 32).dp + 1.dp)
            val points = ui.onNodeWithText("${35 - index}.5 points · Position ${index + 1}", useUnmergedTree = true)
            val layouts = mutableListOf<TextLayoutResult>()
            points.performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue(layouts.isNotEmpty())
            layouts.forEach { text ->
                assertFalse(text.multiParagraph.didExceedMaxLines)
                assertTrue(text.multiParagraph.height <= text.size.height + 1f)
                for (line in 0 until text.lineCount) assertTrue(text.getLineRight(line) - text.getLineLeft(line) <= text.size.width + 1f)
            }
        }
        tag("progression-previous").performScrollTo().assertHeightIsAtLeast(48.dp)
        CommunityNavigationTest.captureScreen("progression-$width-$scale")
    }
    @Test fun layout411Normal() = layout(411, 1f)
    @Test fun layout320Normal() = layout(320, 1f)
    @Test fun layout411LargeFont() = layout(411, 1.5f)
    @Test fun layout320LargeFont() = layout(320, 1.5f)

    @Test fun selectionAndRoundSurviveSavedInstanceRestore() {
        val restoration = StateRestorationTester(ui)
        restoration.setContent { RaceDashTheme { Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
            ChampionshipProgressionSection(1991, ProgressionCategory.DRIVERS, Result.Success(progression()), {}, {})
        } } } }
        tag("progression-previous").performScrollTo().performClick()
        tag("progression-selected-competitor-0").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        tag("progression-round").assertTextContains("Round 3 · San Marino")
        tag("progression-detail-competitor-0").assertDoesNotExist()
    }
}
