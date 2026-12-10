package com.sana.racedash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FanReadPagesTest {
    @Test fun followingKeepsFansAndOnlyAdvancesStreamsThatWereRequested() {
        val listCursor = listOf("2026-12-08T00:00:00+00:00", "list-id")
        val reviewCursor = listOf("2026-12-08T00:00:00+00:00", "2022-01-gp", "review-id")
        val fan = FollowedFan("fan-id", "TracksideFan", muted = false)
        val first = FanActivity(emptyList(), emptyList(), listOf(fan), listCursor, reviewCursor)

        val page = parseFanActivity(mapOf("lists" to emptyList<Any>()))
        val combined = first.append(page, requestedLists = true, requestedReviews = false)

        assertEquals(listOf(fan), combined.following)
        assertNull(combined.listCursor)
        assertEquals(reviewCursor, combined.reviewCursor)
    }

    @Test fun anEmptyPageKeepsItsContinuationAndMalformedCursorsAreIgnored() {
        val cursor = listOf("2026-12-08T00:00:00+00:00", "long-list")
        val page = parseFanActivity(mapOf("lists" to emptyList<Any>(), "listCursor" to cursor,
            "reviewCursor" to listOf("timestamp", 1, "race", "review")))

        assertEquals(cursor, page.listCursor)
        assertNull(page.reviewCursor)
    }
}
