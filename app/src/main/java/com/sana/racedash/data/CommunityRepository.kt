package com.sana.racedash.data

import com.google.firebase.firestore.*
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.sana.racedash.community.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import java.security.MessageDigest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

internal suspend fun <T> communityResult(block: suspend () -> T): kotlin.Result<T> = try {
    kotlin.Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    kotlin.Result.failure(e)
}

fun communityError(error: Throwable): String = when ((error as? FirebaseFunctionsException)?.code) {
    FirebaseFunctionsException.Code.ALREADY_EXISTS -> "That username is taken. Try another."
    FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Please sign in again to participate."
    FirebaseFunctionsException.Code.FAILED_PRECONDITION -> when (((error as? FirebaseFunctionsException)?.details as? Map<*, *>)?.get("reason")) {
        "recent-login-required" -> "Sign out and sign in again, then retry account deletion within five minutes."
        "terms-required" -> "Accept the current Terms of Use and Community Guidelines before posting. Update RaceDash if newer documents are required."
        "posting-restricted" -> "Community posting is restricted for this account."
        else -> "This action is unavailable. Refresh the race and check your account."
    }
    FirebaseFunctionsException.Code.PERMISSION_DENIED -> "You can only change your own content."
    FirebaseFunctionsException.Code.INVALID_ARGUMENT -> "Check your rating and text. The limit is 500 characters."
    else -> "Couldn’t connect to Community. Check your connection and try again."
}

data class CommunityPage<T>(val items: List<T>, val cursor: DocumentSnapshot?, val more: Boolean, val fromCache: Boolean = false)

class CommunityRepository {
    private val store = FirebaseFirestore.getInstance()
    private val functions = FirebaseFunctions.getInstance(COMMUNITY_REGION)
    private val races get() = store.collection("communityRaces")
    private fun reviews(raceId: String) = races.document(raceId).collection("reviews")
    private fun comments(raceId: String, uid: String) = reviews(raceId).document(uid).collection("comments")

    suspend fun rankings(
        period: RatingPeriod, sort: RatingSort, cursor: DocumentSnapshot?, pageSize: Long = 25
    ): CommunityPage<CommunityRace> {
        var query: Query = races.whereEqualTo("completed", true)
        period.season?.let { query = query.whereEqualTo("season", it) }
        period.decade?.let { query = query.whereEqualTo("decade", it) }
        if (sort == RatingSort.HIGHEST || sort == RatingSort.LOWEST) query = query.orderBy("rated", Query.Direction.DESCENDING)
        query = query.orderBy(sort.field, if (sort.ascending) Query.Direction.ASCENDING else Query.Direction.DESCENDING)
        // Ties: rating count, newest race, document ID. Unrated races follow rated races.
        if (sort.field != "ratingCount") query = query.orderBy("ratingCount", Query.Direction.DESCENDING)
        if (sort.field != "raceDate") query = query.orderBy("raceDate", Query.Direction.DESCENDING)
        query = query.orderBy(FieldPath.documentId(), Query.Direction.ASCENDING)
        return page(query, cursor, pageSize, ::race)
    }

    internal suspend fun completedRaces(season: Int): CommunityLoad.Ready<List<TrackingRace>> {
        val records = races.whereEqualTo("completed", true).whereEqualTo("season", season).get().await()
        return CommunityLoad.Ready(records.documents.filter { it.getString("sessionKind") == "gp" }
            .map { race(it).race.trackingRace() }.sortedBy { it.identity.round }, records.metadata.isFromCache)
    }

    suspend fun hasCompletedRace(id: String): Boolean {
        val record = races.document(id).get(Source.SERVER).await()
        return record.exists() && record.getString("raceId") == id && record.getBoolean("completed") == true && record.getString("sessionKind") == "gp"
    }

    internal suspend fun raceForMeeting(meetingKey: Int): CommunityRace? =
        races.whereEqualTo("completed", true).whereEqualTo("sourceMeetingKey", meetingKey).limit(1)
            .get(Source.SERVER).await().documents.firstOrNull()?.let(::race)

    fun raceFlow(raceId: String) = documentFlow(races.document(raceId), ::race)
    fun reviewFlow(raceId: String, id: String) = documentFlow(reviews(raceId).document(id), ::review)
    @OptIn(ExperimentalCoroutinesApi::class)
    fun ownReviewFlow(raceId: String, uid: String): Flow<CommunityLoad<CommunityReview?>> =
        documentFlow(store.collection("communityAccounts").document(uid).collection("ratings").document(raceId)) { it.getString("reviewId") }
            .flatMapLatest { value -> when (value) {
                CommunityLoad.Loading -> flowOf(CommunityLoad.Loading)
                is CommunityLoad.Failed -> flowOf(value)
                is CommunityLoad.Ready -> value.value?.let { reviewFlow(raceId, it) } ?: flowOf(CommunityLoad.Ready(null))
            } }

