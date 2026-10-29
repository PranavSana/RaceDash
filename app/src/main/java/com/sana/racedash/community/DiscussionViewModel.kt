package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.DocumentSnapshot
import com.sana.racedash.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class CommentBranch(
    val comments: List<CommunityComment> = emptyList(), val loading: Boolean = true,
    val more: Boolean = false, val fromCache: Boolean = false, val error: String? = null
)

data class DiscussionState(
    val race: CommunityLoad<CommunityRace?> = CommunityLoad.Loading,
    val review: CommunityLoad<CommunityReview?> = CommunityLoad.Loading,
    val branches: Map<String, CommentBranch> = emptyMap(), val collapsed: Set<String> = emptySet(),
    val busy: Boolean = false, val error: String? = null, val saved: Int = 0,
    val sort: CommentSort = CommentSort.BEST,
    val viewerVotes: Map<String, CommentVote> = emptyMap(),
    val pendingVotes: Map<String, CommentVotingState> = emptyMap(),
    val voteReceipts: Map<String, CommentVotingState> = emptyMap(),
    val confirmedVotes: Map<String, CommentVote> = emptyMap()
)

fun DiscussionState.votingState(comment: CommunityComment): CommentVotingState =
    pendingVotes[comment.id] ?: (voteReceipts[comment.id]?.takeIf { it.voteRevision > comment.voteRevision } ?: CommentVotingState(
        upvoteCount = comment.upvoteCount, downvoteCount = comment.downvoteCount, voteScore = comment.voteScore, voteRevision = comment.voteRevision
    )).copy(vote = confirmedVotes[comment.id] ?: viewerVotes[comment.id] ?: CommentVote.NONE)

internal fun DiscussionState.beginVote(comment: CommunityComment, desired: CommentVote): DiscussionState {
    val current = votingState(comment)
    if (current.busy || current.vote == desired || comment.deleted || comment.hidden) return this
    return copy(pendingVotes = pendingVotes + (comment.id to current.selecting(desired)), error = null)
}

internal fun DiscussionState.finishVote(id: String, result: CommentVoteResult?, error: String? = null): DiscussionState {
    if (id !in pendingVotes) return this
    if (result == null) return copy(pendingVotes = pendingVotes - id, error = error)
    val receipt = CommentVotingState(result.vote, result.upvoteCount, result.downvoteCount, result.voteScore, voteRevision = result.voteRevision)
    return copy(pendingVotes = pendingVotes - id, voteReceipts = voteReceipts + (id to receipt),
        confirmedVotes = confirmedVotes + (id to result.vote))
}

internal fun DiscussionState.acceptViewerVotes(votes: Map<String, CommentVote>, visible: Set<String>): DiscussionState = copy(
    viewerVotes = (viewerVotes - visible) + visible.associateWith { votes[it] ?: CommentVote.NONE },
    confirmedVotes = confirmedVotes - visible
)

class DiscussionViewModel(val raceId: String, val reviewId: String) : ViewModel() {
    private val repository = CommunityRepository()
    private val mutable = MutableStateFlow(DiscussionState())
    val state = mutable.asStateFlow()
    private val listeners = mutableMapOf<String, Job>()
    private val pageJobs = mutableMapOf<String, Job>()
    private val branchGenerations = mutableMapOf<String, Any>()
    private val firstPages = mutableMapOf<String, List<CommunityComment>>()
    private val olderPages = mutableMapOf<String, List<CommunityComment>>()
    private val cursors = mutableMapOf<String, DocumentSnapshot?>()
    private val pagedParents = mutableSetOf<String>()
    private val voteJobs = mutableMapOf<String, Job>()
    private var summaryJob: Job? = null
    private var reviewJob: Job? = null
    private var writeJob: Job? = null
    private var viewerJob: Job? = null
    private var viewerUid: String? = null
    private var visibleCommentIds = emptySet<String>()
    private var viewerGeneration = Any()
    private var running = false

    fun start() {
        stop()
        listen()
        reloadBranches()
        observeViewerVotes()
    }

