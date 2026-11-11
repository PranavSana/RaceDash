package com.sana.racedash

import com.sana.racedash.data.RaceResult

/**
 * One starting-grid row. [slot] is the published official grid position (OpenF1 `starting_grid`, as shipped by the BFF
 * in `RaceResult.grid`); null when no slot was published — which covers pit-lane starts and missing data, because the
 * feed does not distinguish them. Penalties and reasons are NOT part of the verified contract, so they are not modelled.
 */
data class GridRow(
    val slot: Int?, val driverCode: String, val driverName: String, val team: String,
    val finishPosition: Int, val status: String, val placesGained: Int?
)

data class StartingGrid(val rows: List<GridRow>, val duplicateSlots: Set<Int>) {
    val published: Int get() = rows.count { it.slot != null }
}

internal fun buildStartingGrid(results: List<RaceResult>): StartingGrid {
    val rows = results.filter { it.driverCode.isNotBlank() || it.driverName.isNotBlank() }.map { r ->
        val slot = r.grid.takeIf { it > 0 }
        GridRow(slot, r.driverCode, r.driverName, r.team, r.position, r.status,
            if (slot != null && r.isClassifiedFinish && r.position > 0) slot - r.position else null)
    }
    val finish = { row: GridRow -> if (row.finishPosition > 0) row.finishPosition else Int.MAX_VALUE }
    val sorted = rows.sortedWith(compareBy<GridRow> { it.slot ?: Int.MAX_VALUE }.thenBy(finish))
    val duplicates = rows.mapNotNull { it.slot }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    return StartingGrid(sorted, duplicates)
}
