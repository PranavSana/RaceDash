package com.sana.racedash

import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.Build
import androidx.test.runner.AndroidJUnitRunner
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

/** Initialize the demo app before FirebaseInitProvider, so no live Firebase app is replaced or contacted. */
open class CommunityTestRunner : AndroidJUnitRunner() {
    private var options = Bundle()
    override fun onCreate(arguments: Bundle) {
        options = arguments
        super.onCreate(arguments)
    }

    override fun onStart() {
        // Create these clients on the instrumentation thread before any test launches the Activity.
        FirebaseAuth.getInstance().useEmulator("10.0.2.2", 9099)
        FirebaseFirestore.getInstance().useEmulator("10.0.2.2", 8080)
        FirebaseFunctions.getInstance("asia-southeast1").useEmulator("10.0.2.2", 5001)
        val automation = if (options.getString("native") == "true")
            getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES) else uiAutomation
        if (Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(targetContext.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        if (options.getString("native") == "true") CommunityNativeSession.run(this, options)
        else super.onStart()
    }

    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application {
        val app = super.newApplication(cl, CommunityTestApplication::class.java.name, context)
        FirebaseApp.initializeApp(app, FirebaseOptions.Builder()
            .setApplicationId("1:123456789:android:abcdef")
            .setApiKey("AIza" + "a".repeat(35)).setProjectId("demo-racedash-community")
            .setDatabaseUrl("https://racedash99-default-rtdb.asia-southeast1.firebasedatabase.app").build())
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(false)
        // WorkManager can start during provider initialization, so route RTDB to the emulator here.
        FirebaseDatabase.getInstance("https://racedash99-default-rtdb.asia-southeast1.firebasedatabase.app").apply {
            useEmulator("10.0.2.2", 9000)
            setPersistenceEnabled(false)
            getReference("verification").keepSynced(false)
        }
        return app
    }
}

class CommunityTestApplication : Application() {
    // SDK eager components need this before LoadedApk publishes its Application instance.
    override fun getApplicationContext(): Context = this
}
