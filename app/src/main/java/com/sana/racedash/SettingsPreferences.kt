package com.sana.racedash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class UserSettings(
    val spoilerFree: Boolean = false,
    /** true = show session times in the device's zone, false = the track's own clock. */
    val useLocalTime: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
)

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

private val Context.settingsDataStore by preferencesDataStore(name = "user_settings")

/** Persists the Settings-screen toggles so they survive process death and app restarts. */
class SettingsPreferences(private val context: Context) {

    val settings: Flow<UserSettings> = context.settingsDataStore.data.map { p ->
        UserSettings(
            spoilerFree = p[SPOILER_FREE] ?: false,
            useLocalTime = p[USE_LOCAL_TIME] ?: true,
            themeMode = runCatching { ThemeMode.valueOf(p[THEME_MODE] ?: "") }.getOrDefault(ThemeMode.SYSTEM)
        )
    }

    suspend fun setSpoilerFree(value: Boolean) {
        context.settingsDataStore.edit { it[SPOILER_FREE] = value }
    }

    suspend fun setUseLocalTime(value: Boolean) {
        context.settingsDataStore.edit { it[USE_LOCAL_TIME] = value }
    }

    suspend fun setThemeMode(value: ThemeMode) {
        context.settingsDataStore.edit { it[THEME_MODE] = value.name }
    }

    private companion object {
        val SPOILER_FREE = booleanPreferencesKey("spoiler_free")
        val USE_LOCAL_TIME = booleanPreferencesKey("use_local_time")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }
}
