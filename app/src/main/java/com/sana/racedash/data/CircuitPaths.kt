package com.sana.racedash.data

import androidx.compose.ui.geometry.Offset
import org.json.JSONObject

internal object CircuitPaths {
    private var cached: Map<String, List<Offset>>? = null
    @Synchronized fun load(context: android.content.Context): Map<String, List<Offset>> {
        cached?.let { return it }
        val json = context.assets.open("circuit_paths.json").bufferedReader().use { JSONObject(it.readText()) }
        return json.keys().asSequence().associateWith { key ->
            val a = json.getJSONArray(key)
            (0 until a.length()).map { i -> val p = a.getJSONArray(i); Offset(p.getDouble(0).toFloat(), p.getDouble(1).toFloat()) }
        }.also { cached = it }
    }
}
