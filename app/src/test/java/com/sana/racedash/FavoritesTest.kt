package com.sana.racedash

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.sana.racedash.data.ConstructorStanding
import org.junit.Assert.*
import org.junit.Test

class FavoritesTest {
    private fun driver(code: String, pos: Int, team: String, points: Float = 10f, wins: Int = 1) =
        DashboardStanding(pos, points, code, "Last$code", mapConstructorId(team), team, code, wins)
    private val drivers = listOf(driver("NOR", 1, "McLaren", 200f, 4), driver("HAM", 2, "Ferrari", 150.5f, 2), driver("VER", 3, "Red Bull Racing"))
    private val teams = listOf(ConstructorStanding(1, "McLaren", "British", "300", "5"), ConstructorStanding(2, "Ferrari", "Italian", "220", "2"))

    @Test fun skippingFirstDriverKeepsTheSecondSlotSelectedUntilSubmission() {
        val draft = Favorites().with(FavoriteSlot.DRIVER_2, "NOR")
        assertEquals("NOR", draft.driver2)
        assertNull(draft.driver1)
        assertEquals(Favorites(driver1 = "NOR"), draft.normalized())
    }

    @Test fun firstRunPromptsOnlyOnceStandingsExistAndNothingWasChosen() {
        assertTrue(shouldPromptFavorites(prompted = false, Favorites(), standingsReady = true))
        assertFalse("data not loaded yet: never interrupt a blank screen", shouldPromptFavorites(false, Favorites(), standingsReady = false))
    }

    @Test fun skipAndFinishBothStopFuturePrompts() {
        assertFalse(shouldPromptFavorites(prompted = true, Favorites(), true))                        // skipped
        assertFalse(shouldPromptFavorites(prompted = true, Favorites("NOR", null, "ferrari"), true))  // finished
        assertFalse("returning user with favorites but no flag is never interrupted", shouldPromptFavorites(false, Favorites("NOR"), true))
    }

    @Test fun coldStartRestoresStoredFavoritesAndDefaultsAreEmpty() {
        val fresh = userSettingsFrom(mutablePreferencesOf())
        assertEquals(Favorites(), fresh.favorites)
        assertFalse(fresh.favoritesPrompted)
        val stored = userSettingsFrom(mutablePreferencesOf(
            SettingsPreferences.FAV_DRIVER_1 to "NOR", SettingsPreferences.FAV_DRIVER_2 to "HAM",
            SettingsPreferences.FAV_TEAM to "ferrari", SettingsPreferences.FAVORITES_PROMPTED to true))
        assertEquals(Favorites("NOR", "HAM", "ferrari"), stored.favorites)
        assertTrue(stored.favoritesPrompted)
    }

    @Test fun existingSettingsAreUntouchedByFavoriteKeys() {
        val s = userSettingsFrom(mutablePreferencesOf(SettingsPreferences.THEME_MODE to "AMOLED"))
        assertEquals(ThemeMode.AMOLED, s.themeMode)
        assertTrue(s.useLocalTime && s.haptics)
    }

    @Test fun secondDriverCanNeverDuplicateTheFirstAndFirstIsPromotedWhenCleared() {
        assertEquals(Favorites("NOR", null, null), Favorites("NOR", "NOR", null).normalized())
        assertEquals(Favorites("HAM", null, null), Favorites(null, "HAM", null).normalized())
        assertEquals(Favorites(null, null, null), Favorites(" ", "", " ").normalized())
        assertEquals(Favorites("A", "B", "t"), Favorites("A", "B", "t").with(FavoriteSlot.DRIVER_1, "A"))
        assertEquals(Favorites("B", null, "t"), Favorites("A", "B", "t").with(FavoriteSlot.DRIVER_1, null).normalized())
    }

    @Test fun viewsResolveLiveStandingsInSlotOrder() {
        val views = favoriteViews(Favorites("HAM", "NOR", "mclaren"), drivers, teams)
        assertEquals(listOf(FavoriteSlot.DRIVER_1, FavoriteSlot.DRIVER_2, FavoriteSlot.TEAM), views.map { it.slot })
        val ham = views[0]
        assertEquals(2, ham.position); assertEquals("150.5", ham.points); assertEquals("2", ham.wins)
        assertEquals("Ferrari", ham.subtitle)
        assertFalse(ham.stale)
        val team = views[2]
        assertEquals(1, team.position); assertEquals("300", team.points); assertEquals("5", team.wins)
    }

    @Test fun staleIdentitiesAreMarkedNotDropped() {
        val views = favoriteViews(Favorites("ZZZ", null, "lotus"), drivers, teams)
        assertEquals(2, views.size)
        assertTrue(views.all { it.stale })
        assertEquals("ZZZ", views[0].key)
        assertNull(views[0].position)
    }

    @Test fun driverTeamFollowsTheLatestStandingsAfterATransfer() {
        val before = favoriteViews(Favorites("HAM"), drivers, teams).single()
        val moved = drivers.map { if (it.driverCode == "HAM") it.copy(constructorId = mapConstructorId("McLaren"), constructorName = "McLaren") else it }
        val after = favoriteViews(Favorites("HAM"), moved, teams).single()
        assertEquals("Ferrari", before.subtitle)
        assertEquals("McLaren", after.subtitle)
        assertEquals(mapConstructorId("McLaren"), after.teamId)
    }

    @Test fun emptyFavoritesGiveNoViews() = assertTrue(favoriteViews(Favorites(), drivers, teams).isEmpty())
}
