package com.sana.racedash

import com.sana.racedash.data.parseSeasonPreview
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

class OffseasonTest {
    @Test fun switchesAtLocalMidnightWithOldPointer() {
        val boundary = LocalDate.of(2026, 12, 20).atStartOfDay()
        assertFalse(upcomingByDefault(2026, boundary.minusNanos(1).toLocalDate()))
        assertTrue(upcomingByDefault(2026, boundary.toLocalDate()))
        assertTrue(upcomingByDefault(2026, LocalDate.of(2027, 2, 1)))
        assertFalse(upcomingByDefault(2027, LocalDate.of(2027, 2, 1)))
    }

    @Test fun previewUsesPublishedSessionTimesAndKeepsTestingOutOfRoundNumbers() {
        val data = parseSeasonPreview(JSONObject(File("src/main/assets/season_preview.json").readText()))
        assertEquals(2027, data.year)
        assertEquals(24, data.rounds.size)
        assertEquals(4, data.tests.single().sessions.size)
        assertTrue(data.rounds.all { it.race != null && it.race!!.start > it.start })
        assertTrue(data.events.zipWithNext().all { (a, b) -> a.start < b.start })
        mapOf("Max VERSTAPPEN" to "Max Verstappen", "Nyck DE VRIES" to "Nyck de Vries", "Pato O'WARD" to "Pato O'Ward",
            "Jean-Éric VERGNE" to "Jean-Éric Vergne", "Max Verstappen" to "Max Verstappen", "NOR" to "NOR")
            .forEach { (raw, shown) -> assertEquals(shown, com.sana.racedash.data.driverDisplayName(raw)) }
    }
}
