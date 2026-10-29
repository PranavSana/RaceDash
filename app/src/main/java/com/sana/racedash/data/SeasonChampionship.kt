package com.sana.racedash.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Source-neutral classification; points stay decimal text, and absent wins stay absent. */
data class ChampionshipStanding(
    val id: String, val position: Int, val name: String, val code: String? = null,
    val team: String? = null, val points: String, val wins: Int? = null
)

data class SeasonChampionship(
    val season: Int, val completed: Boolean,
    val drivers: List<ChampionshipStanding>, val constructors: List<ChampionshipStanding>,
    val constructorsContested: Boolean = true, val snapshotRound: Int? = null
) {
    val driverChampion get() = drivers.singleOrNull { it.position == 1 }.takeIf { completed }
    val constructorChampion get() = constructors.singleOrNull { it.position == 1 }.takeIf { completed && constructorsContested }
}

internal fun parseLegacyChampionship(year: Int, data: JSONObject): SeasonChampionship {
    require(year in 1950 until OPENF1_FIRST_SEASON && data.getInt("season") == year) { "Invalid archive standings season" }
    val snapshot = data.getJSONObject("championship")
    require(snapshot.getInt("schemaVersion") == 1) { "Unsupported championship schema" }
    val races = data.getJSONArray("races")
    val last = (0 until races.length()).map { races.getJSONObject(it) }.maxBy { it.getInt("round") }
    require(snapshot.getInt("finalRaceId") == last.getInt("sourceRaceId") && snapshot.getInt("round") == last.getInt("round")) {
        "Championship must use the final race snapshot"
    }
    val contested = snapshot.getBoolean("constructorsContested")
    require(contested == (year >= 1958)) { "Constructors' Championship began in 1958" }
    fun rows(values: JSONArray): List<ChampionshipStanding> = (0 until values.length()).map { i ->
        val row = values.getJSONObject(i)
        fun requiredText(field: String) = requireNotNull(row.optionalStandingText(field)) { "Missing standings $field" }
        fun positiveInt(field: String) = requireNotNull(row.opt(field)?.toString()?.toIntOrNull()?.takeIf { it > 0 }) { "Invalid standings $field" }
        val points = try { BigDecimal(requiredText("points")).stripTrailingZeros().toPlainString() }
            catch (e: NumberFormatException) { throw IllegalArgumentException("Invalid standings points", e) }
        val wins = row.optionalStandingText("wins")?.let { value ->
            requireNotNull(value.toIntOrNull()?.takeIf { it >= 0 }) { "Invalid standings wins" }
        }
        ChampionshipStanding(requiredText("id"), positiveInt("position"), requiredText("name"),
            row.optionalStandingText("code"), row.optionalStandingText("team"), points, wins)
    }.sortedBy { it.position }.also { rows ->
        require(rows.map { it.id }.distinct().size == rows.size) { "Duplicate standings identity" }
    }
    val drivers = rows(snapshot.getJSONArray("drivers"))
    val constructors = rows(snapshot.getJSONArray("constructors"))
    require(drivers.count { it.position == 1 } == 1) { "Missing Drivers' Championship classification" }
    require(if (contested) constructors.count { it.position == 1 } == 1 else constructors.isEmpty()) { "Invalid Constructors' Championship classification" }
    return SeasonChampionship(year, true, drivers, constructors, contested, snapshot.getInt("round"))
}

private fun JSONObject.optionalStandingText(field: String): String? =
    if (isNull(field)) null else optString(field).trim().takeUnless { it.isEmpty() || it == "null" || it == "\\N" }
