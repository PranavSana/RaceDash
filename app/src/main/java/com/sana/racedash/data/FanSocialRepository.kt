package com.sana.racedash.data

import com.google.firebase.functions.FirebaseFunctions
import com.sana.racedash.community.COMMUNITY_REGION
import kotlinx.coroutines.tasks.await

internal data class FanList(
    val id: String, val title: String, val raceIds: List<String>, val authorUid: String,
    val username: String, val published: Boolean, val hidden: Boolean, val likes: Int,
    val createdAt: Long, val revision: Int?
)
internal data class FanListDetail(val list: FanList, val description: String, val races: List<FanRace>, val liked: Boolean)
internal data class FanConnection(val following: Boolean, val muted: Boolean)
internal data class FanListShelf(val lists: List<FanList>, val connection: FanConnection, val cursor: List<String>?) {
    fun append(page: FanListShelf) = copy(lists = (lists + page.lists).distinctBy(FanList::id), cursor = page.cursor)
}
internal data class FollowedFan(val uid: String, val username: String, val muted: Boolean)
internal data class FanActivity(
    val lists: List<FanList>, val reviews: List<FanReview>, val following: List<FollowedFan>,
    val listCursor: List<String>?, val reviewCursor: List<String>?
) {
    fun append(page: FanActivity, requestedLists: Boolean, requestedReviews: Boolean) = copy(
        lists = (lists + page.lists).distinctBy(FanList::id),
        reviews = (reviews + page.reviews).distinctBy(FanReview::key),
        listCursor = if (requestedLists) page.listCursor else listCursor,
        reviewCursor = if (requestedReviews) page.reviewCursor else reviewCursor
    )
}

internal class FanSocialRepository {
    private val functions = FirebaseFunctions.getInstance(COMMUNITY_REGION)

    suspend fun lists(uid: String? = null, cursor: List<String>? = null): FanListShelf {
        val fields = buildList {
            uid?.let { add("uid" to it) }
            cursor?.let { add("listCursor" to it) }
        }
        val result = read(if (uid == null) "shelf" else "lists", *fields.toTypedArray())
        return FanListShelf(
            result.objects("lists").map(::parseFanList),
            FanConnection(result["following"] == true, result["muted"] == true),
            result.fanCursor("listCursor", size = 2)
        )
    }

    suspend fun detail(id: String): FanListDetail? =
        (read("list", "listId" to id)["list"] as? Map<*, *>)?.let {
            FanListDetail(parseFanList(it), it.text("description"), it.objects("races").map(::parseFanRace), it["liked"] == true)
        }

    suspend fun activity(listCursor: List<String>? = null, reviewCursor: List<String>? = null): FanActivity {
        val fields = buildList {
            listCursor?.let { add("listCursor" to it) }
            reviewCursor?.let { add("reviewCursor" to it) }
        }
        return parseFanActivity(read("activity", *fields.toTypedArray()))
    }

    suspend fun save(id: String, title: String, description: String, raceIds: List<String>, published: Boolean, revision: Int) {
        write("action" to "saveList", "listId" to id, "title" to title, "description" to description,
            "raceIds" to raceIds, "published" to published, "revision" to revision)
    }

    suspend fun remove(id: String) = write("action" to "deleteList", "listId" to id)
    suspend fun like(id: String, enabled: Boolean) = write("action" to "like", "listId" to id, "enabled" to enabled)
    suspend fun follow(uid: String, enabled: Boolean) = write("action" to "follow", "uid" to uid, "enabled" to enabled)
    suspend fun mute(uid: String, enabled: Boolean) = write("action" to "mute", "uid" to uid, "enabled" to enabled)

    private suspend fun read(action: String, vararg fields: Pair<String, Any>) =
        functions.getHttpsCallable("readFanSocial").call(mapOf("action" to action, *fields)).await().getData() as Map<*, *>

    private suspend fun write(vararg fields: Pair<String, Any>) {
        functions.getHttpsCallable("writeFanSocial").call(mapOf(*fields)).await()
    }
}

internal fun parseFanActivity(data: Map<*, *>) = FanActivity(
    data.objects("lists").map(::parseFanList), parseFanReviews(data),
    data.objects("following").map { FollowedFan(it.text("uid"), it.text("username"), it["muted"] == true) },
    data.fanCursor("listCursor", size = 2), data.fanCursor("reviewCursor", size = 3)
)

private fun parseFanList(data: Map<*, *>) = FanList(
    data.text("id"), data.text("title"), (data["raceIds"] as? List<*>).orEmpty().filterIsInstance<String>(),
    data.text("authorUid"), data.text("username"), data["published"] == true,
    data["hidden"] == true, data.number("likeCount").toInt(), data.number("createdAt").toLong(), (data["revision"] as? Number)?.toInt()
)
