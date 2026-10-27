package com.sana.racedash

import com.sana.racedash.community.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CommunityLogicTest {
    private fun comment(id: String, parent: String = "", time: Long = 0, deleted: Boolean = false) =
        CommunityComment(id, if (deleted) "" else "author", if (deleted) "" else "RaceFan", parent,
            if (deleted) "" else "Comment $id", time, time, deleted, 1)

    @Test fun ratingSelectionKeepsIntegerHalfSteps() {
        listOf(0.5 to 1, 1.0 to 2, 2.5 to 5, 4.5 to 9, 5.0 to 10).forEach { (stars, steps) ->
            assertEquals(steps, ratingHalfSteps(stars))
            assertEquals(stars, steps / 2.0, 0.0)
        }
        assertEquals(1, ratingHalfSteps(0.0))
        assertEquals(10, ratingHalfSteps(6.0))
    }

    @Test fun branchPagesKeepOldestFirstAndPreferFreshCopies() {
        val fresh = comment("b", time = 2).copy(text = "Edited")
        val merged = mergeCommentPages(listOf(fresh, comment("a", time = 1)),
            listOf(comment("b", time = 2), comment("d", time = 3), comment("c", time = 3)))
        assertEquals(listOf("a", "b", "c", "d"), merged.map { it.id })
        assertEquals("Edited", merged[1].text)
        val rows = discussionRows(DiscussionState(branches = mapOf("" to CommentBranch(merged))))
        assertEquals(listOf("a", "b", "c", "d"), rows.filterIsInstance<DiscussionRow.Comment>().map { it.comment.id })
    }

    @Test fun repliesAreDepthFirstAndPaginationFollowsChildren() {
        val roots = mergeCommentPages(listOf(comment("second", time = 20), comment("first", time = 10)), emptyList())
        val replies = mergeCommentPages(listOf(comment("replyB", "first", 2), comment("replyA", "first", 1)), emptyList())
        val state = DiscussionState(branches = mapOf("" to CommentBranch(roots), "first" to CommentBranch(replies),
            "replyA" to CommentBranch(listOf(comment("nested", "replyA")))))
        val rows = discussionRows(state)
        assertEquals(listOf("first", "replyA", "nested", "replyB", "second"), rows.filterIsInstance<DiscussionRow.Comment>().map { it.comment.id })
        assertEquals(listOf("comment/first", "comment/replyA", "comment/nested", "branch/replyA", "comment/replyB", "branch/first", "comment/second", "branch/"), rows.map { it.key })
        assertEquals(listOf(0, 1, 2, 1, 0), rows.filterIsInstance<DiscussionRow.Comment>().map { it.depth })
    }

    @Test fun deepThreadsUseIterationAndCapOnlyVisualIndentation() {
        val branches = (0 until 10_000).associate { level ->
            (if (level == 0) "" else "c${level - 1}") to CommentBranch(listOf(comment("c$level", if (level == 0) "" else "c${level - 1}")))
        }
        val rows = discussionRows(DiscussionState(branches = branches)).filterIsInstance<DiscussionRow.Comment>()
        assertEquals(10_000, rows.size)
        assertEquals(9_999, rows.last().depth)
        assertEquals(listOf(0, 1, 2, 3, 3), rows.take(5).map { it.visualDepth })
        assertEquals(3, rows.last().visualDepth)
    }

    @Test fun deletedParentKeepsRepliesAndCollapseHidesOnlyItsDescendants() {
        val state = DiscussionState(branches = mapOf("" to CommentBranch(listOf(comment("deleted", deleted = true), comment("other"))),
            "deleted" to CommentBranch(listOf(comment("child", "deleted"))),
            "child" to CommentBranch(listOf(comment("grandchild", "child")))))
        val expanded = discussionRows(state).filterIsInstance<DiscussionRow.Comment>()
        assertEquals(listOf("deleted", "child", "grandchild", "other"), expanded.map { it.comment.id })
        assertTrue(expanded.first().comment.deleted)
        val collapsed = discussionRows(state.copy(collapsed = setOf("deleted"))).filterIsInstance<DiscussionRow.Comment>()
        assertEquals(listOf("deleted", "other"), collapsed.map { it.comment.id })
    }

    @Test fun repeatedCommentIdCannotCreateTraversalCycle() {
        val root = comment("root")
        val rows = discussionRows(DiscussionState(branches = mapOf("" to CommentBranch(listOf(root)), "root" to CommentBranch(listOf(root)))))
        assertEquals(listOf("root"), rows.filterIsInstance<DiscussionRow.Comment>().map { it.comment.id })
        assertEquals(rows.size, rows.map { it.key }.distinct().size)
    }

    @Test fun postingRequiresBothCurrentLegalVersionsAndAvailableSafetyState() {
        val config = JSONObject(File("src/main/assets/legal/config.json").readText(Charsets.UTF_8))
        val terms = config.getString("termsVersion")
        val guidelines = config.getString("guidelinesVersion")
        val ready = AccountState(uid = "user", username = "RaceFan", loading = false, safetyLoading = false,
            termsVersion = terms, guidelinesVersion = guidelines)
        fun allows(account: AccountState) = account.hasCurrentConsent(terms, guidelines)
        assertTrue(allows(ready))
        assertFalse(allows(ready.copy(termsVersion = "")))
        assertFalse(allows(ready.copy(guidelinesVersion = "")))
        assertFalse(allows(ready.copy(termsVersion = "terms-old")))
        assertFalse(allows(ready.copy(guidelinesVersion = "guidelines-old")))
        assertFalse(allows(ready.copy(safetyLoading = true)))
        assertFalse(allows(ready.copy(safetyError = "Offline")))
        assertFalse(allows(ready.copy(suspended = true)))
        assertFalse(allows(ready.copy(deleting = true)))
        assertFalse(allows(ready.copy(uid = null)))
        assertFalse(allows(ready.copy(username = null)))
        assertFalse(allows(ready.copy(loading = true)))
    }
}
