package com.sana.racedash.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.util.Locale

/** Uses catalog completion flags; OpenF1's current-session points can change during a live race. */
internal suspend fun loadOpenF1Championship(
    year: Int,
    races: List<CatalogRace>,
    fetch: suspend (String) -> JSONArray
): SeasonChampionship {
    require(year >= OPENF1_FIRST_SEASON && races.all { it.season == year }) { "Invalid championship season" }
    require(races.map { it.round }.distinct().size == races.size) { "Ambiguous championship calendar" }
    val latest = races.filter { it.completed }.maxByOrNull { it.round }
        ?: return SeasonChampionship(year, false, emptyList(), emptyList())
    val meetingKey = requireNotNull(latest.meetingKey) { "Missing championship meeting" }
    val sessions = fetch("sessions?year=$year&session_name=Race").objects()
        .filter { it.optString("session_name") == "Race" && !it.optBoolean("is_cancelled", false) }
        .filter { !it.has("year") || it.positiveInt("year") == year }
        .groupBy { it.positiveInt("meeting_key") }
    val completedRaces = races.filter { it.completed && it.round <= latest.round }.sortedBy { it.round }
    val raceSessions = completedRaces.associate { race ->
        val meeting = requireNotNull(race.meetingKey) { "Missing championship meeting" }
        val session = requireNotNull(sessions[meeting]?.singleOrNull()) { "Missing or ambiguous championship Race session" }
        val key = session.positiveInt("session_key")
        require(race.raceSessionKey == null || race.raceSessionKey == key) { "Mismatched championship Race session" }
        key to race
    }
    require(raceSessions.size == completedRaces.size) { "Duplicate championship Race session" }
    val sessionKey = raceSessions.keys.last()

    val driverRows = fetch("championship_drivers?session_key=$sessionKey").objects()
    val teamRows = fetch("championship_teams?session_key=$sessionKey").objects()
    require(driverRows.isNotEmpty() && teamRows.isNotEmpty()) { "Championship standings unavailable" }
    (driverRows + teamRows).forEach { it.requireIdentity(sessionKey, meetingKey) }
    val driverNumbers = driverRows.map { it.positiveInt("driver_number") }
    require(driverNumbers.distinct().size == driverNumbers.size) { "Duplicate championship driver" }

    val profileQuery = raceSessions.keys.joinToString("&") { "session_key=$it" }
    val profiles = fetch("drivers?$profileQuery").profiles(raceSessions)
    require(driverNumbers.toSet() == profiles.keys) { "Incomplete championship drivers" }
    val entrantTeams = profiles.values.map { it.text("team_name") }.toSet()
    val drivers = driverRows.map { row ->
        val number = row.positiveInt("driver_number")
        val profile = requireNotNull(profiles[number]) { "Championship driver identity unavailable" }
        ChampionshipStanding("openf1-driver:$number", row.positiveInt("position_current"), driverDisplayName(profile.text("full_name")),
            profile.optionalText("name_acronym"), profile.text("team_name"), row.points())
    }.sortedBy { it.position }
    val teams = teamRows.map { row ->
        val name = row.text("team_name")
        ChampionshipStanding("openf1-team:${name.lowercase(Locale.ROOT)}", row.positiveInt("position_current"), name, points = row.points())
    }.sortedBy { it.position }
    require(teams.map { it.name.lowercase(Locale.ROOT) }.toSet().containsAll(entrantTeams.map { it.lowercase(Locale.ROOT) })) {
        "Incomplete championship constructors"
    }
    listOf(drivers, teams).forEach { standings ->
        require(standings.map { it.id }.distinct().size == standings.size && standings.map { it.position } == (1..standings.size).toList()) {
            "Invalid championship classification"
        }
    }
    return SeasonChampionship(year, races.isNotEmpty() && races.all { it.completed }, drivers, teams, snapshotRound = latest.round)
}

private fun JSONArray.profiles(raceSessions: Map<Int, CatalogRace>): Map<Int, JSONObject> {
    val rows = objects()
    require(rows.map { it.positiveInt("session_key") }.toSet() == raceSessions.keys) { "Incomplete championship Race profiles" }
    rows.forEach {
        val key = it.positiveInt("session_key")
        it.requireIdentity(key, requireNotNull(raceSessions.getValue(key).meetingKey))
        it.text("full_name")
        it.text("team_name")
    }
    val identities = rows.map { it.positiveInt("session_key") to it.positiveInt("driver_number") }
    require(identities.distinct().size == rows.size) { "Ambiguous championship driver profile" }
    return rows.groupBy { it.positiveInt("driver_number") }.mapValues { (_, appearances) ->
        appearances.maxBy { raceSessions.getValue(it.positiveInt("session_key")).round }
    }
}

private fun JSONObject.requireIdentity(sessionKey: Int, meetingKey: Int) {
    require(positiveInt("session_key") == sessionKey && positiveInt("meeting_key") == meetingKey) { "Foreign championship snapshot" }
}

private fun JSONObject.positiveInt(key: String): Int {
    val value = get(key).toString().toBigDecimal().intValueExact()
    require(value > 0) { "Invalid championship $key" }
    return value
}

private fun JSONObject.points(): String {
    val value = BigDecimal(get("points_current").toString())
    return value.stripTrailingZeros().toPlainString()
}

private fun JSONObject.optionalText(key: String): String? =
    if (isNull(key)) null else optString(key).trim().replace(Regex("\\s+"), " ").takeUnless { it.isBlank() || it == "null" }

private fun JSONObject.text(key: String): String = requireNotNull(optionalText(key)) { "Missing championship $key" }
private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
