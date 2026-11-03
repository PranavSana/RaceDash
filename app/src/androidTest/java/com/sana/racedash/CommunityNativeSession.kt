package com.sana.racedash

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.test.core.app.ActivityScenario
import java.io.File

/** A separate process keeps real keyboard/frame-clock QA independent of Compose's test hooks. */
internal object CommunityNativeSession {
    fun run(runner: CommunityTestRunner, options: Bundle) {
        val targetContext = runner.targetContext
        val result = Bundle()
        var composerResult = ""
        try {
            if (options.getString("offline") == "true") com.google.android.gms.tasks.Tasks.await(com.google.firebase.firestore.FirebaseFirestore.getInstance().disableNetwork())
            options.getString("theme")?.let { value ->
                kotlinx.coroutines.runBlocking { SettingsPreferences(targetContext).setThemeMode(ThemeMode.fromStored(value)) }
            }
            val intent = android.content.Intent(targetContext, MainActivity::class.java)
            options.getString("route")?.let { intent.action = android.content.Intent.ACTION_VIEW; intent.data = android.net.Uri.parse(it) }
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                SystemClock.sleep(1500)
                scenario.onActivity { activity ->
                    check(!activity.isFinishing && !activity.isDestroyed)
                    val composer = options.getString("composer")
                    if (composer != null) {
                        check(options.getString("manual") == "true" && composer in listOf("review", "comment"))
                        activity.getSystemService(android.content.ClipboardManager::class.java)
                            .setPrimaryClip(android.content.ClipData.newPlainText("QA input", "a".repeat(500)))
                        activity.setContent {
                            com.sana.racedash.ui.theme.RaceDashTheme(ThemeMode.fromStored(options.getString("theme"))) {
                                if (composer == "review") com.sana.racedash.community.ReviewComposer(null, false, null,
                                    { steps, text -> composerResult = "Review input: $steps halfsteps, ${text.length} UTF-16 units\n" }, {})
                                else com.sana.racedash.community.CommentComposer("native", "", false, false, null,
                                    { text -> composerResult = "Comment input: ${text.length} UTF-16 units\n" }, {})
                            }
                        }
                    }
                }
                if (options.getString("manual") == "true") {
                    val stop = File(targetContext.getExternalFilesDir(null), "finish-manual")
                    stop.delete()
                    val deadline = SystemClock.elapsedRealtime() + 600_000
                    while (!stop.exists() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
                }
                scenario.onActivity { check(!it.isFinishing && !it.isDestroyed) }
            }
            if (options.getString("composer") != null) check(composerResult.isNotBlank()) { "Composer save was not exercised" }
            result.putString("stream", "Native runtime smoke passed\n$composerResult")
            runner.finish(Activity.RESULT_OK, result)
        } catch (error: Throwable) {
            result.putString("stream", error.stackTraceToString())
            runner.finish(Activity.RESULT_CANCELED, result)
        }
    }
}
