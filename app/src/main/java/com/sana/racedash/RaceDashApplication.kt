package com.sana.racedash

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck

class RaceDashApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val app = FirebaseApp.getInstance()
        if (app.options.projectId != "demo-racedash-community") {
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(appCheckProviderFactory())
        }
    }
}
