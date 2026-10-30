package com.sana.racedash.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class ModernCareerSeason(
    val year: Int,
    val drivers: Map<String, CareerSeason>,
    val constructors: Map<String, CareerSeason>,
    val driverIdentities: Map<String, ProfileIdentity>,
    val constructorIdentities: Map<String, ProfileIdentity>,
    val message: String? = null,
    val validatedPaths: Set<String> = emptySet()
)

/** Standings supply final points/positions; only fully joined GP coverage supplies event totals. */
internal suspend fun loadModernCareerSeason(
    season: CatalogSeason,
    standings: SeasonChampionship,
    resolver: ProfileIdentityResolver,
    fetch: suspend (String) -> JSONArray
): ModernCareerSeason {
    val year = season.season
    require(year in OPENF1_FIRST_SEASON until FirebaseRepository.ACTIVE_SEASON && standings.season == year && standings.completed &&
        season.races.isNotEmpty() && season.races.all { it.completed && it.season == year }) { "Career season must be completed" }
    val driverIdentities = standings.drivers.map { resolver.driver(it.name) }.associateBy { it.id }
    val constructorIdentities = standings.constructors.map { resolver.constructor(it.name) }.associateBy { it.id }
    require(driverIdentities.size == standings.drivers.size && constructorIdentities.size == standings.constructors.size) { "Ambiguous career standings" }
    var result = ModernCareerSeason(year,
        standings.drivers.associate { row -> resolver.driver(row.name).id to CareerSeason(year, row.position, row.points, source = "openf1") },
        standings.constructors.associate { row -> resolver.constructor(row.name).id to CareerSeason(year, row.position, row.points, source = "openf1") },
        driverIdentities, constructorIdentities)

    suspend fun <T> covered(message: String, block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        result = result.copy(message = listOfNotNull(result.message, message).joinToString(" "))
        null
    }

    val races = covered("Grand Prix career coverage is unavailable.") {
        val ordered = season.races.sortedBy { it.round }
        require(ordered.map { it.round }.distinct().size == ordered.size)
        require(ordered.map { it.meetingKey }.distinct().size == ordered.size)
        ordered.associateBy { race ->
            requireNotNull(race.meetingKey).also { require(it > 0) }
            requireNotNull(race.raceSessionKey).also { require(it > 0) }
        }.also { require(it.size == ordered.size) }
    } ?: return result
    val query = races.keys.joinToString("&") { "session_key=$it" }
    val entrants = covered("Grand Prix driver identities are incomplete.") {
        val rows = fetch("drivers?$query").careerObjects().map { row ->
            val session = row.careerInt("session_key")
            val race = requireNotNull(races[session]) { "Foreign career driver session" }
            require(row.careerInt("meeting_key") == race.meetingKey) { "Foreign career driver meeting" }
            CareerEntrant(session, requireNotNull(race.meetingKey), row.careerInt("driver_number"),
                resolver.driver(row.careerText("full_name")), resolver.constructor(row.careerText("team_name")))
        }.sortedWith(compareBy<CareerEntrant> { races.getValue(it.session).round }.thenBy { it.number })
        require(rows.map { it.session }.toSet() == races.keys) { "Missing career driver session" }
        require(rows.map { it.session to it.number }.distinct().size == rows.size) { "Duplicate career driver number" }
        require(rows.map { it.session to it.driver.id }.distinct().size == rows.size) { "Ambiguous career driver identity" }
        require(rows.map { it.driver.id }.toSet() == driverIdentities.keys && rows.map { it.team.id }.toSet() == constructorIdentities.keys) {
            "Career profiles do not match final standings"
        }
        rows
    } ?: return result
    result = result.copy(
        validatedPaths = result.validatedPaths + "drivers?$query",
        drivers = result.drivers.mapValues { (id, career) -> career.copy(teams = entrants.filter { it.driver.id == id }.map { it.team }.distinctBy { it.id }) },
        constructors = result.constructors.mapValues { (id, career) -> career.copy(drivers = entrants.filter { it.team.id == id }.map { it.driver }.distinctBy { it.id }) })

    val gpResults = covered("Grand Prix result totals are incomplete.") {
        fetch("session_result?$query").careerResults(entrants.associateBy { it.session to it.number })
    }
    if (gpResults != null) {
        result = result.copy(
            validatedPaths = result.validatedPaths + "session_result?$query",
            drivers = result.drivers.mapValues { (id, career) ->
                val rows = gpResults.filter { it.entrant.driver.id == id }
                career.copy(wins = rows.count { it.classified && it.position == 1 },
                    podiums = rows.count { it.classified && it.position in 1..3 }, entries = rows.size)
            },
            constructors = result.constructors.mapValues { (id, career) ->
                val rows = gpResults.filter { it.entrant.team.id == id }
                career.copy(wins = rows.filter { it.classified && it.position == 1 }.map { it.entrant.meeting }.distinct().size,
                    podiums = rows.count { it.classified && it.position in 1..3 }, entries = rows.map { it.entrant.meeting }.distinct().size)
            })
    }

    val qualifyingResults = covered("Qualifying P1 coverage is incomplete.") {
        val byMeeting = fetch("sessions?year=$year&session_name=Qualifying").careerObjects()
            .filter { it.optString("session_name") == "Qualifying" && !it.optBoolean("is_cancelled", false) }
            .filter { !it.has("year") || it.careerInt("year") == year }
            .filter { row -> races.values.any { it.meetingKey == row.careerInt("meeting_key") } }
            .groupBy { it.careerInt("meeting_key") }
        val sessions = races.values.associate { race ->
            val row = requireNotNull(byMeeting[race.meetingKey]?.singleOrNull()) { "Missing or ambiguous Qualifying session" }
            row.careerInt("session_key") to requireNotNull(race.meetingKey)
        }
        require(sessions.size == races.size && sessions.keys.none { it in races.keys }) { "Ambiguous Qualifying session identity" }
        val expected = sessions.flatMap { (session, meeting) ->
            // shortcut: substitutions between qualifying and Race remain unknown; add qualifying profiles if needed.
            entrants.filter { it.meeting == meeting }.map { it.copy(session = session) }
        }.associateBy { it.session to it.number }
        val qualifyingQuery = sessions.keys.joinToString("&") { "session_key=$it" }
        val path = "session_result?$qualifyingQuery"
        fetch(path).careerResults(expected).also {
            result = result.copy(validatedPaths = result.validatedPaths + setOf("sessions?year=$year&session_name=Qualifying", path))
        }
    }
    if (qualifyingResults != null) {
        result = result.copy(
            drivers = result.drivers.mapValues { (id, career) -> career.copy(qualifyingFirsts = qualifyingResults.count {
                it.entrant.driver.id == id && it.classified && it.position == 1
            }) },
            constructors = result.constructors.mapValues { (id, career) -> career.copy(qualifyingFirsts = qualifyingResults.filter {
                it.entrant.team.id == id && it.classified && it.position == 1
            }.map { it.entrant.meeting }.distinct().size) })
    }
    return result
}

