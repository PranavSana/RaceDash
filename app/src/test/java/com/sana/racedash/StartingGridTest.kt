package com.sana.racedash

import com.sana.racedash.data.RaceResult
import org.junit.Assert.*
import org.junit.Test

class StartingGridTest {
    private fun r(code: String, pos: Int, grid: Int, status: String = "Finished", team: String = "Team") =
        RaceResult(pos, code, "Driver $code", team, "", "0", grid, status)

    @Test fun rowsAreSortedByPublishedGridSlotNotFinishingOrder() {
        val grid = buildStartingGrid(listOf(r("AAA", 1, 3), r("BBB", 2, 1), r("CCC", 3, 2)))
        assertEquals(listOf("BBB", "CCC", "AAA"), grid.rows.map { it.driverCode })
        assertEquals(listOf(1, 2, 3), grid.rows.map { it.slot })
        assertTrue(grid.duplicateSlots.isEmpty())
    }

    @Test fun missingSlotIsNullAndSortsAfterEveryPublishedSlot() {
        val grid = buildStartingGrid(listOf(r("AAA", 1, 0), r("BBB", 2, 5), r("CCC", 3, -1)))
        assertEquals(listOf("BBB", "AAA", "CCC"), grid.rows.map { it.driverCode })
        assertEquals(listOf(5, null, null), grid.rows.map { it.slot })
        assertEquals(1, grid.published)
    }

    @Test fun unslottedRowsKeepFinishingOrderAndUnknownFinishGoesLast() {
        val grid = buildStartingGrid(listOf(r("AAA", 0, 0, "DNS"), r("BBB", 7, 0), r("CCC", 4, 0)))
        assertEquals(listOf("CCC", "BBB", "AAA"), grid.rows.map { it.driverCode })
    }

    @Test fun duplicateSlotsAreFlaggedAndTieBrokenByFinishPosition() {
        val grid = buildStartingGrid(listOf(r("AAA", 5, 2), r("BBB", 1, 2), r("CCC", 2, 1)))
        assertEquals(setOf(2), grid.duplicateSlots)
        assertEquals(listOf("CCC", "BBB", "AAA"), grid.rows.map { it.driverCode })
    }

    @Test fun incompleteRowsWithoutAnyIdentityAreDropped() {
        val blank = RaceResult(3, "", "", "", "", "0", 3, "Finished")
        val grid = buildStartingGrid(listOf(r("AAA", 1, 1), blank))
        assertEquals(1, grid.rows.size)
    }

    @Test fun movementOnlyForClassifiedFinishersWithASlot() {
        val grid = buildStartingGrid(listOf(r("AAA", 1, 4), r("BBB", 9, 2, "DNF"), r("CCC", 3, 0)))
        val byCode = grid.rows.associateBy { it.driverCode }
        assertEquals(3, byCode.getValue("AAA").placesGained)
        assertNull(byCode.getValue("BBB").placesGained)
        assertNull(byCode.getValue("CCC").placesGained)
    }

    @Test fun emptyInputIsEmptyGrid() {
        val grid = buildStartingGrid(emptyList())
        assertTrue(grid.rows.isEmpty())
        assertEquals(0, grid.published)
    }
}
