package com.sana.racedash

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.sana.racedash.ui.components.chartTicks
import com.sana.racedash.ui.components.legible
import com.sana.racedash.ui.components.spreadLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RDChartTest {
    @Test fun teamColoursMoveOnlyAsFarAsContrastNeeds() {
        val mint = Color(0xFF27F4D2); val white = Color.White; val night = Color(0xFF101217)
        fun ratio(a: Color, b: Color) = (maxOf(a.luminance(), b.luminance()) + .05f) / (minOf(a.luminance(), b.luminance()) + .05f)
        assertTrue(ratio(legible(mint, white, 4.5f), white) >= 4.5f)
        assertEquals(mint, legible(mint, night, 4.5f))
        assertTrue(ratio(legible(Color(0xFF14142E), night, 3f), night) >= 3f)
        assertTrue(legible(mint, white, 3f).luminance() > legible(mint, white, 4.5f).luminance())
    }

    @Test fun ticksAreRoundAndInsideTheRange() {
        assertEquals(listOf(0f, 200f, 400f), chartTicks(0f, 442f))
        assertEquals(listOf(88f, 90f, 92f), chartTicks(87.3f, 93.1f, 3))
        assertTrue(chartTicks(-1.2f, .8f).all { it in -1.2f..(.8f) })
        assertEquals(listOf(5f), chartTicks(5f, 5f))
    }

    @Test fun crowdedLabelsKeepOrderSpacingAndBounds() {
        val placed = spreadLabels(listOf(98f, 97f, 99f, 10f), 12f, 0f, 100f)
        assertEquals(100f, placed[2]); assertEquals(88f, placed[0]); assertEquals(76f, placed[1]); assertEquals(10f, placed[3])
        val top = spreadLabels(listOf(0f, 1f), 12f, 5f, 100f)
        assertEquals(listOf(5f, 17f), top)
    }
}
