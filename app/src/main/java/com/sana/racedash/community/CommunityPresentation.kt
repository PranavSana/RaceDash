package com.sana.racedash.community

/** Pure presentation helpers: wording and author context derived only from data the Community screens already hold. */

internal fun communityCount(value: Long, label: String) = "$value $label${if (value == 1L) "" else "s"}"

internal fun replyCountLabel(count: Long) = if (count == 1L) "1 reply" else "$count replies"

/**
 * Small text tags next to an author: "You" for the viewer's own contribution and "Review author" for the root review's
 * author inside their own thread. Only UIDs are compared; nothing is invented and nothing is shown for removed content.
 */
internal fun authorTags(authorUid: String, viewerUid: String?, reviewAuthorUid: String?): List<String> = buildList {
    if (authorUid.isBlank()) return@buildList
    if (viewerUid != null && authorUid == viewerUid) add("You")
    if (!reviewAuthorUid.isNullOrBlank() && authorUid == reviewAuthorUid) add("Review author")
}

/** What the discussion area should say when the (newest-first) review feed has nothing to show. */
internal enum class DiscussionEmpty { NO_RATINGS, NO_WRITTEN_REVIEWS, NOTHING_TO_SHOW }

internal fun discussionEmpty(race: CommunityRace) = when {
    race.ratingCount == 0L -> DiscussionEmpty.NO_RATINGS
    race.reviewCount == 0L -> DiscussionEmpty.NO_WRITTEN_REVIEWS
    else -> DiscussionEmpty.NOTHING_TO_SHOW
}

/** Ranking rows: "128 ratings · 42 reviews · 316 comments". */
internal fun rankingActivity(race: CommunityRace) =
    "${communityCount(race.ratingCount, "rating")} · ${communityCount(race.reviewCount, "review")} · ${communityCount(race.commentCount, "comment")}"

internal fun rankingMeta(race: CommunityRace) = listOf("${race.season}", "Round ${race.round}", race.circuit).filter { it.isNotBlank() }.joinToString(" · ")

/** Says in words what the selected period and sort are doing, since the backend order is the ranking. */
internal fun rankingCaption(period: RatingPeriod, sort: RatingSort) = "${period.label} · " + when (sort) {
    RatingSort.HIGHEST -> "Highest average rating first"
    RatingSort.LOWEST -> "Lowest average rating first"
    RatingSort.MOST_RATED -> "Most ratings first"
    RatingSort.MOST_REVIEWED -> "Most written reviews first"
    RatingSort.NEWEST -> "Newest race first"
    RatingSort.OLDEST -> "Oldest race first"
}

internal fun rankingDescription(rank: Int, race: CommunityRace) =
    "Rank $rank. ${race.name}, ${rankingMeta(race)}. " +
        (if (race.ratingCount > 0) "Average ${starsLabel(race.average)} out of 5. " else "Not rated yet. ") + rankingActivity(race)
