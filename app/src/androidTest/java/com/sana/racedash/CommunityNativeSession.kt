package com.sana.racedash

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import java.io.File

/** A separate process keeps real keyboard/frame-clock QA independent of Compose's test hooks. */
internal object CommunityNativeSession {
    fun run(runner: CommunityTestRunner, options: Bundle) {
        val targetContext = runner.targetContext
        val result = Bundle()
        try {
            if (options.getString("offline") == "true") com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().disableNetwork())
            options.getString("theme")?.let { value ->
                kotlinx.coroutines.runBlocking { SettingsPreferences(targetContext).setThemeMode(ThemeMode.fromStored(value)) }
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                SystemClock.sleep(1500)
                scenario.onActivity { check(!it.isFinishing && !it.isDestroyed) }
                if (options.getString("manual") == "true") {
                    val stop = File(targetContext.getExternalFilesDir(null), "finish-manual")
                    stop.delete()
                    val deadline = SystemClock.elapsedRealtime() + 600_000
                    while (!stop.exists() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
                }
                scenario.onActivity { check(!it.isFinishing && !it.isDestroyed) }
            }
            result.putString("stream", "Native runtime smoke passed\n")
            runner.finish(Activity.RESULT_OK, result)
        } catch (error: Throwable) {
            result.putString("stream", error.stackTraceToString())
            runner.finish(Activity.RESULT_CANCELED, result)
        }
    }
}
