package com.sana.racedash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class UserSettings(
    val spoilerFree: Boolean = false,
    /** true = show session times in the device's zone, false = the track's own clock. */
    val useLocalTime: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** RaceDash-triggered haptics; the Android touch-feedback setting still takes precedence. */
    val haptics: Boolean = true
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

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map(::userSettingsFrom)

    suspend fun setSpoilerFree(value: Boolean) {
        context.settingsDataStore.edit { it[SPOILER_FREE] = value }
    }

    suspend fun setUseLocalTime(value: Boolean) {
        context.settingsDataStore.edit { it[USE_LOCAL_TIME] = value }
    }

    suspend fun setThemeMode(value: ThemeMode) {
        context.settingsDataStore.edit { it[THEME_MODE] = value.name }
    }

    suspend fun setHaptics(value: Boolean) {
        context.settingsDataStore.edit { it[HAPTICS] = value }
    }

    internal companion object {
        val SPOILER_FREE = booleanPreferencesKey("spoiler_free")
        val USE_LOCAL_TIME = booleanPreferencesKey("use_local_time")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HAPTICS = booleanPreferencesKey("haptics")
    }
}

/** Missing keys fall back to defaults, so existing installs get Haptics ON without a migration. */
internal fun userSettingsFrom(p: Preferences) = UserSettings(
    spoilerFree = p[SettingsPreferences.SPOILER_FREE] ?: false,
    useLocalTime = p[SettingsPreferences.USE_LOCAL_TIME] ?: true,
    themeMode = ThemeMode.fromStored(p[SettingsPreferences.THEME_MODE]),
    haptics = p[SettingsPreferences.HAPTICS] ?: true
)
