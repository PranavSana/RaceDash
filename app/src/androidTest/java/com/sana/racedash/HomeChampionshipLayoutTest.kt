package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Regression for the clipped gap row: 320dp wide at 1.5x font, the worst QA case. */
class HomeChampionshipLayoutTest {
    @get:Rule val compose = createComposeRule()

    private fun setCards(fontScale: Float, width: Int) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(width.dp)) {
                        HomeLeadersRow { label ->
                            HomeLeader("Drivers", "Antonelli", "Kimi · Mercedes", "340", homeDriverGap(340f, 238f, "Russell"), label, Modifier.weight(1f).testTag("drivers"), {}) { Spacer(Modifier.size(48.dp)) }
                            HomeLeader("Constructors", "Mercedes", "Season leader", "578", homeConstructorGap("578", "444", "Ferrari"), label, Modifier.weight(1f).testTag("constructors"), {}) { Spacer(Modifier.size(48.dp)) }
                        }
                    }
                }
            }
        }
    }

    private fun check(fontScale: Float, width: Int) {
        setCards(fontScale, width)
        compose.onNodeWithText("+102 over Russell", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("+134 over Ferrari", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("CONSTRUCTORS", useUnmergedTree = true).assertIsDisplayed()
        // The reported bug: "CONSTRUCTORS" broke mid-word into two lines.
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("CONSTRUCTORS", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertEquals("CONSTRUCTORS must stay on one line", 1, layouts.single().lineCount)
        val a = compose.onNodeWithTag("drivers").getBoundsInRoot()
        val b = compose.onNodeWithTag("constructors").getBoundsInRoot()
        assertEquals("cards must be equal height", a.height.value, b.height.value, .5f)
    }

    @Test fun gapAndEqualHeightAtNormalWidth() = check(1f, 411)
    @Test fun gapAndEqualHeightAt320dp() = check(1f, 320)
    @Test fun gapAndEqualHeightAt320dpWithLargeFont() = check(1.5f, 320)
}
