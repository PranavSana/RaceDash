package com.sana.racedash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.sana.racedash.data.CommunityTrackingRepository
import com.sana.racedash.data.RaceIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime

private const val TOPIC = "racedash_results_"
private const val CHANNEL = "racedash_results"
private const val PREFERENCES = "racedash_results_topics"

internal object ResultsReadyTopics {
    private val updates = Mutex()

    suspend fun update(context: Context, races: List<Race>, prefs: NotificationPrefs) {
        if (!context.resources.getBoolean(R.bool.results_ready_enabled) ||
            FirebaseApp.getInstance().options.projectId == "demo-racedash-community") return
        updates.withLock {
            val saved = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val subscribed = saved.getStringSet("topics", emptySet()).orEmpty().toMutableSet()
            val now = LocalDateTime.now()
            val wanted = if (!prefs.resultsReady || !NotificationAvailability.available(context)) emptySet()
            else races.asSequence().filter { it.status != SessionStatus.CANCELLED }
                .flatMap { it.sessions.asSequence() }.filter {
                    it.name == "Race" && it.sessionKey > 0 && !it.dateTime.isBefore(now.minusDays(1))
                }.sortedBy { it.dateTime }.take(3).map { "$TOPIC${it.sessionKey}" }.toSet()
            if (wanted == subscribed) return
            val messaging = FirebaseMessaging.getInstance()
            try {
                withTimeoutOrNull(15_000) {
                    for (old in subscribed - wanted) {
                        messaging.unsubscribeFromTopic(old).await()
                        subscribed.remove(old)
                    }
                    for (new in wanted - subscribed) {
                        messaging.subscribeToTopic(new).await()
                        subscribed.add(new)
                    }
                }
            } finally {
                saved.edit().putStringSet("topics", subscribed).apply()
            }
        }
    }
}

class ResultsReadyMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        if (!resources.getBoolean(R.bool.results_ready_enabled)) return
        val race = message.data["raceId"]?.let(RaceIdentity::parse) ?: return
        val sessionKey = message.data["sessionKey"]?.toIntOrNull()?.takeIf { it > 0 } ?: return
        if (message.from != "/topics/$TOPIC$sessionKey") return
        val name = message.data["raceName"]?.take(90)?.takeIf { it.isNotBlank() } ?: return
        val sentMillis = message.data["publishedAt"]?.toLongOrNull() ?: return
        WorkManager.getInstance(this).enqueueUniqueWork("$TOPIC$sessionKey", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ResultsReadyWorker>().setInputData(workDataOf(
                "raceId" to race.id, "raceName" to name, "sessionKey" to sessionKey, "publishedAt" to sentMillis
            )).build())
    }
}

internal fun allowResultsReady(
    raceId: String, heldRaceId: String?, queued: Boolean?, signedIn: Boolean
): Boolean = heldRaceId != raceId && (!signedIn || queued == false)

class ResultsReadyWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val race = inputData.getString("raceId")?.let(RaceIdentity::parse) ?: return Result.success()
        val name = inputData.getString("raceName") ?: return Result.success()
        val sessionKey = inputData.getInt("sessionKey", 0)
        val age = System.currentTimeMillis() - inputData.getLong("publishedAt", 0)
        if (!context.resources.getBoolean(R.bool.results_ready_enabled) || sessionKey <= 0 ||
            age !in 0..(2 * 60 * 60 * 1000) || !NotificationAvailability.available(context) ||
            !NotificationPreferences(context).prefs.first().resultsReady) return Result.success()
        val saved = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (saved.getInt("last-delivered", 0) >= sessionKey) return Result.success()
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val queued = if (uid == null) false else try {
            withTimeoutOrNull(8_000) { CommunityTrackingRepository().queuedForNotification(uid, race.id) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (uid != FirebaseAuth.getInstance().currentUser?.uid) return Result.success()
        val held = SettingsPreferences(context).settings.first().heldRace()
        if (!allowResultsReady(race.id, held, queued, uid != null)) return Result.success()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Race results ready", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val deepLink = Intent(Intent.ACTION_VIEW, Uri.parse(DeepLink.build(DeepLinkTarget.Race(race))), context, MainActivity::class.java)
        val open = PendingIntent.getActivity(context, sessionKey, deepLink, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_flag)
            .setContentTitle("$name results are in")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(CHANNEL, sessionKey, message)
            saved.edit().putInt("last-delivered", sessionKey).apply()
        } catch (_: SecurityException) {
            // Permission can change while the worker starts.
        }
        return Result.success()
    }
}
