package com.sana.racedash

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.database.FirebaseDatabase
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.widget.WidgetRefresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class RaceDashApplication : Application() {
    private val dataScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val raceData by lazy {
        val database = FirebaseDatabase.getInstance()
        if (FirebaseApp.getInstance().options.projectId != "demo-racedash-community") {
            database.setPersistenceEnabled(true)
        }
        FirebaseRepository(database, SettingsPreferences(this), dataScope) {
            WidgetRefresh.request(this)
            ReminderReplan.request(this)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = FirebaseApp.getInstance()
        if (app.options.projectId != "demo-racedash-community") {
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(appCheckProviderFactory())
        }
    }
}
