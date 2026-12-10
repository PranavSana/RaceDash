package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.DocumentSnapshot
import com.sana.racedash.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class RaceCommunityState(
    val race: CommunityLoad<CommunityRace?> = CommunityLoad.Loading,
    val own: CommunityLoad<CommunityReview?> = CommunityLoad.Ready(null), val ownUid: String? = null,
    val reviews: List<CommunityReview> = emptyList(), val reviewsLoading: Boolean = true,
    val more: Boolean = false, val busy: Boolean = false, val error: String? = null,
    val saved: Int = 0
)

class RaceCommunityViewModel(val raceId: String) : ViewModel() {
    private val repository = CommunityRepository()
    private val mutable = MutableStateFlow(RaceCommunityState())
    val state = mutable.asStateFlow()
    private var cursor: DocumentSnapshot? = null
    private var raceJob: Job? = null
    private var ownJob: Job? = null
    private var feedJob: Job? = null
    private var writeJob: Job? = null
    fun start(userId: String?, showDiscussion: Boolean = true) {
        raceJob?.cancel()
        raceJob = viewModelScope.launch { repository.raceFlow(raceId).collect { value -> mutable.update { it.copy(race = value) } } }
        if (showDiscussion) {
            user(userId)
            refresh()
        } else {
            ownJob?.cancel()
            feedJob?.cancel()
            mutable.update { it.copy(own = CommunityLoad.Loading, ownUid = null, reviews = emptyList(), more = false) }
        }
    }
    fun stop() { raceJob?.cancel(); ownJob?.cancel(); feedJob?.cancel() }
    fun user(userId: String?) {
        ownJob?.cancel()
        mutable.update { it.copy(ownUid = userId, own = if (userId == null) CommunityLoad.Ready(null) else CommunityLoad.Loading) }
        if (userId != null) ownJob = viewModelScope.launch {
            repository.ownReviewFlow(raceId, userId).collect { value -> mutable.update { it.copy(own = value) } }
        }
    }
    fun refresh() {
        feedJob?.cancel(); cursor = null
        mutable.update { it.copy(reviews = emptyList(), reviewsLoading = true, error = null, more = false) }
        load(false)
    }
    fun more() { if (!state.value.reviewsLoading && state.value.more) load(true) }
    private fun load(append: Boolean) {
        mutable.update { it.copy(reviewsLoading = true, error = null) }
        feedJob = viewModelScope.launch {
            communityResult { repository.reviewPage(raceId, cursor) }.onSuccess { page ->
                cursor = page.cursor
                mutable.update { it.copy(reviews = ((if (append) it.reviews else emptyList()) + page.items).distinctBy { r -> r.id }, reviewsLoading = false, more = page.more) }
            }.onFailure { error -> mutable.update { it.copy(reviewsLoading = false, error = communityError(error)) } }
        }
    }
    fun save(halfSteps: Int, text: String) {
        if (halfSteps !in 1..10 || text.length > COMMUNITY_TEXT_LIMIT) return
        write("saveRating", mapOf("ratingHalfSteps" to halfSteps, "reviewText" to text))
    }
    fun delete() = write("deleteRating", emptyMap())
    fun clearError() { mutable.update { it.copy(error = null) } }
    private fun write(action: String, data: Map<String, Any>) {
        if (writeJob?.isActive == true) return
        writeJob = viewModelScope.launch {
            mutable.update { it.copy(busy = true, error = null) }
            communityResult { repository.write(action, raceId, data) }.onSuccess {
                mutable.update { it.copy(saved = it.saved + 1) }
                refresh()
            }.onFailure { error -> mutable.update { it.copy(error = communityError(error)) } }
            mutable.update { it.copy(busy = false) }
        }
    }
}

fun communityFactory(builder: () -> ViewModel) = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = builder() as T
}
