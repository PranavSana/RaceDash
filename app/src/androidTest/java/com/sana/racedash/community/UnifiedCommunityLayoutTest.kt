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
import com.sana.racedash.ThemeMode
import com.sana.racedash.data.*
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class UnifiedCommunityLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val review = CommunityReview("root", "owner", "RaceFan", 9, "A close race with a very different strategy in the final laps.",
        1_790_000_000_000, 1_790_000_000_000, false, 316, 20)
    private val race = CommunityRace(CatalogRace(RaceIdentity(2026, 17), "Singapore Grand Prix", LocalDate.of(2026, 10, 11),
        CatalogCircuit("marina_bay", "Singapore", "Singapore", "Singapore"), RaceCatalogSource.BFF, true), 0, 4.5, 128, 42, 316)
    private val owner = AccountState(uid = "owner", username = "RaceFan", loading = false, safetyLoading = false)
    private fun content(width: Int = 411, scale: Float = 1f, body: @Composable () -> Unit) {
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                RaceDashTheme(mode) { Surface(Modifier.fillMaxSize().systemBarsPadding()) { Box(Modifier.fillMaxSize()) {
                    Column(Modifier.width(width.dp).verticalScroll(rememberScrollState()).padding(16.dp)) { body() }
                } } }
            }
        }
    }
    @Test fun headerOwnControlsAndFlatRootFit320dpWithLargeText() = layout(320, 1.5f)
    @Test fun headerOwnControlsAndFlatRootFit360dp() = layout(360, 1f)
    @Test fun headerOwnControlsAndFlatRootFit430dp() = layout(430, 1f)
    private fun layout(width: Int, scale: Float) {
        var edits = 0; var deletes = 0
        val account = AccountViewModel()
        content(width, scale) {
            CommunityRaceHeader(race, {})
            CompactOwnRating(review.copy(text = "Your compact editor summary."), false, { edits++ }, { deletes++ })
            CommunityReviewThreadRoot(race.id, review, account, owner, false, false, {}, {}, {}, {}, {})
        }
        ui.onNodeWithText("128 ratings · 42 written reviews · 316 comments").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Your compact editor summary.").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Edit").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText("Delete").performClick()
        assertEquals(1, edits); assertEquals(1, deletes)
        ui.onNodeWithText(review.text).performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Reply to @RaceFan").performScrollTo().assertHeightIsAtLeast(48.dp).assertIsDisplayed()
        ui.onNodeWithContentDescription("Upvote comment").assertDoesNotExist()
        ui.onNodeWithContentDescription("Downvote comment").assertDoesNotExist()
        ui.onNodeWithText("316 replies").assertExists()
        for (description in listOf("Reply to @RaceFan", "Comment options")) {
            val bounds = ui.onNodeWithContentDescription(description).performScrollTo().getBoundsInRoot()
            assertTrue("$description must fit $width dp", bounds.left.value >= 0 && bounds.right.value <= width + .5f)
        }
        com.sana.racedash.CommunityNavigationTest.captureScreen("unified-$width-$scale")
    }
    @Test fun blockedAndModeratedAndDeletedRootsNeverExposeTheirContent() {
        val account = AccountViewModel()
        content {
            CommunityReviewThreadRoot(race.id, review, account, owner.copy(blocked = mapOf("owner" to "hidden")), false, false, {}, {}, {}, {}, {})
            CommunityReviewThreadRoot(race.id, review.copy(id = "moderated", hidden = true), account, owner, false, false, {}, {}, {}, {}, {})
            CommunityReviewThreadRoot(race.id, review.copy(id = "deleted", deleted = true), account, owner, false, false, {}, {}, {}, {}, {})
        }
        ui.onAllNodesWithText(review.text).assertCountEquals(0)
        ui.onAllNodesWithText("@RaceFan").assertCountEquals(0)
        ui.onNodeWithText("Content from a blocked user is hidden.").assertExists()
        ui.onNodeWithText("Comment removed by moderation").assertExists()
        ui.onNodeWithText("Comment deleted").assertExists()
        ui.onAllNodesWithContentDescription("Upvote comment").assertCountEquals(0)
    }
    @Test fun reviewRootCollapsesAndExpandsWithoutInventingReviewVotes() {
        val account = AccountViewModel()
        var collapsed by mutableStateOf(false)
        content { CommunityReviewThreadRoot(race.id, review, account, owner, collapsed, false,
            {}, {}, {}, { collapsed = true }, { collapsed = false }) }
        ui.onNodeWithContentDescription("Comment options").performClick()
        ui.onNodeWithText("Collapse thread").performClick()
        ui.onNodeWithText(review.text).assertDoesNotExist()
        ui.onNodeWithText("Expand comment · 316 replies").performClick()
        ui.onNodeWithText(review.text).assertExists()
        ui.onNodeWithContentDescription("Upvote comment").assertDoesNotExist()
    }
}
