package com.sana.racedash.community

import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.CatalogRace
import java.util.Locale

const val COMMUNITY_TEXT_LIMIT = 500
const val COMMUNITY_REGION = "asia-southeast1"

// Use the backend's session state, never Session.statusAt(deviceClock).
fun Race.hasFinishedGrandPrix() = status == SessionStatus.COMPLETED &&
    sessions.singleOrNull { it.name == "Race" }?.status == SessionStatus.COMPLETED

fun starsLabel(value: Double) = String.format(Locale.getDefault(), "%.1f", value)

sealed interface CommunityLoad<out T> {
    data object Loading : CommunityLoad<Nothing>
    data class Ready<T>(val value: T, val fromCache: Boolean = false) : CommunityLoad<T>
    data class Failed(val message: String) : CommunityLoad<Nothing>
}

data class CommunityRace(
    val race: CatalogRace, val raceDateMillis: Long, val average: Double,
    val ratingCount: Long, val reviewCount: Long, val commentCount: Long = 0
) {
    val id get() = race.id
    val season get() = race.season
    val round get() = race.round
    val name get() = race.name
    val circuit get() = race.circuit.name
    val completed get() = race.completed
}

data class CommunityReview(
    val id: String, val authorUid: String, val username: String, val halfSteps: Int, val text: String,
    val createdMillis: Long, val updatedMillis: Long, val deleted: Boolean,
    val commentCount: Long, val rootCommentCount: Long, val hidden: Boolean = false
)

data class CommunityComment(
    val id: String, val authorUid: String, val username: String, val parentId: String,
    val text: String, val createdMillis: Long, val updatedMillis: Long,
    val deleted: Boolean, val childCount: Long, val hidden: Boolean = false,
    val upvoteCount: Long = 0, val downvoteCount: Long = 0, val voteScore: Long = 0,
    val voteRevision: Long = 0, val createdNanoseconds: Int = 0
)

enum class CommentSort(val label: String) { BEST("Best"), NEWEST("Newest"), OLDEST("Oldest") }
enum class CommentVote { UP, DOWN, NONE }

data class CommentVotingState(
    val vote: CommentVote = CommentVote.NONE, val upvoteCount: Long = 0,
    val downvoteCount: Long = 0, val voteScore: Long = 0, val busy: Boolean = false,
    val voteRevision: Long = 0
) {
    fun selecting(desired: CommentVote): CommentVotingState {
        val up = (upvoteCount - (if (vote == CommentVote.UP) 1 else 0) + (if (desired == CommentVote.UP) 1 else 0)).coerceAtLeast(0)
        val down = (downvoteCount - (if (vote == CommentVote.DOWN) 1 else 0) + (if (desired == CommentVote.DOWN) 1 else 0)).coerceAtLeast(0)
        return copy(vote = desired, upvoteCount = up, downvoteCount = down, voteScore = up - down, busy = true)
    }
}

data class CommentVoteResult(
    val reviewId: String, val commentId: String, val vote: CommentVote,
    val upvoteCount: Long, val downvoteCount: Long, val voteScore: Long, val voteRevision: Long = 0
)

enum class RatingSort(val label: String, val field: String, val ascending: Boolean = false) {
    HIGHEST("Highest rated", "averageRating"), LOWEST("Lowest rated", "averageRating", true),
    MOST_RATED("Most rated", "ratingCount"), MOST_REVIEWED("Most reviewed", "writtenReviewCount"),
    NEWEST("Newest race", "raceDate"), OLDEST("Oldest race", "raceDate", true)
}

data class RatingPeriod(val season: Int? = null, val decade: Int? = null) {
    val label: String get() = season?.toString() ?: decade?.let { "${it}s" } ?: "All time"
}

data class CommunityAccount(val uid: String, val username: String?)
