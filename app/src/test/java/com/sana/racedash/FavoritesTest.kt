package com.sana.racedash

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.*
import org.junit.Test

class FavoritesTest {
    @Test fun coldStartRestoresStoredFavoritesAndDefaultsAreEmpty() {
        val fresh = userSettingsFrom(mutablePreferencesOf())
        assertEquals(Favorites(), fresh.favorites)
        val stored = userSettingsFrom(mutablePreferencesOf(
            SettingsPreferences.FAV_DRIVER_1 to "NOR", SettingsPreferences.FAV_DRIVER_2 to "HAM",
            SettingsPreferences.FAV_TEAM to "ferrari", SettingsPreferences.FAVORITES_PROMPTED to true))
        assertEquals(Favorites("NOR", "HAM", "ferrari"), stored.favorites)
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
        assertEquals(Favorites("B", null, "t"), Favorites("A", "B", "t").with(FavoriteSlot.DRIVER_1, null))
    }

    @Test fun livePickerOffersUniqueTrustedCodeShapesAndUsesBundledGridWhenEmpty() {
        val valid = DashboardStanding(2, 0f, "New", "Reserve", "ferrari", "Ferrari", "NEW")
        val invalid = listOf("", "New", "AB", "LONG").map { valid.copy(driverCode = it) }

        val choices = driverOptions(invalid + listOf(valid, valid.copy(position = 3, firstName = "Duplicate")))
        assertEquals(listOf("NEW"), choices.map { it.key })
        assertEquals("New Reserve", choices.single().title)
        assertEquals(driverOptions(emptyList()), driverOptions(invalid))
    }
}
