package com.sana.racedash.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.sana.racedash.data.CommunityRepository
import com.sana.racedash.data.CommunityTrackingRepository
import com.sana.racedash.data.RaceCatalogRepository
import com.sana.racedash.data.communityResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

internal data class TrackingState(
    val uid: String? = null,
    val snapshot: TrackingSnapshot? = null,
    val readError: String? = null,
    val revealed: Set<String> = emptySet(),
    val showUnconfirmed: Boolean = false,
    val prepared: Boolean = false,
    val preparing: Boolean = false,
    val editor: ViewingEditor? = null,
    val rejectedDrafts: List<ViewingEditor> = emptyList()
) {
    fun withRead(owner: String, result: CommunityLoad<TrackingSnapshot>): TrackingState {
        if (uid != owner) return this
        return when (result) {
            CommunityLoad.Loading -> copy(readError = null)
            is CommunityLoad.Failed -> copy(readError = result.message)
            is CommunityLoad.Ready -> {
                val data = result.value
                // Firestore can emit an empty, unconfirmed cache before the server replies.
                // Never let this clear existing viewings or remove a spoiler shield.
                if (data.fromCache && !data.pending && data.queue.isEmpty() && data.viewings.isEmpty()) this
                else copy(snapshot = data, readError = null)
            }
        }
    }

    fun obscured(raceId: String, allowReveal: Boolean = false, protectUnknown: Boolean = true): Boolean {
        if (uid == null) return false
        val data = snapshot ?: return protectUnknown && !showUnconfirmed
        return data.shielded(raceId, if (allowReveal) revealed else emptySet())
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
    private val setup = Mutex()
    private var editorCounter = 0L

    suspend fun refreshYears() {
        mutableYears.value = catalog.availableSeasons()
    }

    fun clearForAccount(uid: String?) {
        if (uid != state.value.uid) {
            stop()
            mutable.value = TrackingState(uid)
        }
    }

    suspend fun readCache(uid: String?) {
        clearForAccount(uid)
        if (uid == null || state.value.snapshot != null) return
        val cached = communityResult { repository.cached(uid) }.getOrNull() ?: return
        mutable.update { current ->
            if (current.uid == uid && current.snapshot == null) current.copy(snapshot = cached) else current
        }
    }

    fun listen(uid: String?) {
        clearForAccount(uid)
        if (uid == null || listener?.isActive == true) return
        listener = viewModelScope.launch {
            // Offline Firestore listeners can remain silent indefinitely on a cold start.
            // Keep listening so a reconnect can recover without another tap.
            val timeout = launch {
                delay(12_000)
                mutable.update {
                    if (it.uid == uid && it.snapshot == null && it.readError == null) {
                        it.copy(readError = "Waiting for Diary and Watch later. Check your connection or try again.")
                    } else it
                }
            }
            try {
                // A failed Firestore listener is terminal. Release its sibling until retry.
                repository.observe(uid).first { result ->
                    mutable.update { it.withRead(uid, result) }
                    result is CommunityLoad.Failed
                }
            } finally {
                timeout.cancel()
            }
        }
    }

    fun stop() {
        listener?.cancel()
        listener = null
    }
    fun retry(uid: String) {
        if (state.value.uid != uid) return
        stop()
        listen(uid)
    }

    fun reveal(raceId: String) { mutable.update { it.copy(revealed = it.revealed + raceId) } }
    fun showUnconfirmed() { mutable.update { it.copy(showUnconfirmed = true) } }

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

    fun openEditor(uid: String, race: TrackingRace, existing: Viewing? = null, canRate: Boolean = false) {
        if (state.value.uid != uid || state.value.editor != null) return
        val draft = ViewingDraft(race, existing?.watchedOn ?: LocalDate.now(), existing?.mode, existing?.note.orEmpty(), existing)
        mutable.update { it.copy(editor = ViewingEditor(++editorCounter, draft, canRate)) }
    }

    fun closeEditor(uid: String, editorId: Long) {
        mutable.update { current ->
            if (current.uid != uid || current.editor?.id != editorId) current
            else current.copy(editor = current.rejectedDrafts.firstOrNull(), rejectedDrafts = current.rejectedDrafts.drop(1))
        }
    }

    fun saveEditor(
        uid: String, editor: ViewingEditor, date: LocalDate, mode: ViewingMode?, note: String,
        alsoRate: Boolean, accountReady: Boolean
    ): Boolean {
        if (state.value.uid != uid || state.value.editor?.id != editor.id) return false
        val draft = editor.draft.copy(watchedOn = date, mode = mode, note = note, alsoRate = alsoRate)
        if (viewingDateError(draft.race.date, date, mode, LocalDate.now(), draft.existing) != null ||
            note.length > VIEWING_NOTE_LIMIT) return false
        closeEditor(uid, editor.id)
        save(uid, draft, accountReady, canRate = editor.canRate)
        return true
    }

    fun quickWatch(uid: String, race: TrackingRace, accountReady: Boolean) {
        val draft = ViewingDraft(race)
        if (viewingDateError(race.date, draft.watchedOn, null, LocalDate.now()) == null) {
            save(uid, draft, accountReady, canRate = false, quick = true)
        }
    }

    private fun save(uid: String, draft: ViewingDraft, accountReady: Boolean, canRate: Boolean, quick: Boolean = false) {
        val raceId = draft.race.id
        val offerRemoval = draft.existing == null && state.value.snapshot?.shielded(raceId) == true
        var submittedId: String? = null
        write(uid, accountReady, onFailure = { error ->
            viewModelScope.launch {
                val entryId = submittedId
                val code = (error as? FirebaseFirestoreException)?.code
                // A stream retry can be denied after the original write has already reached the server.
                val inspected = if (entryId != null && code in setOf(
                        FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.NOT_FOUND
                    )) {
                    withTimeoutOrNull(3_000) { communityResult { repository.viewingOnServer(uid, entryId) } }
                } else null
                val saved = inspected?.getOrNull()
                if (saved != null && saved.raceId == raceId && saved.watchedOn == draft.watchedOn &&
                    saved.mode == draft.mode && saved.note == draft.note) return@launch
                val removed = draft.existing != null &&
                    (code == FirebaseFirestoreException.Code.NOT_FOUND || (inspected?.isSuccess == true && saved == null))
                val recovered = if (removed) draft.copy(existing = null) else draft
                val reason = if (removed) "This viewing was removed before your edit synced." else trackingWriteError(error)
                val retry = ViewingEditor(++editorCounter, recovered, canRate, reason)
                mutable.update { current ->
                    if (current.uid != uid) current
                    else if (current.editor == null) current.copy(editor = retry)
                    else current.copy(rejectedDrafts = current.rejectedDrafts + retry)
                }
            }
        }, onSubmitted = {
            if (offerRemoval) events.tryEmit(TrackingMessage(uid, "Viewing added. Remove from Watch later?", "Remove") {
                setQueued(uid, raceId, false, accountReady = true)
            })
        }) {
            val submission = repository.save(uid, raceId, draft.watchedOn, draft.mode, draft.note, draft.existing?.id, quick)
            submittedId = submission.entryId
            submission.task
        }
    }

    fun remove(uid: String, entries: List<Viewing>, accountReady: Boolean) {
        if (entries.size > 500) {
            events.tryEmit(TrackingMessage(uid, "Remove individual viewings from your Diary."))
            return
        }
        write(uid, accountReady) { repository.removeViewings(uid, entries.map { it.id }) }
    }

    fun setQueued(uid: String, id: String, add: Boolean, accountReady: Boolean) {
        write(uid, accountReady, onSubmitted = {
            if (!add) events.tryEmit(TrackingMessage(uid, "Removed from Watch later", "Undo") {
                setQueued(uid, id, true, accountReady = true)
            })
        }) { repository.queue(uid, id, add) }
    }

    private fun write(
        uid: String, accountReady: Boolean, onSubmitted: () -> Unit = {},
        onFailure: (Throwable) -> Unit = { events.tryEmit(TrackingMessage(uid, trackingWriteError(it))) },
        submit: () -> Task<Void>
    ) {
        if (state.value.uid != uid) return
        fun failed(error: Throwable) {
            if (state.value.uid == uid) onFailure(error)
        }
        viewModelScope.launch {
            communityResult {
                if (!accountReady && !state.value.prepared) setup.withLock {
                    if (state.value.uid == uid && !state.value.prepared) {
                        mutable.update { it.copy(preparing = true) }
                        try {
                            repository.prepare(uid)
                            mutable.update { if (it.uid == uid) it.copy(prepared = true) else it }
                        } finally {
                            mutable.update { if (it.uid == uid) it.copy(preparing = false) else it }
                        }
                    }
                }
                if (state.value.uid == uid) {
                    submit().addOnFailureListener(::failed)
                    onSubmitted()
                }
            }.onFailure(::failed)
        }
    }
}

internal fun trackingWriteError(error: Throwable): String = when ((error as? FirebaseFirestoreException)?.code) {
    FirebaseFirestoreException.Code.NOT_FOUND -> "This viewing was removed before your edit synced."
    FirebaseFirestoreException.Code.PERMISSION_DENIED -> "The server denied this change. Check the race date and your account, then try again."
    FirebaseFirestoreException.Code.INVALID_ARGUMENT -> "Check the date, viewing mode, and private note."
    FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Sign in again to save this change."
    FirebaseFirestoreException.Code.UNAVAILABLE, FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
        "Couldn’t sync your change. Reconnect and try again."
    else -> when ((error as? FirebaseFunctionsException)?.code) {
        FirebaseFunctionsException.Code.NOT_FOUND -> "Diary setup is unavailable on the server. Try again later."
        FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
            if ((error as FirebaseFunctionsException).message?.contains("deletion", ignoreCase = true) == true)
                "Account deletion is in progress." else "Private tracking is unavailable for this account."
        FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Sign in again to set up private tracking."
        FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
            "Connect to set up private tracking for this account."
        else -> "Couldn’t save your change. Try again."
    }
}
