package com.sana.racedash

import android.content.Context
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object NotificationScheduler {

    private val SESSION_NOTIFICATION_IDS = mapOf(
        "Race" to 0,
        "Qualifying" to 1,
        "Sprint" to 2,
        "Sprint Qualifying" to 3
    )

    fun scheduleForCalendar(context: Context, races: List<Race>, prefs: NotificationPrefs) {
        val workManager = WorkManager.getInstance(context)
        val enabledSessions = buildSet {
            if (prefs.notifyRace) add("Race")
            if (prefs.notifyQualifying) add("Qualifying")
            if (prefs.notifySprint) add("Sprint")
            if (prefs.notifySprintQualifying) add("Sprint Qualifying")
        }

        // Cancel all existing RaceDash notifications first
        workManager.cancelAllWorkByTag("racedash_session")

        val now = LocalDateTime.now()

        races.forEach { race ->
            race.sessions.forEach { session ->
                // Only schedule for notifiable session types
                if (session.name !in enabledSessions) return@forEach

                // Only schedule future sessions (more than 5 mins from now)
                if (session.dateTime.isBefore(now.plusMinutes(5))) return@forEach

                // Notify 1 hour before
                val notifyAt = session.dateTime.minusHours(1)
                if (notifyAt.isBefore(now)) return@forEach

                val delayMs = notifyAt
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli() - System.currentTimeMillis()

                if (delayMs <= 0) return@forEach

                val sessionEmoji = when (session.name) {
                    "Race"              -> "🏁"
                    "Qualifying"        -> "⏱"
                    "Sprint"            -> "⚡"
                    "Sprint Qualifying" -> "⚡"
                    else                -> "🏎"
                }

                val title   = "$sessionEmoji ${race.shortName} — ${session.name}"
                val message = "Starting in 1 hour. Don't miss it!"

                // Unique ID per session: round * 10 + session index
                val notifId = race.round * 10 + (SESSION_NOTIFICATION_IDS[session.name] ?: 0)

                val data = Data.Builder()
                    .putString("title", title)
                    .putString("message", message)
                    .putInt("notifId", notifId)
                    .build()

                val request = OneTimeWorkRequestBuilder<NotificationWorker>()
                    .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(data)
                    .addTag("racedash_session")
                    .build()

                workManager.enqueue(request)
            }
        }
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag("racedash_session")
    }
}
