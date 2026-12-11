package com.sana.racedash.data

import android.content.res.AssetManager
import org.json.JSONArray

internal data class CircuitOutlineEra(val from: Int, val to: Int, val outlineKey: String)

internal data class CircuitIdentity(val ref: String, val openf1CircuitKey: Int, val outlineEras: List<CircuitOutlineEra>) {
    fun outline(year: Int): String? = outlineEras.singleOrNull { year in it.from..it.to }?.outlineKey
}

internal class CircuitIdentities(private val entries: List<CircuitIdentity>) {
    fun find(ref: String): CircuitIdentity? = entries.firstOrNull { it.ref == ref }
    fun find(key: Int?): CircuitIdentity? = entries.firstOrNull { it.openf1CircuitKey == key }

    companion object {
        fun load(assets: AssetManager): CircuitIdentities =
            assets.open("circuit_identity.json").bufferedReader().use { parse(it.readText()) }

        fun parse(json: String): CircuitIdentities {
            val rows = JSONArray(json)
            return CircuitIdentities((0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                val eras = row.getJSONArray("outlineEras")
                CircuitIdentity(row.getString("ref"), row.getInt("openf1CircuitKey"), (0 until eras.length()).map { j ->
                    val era = eras.getJSONObject(j)
                    CircuitOutlineEra(era.getInt("from"), era.getInt("to"), era.getString("outlineKey"))
                })
            })
        }
    }
}