    /** Resume a viewport-visible root without discarding its loaded pages or scroll geometry. */
    fun resume() {
        if (running) return
        listen()
        ((state.value.branches.keys - state.value.collapsed) + "").forEach(::expand)
        observeViewerVotes()
    }

    private fun listen() {
        running = true
        summaryJob = viewModelScope.launch { repository.raceFlow(raceId).collect { value -> mutable.update { it.copy(race = value) } } }
        reviewJob = viewModelScope.launch { repository.reviewFlow(raceId, reviewId).collect { value -> mutable.update { it.copy(review = value) } } }
    }

    fun stop() {
        running = false
        summaryJob?.cancel(); reviewJob?.cancel()
        cancelBranches()
        viewerGeneration = Any()
        viewerJob?.cancel(); viewerJob = null
        mutable.update { it.copy(viewerVotes = emptyMap()) }
    }

    private fun cancelBranches() {
        branchGenerations.clear()
        listeners.values.forEach { it.cancel() }; listeners.clear()
        pageJobs.values.forEach { it.cancel() }; pageJobs.clear()
    }

    private fun reloadBranches(sort: CommentSort = state.value.sort) {
        val expanded = (state.value.branches.keys - state.value.collapsed) + ""
        cancelBranches()
        firstPages.clear(); olderPages.clear(); cursors.clear(); pagedParents.clear()
        mutable.update { it.copy(sort = sort, branches = emptyMap()) }
        if (running) expanded.forEach(::expand)
    }

    fun refreshComments() = reloadBranches()

    fun sort(sort: CommentSort) {
        if (sort != state.value.sort) reloadBranches(sort)
    }

    fun expand(parent: String) {
        mutable.update { it.copy(collapsed = it.collapsed - parent) }
        if (!running || (listeners[parent]?.isActive == true && state.value.branches[parent]?.error == null)) return
        listeners.remove(parent)?.cancel()
        pageJobs.remove(parent)?.cancel()
        val generation = Any()
        branchGenerations[parent] = generation
        val sort = state.value.sort
        listeners[parent] = viewModelScope.launch {
            repository.branchFlow(raceId, reviewId, parent, sort).collect { result ->
                if (branchGenerations[parent] !== generation) return@collect
                when (result) {
                    CommunityLoad.Loading -> branch(parent) { it.copy(loading = true, error = null) }
                    is CommunityLoad.Failed -> branch(parent) { it.copy(loading = false, error = result.message) }
                    is CommunityLoad.Ready -> {
                        val page = result.value
                        val previous = firstPages[parent].orEmpty()
                        val hasLoadedPages = parent in pagedParents || olderPages[parent].orEmpty().isNotEmpty()
                        if (commentPageBoundaryChanged(previous, page.items, sort)) {
                            // Revisit the tail after a live ranking shift so an old cursor cannot skip siblings.
                            pageJobs.remove(parent)?.cancel()
                            pagedParents.remove(parent)
                        }
                        // Keep loaded siblings displaced from the live page by a changed ranking.
                        if (hasLoadedPages) olderPages[parent] = mergeCommentPages(previous, olderPages[parent].orEmpty(), sort)
                        firstPages[parent] = page.items
                        if (parent !in pagedParents) cursors[parent] = page.cursor
                        val merged = merge(parent)
                        branch(parent) { it.copy(comments = merged, loading = false,
                            more = if (parent !in pagedParents) page.more else it.more, fromCache = page.fromCache, error = null) }
                        if (!page.fromCache) acknowledgeCounts(merged)
                    }
                }
            }
        }
    }

