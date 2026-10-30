package com.sana.racedash

import com.sana.racedash.community.*
import com.sana.racedash.data.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CommunityPresentationHelpersTest {
    private fun race(ratings: Long, reviews: Long, comments: Long = 0, average: Double = 4.5) =
        CommunityRace(CatalogRace(RaceIdentity(2026, 17), "Singapore Grand Prix", LocalDate.of(2026, 10, 11),
            CatalogCircuit("marina_bay", "Marina Bay", "Singapore", "Singapore"), RaceCatalogSource.BFF, true), 0, average, ratings, reviews, comments)

    @Test fun authorTagsUseOnlyUidsAndNeverTagRemovedContent() {
        assertEquals(listOf("You"), authorTags("me", "me", null))                                  // the viewer's own review root
        assertEquals(listOf("Review author"), authorTags("op", "me", "op"))                        // a reply by the review's author
        assertEquals(listOf("You", "Review author"), authorTags("me", "me", "me"))                 // my reply inside my own review
        assertEquals(emptyList<String>(), authorTags("other", "me", "op"))                         // everyone else: just @username
        assertEquals(emptyList<String>(), authorTags("", "me", ""))                                // deleted/anonymised content: no tags, no false match on blanks
        assertEquals(listOf("Review author"), authorTags("op", null, "op"))                        // signed-out viewers are never "You"
    }

    @Test fun emptyDiscussionSaysWhetherNobodyRatedOrNobodyWrote() {
        assertEquals(DiscussionEmpty.NO_RATINGS, discussionEmpty(race(0, 0)))
        assertEquals(DiscussionEmpty.NO_WRITTEN_REVIEWS, discussionEmpty(race(12, 0, 3)))
        assertEquals(DiscussionEmpty.NOTHING_TO_SHOW, discussionEmpty(race(12, 4)))               // reviews exist but none are in the feed right now
    }

    @Test fun countsAreSingularOrPluralAndRankingRowsStayHonest() {
        assertEquals("1 rating", communityCount(1, "rating")); assertEquals("0 ratings", communityCount(0, "rating"))
        assertEquals("1 reply", replyCountLabel(1)); assertEquals("316 replies", replyCountLabel(316))
        assertEquals("128 ratings · 1 review · 0 comments", rankingActivity(race(128, 1, 0)))
        assertEquals("2026 · Round 17 · Marina Bay", rankingMeta(race(1, 0)))
        val unrated = rankingDescription(3, race(0, 0, average = 0.0))
        assertEquals("Rank 3. Singapore Grand Prix, 2026 · Round 17 · Marina Bay. Not rated yet. 0 ratings · 0 reviews · 0 comments", unrated)
    }

    @Test fun rankingCaptionNamesPeriodAndTheServersSortOrder() {
        assertEquals("All time · Highest average rating first", rankingCaption(RatingPeriod(), RatingSort.HIGHEST))
        assertEquals("2024 · Most written reviews first", rankingCaption(RatingPeriod(season = 2024), RatingSort.MOST_REVIEWED))
        assertEquals("1990s · Oldest race first", rankingCaption(RatingPeriod(decade = 1990), RatingSort.OLDEST))
        RatingSort.entries.forEach { assertEquals(true, rankingCaption(RatingPeriod(), it).endsWith("first")) } // every sort has wording
    }
}
