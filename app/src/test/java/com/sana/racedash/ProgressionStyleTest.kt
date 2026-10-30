package com.sana.racedash

import org.junit.Assert.*
import org.junit.Test

class ProgressionStyleTest {
    @Test fun visibleHamiltonMassaAndSchumacherPatreseRemainDistinct() {
        for (ids in listOf(listOf("hamilton", "massa"), listOf("michael_schumacher", "patrese"))) {
            val styles = resolveProgressionStyles(ids)
            assertEquals(ids.size, styles.values.toSet().size)
            ids.forEach { id -> assertEquals(Math.floorMod(id.hashCode(), 5), styles.getValue(id) % 5) }
        }
    }

    @Test fun styleResolutionIsStableAcrossReorderingAndRecreation() {
        val ids = listOf("hamilton", "massa", "raikkonen", "kubica", "alonso")
        val expected = resolveProgressionStyles(ids)
        assertEquals(expected, resolveProgressionStyles(ids.reversed()))
        assertEquals(expected, resolveProgressionStyles(ArrayList(ids)))
        assertEquals(5, expected.values.toSet().size)
    }
}
