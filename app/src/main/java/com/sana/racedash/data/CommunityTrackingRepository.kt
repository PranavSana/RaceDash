package com.sana.racedash.data

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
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

    suspend fun prepare() {
        FirebaseFunctions.getInstance(COMMUNITY_REGION).getHttpsCallable("prepareRaceTracking").call(emptyMap<String, String>()).await()
    }

    fun observe(uid: String) = combine(
        track(account(uid).collection("viewings"), ::viewing),
        track(account(uid).collection("watchLater")) { doc ->
            if (RaceIdentity.parse(doc.id) == null) null else QueuedRace(doc.id, doc.millis("addedAt"))
        }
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

    fun save(uid: String, raceId: String, date: LocalDate, mode: ViewingMode?, note: String,
             entryId: String? = null, quick: Boolean = false): Task<Void> {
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
        return if (entryId == null) doc.set(fields + ("createdAt" to FieldValue.serverTimestamp()))
        else doc.update(fields)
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

    private fun <T : Any> track(query: Query, parse: (DocumentSnapshot) -> T?) = callbackFlow<CommunityLoad<LocalRows<T>>> {
        trySend(CommunityLoad.Loading)
        val listener = query.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) trySend(CommunityLoad.Failed("Couldn’t load your race history. Reconnect and try again."))
            else if (snapshot != null) trySend(CommunityLoad.Ready(
                LocalRows(snapshot.documents.mapNotNull(parse), snapshot.metadata.hasPendingWrites()),
                snapshot.metadata.isFromCache
            ))
        }
        awaitClose { listener.remove() }
    }

    private fun viewing(doc: DocumentSnapshot): Viewing? {
        val raceId = doc.getString("raceId")?.takeIf { RaceIdentity.parse(it) != null } ?: return null
        val date = runCatching { LocalDate.parse(doc.getString("watchedOn")) }.getOrNull() ?: return null
        return Viewing(doc.id, raceId, date, ViewingMode.entries.firstOrNull { it.value == doc.getString("mode") },
            doc.getString("note").orEmpty(), doc.millis("createdAt"))
    }

    private fun DocumentSnapshot.millis(field: String) =
        getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0
}