    suspend fun reviewPage(raceId: String, cursor: DocumentSnapshot?) = page(
        reviews(raceId).whereEqualTo("feedVisible", true)
            .orderBy("createdAt", Query.Direction.DESCENDING).orderBy(FieldPath.documentId(), Query.Direction.DESCENDING),
        cursor, 20, ::review
    )

    private fun branchQuery(raceId: String, uid: String, parent: String, sort: CommentSort): Query {
        var query: Query = comments(raceId, uid).whereEqualTo("parentId", parent)
        if (sort == CommentSort.BEST) query = query.orderBy("upvoteCount", Query.Direction.DESCENDING)
            .orderBy("voteScore", Query.Direction.DESCENDING)
        return query.orderBy("createdAt", if (sort == CommentSort.NEWEST) Query.Direction.DESCENDING else Query.Direction.ASCENDING)
            .orderBy(FieldPath.documentId(), Query.Direction.ASCENDING)
    }

    fun branchFlow(raceId: String, uid: String, parent: String, sort: CommentSort): Flow<CommunityLoad<CommunityPage<CommunityComment>>> = callbackFlow {
        trySend(CommunityLoad.Loading)
        val registration = branchQuery(raceId, uid, parent, sort).limit(20).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) trySend(CommunityLoad.Failed(communityError(error)))
            else if (snapshot != null) trySend(CommunityLoad.Ready(
                CommunityPage(snapshot.documents.map(::comment), snapshot.documents.lastOrNull(), snapshot.size() == 20, snapshot.metadata.isFromCache),
                snapshot.metadata.isFromCache
            ))
        }
        awaitClose { registration.remove() }
    }

    suspend fun branchPage(raceId: String, uid: String, parent: String, cursor: DocumentSnapshot?, sort: CommentSort) =
        page(branchQuery(raceId, uid, parent, sort), cursor, 20, ::comment)

    fun commentVotesFlow(uid: String, raceId: String, reviewId: String, visibleIds: Set<String>): Flow<CommunityLoad<Map<String, CommentVote>>> {
        if (visibleIds.isEmpty()) return flowOf(CommunityLoad.Ready(emptyMap()))
        val votes = store.collection("communityAccounts").document(uid).collection("commentVotes")
        val paths = visibleIds.associateBy { commentVoteDocumentId(commentDocumentPath(raceId, reviewId, it)) }
        val chunks = paths.keys.sorted().chunked(30).map { ids ->
            callbackFlow<CommunityLoad<Map<String, CommentVote>>> {
                val registration = votes.whereIn(FieldPath.documentId(), ids).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (error != null) trySend(CommunityLoad.Failed(communityError(error)))
                    else if (snapshot != null && !snapshot.metadata.isFromCache) {
                        val current = snapshot.documents.mapNotNull { document ->
                            val id = paths[document.id] ?: return@mapNotNull null
                            val expected = commentDocumentPath(raceId, reviewId, id)
                            if (document.getString("commentPath") != expected) return@mapNotNull null
                            val vote = when (document.getString("vote")) {
                                "UP" -> CommentVote.UP
                                "DOWN" -> CommentVote.DOWN
                                else -> return@mapNotNull null
                            }
                            id to vote
                        }.toMap()
                        trySend(CommunityLoad.Ready(current))
                    }
                }
                awaitClose { registration.remove() }
            }
        }
        return combine(chunks) { values ->
            values.filterIsInstance<CommunityLoad.Failed>().firstOrNull()
                ?: CommunityLoad.Ready(values.filterIsInstance<CommunityLoad.Ready<Map<String, CommentVote>>>().flatMap { it.value.entries }.associate { it.toPair() })
        }
    }

    suspend fun voteComment(raceId: String, reviewId: String, commentId: String, vote: CommentVote): CommentVoteResult {
        val response = functions.getHttpsCallable("writeRaceCommunity").call(mapOf(
            "action" to "voteComment", "raceId" to raceId, "reviewId" to reviewId,
            "commentId" to commentId, "vote" to vote.name
        )).await().getData() as? Map<*, *> ?: error("Invalid vote response")
        require(response["ok"] == true && response["reviewId"] == reviewId && response["commentId"] == commentId)
        val confirmed = CommentVote.valueOf(response["vote"] as? String ?: error("Missing vote"))
        require(confirmed == vote)
        fun count(key: String) = (response[key] as? Number)?.toLong() ?: error("Missing $key")
        val up = count("upvoteCount")
        val down = count("downvoteCount")
        val score = count("voteScore")
        val revision = count("voteRevision")
        require(up >= 0 && down >= 0 && score == up - down && revision >= 0)
        return CommentVoteResult(reviewId, commentId, confirmed, up, down, score, revision)
    }

    suspend fun write(action: String, raceId: String, fields: Map<String, Any> = emptyMap()) {
        functions.getHttpsCallable("writeRaceCommunity").call(fields + mapOf("action" to action, "raceId" to raceId)).await()
    }

    private suspend fun <T> page(query: Query, cursor: DocumentSnapshot?, size: Long, map: (DocumentSnapshot) -> T): CommunityPage<T> {
        val snapshot = (if (cursor == null) query else query.startAfter(cursor)).limit(size).get(Source.SERVER).await()
        return CommunityPage(snapshot.documents.map(map), snapshot.documents.lastOrNull(), snapshot.size().toLong() == size)
    }

    private fun <T> documentFlow(ref: DocumentReference, map: (DocumentSnapshot) -> T): Flow<CommunityLoad<T?>> = callbackFlow {
        trySend(CommunityLoad.Loading)
        val registration = ref.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) trySend(CommunityLoad.Failed(communityError(error)))
            else if (snapshot != null) {
                runCatching { if (snapshot.exists()) map(snapshot) else null }
                    .onSuccess { trySend(CommunityLoad.Ready(it, snapshot.metadata.isFromCache)) }
                    .onFailure { trySend(CommunityLoad.Failed(communityError(it))) }
            }
        }
        awaitClose { registration.remove() }
    }

    private fun race(d: DocumentSnapshot): CommunityRace {
        val identity = RaceIdentity(requireNotNull(d.getLong("season")).toInt(), requireNotNull(d.getLong("round")).toInt())
        require(identity.id == d.id)
        val stamp = requireNotNull(d.getTimestamp("raceDate")).toDate().toInstant()
        val race = CatalogRace(identity, d.getString("raceName").orEmpty(),
            d.getString("raceDateOnly")?.let(java.time.LocalDate::parse) ?: stamp.atOffset(java.time.ZoneOffset.UTC).toLocalDate(),
            CatalogCircuit(d.getString("circuitRef"), d.getString("circuitName").orEmpty(), d.getString("location").orEmpty(), d.getString("country").orEmpty()),
            RaceCatalogSource.fromMarker(d.getString("catalogSource").orEmpty()), d.getBoolean("completed") == true,
            sourceRaceId = d.getLong("sourceRaceId")?.toInt(), meetingKey = d.getLong("sourceMeetingKey")?.toInt(),
            raceSessionKey = d.getLong("sourceSessionKey")?.toInt())
        return CommunityRace(race, stamp.toEpochMilli(), d.getDouble("averageRating") ?: 0.0,
            d.getLong("ratingCount") ?: 0, d.getLong("writtenReviewCount") ?: 0, d.getLong("commentCount") ?: 0)
    }
    private fun review(d: DocumentSnapshot) = CommunityReview(
        d.id, d.getString("authorUid").orEmpty(), d.getString("username").orEmpty(), d.getLong("ratingHalfSteps")?.toInt() ?: 0,
        d.getString("reviewText").orEmpty(), d.getTimestamp("createdAt")?.toDate()?.time ?: 0,
        d.getTimestamp("updatedAt")?.toDate()?.time ?: 0, d.getBoolean("deleted") == true,
        d.getLong("commentCount") ?: 0, d.getLong("rootCommentCount") ?: 0, d.getBoolean("hidden") == true
    )
    private fun comment(d: DocumentSnapshot) = CommunityComment(
        d.id, d.getString("authorUid").orEmpty(), d.getString("username").orEmpty(), d.getString("parentId").orEmpty(),
        d.getString("text").orEmpty(), d.getTimestamp("createdAt")?.toDate()?.time ?: 0,
        d.getTimestamp("updatedAt")?.toDate()?.time ?: 0, d.getBoolean("deleted") == true, d.getLong("childCount") ?: 0, d.getBoolean("hidden") == true,
        d.getLong("upvoteCount") ?: 0, d.getLong("downvoteCount") ?: 0, d.getLong("voteScore") ?: 0, d.getLong("voteRevision") ?: 0, d.getTimestamp("createdAt")?.nanoseconds ?: 0
    )
}

internal fun commentDocumentPath(raceId: String, reviewId: String, commentId: String) =
    "communityRaces/$raceId/reviews/$reviewId/comments/$commentId"

internal fun commentVoteDocumentId(commentPath: String): String =
    MessageDigest.getInstance("SHA-256").digest(commentPath.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }
