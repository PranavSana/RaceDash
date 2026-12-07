package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.sana.racedash.data.CommunityRepository
import com.sana.racedash.data.CommunityTrackingRepository
import com.sana.racedash.data.RaceCatalogRepository
import com.sana.racedash.data.communityResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

internal data class TrackingState(
    val uid: String? = null,
    val records: CommunityLoad<TrackingSnapshot> = CommunityLoad.Loading,
    val confirmed: Boolean = false,
    val revealed: Set<String> = emptySet(),
    val setupFailed: Boolean = false
) {
    val snapshot get() = (records as? CommunityLoad.Ready)?.value
    fun obscured(raceId: String, includeReveal: Boolean = false): Boolean {
        val data = snapshot ?: return true
        if (raceId in data.byRace || (includeReveal && raceId in revealed)) return false
        return !confirmed || data.shielded(raceId)
    }
}

internal data class TrackingMessage(val uid: String, val text: String, val action: String? = null, val run: (() -> Unit)? = null)

internal class CommunityTrackingViewModel(
    private val catalog: RaceCatalogRepository,
    private val repository: CommunityTrackingRepository = CommunityTrackingRepository(),
    private val community: CommunityRepository = CommunityRepository()
) : ViewModel() {
    private val mutable = MutableStateFlow(TrackingState())
    val state = mutable.asStateFlow()
    private val mutableSeasons = MutableStateFlow<Map<Int, CommunityLoad<List<TrackingRace>>>>(emptyMap())
    val seasons = mutableSeasons.asStateFlow()
    private val mutableYears = MutableStateFlow<List<Int>>(emptyList())
    val years = mutableYears.asStateFlow()
    private val events = MutableSharedFlow<TrackingMessage>(extraBufferCapacity = 16)
    val messages = events.asSharedFlow()
    private var listener: Job? = null
    private var setup: Job? = null

    init { viewModelScope.launch { mutableYears.value = catalog.availableSeasons() } }

    fun clearForAccount(uid: String?) {
        if (uid != state.value.uid) {
            listener?.cancel()
            setup?.cancel()
            listener = null
            mutable.value = TrackingState(uid)
        }
    }

    fun listen(uid: String?) {
        clearForAccount(uid)
        if (uid == null || listener?.isActive == true) return
        listener = viewModelScope.launch {
            repository.observe(uid).collect { result ->
                mutable.update { previous ->
                    if (previous.uid != uid || (result == CommunityLoad.Loading && previous.snapshot != null)) previous
                    else previous.copy(records = result,
                        confirmed = previous.confirmed || (result as? CommunityLoad.Ready)?.value?.fromCache == false)
                }
            }
        }
    }

    fun stop() {
        listener?.cancel()
        listener = null
        mutable.update { it.copy(confirmed = false) }
    }
    fun retry(uid: String) { stop(); listen(uid) }

    fun prepare(uid: String) {
        if (state.value.uid != uid || setup?.isActive == true) return
        mutable.update { it.copy(setupFailed = false) }
        setup = viewModelScope.launch {
            communityResult { repository.prepare() }.onFailure {
                mutable.update { current -> if (current.uid == uid) current.copy(setupFailed = true) else current }
            }
        }
    }

    fun reveal(raceId: String) { mutable.update { it.copy(revealed = it.revealed + raceId) } }

    fun loadSeason(year: Int, retry: Boolean = false) {
        if (year !in 1950..catalog.activeSeason || (!retry && year in seasons.value)) return
        mutableSeasons.update { it + (year to CommunityLoad.Loading) }
        viewModelScope.launch {
            val result = communityResult {
                if (year <= 2022) CommunityLoad.Ready(catalog.season(year).races.filter { it.completed }.map { it.trackingRace() })
                else community.completedRaces(year)
            }.getOrElse { CommunityLoad.Failed("Couldn’t load the completed Grands Prix for this season.") }
            mutableSeasons.update { it + (year to result) }
        }
    }

    fun save(uid: String, race: TrackingRace, date: LocalDate, mode: ViewingMode?, note: String,
             entryId: String? = null, quick: Boolean = false) {
        if (date.isBefore(race.date) || date.isAfter(LocalDate.now()) || note.length > VIEWING_NOTE_LIMIT) return
        val offerRemoval = entryId == null && state.value.snapshot?.shielded(race.id) == true
        if (write(uid) { repository.save(uid, race.id, date, mode, note, entryId, quick) } && offerRemoval) {
            events.tryEmit(TrackingMessage(uid, "Viewing added. Remove from Watch later?", "Remove") {
                setQueued(uid, race.id, false)
            })
        }
    }

    fun remove(uid: String, entries: List<Viewing>) {
        if (entries.size > 500) {
            events.tryEmit(TrackingMessage(uid, "Remove individual viewings from your Diary."))
            return
        }
        write(uid) { repository.removeViewings(uid, entries.map { it.id }) }
    }

    fun setQueued(uid: String, id: String, add: Boolean) {
        if (!write(uid) { repository.queue(uid, id, add) } || add) return
        events.tryEmit(TrackingMessage(uid, "Removed from Watch later", "Undo") { setQueued(uid, id, true) })
    }

    private fun write(uid: String, submit: () -> Task<Void>): Boolean {
        if (state.value.uid != uid || state.value.snapshot == null) return false
        fun failed() {
            if (state.value.uid == uid) events.tryEmit(
                TrackingMessage(uid, "Your change couldn’t sync. Check the race and your account, then try again.")
            )
        }
        return try {
            submit().addOnFailureListener { failed() }
            true
        } catch (_: IllegalStateException) {
            failed()
            false
        }
    }
}
