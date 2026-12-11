package com.sana.racedash

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class NotificationPrefs(
    val notifyRace: Boolean = true,
    val notifyQualifying: Boolean = true,
    val notifySprint: Boolean = false,
    val notifySprintQualifying: Boolean = false,
    val leadTime: NotificationLeadTime = NotificationLeadTime.ONE_HOUR,
    val permissionRequested: Boolean = false,
    val resultsReady: Boolean = false
)

private val Context.notificationDataStore by preferencesDataStore(name = "notification_preferences")

class NotificationPreferences(private val context: Context) {

    val prefs: Flow<NotificationPrefs> = context.notificationDataStore.data.map { preferences ->
        NotificationPrefs(
            notifyRace = preferences[NOTIFY_RACE] ?: true,
            notifyQualifying = preferences[NOTIFY_QUALIFYING] ?: true,
            notifySprint = preferences[NOTIFY_SPRINT] ?: false,
            notifySprintQualifying = preferences[NOTIFY_SPRINT_QUALIFYING] ?: false,
            leadTime = NotificationLeadTime.fromMinutes(preferences[LEAD_TIME_MINUTES]),
            permissionRequested = preferences[PERMISSION_REQUESTED] ?: false,
            resultsReady = preferences[RESULTS_READY] ?: false
        )
    }

    suspend fun setResultsReady(value: Boolean) {
        context.notificationDataStore.edit { it[RESULTS_READY] = value }
        ReminderReplan.request(context)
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

    suspend fun setLeadTime(value: NotificationLeadTime) {
        context.notificationDataStore.edit { it[LEAD_TIME_MINUTES] = value.minutes }
    }

    suspend fun markPermissionRequested() {
        context.notificationDataStore.edit { it[PERMISSION_REQUESTED] = true }
    }

    companion object {
        val RESULTS_READY = booleanPreferencesKey("notify_results_ready")
        val LEAD_TIME_MINUTES = intPreferencesKey("lead_time_minutes")
        val PERMISSION_REQUESTED = booleanPreferencesKey("permission_requested")
        val NOTIFY_RACE = booleanPreferencesKey("notify_race")
        val NOTIFY_QUALIFYING = booleanPreferencesKey("notify_qualifying")
        val NOTIFY_SPRINT = booleanPreferencesKey("notify_sprint")
        val NOTIFY_SPRINT_QUALIFYING = booleanPreferencesKey("notify_sprint_qualifying")
    }
}
