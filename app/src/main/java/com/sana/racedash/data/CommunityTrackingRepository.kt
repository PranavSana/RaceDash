package com.sana.racedash.data

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.community.COMMUNITY_REGION
import com.sana.racedash.community.CommunityLoad
import com.sana.racedash.community.QueuedRace
import com.sana.racedash.community.TrackingSnapshot
import com.sana.racedash.community.Viewing
import com.sana.racedash.community.ViewingMode
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

/** Private document writes use Firestore's persistent local mutation queue. */
internal class CommunityTrackingRepository(
    private val store: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val signedInUid: () -> String? = { FirebaseAuth.getInstance().currentUser?.uid }
) {
    private fun account(uid: String) = store.collection("communityAccounts").document(uid)

    suspend fun prepare(uid: String) {
        check(signedInUid() == uid)
        FirebaseFunctions.getInstance(COMMUNITY_REGION).getHttpsCallable("prepareRaceTracking").call(emptyMap<String, String>()).await()
    }

    /** Recover shields at cold start without starting a billed listener on the core tabs. */
    suspend fun cached(uid: String): TrackingSnapshot? {
        check(signedInUid() == uid)
        val account = account(uid)
        val queue = account.collection("watchLater").get(Source.CACHE).await()
        val viewings = account.collection("viewings").get(Source.CACHE).await()
        if (queue.isEmpty && viewings.isEmpty) return null
        return TrackingSnapshot(
            viewings.documents.mapNotNull(::viewing),
            queuedRows(queue),
            viewings.metadata.hasPendingWrites() || queue.metadata.hasPendingWrites(),
            fromCache = true
        )
    }

    suspend fun queuedForNotification(uid: String, raceId: String): Boolean {
        check(signedInUid() == uid)
        val reference = account(uid).collection("watchLater").document(raceId)
        val local = try {
            reference.get(Source.CACHE).await()
        } catch (_: com.google.firebase.firestore.FirebaseFirestoreException) {
            null
        }
        if (local?.exists() == true || local?.metadata?.hasPendingWrites() == true) return true
        val queued = reference.get(Source.SERVER).await().exists()
        return signedInUid() != uid || queued
    }

    fun observe(uid: String) = combine(
        track(account(uid).collection("viewings"), ::viewing),
        track(account(uid).collection("watchLater"), ::queued)
    ) { viewings, queue ->
        when {
            viewings is CommunityLoad.Failed -> viewings
            queue is CommunityLoad.Failed -> queue
            viewings is CommunityLoad.Ready && queue is CommunityLoad.Ready -> CommunityLoad.Ready(
                TrackingSnapshot(
                    viewings.value.documents,
                    queue.value.documents.sortedWith(compareBy<QueuedRace> { it.addedAt }.thenBy { it.raceId }),
                    viewings.value.pending || queue.value.pending,
                    viewings.fromCache || queue.fromCache
                )
            )
            else -> CommunityLoad.Loading
        }
    }

    data class ViewingWrite(val entryId: String, val task: Task<Void>)

    fun save(uid: String, raceId: String, date: LocalDate, mode: ViewingMode?, note: String,
             entryId: String? = null, quick: Boolean = false): ViewingWrite {
        check(signedInUid() == uid)
        val entries = account(uid).collection("viewings")
        val doc = when {
            quick -> entries.document("watched-$raceId")
            entryId != null -> entries.document(entryId)
            else -> entries.document()
        }
        val fields = mapOf(
            "raceId" to raceId, "watchedOn" to date.toString(), "mode" to mode?.value,
            "note" to note, "updatedAt" to FieldValue.serverTimestamp()
        )
        val task = if (entryId == null) doc.set(fields + ("createdAt" to FieldValue.serverTimestamp()))
        else doc.update(fields)
        return ViewingWrite(doc.id, task)
    }

    suspend fun viewingOnServer(uid: String, entryId: String): Viewing? {
        check(signedInUid() == uid)
        val snapshot = account(uid).collection("viewings").document(entryId).get(Source.SERVER).await()
        check(!snapshot.metadata.hasPendingWrites())
        return viewing(snapshot)
    }

    fun removeViewings(uid: String, ids: List<String>): Task<Void> {
        check(signedInUid() == uid)
        val entries = account(uid).collection("viewings")
        val batch = store.batch()
        ids.forEach { batch.delete(entries.document(it)) }
        return batch.commit()
    }

    fun queue(uid: String, raceId: String, add: Boolean): Task<Void> {
        check(signedInUid() == uid)
        val entry = account(uid).collection("watchLater").document(raceId)
        return if (add) entry.set(mapOf("addedAt" to FieldValue.serverTimestamp())) else entry.delete()
    }

    private data class LocalRows<T>(val documents: List<T>, val pending: Boolean)

    private fun queued(doc: DocumentSnapshot): QueuedRace? =
        if (RaceIdentity.parse(doc.id) == null) null else QueuedRace(doc.id, doc.millis("addedAt"))

    private fun queuedRows(snapshot: QuerySnapshot): List<QueuedRace> =
        snapshot.documents.mapNotNull(::queued).sortedWith(compareBy<QueuedRace> { it.addedAt }.thenBy { it.raceId })

    private fun <T : Any> track(query: Query, parse: (DocumentSnapshot) -> T?) = callbackFlow<CommunityLoad<LocalRows<T>>> {
        trySend(CommunityLoad.Loading)
        val listener = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) trySend(CommunityLoad.Failed(trackingReadError(error.code)))
            else if (snapshot != null) trySend(CommunityLoad.Ready(
                LocalRows(snapshot.documents.mapNotNull(parse), snapshot.metadata.hasPendingWrites()),
                snapshot.metadata.isFromCache
            ))
        }
        awaitClose { listener.remove() }
    }

    private fun viewing(doc: DocumentSnapshot): Viewing? {
        val raceId = (doc.get("raceId") as? String)?.takeIf { RaceIdentity.parse(it) != null } ?: return null
        val date = runCatching { LocalDate.parse(doc.getString("watchedOn")) }.getOrNull() ?: return null
        return Viewing(doc.id, raceId, date, ViewingMode.entries.firstOrNull { it.value == (doc.get("mode") as? String) },
            (doc.get("note") as? String).orEmpty(), doc.millis("createdAt"))
    }

    private fun DocumentSnapshot.millis(field: String) =
        (get(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) as? com.google.firebase.Timestamp)?.toDate()?.time ?: 0
}

internal fun trackingReadError(code: Code): String = when (code) {
    Code.PERMISSION_DENIED -> "The server denied access to Diary and Watch later for this account. Try again later."
    Code.UNAUTHENTICATED -> "Sign in again to load Diary and Watch later."
    Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED -> "Can’t reach Diary and Watch later. Check your connection and try again."
    else -> "Couldn’t load Diary and Watch later. Try again later."
}
