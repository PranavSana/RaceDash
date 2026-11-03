package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.ThemeMode
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class CommunityUxLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val race = CommunityRace(CatalogRace(RaceIdentity(2026, 17), "São Paulo Grand Prix", LocalDate.of(2026, 11, 8),
        CatalogCircuit("interlagos", "Autódromo José Carlos Pace", "São Paulo", "Brazil"), RaceCatalogSource.BFF, true), 0, 4.7, 382, 74, 196)

    @Test fun rankingAndPeriodControlsWrapAt320dpWithLargeText() {
        var period by mutableIntStateOf(0)
        var opened = false
        val theme = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                RaceDashTheme(theme) { Surface(Modifier.fillMaxSize().systemBarsPadding()) { Box(Modifier.fillMaxSize()) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                        CommunityPeriodTabs(period) { period = it }
                        CommunityChoice("Highest rated", RatingSort.entries.map { it.label }, 0, "Sort races") {}
                        RankingRow(1, race) { opened = true }
                    }
                } } }
            }
        }
        ui.onNodeWithText("All time").assertIsSelected()
        ui.onNodeWithText("Season").performClick().assertIsSelected()
        ui.onNodeWithContentDescription("Sort races, Highest rated").performClick()
        ui.onNode(hasText("Highest rated") and isSelected()).assertIsSelected()
        ui.onNode(hasText("Highest rated") and isSelected()).performClick()
        val row = ui.onNodeWithContentDescription(rankingDescription(1, race))
        row.performScrollTo().assertIsDisplayed().performClick()
        assertTrue(opened)
        val bounds = row.getBoundsInRoot()
        assertTrue(bounds.left.value >= 0 && bounds.right.value <= 320)
        row.assertHeightIsAtLeast(48.dp)
        CommunityNavigationTest.captureScreen("ux-ranking-320-large")
    }

    @Test fun hiddenParentHasNoReplyOrVotesAndKeepsItsBranchReachable() {
        ui.setContent { RaceDashTheme {
            CommunityCommentRow(CommunityComment("hidden", "", "", "", "must never appear", 0, 0, false, 2, hidden = true),
                20, false, false, false, CommentVotingState(), true, {}, {}, {}, options = {})
        } }
        ui.onNodeWithText("must never appear").assertDoesNotExist()
        ui.onAllNodesWithContentDescription("Reply to", substring = true).assertCountEquals(0)
        ui.onNodeWithContentDescription("Upvote comment").assertDoesNotExist()
        ui.onNodeWithText("View 2 replies").assertHasClickAction().assertHeightIsAtLeast(48.dp)
        ui.onNodeWithText("Comment removed by moderation").assertExists()
    }
}
