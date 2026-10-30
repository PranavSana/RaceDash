package com.sana.racedash.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Only catalog-completed Race sessions can supply post-race championship snapshots. */
internal suspend fun loadOpenF1Progression(
    season: CatalogSeason,
    category: ProgressionCategory,
    resolver: ProfileIdentityResolver,
    fetch: suspend (String) -> JSONArray
): ChampionshipProgression {
    val year = season.season
    require(year >= OPENF1_FIRST_SEASON && season.races.all { it.season == year }) { "Invalid progression season" }
    require(season.races.map { it.round }.distinct().size == season.races.size) { "Ambiguous progression calendar" }
    val completed = season.races.filter { it.completed }.sortedBy { it.round }
    if (completed.isEmpty()) return ChampionshipProgression(year, category, emptyList(), emptyList(), completed = false)
    val sessions = fetch("sessions?year=$year&session_name=Race").progressionObjects()
        .filter { it.optString("session_name") == "Race" && !it.optBoolean("is_cancelled", false) }
        .filter { !it.has("year") || it.progressionInt("year") == year }
        .groupBy { it.progressionInt("meeting_key") }
    val races = completed.associate { race ->
        val meeting = requireNotNull(race.meetingKey) { "Missing progression meeting" }
        val session = requireNotNull(sessions[meeting]?.singleOrNull()) { "Missing or ambiguous progression Race session" }
        val key = session.progressionInt("session_key")
        require(race.raceSessionKey == null || race.raceSessionKey == key) { "Mismatched progression Race session" }
        key to race
    }
    require(races.size == completed.size && completed.map { it.meetingKey }.distinct().size == completed.size) {
        "Duplicate progression Race session"
    }
    val query = races.keys.joinToString("&") { "session_key=$it" }
    val endpoint = if (category == ProgressionCategory.DRIVERS) "championship_drivers" else "championship_teams"
    val snapshots = fetch("$endpoint?$query").progressionObjects().groupBy { row -> row.progressionSession(races) }
    require(snapshots.keys == races.keys) { "Missing progression round snapshot" }

    val profiles = if (category == ProgressionCategory.DRIVERS) {
        val rows = fetch("drivers?$query").progressionObjects()
        val grouped = rows.groupBy { row -> row.progressionSession(races) }.mapValues { (_, appearances) ->
            val entrants = appearances.map { row -> row.progressionInt("driver_number") to resolver.driver(row.progressionText("full_name")) }
            require(entrants.map { it.first }.distinct().size == entrants.size && entrants.map { it.second.id }.distinct().size == entrants.size) {
                "Ambiguous progression driver profile"
            }
            entrants
        }
        require(grouped.keys == races.keys) { "Missing progression Race profiles" }
        grouped
    } else emptyMap()

    val lastProfiles = mutableMapOf<Int, ProfileIdentity>()
    val identities = mutableMapOf<String, ProfileIdentity>()
    val points = mutableMapOf<String, MutableList<ProgressionPoint>>()
    var finalOrder = emptyList<String>()
    races.forEach { (session, race) ->
        profiles[session]?.forEach { (number, identity) -> lastProfiles[number] = identity }
        val roundIdentities = mutableSetOf<String>()
        val classification = snapshots.getValue(session).map { row ->
            val identity = if (category == ProgressionCategory.DRIVERS) {
                requireNotNull(lastProfiles[row.progressionInt("driver_number")]) { "Progression driver identity unavailable" }
            } else resolver.constructor(row.progressionText("team_name"))
            require(roundIdentities.add(identity.id)) { "Duplicate progression competitor" }
            val position = if (row.isNull("position_current")) null else row.progressionInt("position_current")
            val text = row.get("points_current").toString()
            require(text.toBigDecimalOrNull() != null) { "Invalid progression points" }
            identities[identity.id] = identity
            points.getOrPut(identity.id) { mutableListOf() }.add(ProgressionPoint(race.round, text, position))
            identity.id to position
        }
        finalOrder = classification.sortedWith(compareBy<Pair<String, Int?>> { it.second ?: Int.MAX_VALUE }.thenBy { it.first }).map { it.first }
    }
    val order = finalOrder + (identities.keys - finalOrder.toSet()).sorted()
    return ChampionshipProgression(year, category, completed.map { ProgressionRound(it.round, it.name) },
        order.map { ProgressionSeries(identities.getValue(it), points.getValue(it)) },
        completed = season.races.all { it.completed })
}

private fun JSONObject.progressionSession(races: Map<Int, CatalogRace>): Int {
    val session = progressionInt("session_key")
    val race = requireNotNull(races[session]) { "Foreign progression session" }
    require(progressionInt("meeting_key") == race.meetingKey) { "Foreign progression meeting" }
    return session
}

private fun JSONObject.progressionInt(key: String): Int {
    val value = get(key).toString().toBigDecimalOrNull()
    require(value != null && value > BigDecimal.ZERO && value <= Int.MAX_VALUE.toBigDecimal() && value.stripTrailingZeros().scale() <= 0) {
        "Invalid progression $key"
    }
    return value.toInt()
}

private fun JSONObject.progressionText(key: String): String {
    val value = get(key)
    require(value is String && value.isNotBlank() && value.trim() != "null") { "Missing progression $key" }
    return value.trim().replace(Regex("\\s+"), " ")
}

private fun JSONArray.progressionObjects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
