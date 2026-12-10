package com.sana.racedash.community

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FanSeasonRecapTest {
    @Test fun recapCountsReplaysAndUsesCompletedGrandPrixDenominator() {
        val day = LocalDate.of(2024, 1, 1)
        val opening = "2022-01-gp"
        val other = "2021-01-gp"
        val snapshot = TrackingSnapshot(listOf(
            Viewing("a", opening, day, ViewingMode.LIVE, "private"),
            Viewing("b", opening, day, ViewingMode.REPLAY, "another note"),
            Viewing("c", other, day, ViewingMode.ATTENDED, "")
        ))
        val result = fanSeasonSummary(snapshot, 2022, listOf(opening, opening, "2022-02-gp"))
        assertEquals(TrackingProgress(1, 2), result.progress)
        assertEquals(2, result.viewings)
        assertEquals(mapOf(ViewingMode.LIVE to 1, ViewingMode.REPLAY to 1), result.modes)
    }
}
