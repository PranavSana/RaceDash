package com.sana.racedash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class UserSettings(
    /** true = show session times in the device's zone, false = the track's own clock. */
    val useLocalTime: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** RaceDash-triggered haptics; the Android touch-feedback setting still takes precedence. */
    val haptics: Boolean = true,
    val favorites: Favorites = Favorites(),
    val offerSpoilerHold: Boolean = true,
    val spoilerHoldRaceId: String? = null,
    val heldUntil: Long = 0
)

/** SYSTEM resolves to LIGHT or GREY only; AMOLED is always an explicit choice. */
enum class ThemeMode(val label: String) {
    SYSTEM("System"), LIGHT("Light"), GREY("Grey"), AMOLED("AMOLED");

    fun resolve(systemDark: Boolean): ThemeMode = when (this) {
        SYSTEM -> if (systemDark) GREY else LIGHT
        else -> this
    }

    companion object {
        /** Parses a stored value; the legacy "DARK" (the charcoal theme) becomes GREY. */
        fun fromStored(raw: String?): ThemeMode = when (raw) {
            "DARK" -> GREY
            else -> entries.firstOrNull { it.name == raw } ?: SYSTEM
        }
    }
}

private val Context.settingsDataStore by preferencesDataStore(name = "user_settings")

/** Persists the Settings-screen toggles so they survive process death and app restarts. */
class SettingsPreferences(private val context: Context) {

    val cachedSeason: Flow<Int?> = context.settingsDataStore.data.map { it[ACTIVE_SEASON] }

    suspend fun cacheSeason(year: Int) {
        context.settingsDataStore.edit { it[ACTIVE_SEASON] = year }
    }

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map(::userSettingsFrom)

    suspend fun setOfferSpoilerHold(enabled: Boolean) {
        context.settingsDataStore.edit { it[OFFER_SPOILER_HOLD] = enabled }
    }

    suspend fun holdResults(raceId: String, until: Long) {
        context.settingsDataStore.edit {
            it[SPOILER_HOLD_RACE] = raceId
            it[SPOILER_HOLD_UNTIL] = until
        }
        com.sana.racedash.widget.WidgetRefresh.updateAll(context)
    }

    suspend fun revealResults(raceId: String) {
        context.settingsDataStore.edit {
            if (it[SPOILER_HOLD_RACE] == raceId) {
                it.remove(SPOILER_HOLD_RACE)
                it.remove(SPOILER_HOLD_UNTIL)
            }
        }
        com.sana.racedash.widget.WidgetRefresh.updateAll(context)
    }

    suspend fun setUseLocalTime(value: Boolean) {
        context.settingsDataStore.edit { it[USE_LOCAL_TIME] = value }
    }

    suspend fun setThemeMode(value: ThemeMode) {
        context.settingsDataStore.edit { it[THEME_MODE] = value.name }
        com.sana.racedash.widget.WidgetRefresh.updateAll(context)
    }

    suspend fun setHaptics(value: Boolean) {
        context.settingsDataStore.edit { it[HAPTICS] = value }
    }

    /** Finish and later edits: stores the normalised favourites and marks the first-run prompt as done. */
    suspend fun setFavorites(value: Favorites) {
        val clean = value.normalized()
        context.settingsDataStore.edit {
            fun put(key: Preferences.Key<String>, v: String?) { if (v == null) it.remove(key) else it[key] = v }
            put(FAV_DRIVER_1, clean.driver1); put(FAV_DRIVER_2, clean.driver2); put(FAV_TEAM, clean.team)
            it[FAVORITES_PROMPTED] = true
        }
    }

    /** Skip: remember that the user was asked; existing favourites (if any) are kept. */
    internal companion object {
        val OFFER_SPOILER_HOLD = booleanPreferencesKey("offer_spoiler_hold")
        val SPOILER_HOLD_RACE = stringPreferencesKey("spoiler_hold_race")
        val SPOILER_HOLD_UNTIL = longPreferencesKey("spoiler_hold_until")
        val ACTIVE_SEASON = intPreferencesKey("active_season")
        val USE_LOCAL_TIME = booleanPreferencesKey("use_local_time")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTICS = booleanPreferencesKey("haptics")
        val FAV_DRIVER_1 = stringPreferencesKey("fav_driver_1")
        val FAV_DRIVER_2 = stringPreferencesKey("fav_driver_2")
        val FAV_TEAM = stringPreferencesKey("fav_team")
        val FAVORITES_PROMPTED = booleanPreferencesKey("favorites_prompted")
    }
}

/** Missing keys fall back to defaults, so existing installs get Haptics ON without a migration. */
internal fun userSettingsFrom(p: Preferences) = UserSettings(
    useLocalTime = p[SettingsPreferences.USE_LOCAL_TIME] ?: true,
    themeMode = ThemeMode.fromStored(p[SettingsPreferences.THEME_MODE]),
    haptics = p[SettingsPreferences.HAPTICS] ?: true,
    favorites = Favorites(p[SettingsPreferences.FAV_DRIVER_1], p[SettingsPreferences.FAV_DRIVER_2], p[SettingsPreferences.FAV_TEAM]).normalized(),
    offerSpoilerHold = p[SettingsPreferences.OFFER_SPOILER_HOLD] ?: true,
    spoilerHoldRaceId = p[SettingsPreferences.SPOILER_HOLD_RACE],
    heldUntil = p[SettingsPreferences.SPOILER_HOLD_UNTIL] ?: 0
)

internal fun UserSettings.heldRace(nowMillis: Long = System.currentTimeMillis()): String? =
    spoilerHoldRaceId?.takeIf { nowMillis < heldUntil }
