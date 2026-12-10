package com.sana.racedash

/**
 * Account-free favourites: first driver, second driver and constructor, after the three-stage Box Box picker (BB-001/002:
 * 1st driver → 2nd driver → team, with Skip / Done, stored locally; no sign-in). Identity is deliberately thin:
 * a driver is the 3-letter [DashboardStanding.driverCode], a team is the [mapConstructorId] id — both stable within a season and
 * resolved against the *current* standings every time, so team transfers follow automatically and a driver who is no longer
 * in the season shows as stale instead of silently disappearing.
 */
data class Favorites(val driver1: String? = null, val driver2: String? = null, val team: String? = null) {
    val isEmpty: Boolean get() = driver1 == null && driver2 == null && team == null

    /** Blank → null, the second driver never duplicates the first, and a lone second driver is promoted. */
    fun normalized(): Favorites {
        val a = driver1?.trim()?.takeIf { it.isNotEmpty() }
        val b = driver2?.trim()?.takeIf { it.isNotEmpty() && it != a }
        val t = team?.trim()?.takeIf { it.isNotEmpty() }
        return if (a == null) Favorites(b, null, t) else Favorites(a, b, t)
    }

    fun with(slot: FavoriteSlot, value: String?): Favorites = when (slot) {
        FavoriteSlot.DRIVER_1 -> copy(driver1 = value)
        FavoriteSlot.DRIVER_2 -> copy(driver2 = value)
        FavoriteSlot.TEAM -> copy(team = value)
    }.normalized()
}

enum class FavoriteSlot(val label: String) { DRIVER_1("Favourite driver"), DRIVER_2("Second driver"), TEAM("Favourite team") }
