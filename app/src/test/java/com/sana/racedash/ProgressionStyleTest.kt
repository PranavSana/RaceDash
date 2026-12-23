package com.sana.racedash

import org.junit.Assert.assertEquals
import org.junit.Test

class ProgressionStyleTest {
    @Test fun removingACompetitorNeverRecoloursTheOthers() {
        val start = listOf("ham", "ver", "nor", "lec", "rus")
        val removed = toggleSlot(start, "ver")
        assertEquals(listOf("ham", "", "nor", "lec", "rus"), removed)
        assertEquals(listOf("ham", "pia", "nor", "lec", "rus"), toggleSlot(removed, "pia"))
    }

    @Test fun aFullSelectionRejectsASixthAndAShortOneGrows() {
        val full = listOf("a", "b", "c", "d", "e")
        assertEquals(full, toggleSlot(full, "f"))
        assertEquals(listOf("a", "b"), toggleSlot(listOf("a"), "b"))
    }
}
