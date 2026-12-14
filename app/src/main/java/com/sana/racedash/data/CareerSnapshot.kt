package com.sana.racedash.data

import org.json.JSONObject

/** The bundled archive and the compact RTDB snapshot share the same final-season format. */
internal fun parseCareerSnapshot(
    data: JSONObject,
    year: Int,
    resolver: ProfileIdentityResolver
): ModernCareerSeason {
    require(year >= OPENF1_FIRST_SEASON && data.getInt("year") == year && data.getBoolean("completed"))

    fun rows(key: String): List<JSONObject> {
        val array = data.getJSONArray(key)
        return List(array.length()) { array.getJSONObject(it) }.also { records ->
            require(records.isNotEmpty() &&
                records.map { it.optInt("position") }.sorted() == (1..records.size).toList()) {
                "Incomplete or ambiguous final standings"
            }
        }
    }
    fun JSONObject.record(driver: Boolean): CareerSeason {
        fun number(key: String): Int? = if (isNull(key)) null else
            get(key).toString().toBigDecimal().intValueExact().also { require(it >= 0) }
        val names = optJSONArray(if (driver) "teams" else "drivers")
        val roster = List(names?.length() ?: 0) { i ->
            val name = requireNotNull(names).getString(i)
            if (driver) resolver.constructor(name) else resolver.driver(name)
        }.distinctBy { it.id }
        return CareerSeason(
            year = year,
            position = requireNotNull(number("position")),
            points = get("points").toString().toBigDecimal().stripTrailingZeros().toPlainString(),
            wins = number("wins"),
            podiums = number("podiums"),
            qualifyingFirsts = number("qualifyingFirsts"),
            entries = number("entries"),
            teams = if (driver) roster else emptyList(),
            drivers = if (driver) emptyList() else roster,
            source = "bff"
        )
    }
    val drivers = rows("drivers").associate { row ->
        val identity = resolver.driver(row.getString("name"))
        val code = if (row.isNull("code")) null else row.getString("code").takeIf { it.isNotBlank() }
        identity.copy(code = code ?: identity.code) to row.record(true)
    }
    val teams = rows("constructors").associate { row ->
        resolver.constructor(row.getString("name")) to row.record(false)
    }
    val driverIds = drivers.keys.associateBy { it.id }
    val teamIds = teams.keys.associateBy { it.id }
    require(driverIds.size == data.getJSONArray("drivers").length() &&
        teamIds.size == data.getJSONArray("constructors").length()) { "Ambiguous career identity" }
    return ModernCareerSeason(year, drivers.mapKeys { it.key.id }, teams.mapKeys { it.key.id }, driverIds, teamIds)
}

/** Never trade known entrants or their previously published metrics for a partial refresh. */
internal fun ModernCareerSeason.preserves(previous: ModernCareerSeason): Boolean {
    fun retained(old: Map<String, CareerSeason>, fresh: Map<String, CareerSeason>) = old.all { (id, before) ->
        val after = fresh[id] ?: return@all false
        (before.wins == null || after.wins != null) && (before.podiums == null || after.podiums != null) &&
            (before.entries == null || (after.entries ?: -1) >= before.entries) &&
            (before.qualifyingFirsts == null || after.qualifyingFirsts != null)
    }
    return retained(previous.drivers, drivers) && retained(previous.constructors, constructors)
}
