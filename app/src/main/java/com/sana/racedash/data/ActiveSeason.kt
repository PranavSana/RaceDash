package com.sana.racedash.data

internal fun resolveActiveSeason(published: Any?, cached: Int?): Int {
    fun year(value: Any?): Int? = (value as? Number)?.let {
        it.toInt().takeIf { year ->
            year in FirebaseRepository.FALLBACK_SEASON..9999 && year.toDouble() == it.toDouble()
        }
    }
    val pointer = when (published) {
        is Map<*, *> -> if ((published["schemaVersion"] as? Number)?.toDouble() == 1.0) year(published["year"]) else null
        else -> year(published)
    }
    return pointer ?: year(cached) ?: FirebaseRepository.FALLBACK_SEASON
}
