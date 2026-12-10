package com.sana.racedash.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.BottomNavBar
import com.sana.racedash.BottomTab
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.ThemeMode
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class CommunityDiscoverLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val date = LocalDate.of(2022, 11, 20)
    private val name = "British Grand Prix at Silverstone International Circuit"
    private val race = ArchiveRace(RaceIdentity(1950, 1), name, LocalDate.of(1950, 5, 13),
        "Silverstone Circuit", "Silverstone", true, listOf("farina" to "Nino Farina"))
    private val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test fun loadingEmptyAndRetryStayReachableWithoutEmptySocialShelves() {
        val state = mutableStateOf<Result<CommunityArchive>>(Result.Loading)
        ui.setContent {
            themed {
                CommunityDiscover(state.value, emptyList(), 2026, { state.value = Result.Loading }, {}, {}, {}, {}, {})
            }
        }
        ui.onNodeWithText("Loading race archive…").assertIsDisplayed()
        CommunityNavigationTest.captureScreen("discover-loading")
        ui.runOnIdle { state.value = Result.Success(CommunityArchive(false, emptyList(), emptyList())) }
        ui.onNodeWithText("No archived races").assertIsDisplayed()
        ui.onNodeWithTag("rd-state-artwork", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Top rated in 2026").assertDoesNotExist()
        ui.onNodeWithText("Collections").assertDoesNotExist()
        CommunityNavigationTest.captureScreen("discover-empty")
        ui.runOnIdle { state.value = Result.Error("Try loading the archive again.") }
        ui.onNodeWithText("Try again").assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText("Loading race archive…").assertIsDisplayed()
    }

    @Test fun emptyArchiveKeepsItsMessageAndHidesArtAtTwoHundredPercent() {
        ui.setContent {
            themed(fontScale = 2f) {
                Box(Modifier.width(360.dp)) {
                    CommunityDiscover(Result.Success(CommunityArchive(false, emptyList(), emptyList())),
                        emptyList(), 2026, {}, {}, {}, {}, {}, {})
                }
            }
        }
        ui.onNodeWithText("No archived races").assertIsDisplayed()
        ui.onNodeWithTag("rd-state-artwork", useUnmergedTree = true).assertDoesNotExist()
        CommunityNavigationTest.captureScreen("discover-empty-font200")
    }

    @Test fun anniversaryAndCollectionKeepLongNamesReadableAtTwoHundredPercent() {
        val archive = communityArchive(listOf(race), LocalDate.of(2026, 5, 13))
        val collection = mutableStateOf(false)
        var openedRace: String? = null
        ui.setContent {
            themed(fontScale = 2f) {
                Box(Modifier.width(360.dp)) {
                    if (collection.value) {
                        CommunityCollectionScreen(CommunityEditorial.CLASSICS, Result.Success(archive), {}, {}, { openedRace = it })
                    } else {
                        CommunityDiscover(Result.Success(archive), emptyList(), 2026, {}, { openedRace = it }, {},
                            { collection.value = true }, {}, {})
                    }
                }
            }
        }
        ui.onNode(hasText("On this day") and heading).assertIsDisplayed()
        assertNoOverflow(name)
        ui.onNodeWithText("Farina", substring = true).assertDoesNotExist()
        ui.onNodeWithTag("community-feature-ticket").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(race.id, openedRace)
        CommunityNavigationTest.captureScreen("anniversary-360-font200")
        ui.onNodeWithTag("community-discover-list").performScrollToNode(hasText("Classic races"))
        ui.onNodeWithText("Classic races").performClick()
        ui.onNode(hasText("Classic races") and heading).assertIsDisplayed()
        assertNoOverflow(name)
        ui.onNodeWithText("The inaugural World Championship round at Silverstone.").assertIsDisplayed()
        ui.onNodeWithText("Farina", substring = true).assertDoesNotExist()
        CommunityNavigationTest.captureScreen("collection-360-font200")
    }

    @Test fun rankedRacesExposeScoresAndOpenCommunityByCanonicalId() {
        val rated = CommunityRace(CatalogRace(RaceIdentity(2022, 22), "Abu Dhabi Grand Prix", date,
            CatalogCircuit("yas_marina", "Yas Marina Circuit", "Abu Dhabi", "UAE"), RaceCatalogSource.KAGGLE_LEGACY, true),
            0, 4.8, 4, 0)
        var openedRace: String? = null
        var openedRatings = false
        ui.setContent {
            themed {
                CommunityDiscover(Result.Success(CommunityArchive(false, emptyList(), emptyList())), listOf(rated), 2022,
                    {}, {}, { openedRace = it }, {}, { openedRatings = true }, {})
            }
        }
        ui.onNode(hasText("Top rated in 2022") and heading).assertIsDisplayed()
        ui.onNodeWithContentDescription(rankingDescription(1, rated)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(rated.id, openedRace)
        ui.onNodeWithText("Browse ratings").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(openedRatings)
    }

    @Test fun lateRankingsStayBelowTheCollectionShelfAndStaleRowsAreLabelled() {
        val ranked = CommunityRace(CatalogRace(RaceIdentity(2022, 22), "Abu Dhabi Grand Prix", date,
            CatalogCircuit(null, "Yas Marina Circuit", "Abu Dhabi", "UAE"), RaceCatalogSource.KAGGLE_LEGACY, true),
            0, 4.8, 4, 0)
        val state = mutableStateOf(DiscoverRankings())
        val collection = CommunityCollection(CommunityEditorial.TITLE_DECIDERS, listOf(race))
        val archive = Result.Success(CommunityArchive(false, emptyList(), listOf(collection)))
        ui.setContent {
            themed {
                CommunityDiscover(archive, state.value.races, 2022, {}, {}, {}, {}, {}, {}, rankingsStale = state.value.stale)
            }
        }
        val shelf = ui.onNode(hasText("Collections") and heading)
        val originalTop = shelf.getBoundsInRoot().top
        ui.onNodeWithText("Reveals race outcomes").assertIsDisplayed()
        ui.runOnIdle { state.value = DiscoverRankings(listOf(ranked), stale = true) }
        assertEquals(originalTop, shelf.getBoundsInRoot().top)
        ui.onNodeWithText("Showing earlier ratings").assertIsDisplayed()
    }

    @Test fun allFiveBottomNavigationLabelsFitAt360dpAndTwoHundredPercent() {
        ui.setContent {
            themed(fontScale = 2f) { Box(Modifier.width(360.dp)) { BottomNavBar(BottomTab.COMMUNITY) {} } }
        }
        for (label in listOf("Home", "Races", "Drivers", "Teams", "Community")) {
            val layout = textLayout(label)
            assertEquals("$label should fit on one line", 1, layout.lineCount)
            assertEquals("$label should be fully visible", label.length, layout.getLineEnd(0, visibleEnd = true))
            val lastGlyph = layout.getBoundingBox(label.lastIndex)
            assertTrue("$label ends at ${lastGlyph.right} px in a ${layout.size.width} px frame",
                lastGlyph.right <= layout.size.width + 1f)
            ui.onNodeWithText(label).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        }
    }

    private fun assertNoOverflow(title: String) {
        val layout = textLayout(title)
        assertFalse("$title overflows its ${layout.size.width} × ${layout.size.height} pixel frame", layout.hasVisualOverflow)
    }

    private fun textLayout(title: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(title, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { read -> read(layouts) }
        return layouts.single()
    }

    @Composable
    private fun themed(fontScale: Float = 1f, content: @Composable () -> Unit) {
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        val density = LocalDensity.current.density
        RaceDashTheme(mode) {
            Surface(Modifier.fillMaxSize().systemBarsPadding()) {
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale), content = content)
            }
        }
    }
}
