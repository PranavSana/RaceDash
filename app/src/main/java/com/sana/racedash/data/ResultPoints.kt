package com.sana.racedash.data

fun calculateF1Points(position: Int, isDnf: Boolean, totalDrivers: Int): Int {
    if (isDnf) return 0
    return when (position) {
        1  -> 25
        2  -> 18
        3  -> 15
        4  -> 12
        5  -> 10
        6  -> 8
        7  -> 6
        8  -> 4
        9  -> 2
        10 -> 1
        else -> 0
    }
}

fun calculateSprintPoints(position: Int, isDnf: Boolean): Int {
    if (isDnf) return 0
    return when (position) {
        1  -> 8
        2  -> 7
        3  -> 6
        4  -> 5
        5  -> 4
        6  -> 3
        7  -> 2
        8  -> 1
        else -> 0
    }
}

/**
 * Points for a Grand Prix classification row. Uses the official points reported by
 * OpenF1 when available; otherwise falls back to the standard table. There is no
 * fastest-lap bonus point — the FIA abolished it from 2025 — so the second value
 * is always false (kept so existing call sites keep their shape).
 */
fun computeDisplayPoints(
    result: RaceResult,
    @Suppress("UNUSED_PARAMETER") fastestLapDriverCode: String,
    pointsOverride: Int?
): Pair<Int, Boolean> {
    val points = pointsOverride
        ?: result.officialPoints
        ?: calculateF1Points(
            position = result.position,
            isDnf = !result.isClassifiedFinish,
            totalDrivers = 20
        )
    return Pair(points, false)
}

/** Points for a sprint classification row (official points first, then the sprint table). */
fun computeSprintDisplayPoints(result: RaceResult): Int =
    result.officialPoints ?: calculateSprintPoints(result.position, !result.isClassifiedFinish)