    fun collapse(id: String) {
        // Stop this branch and every expanded descendant without recursive traversal.
        val children = state.value.branches.values.asSequence().flatMap { it.comments.asSequence() }.groupBy { it.parentId }
        val descendants = mutableSetOf<String>()
        val pending = ArrayDeque<String>()
        pending.add(id)
        while (pending.isNotEmpty()) {
            val next = pending.removeLast()
            if (!descendants.add(next)) continue
            children[next].orEmpty().forEach { pending.add(it.id) }
        }
        descendants.forEach {
            branchGenerations.remove(it)
            listeners.remove(it)?.cancel(); pageJobs.remove(it)?.cancel()
        }
        mutable.update { it.copy(collapsed = it.collapsed + descendants,
            branches = it.branches.mapValues { (parent, branch) -> if (parent in descendants) branch.copy(loading = false) else branch }) }
    }

    fun more(parent: String) {
        val current = state.value.branches[parent] ?: return
        val generation = branchGenerations[parent] ?: return
        if (current.loading || !current.more || pageJobs[parent]?.isActive == true) return
        val sort = state.value.sort
        val cursor = cursors[parent]
        branch(parent) { it.copy(loading = true, error = null) }
        pageJobs[parent] = viewModelScope.launch {
            communityResult { repository.branchPage(raceId, reviewId, parent, cursor, sort) }.onSuccess { page ->
                if (branchGenerations[parent] !== generation) return@onSuccess
                pagedParents.add(parent)
                cursors[parent] = page.cursor
                olderPages[parent] = mergeCommentPages(page.items, olderPages[parent].orEmpty(), sort)
                val merged = merge(parent)
                branch(parent) { it.copy(comments = merged, loading = false, more = page.more) }
                acknowledgeCounts(merged)
            }.onFailure { error ->
                if (branchGenerations[parent] === generation) branch(parent) { it.copy(loading = false, error = communityError(error)) }
            }
        }
    }

    private fun merge(parent: String) = mergeCommentPages(firstPages[parent].orEmpty(), olderPages[parent].orEmpty(), state.value.sort)

    private fun branch(parent: String, change: (CommentBranch) -> CommentBranch) {
        mutable.update { it.copy(branches = it.branches + (parent to change(it.branches[parent] ?: CommentBranch()))) }
    }

    private fun acknowledgeCounts(comments: List<CommunityComment>) {
        mutable.update { current ->
            val acknowledged = comments.filter { comment ->
                val receipt = current.voteReceipts[comment.id]
                receipt != null && comment.voteRevision >= receipt.voteRevision
            }.map { it.id }.toSet()
            current.copy(voteReceipts = current.voteReceipts - acknowledged)
        }
    }

    fun observeViewer(uid: String?, visibleCommentIds: Set<String>) {
        val changedViewer = uid != viewerUid
        if (!changedViewer && visibleCommentIds == this.visibleCommentIds && (viewerJob?.isActive == true || !running)) return
        if (changedViewer) {
            voteJobs.values.forEach { it.cancel() }; voteJobs.clear()
            mutable.update { it.copy(viewerVotes = emptyMap(), pendingVotes = emptyMap(), voteReceipts = emptyMap(), confirmedVotes = emptyMap()) }
        }
        val retained = this.visibleCommentIds.intersect(visibleCommentIds)
        mutable.update { it.copy(viewerVotes = it.viewerVotes.filterKeys { id -> id in retained }) }
        viewerUid = uid
        this.visibleCommentIds = visibleCommentIds.toSet()
        observeViewerVotes()
    }

    private fun observeViewerVotes() {
        viewerJob?.cancel(); viewerJob = null
        val generation = Any()
        viewerGeneration = generation
        val uid = viewerUid ?: return
        if (!running || visibleCommentIds.isEmpty()) return
        val visible = visibleCommentIds
        viewerJob = viewModelScope.launch {
            repository.commentVotesFlow(uid, raceId, reviewId, visible).collect { value ->
                if (viewerGeneration !== generation) return@collect
                when (value) {
                    is CommunityLoad.Ready -> mutable.update { it.acceptViewerVotes(value.value, visible) }
                    is CommunityLoad.Failed -> mutable.update { it.copy(error = value.message) }
                    CommunityLoad.Loading -> Unit
                }
            }
        }
    }

