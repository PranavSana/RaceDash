package com.sana.racedash

import com.sana.racedash.data.ConstructorStanding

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

/** First-run sheet: only before any choice or Skip, and only once standings exist (never over a blank screen). */
fun shouldPromptFavorites(prompted: Boolean, favorites: Favorites, standingsReady: Boolean): Boolean =
    !prompted && favorites.isEmpty && standingsReady

/** One row of "My Grid". [position]/[points]/[wins] are null only for stale identities. */
data class FavoriteView(
    val slot: FavoriteSlot, val key: String, val title: String, val subtitle: String, val position: Int?, val points: String?,
    val wins: String?, val teamId: String, val driverCode: String?, val stale: Boolean,
    /** What the profile resolver takes: the driver code, or the standings' team name. */
    val profileName: String = ""
)

internal fun favoriteViews(favorites: Favorites, drivers: List<DashboardStanding>, teams: List<ConstructorStanding>): List<FavoriteView> {
    fun driverView(slot: FavoriteSlot, code: String?): FavoriteView? {
        if (code == null) return null
        val row = drivers.firstOrNull { it.driverCode == code }
            ?: return FavoriteView(slot, code, code, "No longer in this season's standings", null, null, null, "", code, true)
        return FavoriteView(slot, code, "${row.firstName} ${row.lastName}".trim(), row.constructorName, row.position,
            standingPointsLabel(formatTeamPoints(row.points)), row.wins.toString(), row.constructorId, code, false, code)
    }
    val teamView = favorites.team?.let { id ->
        teams.firstOrNull { mapConstructorId(it.teamName) == id }?.let { row ->
            FavoriteView(FavoriteSlot.TEAM, id, ConstructorBrand.resolve(row.teamName).displayName, "Constructor", row.position,
                standingPointsLabel(row.points), row.wins.ifBlank { "0" }, id, null, false, row.teamName)
        } ?: FavoriteView(FavoriteSlot.TEAM, id, id, "No longer in this season's standings", null, null, null, id, null, true)
    }
    return listOfNotNull(driverView(FavoriteSlot.DRIVER_1, favorites.driver1), driverView(FavoriteSlot.DRIVER_2, favorites.driver2), teamView)
}
