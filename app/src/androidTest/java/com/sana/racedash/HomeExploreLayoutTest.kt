package com.sana.racedash

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeExploreLayoutTest {
    @get:Rule val ui = createComposeRule()

    private fun check(width: Int, fontScale: Float) {
        var compareClicks = 0
        var awardsClicks = 0
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                RaceDashTheme(ThemeMode.AMOLED) {
                    Box(Modifier.width(width.dp)) {
                        HomeExploreRow({ compareClicks++ }, { awardsClicks++ })
                    }
                }
            }
        }
        val left = ui.onNodeWithText("Head to head").assertHasClickAction().getBoundsInRoot()
        val right = ui.onNodeWithText("Season awards").assertHasClickAction().getBoundsInRoot()
        assertEquals("top edges", left.top.value, right.top.value, .01f)
        assertEquals("bottom edges", left.bottom.value, right.bottom.value, .01f)
        assertEquals("card widths", (left.right - left.left).value, (right.right - right.left).value, .5f)
        assertEquals("existing card gap", 10f, (right.left - left.right).value, .5f)
        assertTrue("nonzero card height", left.bottom > left.top)
        ui.onNodeWithText("⇄", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("☆", useUnmergedTree = true).assertDoesNotExist()
        for ((label, card) in listOf("Head to head" to left, "Compare any two drivers" to left,
            "Season awards" to right, "Wins, poles, movers" to right)) {
            val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            val bounds = text.getBoundsInRoot()
            assertTrue("$label must fit inside its card", bounds.top >= card.top && bounds.bottom <= card.bottom)
            val layouts = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertTrue("Missing text layout: $label", layouts.isNotEmpty())
            assertTrue("Clipped text: $label", layouts.all { layout ->
                !layout.multiParagraph.didExceedMaxLines && layout.multiParagraph.height <= layout.size.height + 1f &&
                    (0 until layout.lineCount).all { line ->
                        layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f
                    }
            })
        }
        ui.onNodeWithText("Head to head").performClick()
        ui.onNodeWithText("Season awards").performClick()
        ui.runOnIdle { assertEquals(1, compareClicks); assertEquals(1, awardsClicks) }
    }

    @Test fun equalCardsAt411dp() = check(411, 1f)
    @Test fun equalCardsAt320dp() = check(320, 1f)
    @Test fun equalCardsAt411dpWithLargeText() = check(411, 1.5f)
    @Test fun equalCardsAt320dpWithLargeText() = check(320, 1.5f)
}
