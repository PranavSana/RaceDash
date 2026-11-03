package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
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
import com.sana.racedash.CommunityNavigationTest
import com.sana.racedash.ThemeMode
import com.sana.racedash.ui.theme.RaceDashTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CommentDiscussionLayoutTest {
    @get:Rule val ui = createComposeRule()
    private val comment = CommunityComment("c", "author", "RaceFan", "", "A close battle through the final lap.",
        1_700_000_000_000, 1_700_000_000_000, false, 2, upvoteCount = 24, voteScore = 24)
    private fun content(width: Int = 411, scale: Float = 1f, body: @Composable () -> Unit) {
        val mode = ThemeMode.fromStored(InstrumentationRegistry.getArguments().getString("theme") ?: "LIGHT")
        ui.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                RaceDashTheme(mode) { Surface(Modifier.fillMaxSize().systemBarsPadding()) { Box(Modifier.fillMaxSize()) {
                    Column(Modifier.width(width.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) { body() }
                } } }
            }
        }
    }
    @Composable private fun Comment(
        c: CommunityComment = comment, blocked: Boolean = false, collapsed: Boolean = false, depth: Int = 0,
        voting: CommentVotingState = CommentVotingState(upvoteCount = c.upvoteCount), onVote: (CommentVote) -> Unit = {},
        onToggle: () -> Unit = {}, options: @Composable () -> Unit = {},
    ) { CommunityCommentRow(c, depth, blocked, collapsed, true, voting, true, {}, onVote, onToggle, options = options) }

    @Test fun defaultBestMenuShowsOnlyRequestedSortsAndChangesInPlace() {
        var sort by mutableStateOf(DiscussionState().sort)
        content { CommentSortControl(sort) { sort = it } }
        ui.onNodeWithContentDescription("Sort comments, Best replies").assertHeightIsAtLeast(48.dp).performClick()
        ui.onNode(hasText("Best") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
        ui.onNodeWithText("Newest").performClick()
        ui.onNodeWithContentDescription("Sort comments, Newest replies").assertExists().performClick()
        ui.onNodeWithText("Oldest").performClick()
        ui.onNodeWithContentDescription("Sort comments, Oldest replies").assertExists()
    }

    @Test fun optimisticVotesDisableDuplicatesAndRollbackThenSwitch() {
        var state by mutableStateOf(DiscussionState())
        content { Comment(voting = state.votingState(comment), onVote = { state = state.beginVote(comment, it) }) }
        ui.onNodeWithContentDescription("Upvote comment").performClick()
        ui.onNodeWithContentDescription("Remove upvote").assertIsSelected().assertIsNotEnabled()
        ui.onNodeWithContentDescription("25 upvotes").assertExists()
        ui.runOnIdle { state = state.finishVote("c", null, "Retry voting") }
        ui.onNodeWithContentDescription("Upvote comment").assertIsEnabled()
        ui.onNodeWithContentDescription("24 upvotes").assertExists()
        ui.onNodeWithContentDescription("Downvote comment").performClick()
        ui.onNodeWithContentDescription("Remove downvote").assertIsSelected().assertIsNotEnabled()
        ui.runOnIdle { state = state.finishVote("c", CommentVoteResult("r", "c", CommentVote.DOWN, 24, 1, 23, 1)) }
        ui.onNodeWithContentDescription("Remove downvote").assertIsEnabled().performClick()
        ui.runOnIdle { state = state.finishVote("c", CommentVoteResult("r", "c", CommentVote.NONE, 24, 0, 24, 2)) }
        ui.onNodeWithContentDescription("Downvote comment").assertIsNotSelected()
    }

    @Test fun collapseKeepsParentReadableAndRetainsReplyCountThenExpands() {
        var collapsed by mutableStateOf(false)
        content { Comment(collapsed = collapsed, onToggle = { collapsed = false },
            options = { CommentOptionsMenu(comment, true, false, false, {}, {}, { collapsed = true }) }) }
        ui.onNodeWithContentDescription("Comment options").performClick()
        ui.onNodeWithText("Collapse thread").performClick()
        ui.onNodeWithText(comment.text).assertExists()
        ui.onNodeWithText("View 2 replies").assertHeightIsAtLeast(48.dp).performClick()
        ui.onNodeWithText(comment.text).assertIsDisplayed()
    }

    @Test fun ownOverflowKeepsDeletionBehindConfirmation() {
        var edited = 0; var deleted = 0
        var showDelete by mutableStateOf(false)
        content {
            Comment(options = { CommentOptionsMenu(comment, true, true, false, { edited++ }, { showDelete = true }, {}) })
            if (showDelete) CommunityDeleteDialog("Delete this comment?", false, null, { deleted++ }) { showDelete = false }
        }
        ui.onNodeWithContentDescription("Comment options").performClick()
        ui.onNodeWithText("Copy text").assertExists()
        ui.onNodeWithText("Edit").performClick()
        assertEquals(1, edited)
        ui.onNodeWithContentDescription("Comment options").performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.onNodeWithText("Delete this comment?").assertExists()
        assertEquals(0, deleted)
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Delete this comment?").assertDoesNotExist()
        assertEquals(0, deleted)
    }

    @Suppress("UNCHECKED_CAST")
    @Test fun blockedCommentDoesNotLeakTextOrCopyThroughRealSafetyMenu() {
        val model = AccountViewModel()
        content { Comment(blocked = true, options = {
            CommunitySafetyMenu(model, CommunityTarget("1998-01-gp", "r", "author", "c"),
                extraItems = { close -> CommentMenuItems(comment, false, false, false, {}, {}, {}, close) },
                contentDescription = "Comment options")
        }) }
        ui.waitUntil(10_000) { !model.state.value.loading }
        val field = AccountViewModel::class.java.getDeclaredField("mutable").apply { isAccessible = true }
        ui.runOnIdle { (field.get(model) as MutableStateFlow<AccountState>).value = AccountState(uid = "viewer", username = "Viewer", loading = false,
            safetyLoading = false, blocked = mapOf("author" to "RaceFan")) }
        ui.onNodeWithText(comment.text, useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("@RaceFan", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("Content from a blocked user is hidden.").assertExists()
        ui.onNodeWithContentDescription("Upvote comment").assertDoesNotExist()
        ui.onNodeWithContentDescription("Downvote comment").assertDoesNotExist()
        ui.onNodeWithContentDescription("Comment options").performClick()
        ui.onNodeWithText("Copy text").assertDoesNotExist()
        ui.onNodeWithText("Edit").assertDoesNotExist()
        ui.onNodeWithText("Delete").assertDoesNotExist()
        ui.onNodeWithText("Report comment").assertExists()
        ui.onNodeWithText("Unblock user").assertExists()
    }

    @Test fun tombstonesAndModerationHideIdentityBodyAndVotes() {
        var c by mutableStateOf(comment.copy(deleted = true))
        content { Comment(c) }
        ui.onNodeWithText("Comment deleted").assertExists()
        ui.onNodeWithText(comment.text, useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Upvote comment").assertDoesNotExist()
        ui.runOnIdle { c = comment.copy(hidden = true) }
        ui.onNodeWithText("Comment removed by moderation").assertExists()
        ui.onNodeWithText("@RaceFan", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Downvote comment").assertDoesNotExist()
    }

    private fun layout(width: Int, scale: Float) {
        var replies = 0
        val c = comment.copy(upvoteCount = 12345)
        content(width, scale) {
            CommentSortControl(CommentSort.BEST) {}
            CommunityCommentRow(c, 10_000, false, false, false, CommentVotingState(upvoteCount = 12345), true,
                { replies++ }, {}, {}, options = { CommentOptionsMenu(c, true, false, false, {}, {}, {}) })
        }
        for (description in listOf("Upvote comment", "Downvote comment", "Reply to @RaceFan", "Comment options")) {
            val node = ui.onNodeWithContentDescription(description).performScrollTo().assertIsDisplayed().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
            val bounds = node.getBoundsInRoot()
            assertTrue("$description: $bounds", bounds.left >= 0.dp && bounds.right <= width.dp)
        }
        val layouts = mutableListOf<TextLayoutResult>()
        ui.onNodeWithText(c.text).performScrollTo().performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertFalse(layouts.single().multiParagraph.didExceedMaxLines)
        assertTrue(layouts.single().multiParagraph.height <= layouts.single().size.height + 1f)
        ui.onNodeWithContentDescription("Reply to @RaceFan").performScrollTo().performClick()
        assertEquals(1, replies)
        CommunityNavigationTest.captureScreen("comments-${width}-${scale}")
    }
    @Test fun compactActionsFitAtNormalWidth() = layout(411, 1f)
    @Test fun deepThreadAndControlsFitAt320dpWithLargeFont() = layout(320, 1.5f)
}
