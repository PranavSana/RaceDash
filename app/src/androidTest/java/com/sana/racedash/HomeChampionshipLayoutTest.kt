package com.sana.racedash

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.DriverProfile
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Render the actual Home pair, including its artwork choices, without a repository or network. */
class HomeChampionshipLayoutTest {
    @get:Rule val compose = createComposeRule()
    private var driverClicks = 0
    private var teamClicks = 0
    private val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
    private fun card(label: String) = compose.onNodeWithText(label)
    private fun text(label: String) = compose.onNodeWithText(label, useUnmergedTree = true)

    private fun setCards(fontScale: Float, width: Int, wrapped: Boolean = false, localImage: Boolean = false) {
        val team = if (wrapped) "Aston Martin" else "Mercedes"
        val driver = DashboardStanding(1, 365f, "Kimi", if (wrapped) "Hulkenberg" else "Antonelli", "mercedes", team, "ANT")
        val profiles = if (localImage) mapOf("ANT" to DriverProfile("ANT", 12, team,
            "android.resource://com.sana.racedash/${R.drawable.google_g}")) else emptyMap()
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                RaceDashTheme(theme) {
                    Surface(Modifier.systemBarsPadding()) {
                        Box(Modifier.width(width.dp)) {
                            HomeChampionship(listOf(driver, driver.copy(position = 2, points = 263f, lastName = "Russell")),
                                listOf(ConstructorStanding(1, team, "German", "607", "0"), ConstructorStanding(2, "Ferrari", "Italian", "473", "0")),
                                profiles, { assertEquals("ANT", it); driverClicks++ }, { teamClicks++ })
                        }
                    }
                }
            }
        }
    }

    private fun readable(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        text(label).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("Missing text layout: $label", layouts.isNotEmpty())
        layouts.forEach { layout ->
            assertFalse("Clipped lines: $label", layout.multiParagraph.didExceedMaxLines)
            assertTrue("Clipped height: $label", layout.multiParagraph.height <= layout.size.height + 1f)
            for (line in 0 until layout.lineCount)
                assertTrue("Clipped width: $label", layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f)
        }
    }

    private fun check(fontScale: Float, width: Int, wrapped: Boolean = false) {
        setCards(fontScale, width, wrapped)
        val a = card("DRIVERS").getBoundsInRoot()
        val b = card("CONSTRUCTORS").getBoundsInRoot()
        assertEquals("equal card heights", (a.bottom - a.top).value, (b.bottom - b.top).value, .5f)
        assertEquals("equal card widths", (a.right - a.left).value, (b.right - b.left).value, .5f)
        assertEquals("existing card gap", 10f, (b.left - a.right).value, .5f)
        val portrait = compose.onNodeWithTag("championship-portrait", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val logo = compose.onNodeWithTag("championship-logo", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("Portrait should be modestly larger than 48dp", portrait.bottom - portrait.top >= 60.dp)
        assertTrue("Lockup needs more optical height than the portrait", logo.bottom - logo.top > portrait.bottom - portrait.top)
        for ((image, frame) in listOf(portrait to a, logo to b))
            assertTrue("Artwork must stay inside its card", image.left >= frame.left && image.right <= frame.right && image.top >= frame.top && image.bottom <= frame.bottom)
        val surname = if (wrapped) "Hulkenberg" else "Antonelli"
        val team = if (wrapped) "Aston Martin" else "Mercedes"
        assertTrue("Portrait must not overlap the name", portrait.bottom <= text(surname).getBoundsInRoot().top)
        assertTrue("Logo must not overlap the name", logo.bottom <= text(team).getBoundsInRoot().top)
        for ((labels, frame) in listOf(listOf("DRIVERS", surname, "Kimi · $team", "365 pts", "+102 over Russell") to a,
            listOf("CONSTRUCTORS", team, "Season leader", "607 pts", "+134 over Ferrari") to b)) {
            var previousBottom = frame.top
            for (label in labels) {
                readable(label)
                val bounds = text(label).getBoundsInRoot()
                assertTrue("$label overlaps preceding content", bounds.top >= previousBottom)
                assertTrue("$label leaves its card", bounds.left >= frame.left && bounds.right <= frame.right && bounds.bottom <= frame.bottom)
                previousBottom = bounds.bottom
            }
        }
        assertEquals("points baseline", text("365 pts").getBoundsInRoot().top.value, text("607 pts").getBoundsInRoot().top.value, .5f)
        assertEquals("delta row", text("+102 over Russell").getBoundsInRoot().top.value, text("+134 over Ferrari").getBoundsInRoot().top.value, .5f)
        if (fontScale == 1f && !wrapped) {
            assertTrue("No reserved blank name line", text(surname).getBoundsInRoot().bottom - text(surname).getBoundsInRoot().top < 30.dp)
            assertTrue("No reserved blank subtitle line", text("Season leader").getBoundsInRoot().bottom - text("Season leader").getBoundsInRoot().top < 22.dp)
        }
        CommunityNavigationTest.captureScreen("home-championship-${width}-${fontScale}")
        card("DRIVERS").performClick()
        card("CONSTRUCTORS").performClick()
        compose.runOnIdle { assertEquals(1, driverClicks); assertEquals(1, teamClicks) }
    }

    @Test fun equalCardsAtNormalWidth() = check(1f, 411)
    @Test fun equalCardsAt320dp() = check(1f, 320)
    @Test fun equalCardsAtNormalWidthWithLargeFont() = check(1.5f, 411)
    @Test fun equalCardsAt320dpWithLargeFont() = check(1.5f, 320)
    @Test fun wrappedIdentityKeepsPointsAligned() = check(1.5f, 320, wrapped = true)

    @Test fun homeMercedesUsesCurrentNativeColorArtworkForItsTheme() {
        setCards(1f, 411)
        val pixels = compose.onNodeWithTag("championship-logo", useUnmergedTree = true).captureToImage().toPixelMap()
        val night = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val dark = theme.resolve(night) != ThemeMode.LIGHT
        var teal = 0
        var foreground = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
            val c = pixels[x, y]
            if (c.red < .35f && c.green > .4f && c.blue > .4f) teal++
            if (if (dark) c.red > .75f && c.green > .75f && c.blue > .75f else c.red < .25f && c.green < .25f && c.blue < .25f) foreground++
        }
        assertTrue("Current native Petronas teal must be visible", teal > pixels.width * pixels.height / 50)
        assertTrue("Theme-appropriate Mercedes star/lettering must be visible", foreground > pixels.width * pixels.height / 50)
    }

    @Test fun asynchronousPortraitDoesNotBreakCardMeasurement() {
        setCards(1f, 411, localImage = true)
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("ANT", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("ANT", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(card("DRIVERS").getBoundsInRoot().bottom.value, card("CONSTRUCTORS").getBoundsInRoot().bottom.value, .5f)
    }
}
