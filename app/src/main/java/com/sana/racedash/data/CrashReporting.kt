package com.sana.racedash.data

import com.google.firebase.crashlytics.FirebaseCrashlytics

object CrashReporting {
    fun logBreadcrumb(message: String) {
        FirebaseCrashlytics.getInstance().log(message)
    }

    fun recordNonFatal(throwable: Throwable, context: String? = null) {
        val crashlytics = FirebaseCrashlytics.getInstance()
        if (context != null) crashlytics.setCustomKey("error_context", context)
        crashlytics.recordException(throwable)
    }
}
