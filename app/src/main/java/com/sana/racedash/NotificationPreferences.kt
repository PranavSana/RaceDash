package com.sana.racedash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class NotificationPrefs(
    val notifyRace: Boolean = true,
    val notifyQualifying: Boolean = true,
    val notifySprint: Boolean = false,
    val notifySprintQualifying: Boolean = false
)

private val Context.notificationDataStore by preferencesDataStore(name = "notification_preferences")

class NotificationPreferences(private val context: Context) {

    val prefs: Flow<NotificationPrefs> = context.notificationDataStore.data.map { preferences ->
        NotificationPrefs(
            notifyRace = preferences[NOTIFY_RACE] ?: true,
            notifyQualifying = preferences[NOTIFY_QUALIFYING] ?: true,
            notifySprint = preferences[NOTIFY_SPRINT] ?: false,
            notifySprintQualifying = preferences[NOTIFY_SPRINT_QUALIFYING] ?: false
        )
    }

    suspend fun setNotifyRace(value: Boolean) {
        context.notificationDataStore.edit { it[NOTIFY_RACE] = value }
    }

    suspend fun setNotifyQualifying(value: Boolean) {
        context.notificationDataStore.edit { it[NOTIFY_QUALIFYING] = value }
    }

    suspend fun setNotifySprint(value: Boolean) {
        context.notificationDataStore.edit { it[NOTIFY_SPRINT] = value }
    }

    suspend fun setNotifySprintQualifying(value: Boolean) {
        context.notificationDataStore.edit { it[NOTIFY_SPRINT_QUALIFYING] = value }
    }

    companion object {
        val NOTIFY_RACE = booleanPreferencesKey("notify_race")
        val NOTIFY_QUALIFYING = booleanPreferencesKey("notify_qualifying")
        val NOTIFY_SPRINT = booleanPreferencesKey("notify_sprint")
        val NOTIFY_SPRINT_QUALIFYING = booleanPreferencesKey("notify_sprint_qualifying")
    }
}
