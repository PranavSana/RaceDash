package com.sana.racedash.community

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.sana.racedash.data.CommunityRepository
import com.sana.racedash.ui.theme.RaceDashTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Run after seed_comment_voting_android.py; SDK traffic is redirected by CommunityTestRunner. */
class CommentDiscussionDataTest {
    @get:Rule val ui = createComposeRule()
    private val race = "1998-01-gp"
    private val review = "vote-ui-review"

    @Test fun realRepositoryPaginatesAndOrdersSiblingBranches() = runBlocking {
        val repository = CommunityRepository()
        val first = repository.branchPage(race, review, "", null, CommentSort.BEST)
        assertEquals((44 downTo 25).map { "root-%02d".format(it) }, first.items.map { it.id })
        val second = repository.branchPage(race, review, "", first.cursor, CommentSort.BEST)
        assertEquals((24 downTo 5).map { "root-%02d".format(it) }, second.items.map { it.id })
        val last = repository.branchPage(race, review, "", second.cursor, CommentSort.BEST)
        assertEquals(5, last.items.size)
        assertEquals("root-00", repository.branchPage(race, review, "", null, CommentSort.NEWEST).items.first().id)
        assertEquals("root-44", repository.branchPage(race, review, "", null, CommentSort.OLDEST).items.first().id)
        assertEquals(listOf("reply-b", "reply-a"), repository.branchPage(race, review, "root-44", null, CommentSort.BEST).items.map { it.id })
        assertEquals(listOf("reply-a", "reply-b"), repository.branchPage(race, review, "root-44", null, CommentSort.NEWEST).items.map { it.id })
    }

    @Test fun changingSortClearsOldPagesAndNeverFlattensReplies() {
        val model = DiscussionViewModel(race, review)
        ui.setContent { RaceDashTheme { Surface { Text("Discussion data fixture") } } }
        try {
            ui.runOnIdle { model.start() }
            ui.waitUntil(15_000) { model.state.value.branches[""]?.comments?.size == 20 }
            assertEquals(CommentSort.BEST, model.state.value.sort)
            ui.runOnIdle { model.more("") }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.size == 40 }
            ui.runOnIdle { model.expand("root-44") }
            ui.waitUntil(10_000) { model.state.value.branches["root-44"]?.comments?.size == 2 }
            ui.runOnIdle { model.sort(CommentSort.NEWEST) }
            ui.waitUntil(10_000) { model.state.value.branches[""]?.comments?.firstOrNull()?.id == "root-00" }
            assertEquals(20, model.state.value.branches.getValue("").comments.size)
            assertFalse(discussionRows(model.state.value).filterIsInstance<DiscussionRow.Comment>().any { it.comment.id.startsWith("reply-") })
            ui.runOnIdle { model.sort(CommentSort.OLDEST) }
            ui.waitUntil(10_000) { model.state.value.branches["root-44"]?.comments?.firstOrNull()?.id == "reply-b" && model.state.value.branches[""]?.comments?.firstOrNull()?.id == "root-44" }
            val rows = discussionRows(model.state.value).filterIsInstance<DiscussionRow.Comment>()
            assertEquals(listOf("root-44", "reply-b", "reply-a"), rows.take(3).map { it.comment.id })
            ui.runOnIdle { model.collapse("root-44") }
            assertFalse(discussionRows(model.state.value).filterIsInstance<DiscussionRow.Comment>().any { it.comment.id.startsWith("reply-") })
        } finally { ui.runOnIdle { model.stop() } }
    }

    @Test fun anonymousUpvoteOpensExistingAccountGateAndDismissesBackToThread() {
        val model = DiscussionViewModel(race, review)
        val account = AccountViewModel()
        ui.setContent { RaceDashTheme { ReviewDiscussionScreen(model, account, {}) } }
        try {
            ui.waitUntil(15_000) { model.state.value.branches[""]?.loading == false }
            ui.onNodeWithContentDescription("Sort comments, Best replies").assertExists()
            ui.onAllNodesWithContentDescription("Upvote comment").onFirst().performScrollTo().performClick()
            ui.onNodeWithText("Email").assertExists()
            ui.onNodeWithText("Continue browsing").performScrollTo().performClick()
            ui.onNodeWithText("Email").assertDoesNotExist()
            ui.onNodeWithContentDescription("Sort comments, Best replies").assertExists()
        } finally { ui.runOnIdle { model.stop() } }
    }
}