    fun vote(comment: CommunityComment, desired: CommentVote) {
        val uid = viewerUid ?: return
        if (comment.id !in visibleCommentIds || comment.id !in state.value.viewerVotes || voteJobs[comment.id]?.isActive == true) return
        val before = state.value
        val optimistic = before.beginVote(comment, desired)
        if (optimistic === before) return
        mutable.value = optimistic
        voteJobs[comment.id] = viewModelScope.launch {
            communityResult { repository.voteComment(raceId, reviewId, comment.id, desired) }
                .onSuccess { result -> if (viewerUid == uid) {
                    // Resubscribe after commit so a delayed private snapshot cannot override the confirmed vote.
                    viewerGeneration = Any()
                    viewerJob?.cancel()
                    mutable.update { it.finishVote(comment.id, result).copy(viewerVotes = it.viewerVotes - comment.id) }
                    updateVoteCounts(comment.parentId, result)
                    observeViewerVotes()
                } }
                .onFailure { error -> if (viewerUid == uid) mutable.update { it.finishVote(comment.id, null, communityError(error)) } }
        }
    }

    private fun updateVoteCounts(parent: String, result: CommentVoteResult) {
        if (parent !in firstPages) return
        firstPages[parent] = firstPages[parent].orEmpty().map { it.withVoteResult(result) }
        olderPages[parent] = olderPages[parent].orEmpty().map { it.withVoteResult(result) }
        branch(parent) { it.copy(comments = merge(parent)) }
    }

    fun save(id: String, parent: String, text: String, edit: Boolean) {
        if (text.isBlank() || text.length > COMMUNITY_TEXT_LIMIT) return
        write(if (edit) "editComment" else "addComment", mapOf("commentId" to id, "parentId" to parent, "text" to text))
    }
    fun delete(id: String) = write("deleteComment", mapOf("commentId" to id))
    fun clearError() { mutable.update { it.copy(error = null) } }
    private fun write(action: String, fields: Map<String, Any>) {
        if (writeJob?.isActive == true) return
        writeJob = viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = null) }
            communityResult { repository.write(action, raceId, fields + ("reviewId" to reviewId)) }.onSuccess {
                // Reload paged branches after edits/deletes so older pages cannot retain stale text.
                mutable.update { it.copy(saved = it.saved + 1) }
                reloadBranches()
            }.onFailure { error -> mutable.update { it.copy(error = communityError(error)) } }
            mutable.update { it.copy(busy = false) }
        }
    }
}

internal fun commentComparator(sort: CommentSort): Comparator<CommunityComment> = when (sort) {
    CommentSort.BEST -> compareByDescending<CommunityComment> { it.upvoteCount }.thenByDescending { it.voteScore }
        .thenBy { it.createdMillis }.thenBy { it.createdNanoseconds }.thenBy { it.id }
    CommentSort.NEWEST -> compareByDescending<CommunityComment> { it.createdMillis }.thenByDescending { it.createdNanoseconds }.thenBy { it.id }
    CommentSort.OLDEST -> compareBy<CommunityComment> { it.createdMillis }.thenBy { it.createdNanoseconds }.thenBy { it.id }
}

internal fun commentPageBoundaryChanged(previous: List<CommunityComment>, current: List<CommunityComment>, sort: CommentSort): Boolean =
    previous.isNotEmpty() && (previous.map { it.id } != current.map { it.id } ||
        commentComparator(sort).compare(previous.last(), current.last()) != 0)

internal fun mergeCommentPages(
    firstPage: List<CommunityComment>, olderPages: List<CommunityComment>, sort: CommentSort = CommentSort.BEST
): List<CommunityComment> = (firstPage + olderPages).distinctBy { it.id }.sortedWith(commentComparator(sort))

internal fun CommunityComment.withVoteResult(result: CommentVoteResult): CommunityComment =
    if (id != result.commentId || result.voteRevision < voteRevision) this
    else copy(upvoteCount = result.upvoteCount, downvoteCount = result.downvoteCount,
        voteScore = result.voteScore, voteRevision = result.voteRevision)
