package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.DocumentSnapshot
import com.sana.racedash.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class RatingsState(
    val period: RatingPeriod = RatingPeriod(), val sort: RatingSort = RatingSort.HIGHEST,
    val races: List<CommunityRace> = emptyList(), val seasons: List<Int> = emptyList(),
    val loading: Boolean = true, val more: Boolean = false, val error: String? = null
)

class RatingsViewModel(private val catalog: RaceCatalogRepository) : ViewModel() {
    private val repository = CommunityRepository()
    private val mutable = MutableStateFlow(RatingsState())
    val state = mutable.asStateFlow()
    private var cursor: DocumentSnapshot? = null
    private var job: Job? = null
    init {
        viewModelScope.launch { communityResult { catalog.availableSeasons() }.onSuccess { years -> mutable.update { it.copy(seasons = years) } } }
        refresh()
    }
    fun select(period: RatingPeriod = state.value.period, sort: RatingSort = state.value.sort) {
        mutable.update { it.copy(period = period, sort = sort) }
        refresh()
    }
    fun refresh() {
        job?.cancel()
        cursor = null
        mutable.update { it.copy(races = emptyList(), loading = true, error = null, more = false) }
        load(false)
    }
    fun more() { if (!state.value.loading && state.value.more) load(true) }
    private fun load(append: Boolean) {
        val request = state.value
        mutable.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch {
            communityResult { repository.rankings(request.period, request.sort, cursor) }
                .onSuccess { page ->
                    cursor = page.cursor
                    mutable.update { it.copy(races = ((if (append) it.races else emptyList()) + page.items).distinctBy { race -> race.id }, loading = false, more = page.more) }
                }.onFailure { error -> mutable.update { it.copy(loading = false, error = communityError(error)) } }
        }
    }
}

/** Historical screens only expose a link once the trusted catalog contains that completed GP. */
class HistoricalCommunityViewModel(private val meetingKey: Int) : ViewModel() {
    private val mutable = MutableStateFlow<CommunityLoad<CommunityRace?>>(CommunityLoad.Loading)
    val race = mutable.asStateFlow()
    init { load() }

    fun load() {
        mutable.value = CommunityLoad.Loading
        viewModelScope.launch {
            mutable.value = communityResult { CommunityRepository().raceForMeeting(meetingKey) }
                .fold({ CommunityLoad.Ready(it) }, { CommunityLoad.Failed("Couldn’t load Community race details.") })
        }
    }
}
