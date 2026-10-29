package com.sana.racedash

import com.sana.racedash.community.*
import com.sana.racedash.data.commentDocumentPath
import com.sana.racedash.data.commentVoteDocumentId
import org.junit.Assert.*
import org.junit.Test

class CommunityVotingTest {
    private fun comment(id: String = "comment", up: Long = 4, down: Long = 2, time: Long = 1) =
        CommunityComment(id, "author", "RaceFan", "", "Comment", time, time, false, 0,
            upvoteCount = up, downvoteCount = down, voteScore = up - down)

    @Test fun newDiscussionDefaultsToBestAndAggregatesDefaultToZero() {
        assertEquals(CommentSort.BEST, DiscussionState().sort)
        assertEquals(listOf("Best", "Newest", "Oldest"), CommentSort.entries.map { it.label })
        val zero = CommunityComment("id", "author", "RaceFan", "", "Comment", 0, 0, false, 0)
        assertEquals(CommentVotingState(), DiscussionState().votingState(zero))
    }

    @Test fun bestOrdersSiblingPagesByUpvotesThenScoreThenTimeAndId() {
        val values = listOf(comment("manyDown", 5, 4), comment("lowUp", 4, 0), comment("later", 5, 2, 3),
            comment("b", 5, 2, 2), comment("a", 5, 2, 2))
        assertEquals(listOf("a", "b", "later", "manyDown", "lowUp"),
            mergeCommentPages(values.take(2), values.drop(2), CommentSort.BEST).map { it.id })
    }

    @Test fun chronologicalSortsKeepAscendingIdForTimestampTies() {
        val values = listOf(comment("b", time = 2), comment("old", time = 1), comment("a", time = 2))
        assertEquals(listOf("a", "b", "old"), mergeCommentPages(values, emptyList(), CommentSort.NEWEST).map { it.id })
        assertEquals(listOf("old", "a", "b"), mergeCommentPages(values, emptyList(), CommentSort.OLDEST).map { it.id })
    }

    @Test fun timestampNanosecondsPreserveFirestoreOrderWithinTheSameMillisecond() {
        val early = comment("z", time = 1234).copy(createdNanoseconds = 234_100_000)
        val later = comment("a", time = 1234).copy(createdNanoseconds = 234_900_000)
        assertEquals(listOf("z", "a"), mergeCommentPages(listOf(later, early), emptyList(), CommentSort.BEST).map { it.id })
        assertEquals(listOf("z", "a"), mergeCommentPages(listOf(later, early), emptyList(), CommentSort.OLDEST).map { it.id })
        assertEquals(listOf("a", "z"), mergeCommentPages(listOf(early, later), emptyList(), CommentSort.NEWEST).map { it.id })
    }

    @Test fun livePageWinsDuplicateCopiesAndDisplacedSiblingIsRetainedInEverySort() {
        for (sort in CommentSort.entries) {
            val old = comment("old", up = 8)
            val fresh = old.copy(upvoteCount = 1, voteScore = -1, text = "Edited")
            val historical = mergeCommentPages(listOf(old, comment("displaced")), listOf(comment("older")), sort)
            val merged = mergeCommentPages(listOf(fresh, comment("promoted", up = 9)), historical, sort)
            assertEquals(setOf("old", "displaced", "older", "promoted"), merged.map { it.id }.toSet())
            assertEquals(4, merged.size)
            assertEquals(fresh, merged.single { it.id == "old" })
        }
    }

    @Test fun liveBoundaryMovementRequiresRevisitingOlderPages() {
        val first = listOf(comment("a"), comment("b"))
        assertFalse(commentPageBoundaryChanged(emptyList(), first, CommentSort.BEST))
        assertFalse(commentPageBoundaryChanged(first, first.map { it.copy(text = "Edited") }, CommentSort.BEST))
        assertTrue(commentPageBoundaryChanged(first, first.reversed(), CommentSort.BEST))
        assertTrue(commentPageBoundaryChanged(first, first.dropLast(1) + comment("new"), CommentSort.BEST))
        assertTrue(commentPageBoundaryChanged(first, first.dropLast(1) + first.last().copy(upvoteCount = 10), CommentSort.BEST))
        assertFalse(commentPageBoundaryChanged(first, first.dropLast(1) + first.last().copy(upvoteCount = 10), CommentSort.NEWEST))
        assertTrue(commentPageBoundaryChanged(first, emptyList(), CommentSort.OLDEST))
    }

