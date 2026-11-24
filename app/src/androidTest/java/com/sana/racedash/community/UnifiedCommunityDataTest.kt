package com.sana.racedash.community

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.ui.theme.RaceDashTheme
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

/** Uses only the small demo discussion fixture; no production requests. */
class UnifiedCommunityDataTest {
    @get:Rule val ui = createComposeRule()
    @Test fun racePageShowsCountsSortAndInlineRepliesWithoutAnotherDiscussionTap() {
        val model = RaceCommunityViewModel("1998-01-gp")
        val account = AccountViewModel()
        ui.setContent { RaceDashTheme { RaceCommunityScreen(model, account, onBack = {}) } }
        ui.waitUntil(15_000) { model.state.value.race is CommunityLoad.Ready && !model.state.value.reviewsLoading }
        ui.onNodeWithText("1 rating · 1 written review · 47 comments").assertExists()
        ui.onNodeWithContentDescription("Sort comments, Best replies").assertExists()
        ui.onNodeWithText("Discussion · 47 comments").assertDoesNotExist()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Discuss the race strategy and the final laps."))
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Fixture comment 44", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Fixture comment 44", substring = true).performScrollTo().assertIsDisplayed()
        ui.onAllNodesWithContentDescription("Upvote comment").onFirst().assertExists()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Rate this race"))
        ui.onNodeWithText("Rate this race").assertIsDisplayed()
    }
    @Test fun pausedDiscussionRetainsPagesAndResumesWithTheSelectedSiblingSort() {
        val model = DiscussionViewModel("1998-01-gp", "vote-ui-review")
        ui.setContent { RaceDashTheme { androidx.compose.material3.Text("Lifecycle fixture") } }
        try {
            ui.runOnIdle { model.resume() }
            ui.waitUntil(15_000) { model.state.value.branches[""]?.comments?.size == 20 }
            ui.runOnIdle { model.more("") }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.size == 40 }
            ui.runOnIdle { model.stop(); model.resume() }
            assertEquals(40, model.state.value.branches.getValue("").comments.size)
            ui.waitUntil(10_000) { model.state.value.branches[""]?.loading == false }
            assertEquals(40, model.state.value.branches.getValue("").comments.size)
            ui.runOnIdle { model.sort(CommentSort.NEWEST) }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.firstOrNull()?.id == "root-00" }
            assertEquals(20, model.state.value.branches.getValue("").comments.size)
            ui.runOnIdle { model.more("") }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.size == 40 }
            ui.runOnIdle { model.refreshComments() }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.size == 20 }
        } finally { ui.runOnIdle { model.stop() } }
    }

    @Test fun racePageChangesReplySortInPlaceAndJoinUsesTheExistingAccountGate() {
        val model = RaceCommunityViewModel("1998-01-gp")
        val account = AccountViewModel()
        ui.setContent { RaceDashTheme { RaceCommunityScreen(model, account, onBack = {}) } }
        ui.waitUntil(15_000) { model.state.value.race is CommunityLoad.Ready && !model.state.value.reviewsLoading }
        ui.onNodeWithText("Rate this race").performClick()
        ui.onNodeWithText("Email").assertExists()
        ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Sort comments, Best replies").performClick()
        ui.onNodeWithText("Newest").performClick()
        ui.onNodeWithContentDescription("Sort comments, Newest replies").assertExists()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Discuss the race strategy and the final laps."))
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Fixture comment 00", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Sort comments, Newest replies"))
        ui.onNodeWithContentDescription("Sort comments, Newest replies").performClick()
        ui.onNodeWithText("Oldest").performClick()
        ui.onNodeWithContentDescription("Sort comments, Oldest replies").assertExists()
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Discuss the race strategy and the final laps."))
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Fixture comment 44", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Discussion · 47 comments").assertDoesNotExist()
    }

    @Test fun completedVoteReordersAnAlreadyLoadedPageWhileItsRootIsPaused() {
        val model = DiscussionViewModel("1998-01-gp", "vote-ui-review")
        ui.setContent { RaceDashTheme { androidx.compose.material3.Text("Paused vote fixture") } }
        try {
            ui.runOnIdle { model.resume() }
            ui.waitUntil(15_000) { model.state.value.branches[""]?.comments?.size == 20 }
            ui.runOnIdle { model.more("") }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.size == 40 }
            val target = model.state.value.branches.getValue("").comments.last()
            ui.runOnIdle {
                model.stop()
                // Simulate the trusted RPC completing after the viewport listener was paused.
                val finish = DiscussionViewModel::class.java.getDeclaredMethod("updateVoteCounts", String::class.java, CommentVoteResult::class.java)
                finish.isAccessible = true
                finish.invoke(model, "", CommentVoteResult("vote-ui-review", target.id, CommentVote.UP, 100, 0, 100, 1))
            }
            assertEquals(target.id, model.state.value.branches.getValue("").comments.first().id)
        } finally { ui.runOnIdle { model.stop() } }
    }

}
