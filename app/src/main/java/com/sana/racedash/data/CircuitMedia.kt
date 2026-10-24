package com.sana.racedash.data

import android.content.Context
import org.json.JSONObject

/** A season-specific source, independent of the branded hero renderer. */
data class CircuitMedia(val imageUrl: String?, val sourcePage: String? = null)

enum class CircuitMediaState { IMAGE, OUTLINE }

fun circuitMediaState(url: String?, failed: Boolean = false): CircuitMediaState =
    if (!failed && url?.startsWith("https://") == true) CircuitMediaState.IMAGE else CircuitMediaState.OUTLINE

enum class CircuitMapPhase { LOADING, IMAGE, UNAVAILABLE }

/**
 * Source index still resolving or remote image still loading is LOADING; only a missing/invalid source
 * or an actual load failure is UNAVAILABLE, so error copy never shows while a map is merely on its way.
 */
fun circuitMapPhase(media: CircuitMedia?, imageSucceeded: Boolean = false, imageFailed: Boolean = false): CircuitMapPhase = when {
    media == null -> CircuitMapPhase.LOADING
    circuitMediaState(media.imageUrl, imageFailed) == CircuitMediaState.OUTLINE -> CircuitMapPhase.UNAVAILABLE
    imageSucceeded -> CircuitMapPhase.IMAGE
    else -> CircuitMapPhase.LOADING
}

object CircuitMediaRepository {
    private var cached: Map<String, CircuitMedia>? = null

    @Synchronized
    fun load(context: Context): Map<String, CircuitMedia> {
        cached?.let { return it }
        val json = context.assets.open("circuit_media.json").bufferedReader().use { JSONObject(it.readText()) }
        return json.keys().asSequence().associateWith { key ->
            val entry = json.getJSONObject(key)
            CircuitMedia(entry.optString("imageUrl").takeIf { circuitMediaState(it) == CircuitMediaState.IMAGE },
                entry.optString("imageSourceUrl").takeIf { it.isNotBlank() })
        }.also { cached = it }
    }

    fun resolve(sources: Map<String, CircuitMedia>, year: Int, circuit: String): CircuitMedia =
        sources["$year:$circuit"] ?: CircuitMedia(null)
}
