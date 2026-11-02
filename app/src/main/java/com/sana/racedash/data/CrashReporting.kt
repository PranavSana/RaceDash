package com.sana.racedash.data

import com.google.firebase.crashlytics.FirebaseCrashlytics

object CrashReporting {
    fun logBreadcrumb(message: String) {
        FirebaseCrashlytics.getInstance().log(message)
    }
}
