package com.sana.racedash.data

import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.Favorites
import com.sana.racedash.community.COMMUNITY_REGION
import kotlinx.coroutines.tasks.await

internal data class FanRace(val id: String, val name: String, val circuit: String, val season: Int, val round: Int, val date: String)

internal data class FanReview(
    val id: String, val authorUid: String, val username: String, val race: FanRace,
    val text: String, val halfSteps: Int, val createdAt: Long
) {
    val key get() = "${race.id}/$id"
}

internal data class PublicFanStats(val viewings: Int, val races: Int, val viewingsCapped: Boolean = false)
internal data class FanProfile(
    val uid: String, val username: String, val favorites: Favorites, val races: List<FanRace>,
    val stats: PublicFanStats?, val showStats: Boolean, val revision: Int
)
internal data class FanReviewPage(val reviews: List<FanReview>, val cursor: List<String>?) {
    fun append(page: FanReviewPage) = FanReviewPage((reviews + page.reviews).distinctBy(FanReview::key), page.cursor)
}
internal data class FanProfileResult(val profile: FanProfile?, val page: FanReviewPage)

internal class FanCommunityRepository {
    private val functions = FirebaseFunctions.getInstance(COMMUNITY_REGION)

    suspend fun profile(uid: String, includeReviews: Boolean = true): FanProfileResult {
        val response = read(mapOf("action" to if (includeReviews) "profile" else "settings", "uid" to uid))
        val profile = (response["profile"] as? Map<*, *>)?.let { data ->
            FanProfile(uid, data.text("username"),
                Favorites(data["driver1"] as? String, data["driver2"] as? String, data["team"] as? String).normalized(),
                data.objects("races").map(::parseFanRace), (data["stats"] as? Map<*, *>)?.let {
                    PublicFanStats(it.number("viewings").toInt(), it.number("races").toInt(), it["viewingsCapped"] == true)
                }, data["showStats"] == true, (data["revision"] as? Number)?.toInt() ?: 0)
        }
        return FanProfileResult(profile, page(response))
    }

    suspend fun recent(cursor: List<String>? = null): FanReviewPage =
        page(read(if (cursor == null) mapOf("action" to "recent") else mapOf("action" to "recent", "cursor" to cursor)))

    suspend fun reviews(uid: String, cursor: List<String>): FanReviewPage =
        page(read(mapOf("action" to "reviews", "uid" to uid, "cursor" to cursor)))

    suspend fun save(favorites: Favorites, races: List<String>, stats: Boolean, revision: Int) {
        functions.getHttpsCallable("saveFanProfile").call(mapOf(
            "driver1" to favorites.driver1, "driver2" to favorites.driver2, "team" to favorites.team,
            "raceIds" to races, "showStats" to stats, "revision" to revision
        )).await()
    }

    private suspend fun read(fields: Map<String, Any>) =
        functions.getHttpsCallable("readFanCommunity").call(fields).await().getData() as Map<*, *>

    private fun page(data: Map<*, *>) = FanReviewPage(
        parseFanReviews(data), data.fanCursor("cursor", size = 3)
    )
}

internal fun parseFanReviews(data: Map<*, *>) = data.objects("reviews").map { row ->
    FanReview(row.text("reviewId"), row.text("authorUid"), row.text("username"), parseFanRace(row),
        row.text("text"), row.number("rating").toInt(), row.number("createdAt").toLong())
}

internal fun parseFanRace(data: Map<*, *>) = FanRace(
    data.text("raceId"), data.text("raceName"), data.text("circuitName"),
    data.number("season").toInt(), data.number("round").toInt(), data.text("date")
)

internal fun Map<*, *>.text(key: String) = this[key] as String
internal fun Map<*, *>.number(key: String) = this[key] as Number
internal fun Map<*, *>.objects(key: String) = (this[key] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()

internal fun Map<*, *>.fanCursor(key: String, size: Int): List<String>? {
    val cursor = this[key] as? List<*> ?: return null
    return cursor.filterIsInstance<String>().takeIf { cursor.size == size && it.size == size }
}