private data class CareerEntrant(val session: Int, val meeting: Int, val number: Int, val driver: ProfileIdentity, val team: ProfileIdentity)
private data class CareerResult(val entrant: CareerEntrant, val position: Int?, val classified: Boolean)

private fun JSONArray.careerResults(expected: Map<Pair<Int, Int>, CareerEntrant>): List<CareerResult> {
    val rows = careerObjects()
    val keys = rows.map { it.careerInt("session_key") to it.careerInt("driver_number") }
    require(keys.distinct().size == keys.size && keys.toSet() == expected.keys) { "Incomplete career result records" }
    val results = rows.mapIndexed { index, row ->
        val entrant = expected.getValue(keys[index])
        require(row.careerInt("meeting_key") == entrant.meeting) { "Foreign career result meeting" }
        val position = if (row.isNull("position")) null else row.careerInt("position")
        val classified = !row.optBoolean("dsq", false) && !row.optBoolean("dns", false)
        require(position != null || !classified || row.optBoolean("dnf", false)) { "Missing career classification" }
        CareerResult(entrant, position, classified)
    }
    require(results.filter { it.classified && it.position == 1 }.map { it.entrant.session }.toSet() == expected.keys.map { it.first }.toSet()) {
        "Missing career session winner"
    }
    return results
}

private fun JSONArray.careerObjects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.careerInt(key: String): Int = get(key).toString().toBigDecimal().intValueExact().also { require(it > 0) { "Invalid career $key" } }
private fun JSONObject.careerText(key: String): String =
    requireNotNull(if (isNull(key)) null else optString(key).trim().takeUnless { it.isBlank() || it == "null" }) { "Missing career $key" }