    @Test fun desiredVoteTransitionsAdjustCountsWithoutDoubleCounting() {
        for (before in CommentVote.entries) for (desired in CommentVote.entries) {
            val state = CommentVotingState(before, 4, 2, 2).selecting(desired)
            val expectedUp = 4L - (if (before == CommentVote.UP) 1 else 0) + (if (desired == CommentVote.UP) 1 else 0)
            val expectedDown = 2L - (if (before == CommentVote.DOWN) 1 else 0) + (if (desired == CommentVote.DOWN) 1 else 0)
            assertEquals(expectedUp, state.upvoteCount)
            assertEquals(expectedDown, state.downvoteCount)
            assertEquals(expectedUp - expectedDown, state.voteScore)
            assertEquals(desired, state.vote)
            assertTrue(state.busy)
        }
    }

    @Test fun optimisticVoteIsPerCommentAndDoesNotRebuildBranches() {
        val target = comment()
        val second = comment("second")
        val branches = mapOf("" to CommentBranch(listOf(target, second)))
        val original = DiscussionState(branches = branches, viewerVotes = mapOf(target.id to CommentVote.UP))
        val pending = original.beginVote(target, CommentVote.DOWN)
        assertSame(branches, pending.branches)
        assertEquals(CommentVotingState(CommentVote.DOWN, 3, 3, 0, busy = true), pending.votingState(target))
        assertFalse(pending.votingState(second).busy)
        assertSame(pending, pending.beginVote(target, CommentVote.NONE))
        assertTrue(pending.beginVote(second, CommentVote.UP).votingState(second).busy)
        assertSame(original, original.beginVote(target, CommentVote.UP))
    }

    @Test fun failureRollsBackCountsSelectionAndBusyIncludingAnEarlierReceipt() {
        val target = comment()
        val original = DiscussionState(viewerVotes = mapOf(target.id to CommentVote.UP))
        val failed = original.beginVote(target, CommentVote.DOWN).finishVote(target.id, null, "Offline")
        assertEquals(original.votingState(target), failed.votingState(target))
        assertEquals("Offline", failed.error)
        val confirmed = original.beginVote(target, CommentVote.DOWN).finishVote(target.id,
            CommentVoteResult("review", target.id, CommentVote.DOWN, 5, 4, 1, 1))
        val retryFailed = confirmed.beginVote(target, CommentVote.NONE).finishVote(target.id, null, "Offline")
        assertEquals(confirmed.votingState(target), retryFailed.votingState(target))
    }

    @Test fun pendingVoteWinsSnapshotsAndFreshPostCommitReadCanReflectAnotherDevice() {
        val target = comment()
        val pending = DiscussionState().beginVote(target, CommentVote.UP)
        val delayedWhileBusy = pending.acceptViewerVotes(mapOf(target.id to CommentVote.DOWN), setOf(target.id))
        assertEquals(CommentVote.UP, delayedWhileBusy.votingState(target).vote)
        val receipt = delayedWhileBusy.finishVote(target.id, CommentVoteResult("review", target.id, CommentVote.UP, 8, 3, 5, 1))
        assertEquals(CommentVotingState(CommentVote.UP, 8, 3, 5, voteRevision = 1), receipt.votingState(target))
        val acknowledged = receipt.acceptViewerVotes(mapOf(target.id to CommentVote.DOWN), setOf(target.id))
        assertTrue(acknowledged.confirmedVotes.isEmpty())
        assertEquals(CommentVote.DOWN, acknowledged.votingState(target).vote)
    }

    @Test fun publicRevisionRetiresReceiptCountsAndLaterVotesStayLive() {
        val target = comment()
        val receipt = DiscussionState().beginVote(target, CommentVote.UP).finishVote(target.id,
            CommentVoteResult("review", target.id, CommentVote.UP, 5, 2, 3, 4))
        assertEquals(5L, receipt.votingState(target.copy(upvoteCount = 99, voteRevision = 3)).upvoteCount)
        val latest = target.copy(upvoteCount = 8, voteScore = 6, voteRevision = 5)
        assertEquals(8L, receipt.votingState(latest).upvoteCount)
        assertEquals(6L, receipt.votingState(latest).voteScore)
        assertEquals(CommentVote.UP, receipt.votingState(latest).vote)
    }

    @Test fun noneReceiptRequiresAnAuthoritativeMissingPrivateVote() {
        val target = comment()
        val receipt = DiscussionState(viewerVotes = mapOf(target.id to CommentVote.UP))
            .beginVote(target, CommentVote.NONE)
            .finishVote(target.id, CommentVoteResult("review", target.id, CommentVote.NONE, 3, 2, 1, 1))
        assertEquals(CommentVote.UP, receipt.acceptViewerVotes(mapOf(target.id to CommentVote.UP), setOf(target.id)).votingState(target).vote)
        val acknowledged = receipt.acceptViewerVotes(emptyMap(), setOf(target.id))
        assertEquals(CommentVote.NONE, acknowledged.votingState(target).vote)
        assertTrue(acknowledged.confirmedVotes.isEmpty())
    }

    @Test fun privateSnapshotReplacesOnlyVisibleVotes() {
        val state = DiscussionState(viewerVotes = mapOf("hidden" to CommentVote.DOWN, "visible" to CommentVote.UP))
        assertEquals(mapOf("hidden" to CommentVote.DOWN, "visible" to CommentVote.NONE), state.acceptViewerVotes(emptyMap(), setOf("visible")).viewerVotes)
    }

    @Test fun deletedAndModeratedCommentsCannotStartVotingAndCountsNeverGoNegative() {
        val target = comment()
        val state = DiscussionState()
        assertSame(state, state.beginVote(target.copy(deleted = true), CommentVote.UP))
        assertSame(state, state.beginVote(target.copy(hidden = true), CommentVote.UP))
        val removed = CommentVotingState(CommentVote.UP).selecting(CommentVote.NONE)
        assertEquals(0L, removed.upvoteCount)
        assertEquals(0L, removed.downvoteCount)
    }

    @Test fun privateDocumentIdHashesExactCommentPathWithLowercaseSha256() {
        val path = commentDocumentPath("2026_01", "review", "comment")
        assertEquals("communityRaces/2026_01/reviews/review/comments/comment", path)
        assertEquals("2c618baab180530dc12c610cd2253cc4ca56cd4bb85a865a226b5a81027a1a15", commentVoteDocumentId(path))
        assertNotEquals(commentVoteDocumentId(path), commentVoteDocumentId("/$path"))
        assertNotEquals(commentVoteDocumentId(path), commentVoteDocumentId(path.replace("review/", "other/")))
    }
    @Test fun authoritativeVoteReordersItsSiblingPageWithoutClobberingNewerRevisions() {
        val target = comment("target", up = 4)
        val other = comment("other", up = 5)
        val receipt = CommentVoteResult("review", "target", CommentVote.UP, 6, 2, 4, 1)
        val changed = target.withVoteResult(receipt)
        assertEquals(listOf("target", "other"), mergeCommentPages(emptyList(), listOf(other, changed)).map { it.id })
        assertSame(other, other.withVoteResult(receipt))
        val newer = target.copy(upvoteCount = 9, voteScore = 7, voteRevision = 2)
        assertSame(newer, newer.withVoteResult(receipt))
        assertEquals(target.text, changed.text)
        assertEquals(target.updatedMillis, changed.updatedMillis)
    }

    @Test fun compactAgeUsesReadableUnitsAndClampsFutureDates() {
        val created = 1_700_000_000_000L
        assertEquals("now", commentAge(0, created))
        assertEquals("now", commentAge(created + 1000, created))
        assertEquals("1m", commentAge(created, created + 60_000))
        assertEquals("1h", commentAge(created, created + 3_600_000))
        assertEquals("1d", commentAge(created, created + 86_400_000))
        assertEquals("1y", commentAge(created, created + 31_536_000_000))
    }

    @Test fun inlineReviewKeysKeepIdenticalCommentIdsInDifferentDiscussionsSeparate() {
        val first = threadKey("review-a", "comment/shared-id")
        val second = threadKey("review-b", "comment/shared-id")
        assertNotEquals(first, second)
        assertEquals(setOf("review-a", "review-b"), visibleThreadIds(setOf(first, second, "race-header", "comment-sort")))
        assertEquals(setOf("review-a"), visibleThreadIds(setOf(threadKey("review-a", "review"), threadKey("review-a", "branch/"))))
    }

}
