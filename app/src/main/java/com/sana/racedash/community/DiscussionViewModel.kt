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
    val busy: Boolean = false, val error: String? = null, val saved: Int = 0
)

class DiscussionViewModel(val raceId: String, val reviewId: String) : ViewModel() {
    private val repository = CommunityRepository()
    private val mutable = MutableStateFlow(DiscussionState())
    val state = mutable.asStateFlow()
    private val listeners = mutableMapOf<String, Job>()
    private val pageJobs = mutableMapOf<String, Job>()
    private val firstPages = mutableMapOf<String, List<CommunityComment>>()
    private val olderPages = mutableMapOf<String, List<CommunityComment>>()
    private val cursors = mutableMapOf<String, DocumentSnapshot?>()
    private var summaryJob: Job? = null
    private var reviewJob: Job? = null
    private var writeJob: Job? = null

    fun start() {
        stop()
        olderPages.clear(); cursors.clear()
        summaryJob = viewModelScope.launch { repository.raceFlow(raceId).collect { value -> mutable.update { it.copy(race = value) } } }
        reviewJob = viewModelScope.launch { repository.reviewFlow(raceId, reviewId).collect { value -> mutable.update { it.copy(review = value) } } }
        val expanded = state.value.branches.keys - state.value.collapsed
        (expanded + "").forEach(::expand)
    }
    fun stop() {
        summaryJob?.cancel(); reviewJob?.cancel()
        listeners.values.forEach { it.cancel() }; listeners.clear()
        pageJobs.values.forEach { it.cancel() }; pageJobs.clear()
    }
    fun expand(parent: String) {
        mutable.update { it.copy(collapsed = it.collapsed - parent) }
        if (listeners[parent]?.isActive == true && state.value.branches[parent]?.error == null) return
        listeners.remove(parent)?.cancel()
        listeners[parent] = viewModelScope.launch {
            repository.branchFlow(raceId, reviewId, parent).collect { result ->
                when (result) {
                    CommunityLoad.Loading -> branch(parent) { it.copy(loading = true, error = null) }
                    is CommunityLoad.Failed -> branch(parent) { it.copy(loading = false, error = result.message) }
                    is CommunityLoad.Ready -> {
                        val page = result.value
                        firstPages[parent] = page.items
                        val older = olderPages[parent].orEmpty()
                        if (older.isEmpty()) cursors[parent] = page.cursor
                        branch(parent) { it.copy(comments = merge(parent), loading = false,
                            more = if (older.isEmpty()) page.more else it.more, fromCache = page.fromCache, error = null) }
                    }
                }
            }
        }
    }
    fun collapse(id: String) {
        // Stop this branch and every expanded descendant without recursive traversal.
        val descendants = mutableSetOf(id)
        var changed = true
        while (changed) {
            val before = descendants.size
            state.value.branches.values.flatMap { it.comments }.filter { it.parentId in descendants }.forEach { descendants.add(it.id) }
            changed = descendants.size != before
        }
        descendants.forEach { listeners.remove(it)?.cancel(); pageJobs.remove(it)?.cancel() }
        mutable.update { it.copy(collapsed = it.collapsed + descendants) }
    }
    fun more(parent: String) {
        val current = state.value.branches[parent] ?: return
        if (current.loading || !current.more || pageJobs[parent]?.isActive == true) return
        branch(parent) { it.copy(loading = true, error = null) }
        pageJobs[parent] = viewModelScope.launch {
            communityResult { repository.branchPage(raceId, reviewId, parent, cursors[parent]) }.onSuccess { page ->
                cursors[parent] = page.cursor
                olderPages[parent] = (olderPages[parent].orEmpty() + page.items).distinctBy { it.id }
                branch(parent) { it.copy(comments = merge(parent), loading = false, more = page.more) }
            }.onFailure { error -> branch(parent) { it.copy(loading = false, error = communityError(error)) } }
        }
    }
    private fun merge(parent: String) = mergeCommentPages(firstPages[parent].orEmpty(), olderPages[parent].orEmpty())
    private fun branch(parent: String, change: (CommentBranch) -> CommentBranch) {
        mutable.update { it.copy(branches = it.branches + (parent to change(it.branches[parent] ?: CommentBranch()))) }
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
                val expanded = listeners.keys.toList()
                listeners.values.forEach { it.cancel() }; listeners.clear()
                olderPages.clear(); cursors.clear()
                mutable.update { it.copy(saved = it.saved + 1) }
                expanded.forEach(::expand)
            }.onFailure { error -> mutable.update { it.copy(error = communityError(error)) } }
            mutable.update { it.copy(busy = false) }
        }
    }
}

internal fun mergeCommentPages(firstPage: List<CommunityComment>, olderPages: List<CommunityComment>) =
    (firstPage + olderPages).distinctBy { it.id }.sortedWith(compareBy<CommunityComment> { it.createdMillis }.thenBy { it.id })
