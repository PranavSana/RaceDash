package com.sana.racedash.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class LapDuelTest {
    private val start = OffsetDateTime.parse("2026-12-05T14:00:00Z")
    /** Constant speed per sector, so the car's place on track is known exactly. */
    private fun lap(code: String, s1: Double, s2: Double, s3: Double): Pair<DuelEntry, List<DuelSample>> {
        val total = s1 + s2 + s3
        return DuelEntry(1, code, code, "", 5, total, listOf(s1, s2, s3), start) to (0..400).map { i ->
            val t = total * i / 400
            DuelSample(t, 3.6 * when { t < s1 -> 1500 / s1; t < s1 + s2 -> 2000 / s2; else -> 1500 / s3 }, if (t < s1) 100.0 else 50.0, 0.0, 8)
        }
    }

    @Test fun deltaMatchesTheSectorTimesAtEveryLine() {
        val (a, sa) = lap("AAA", 20.0, 40.0, 25.0); val (b, sb) = lap("BBB", 20.5, 39.0, 26.0)
        val (ta, tb, metres) = duelTraces(a, sa, b, sb)
        val duel = LapDuel(ta, tb, metres, null)
        assertEquals(5000.0, metres, 25.0)
        assertEquals(0.0, duel.delta.first(), 1e-9)
        assertEquals(.5, duel.delta.last(), 1e-6)
        assertEquals(.5, duel.delta[75], .06)   // 1500 m of 5000
        assertEquals(-.5, duel.delta[175], .06) // 3500 m
        assertEquals(duel.delta.last(), duel.segments.sum(), 1e-9)
        assertTrue(duel.segments.first() > 0 && duel.segments[12] < 0)
        assertEquals(23, ta.fullThrottle)
    }

    @Test fun missingCarDataIsReportedNotInvented() {
        val (a, sa) = lap("AAA", 20.0, 40.0, 25.0)
        val error = runCatching { duelTraces(a, sa.take(10), a, sa) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException && "AAA" in error.message.orEmpty())
    }
}
