package com.sana.racedash.data

import android.content.Context
import com.sana.racedash.DashboardStanding
import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Lazy bundled indexes and shared season aggregates; no per-person HTTP or startup prefetch. */
class ProfileRepository internal constructor(
    private val readAsset: (String) -> String,
    private val loadModern: suspend (Int, Boolean, ProfileIdentityResolver) -> ModernCareerSeason
) {
    constructor(context: Context, catalog: RaceCatalogRepository) : this(
        { path -> context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } },
        { year, refresh, resolver -> catalog.historical.careerSeason(catalog.season(year, refresh = refresh), resolver, refresh) }
    ) {
        activeSeason = { catalog.activeSeason }
    }

    private var activeSeason: () -> Int = { FirebaseRepository.FALLBACK_SEASON }
    private val lock = Mutex()
    private var indexes: Map<ProfileKind, JSONObject>? = null
    private var metadata: JSONObject? = null
    private var resolver: ProfileIdentityResolver? = null
    private var facts: List<JSONObject>? = null
    private val modernLock = Mutex()
    private val modern = object : LinkedHashMap<Int, ModernCareerSeason>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ModernCareerSeason>?) = size > 3
    }

    private suspend fun initialize() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (indexes != null) return@withLock
            val loaded = ProfileKind.entries.associateWith { kind ->
                val path = if (kind == ProfileKind.DRIVER) "driver" else "constructor"
                JSONObject(readAsset("historical/${path}_careers.json")).also {
                    require(it.getInt("schemaVersion") == 1 && it.getInt("lastSeason") == 2022 && it.getInt("firstSeason") == 1950)
                }.getJSONObject("profiles")
            }
            val ids = JSONObject(readAsset("profile_identities.json"))
            require(ids.getInt("schemaVersion") == 1)
            fun identities(kind: ProfileKind): List<ProfileIdentity> {
                val legacy = loaded.getValue(kind)
                val records = legacy.keys().asSequence().map { legacy.getJSONObject(it).identity() }.toList()
                return records + ids.getJSONArray(if (kind == ProfileKind.DRIVER) "drivers" else "constructors").objects().map { it.identity() }
            }
            resolver = ProfileIdentityResolver(identities(ProfileKind.DRIVER), identities(ProfileKind.CONSTRUCTOR))
            facts = JSONObject(readAsset("profile_facts.json")).also { require(it.getInt("schemaVersion") == 1) }.getJSONArray("facts").objects()
            metadata = ids
            indexes = loaded
        }
    }
    internal suspend fun identityResolver(): ProfileIdentityResolver { initialize(); return resolver!! }

    suspend fun resolveDriver(name: String, canonicalId: String? = null): ProfileIdentity {
        initialize()
        return canonicalId?.let { indexes!!.getValue(ProfileKind.DRIVER).optJSONObject(it)?.identity() } ?: resolver!!.driver(name)
    }
    suspend fun resolveConstructor(name: String, canonicalId: String? = null): ProfileIdentity {
        initialize()
        return canonicalId?.let { indexes!!.getValue(ProfileKind.CONSTRUCTOR).optJSONObject(it)?.identity() } ?: resolver!!.constructor(name)
    }

    fun profile(kind: ProfileKind, id: String, refresh: Boolean = false, liveIdentity: ProfileIdentity? = null): Flow<CareerProfile> = flow {
        initialize()
        val legacy = indexes!!.getValue(kind).optJSONObject(id)
        val registry = metadata!!.getJSONArray(if (kind == ProfileKind.DRIVER) "drivers" else "constructors").objects().singleOrNull { it.getString("id") == id }
        val identity = (legacy ?: registry)?.identity() ?: requireNotNull(liveIdentity?.takeIf { it.id == id }) {
            "Profile not found"
        }
        val years = registry?.getJSONArray("modernYears")?.let { array -> (0 until array.length()).map { array.getInt(it) } }.orEmpty()
            .filter { it in OPENF1_FIRST_SEASON until activeSeason() }.sorted()
        val seasons = legacy?.getJSONArray("seasons")?.objects()?.map { it.season() }.orEmpty().toMutableList()
        val matchedFacts = facts!!.filter { row -> row.getJSONArray(if (kind == ProfileKind.DRIVER) "driverIds" else "constructorIds").strings().contains(id) }.map { row ->
            ProfileFact(row.getString("id"), row.getString("title"), row.getString("text"), row.text("detail"),
                row.getJSONArray("sources").objects().map { FactSource(it.getString("title"), it.getString("url")) })
        }
        fun state(done: Boolean, loading: Boolean, message: String? = null) = CareerProfile(kind, identity, seasons.toList(), matchedFacts,
            coverageLabel = if (seasons.isEmpty()) "No completed seasons recorded" else if (done) "${seasons.minOfOrNull { it.year } ?: "—"}–${seasons.maxOfOrNull { it.year } ?: "—"} · completed seasons"
                else "${seasons.minOfOrNull { it.year } ?: "—"}–${seasons.maxOfOrNull { it.year } ?: "—"} · recent history incomplete",
            complete = done, loading = loading, message = message)
        emit(state(years.isEmpty(), years.isNotEmpty()))
        var warning: String? = null
        for ((index, year) in years.withIndex()) {
            val aggregate = try {
                modernLock.withLock {
                    if (!refresh) modern[year]?.let { return@withLock it }
                    val previous = modern[year]
                    val fresh = try { loadModern(year, refresh, resolver!!) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { previous?.copy(message = "Refresh unavailable. Showing cached season history.") ?: throw error }
                    if (fresh.message != null && previous?.message == null && previous != null)
                        previous.copy(message = "Refresh incomplete. Showing cached season history.")
                    else fresh.also { modern[year] = it }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
              catch (_: Exception) {
                emit(state(false, false, "Recent history unavailable. Bundled career records remain available."))
                return@flow
            }
            val record = (if (kind == ProfileKind.DRIVER) aggregate.drivers else aggregate.constructors)[id]
            if (record == null) {
                emit(state(false, false, "Recent season classification is incomplete. Try again later."))
                return@flow
            }
            seasons.add(record)
            warning = aggregate.message ?: warning
            val finished = index == years.lastIndex
            emit(state(finished, !finished, warning))
        }
    }.flowOn(Dispatchers.IO)

    /** Only the existing BFF overlay supplies the active season; standings are never reconstructed from points. */
    suspend fun withCurrent(profile: CareerProfile, drivers: List<DashboardStanding>, constructors: List<ConstructorStanding>,
                            races: List<Race>, results: Map<Int, RoundResults>): CareerProfile = withContext(Dispatchers.IO) {
        initialize()
        val driver = if (profile.kind == ProfileKind.DRIVER) drivers.firstOrNull { resolver!!.driver("${it.firstName} ${it.lastName}").id == profile.identity.id } else null
        val constructor = if (profile.kind == ProfileKind.CONSTRUCTOR) constructors.firstOrNull { resolver!!.constructor(it.teamName).id == profile.identity.id } else null
        val isDriver = profile.kind == ProfileKind.DRIVER
        val knownCurrent = metadata!!.optInt("currentSeason") == activeSeason() &&
            metadata!!.getJSONArray(if (isDriver) "currentDrivers" else "currentConstructors").strings().contains(profile.identity.id)
        if (driver == null && constructor == null && !knownCurrent) return@withContext profile
        val code = driver?.driverCode ?: profile.identity.code
        val completed = races.filter { it.status == SessionStatus.COMPLETED }
        val classified = completed.mapNotNull { results[it.round]?.raceResults?.takeIf { rows -> rows.isNotEmpty() && rows.count { it.position == 1 && it.status !in listOf("DSQ", "DNS") } == 1 } }
        val covered = races.isNotEmpty() && classified.size == completed.size
        fun relevant(row: RaceResult) = if (isDriver) row.driverCode == code else resolver!!.constructor(row.team).id == profile.identity.id
        val subject = classified.flatten().filter(::relevant)
        val wins = if (covered) classified.count { rows -> rows.any { relevant(it) && it.position == 1 && it.status !in listOf("DSQ", "DNS") } } else null
        val podiums = if (covered && isDriver) subject.count { it.position in 1..3 && it.status !in listOf("DSQ", "DNS") } else null
        val qualifying = completed.mapNotNull { results[it.round]?.qualiResults?.takeIf { rows -> rows.count { it.position == 1 } == 1 } }
        val qualifyingFirsts = if (qualifying.size == completed.size && covered) qualifying.count { rows -> rows.any { it.position == 1 && (if (isDriver) it.driverCode == code else resolver!!.constructor(it.team).id == profile.identity.id) } } else null
        val teams = if (isDriver) (subject.map { resolver!!.constructor(it.team) } + listOfNotNull(driver?.let { resolver!!.constructor(it.constructorName) })).distinctBy { it.id } else emptyList()
        val roster = if (!isDriver) (subject.filter { it.driverName.isNotBlank() }.map { resolver!!.driver(it.driverName) } + drivers.filter { resolver!!.constructor(it.constructorName).id == profile.identity.id }.map { resolver!!.driver("${it.firstName} ${it.lastName}") }).distinctBy { it.id } else emptyList()
        val lapsLed = if (isDriver && code != null) results.values.mapNotNull { row ->
            (row.awardStats?.telemetry ?: row.telemetry).lapsLed.takeIf { it.isNotEmpty() }?.sumOf {
                if (it.driverCode == code) it.laps else 0
            }
        }.takeIf { it.isNotEmpty() }?.sum() else null
        val substituteEntries = if (isDriver && code != null) results.values.count { code in it.substituteDrivers } else 0
        val season = CareerSeason(activeSeason(), driver?.position ?: constructor?.position,
            driver?.points?.let { BigDecimal(it.toString()).stripTrailingZeros().toPlainString() } ?: constructor?.points,
            wins, podiums, qualifyingFirsts, if (covered) classified.count { rows -> rows.any(::relevant) } else null,
            teams, roster, completed = races.any { it.status == SessionStatus.COMPLETED } &&
                races.all { it.status == SessionStatus.COMPLETED || it.status == SessionStatus.CANCELLED }, source = "bff",
            lapsLed = lapsLed, substituteEntries = substituteEntries)
        profile.copy(seasons = profile.seasons.filter { it.year != season.year } + season, active = true,
            identity = if (driver != null) profile.identity.copy(code = driver.driverCode) else profile.identity,
            coverageLabel = profile.coverageLabel + " · ${season.year} current season",
            message = profile.message ?: if (!covered) "Current race metrics are awaiting published classifications." else null)
    }
}

private fun JSONObject.identity() = ProfileIdentity(getString("id"), getString("name"), text("code"))
private fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() && it != "null" }
private fun JSONObject.season(): CareerSeason {
    val year = getInt("year")
    require(year in 1950..2022 && getBoolean("completed") && getString("source") == "legacy")
    fun number(key: String) = if (isNull(key)) null else getInt(key).also { require(it >= 0) }
    fun roster(key: String) = optJSONArray(key)?.objects()?.map { it.identity() }.orEmpty()
    val points = text("points")?.let { BigDecimal(it).stripTrailingZeros().toPlainString() }
    return CareerSeason(year, number("position"), points, number("wins"), number("podiums"), number("qualifyingFirsts"), number("entries"), roster("teams"), roster("drivers"))
}
private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }
