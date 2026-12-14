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
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

/** Lazy bundled indexes and shared season aggregates; no per-person HTTP or startup prefetch. */
class ProfileRepository internal constructor(
    private val readAsset: (String) -> String,
    private val loadModern: suspend (Int, Boolean, ProfileIdentityResolver) -> ModernCareerSeason,
    private val activeSeason: () -> Int = { FirebaseRepository.FALLBACK_SEASON },
    private val checkCorrections: Boolean = false
) {
    constructor(context: Context, catalog: RaceCatalogRepository) : this(
        { path -> context.applicationContext.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() } },
        { year, _, resolver -> catalog.career(year, resolver) },
        { catalog.activeSeason }, checkCorrections = true
    )

    private val lock = Mutex()
    private var indexes: Map<ProfileKind, JSONObject>? = null
    private var metadata: JSONObject? = null
    private var resolver: ProfileIdentityResolver? = null
    private var facts: List<JSONObject>? = null
    private val modernLock = Mutex()
    private var correctionCheckedAt: Long? = null
    private var bundled: Map<Int, ModernCareerSeason>? = null
    @Volatile private var modern = emptyMap<Int, ModernCareerSeason>()

    private suspend fun snapshots(): Map<Int, ModernCareerSeason> = lock.withLock {
        bundled ?: run {
            val archive = JSONObject(readAsset("historical/modern_careers.json"))
            require(archive.getInt("schemaVersion") == 1)
            val rows = archive.getJSONArray("seasons").objects()
            rows.associate { row ->
                val year = row.getInt("year")
                year to parseCareerSnapshot(row, year, resolver!!)
            }.also {
                require(it.keys.sorted() == (OPENF1_FIRST_SEASON until OPENF1_FIRST_SEASON + rows.size).toList())
                bundled = it
            }
        }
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
        val year = activeSeason()
        val driver = kind == ProfileKind.DRIVER
        val archive = snapshots().filterKeys { it <= year }
        val archived = legacy?.getJSONArray("seasons")?.objects()?.map { it.season() }.orEmpty()
        val current = liveIdentity?.takeIf { it.id == id }
        val records = archive.toMutableMap()
        val lastBundle = archive.values.maxByOrNull { it.year }?.takeIf {
            checkCorrections && it.year >= FirebaseRepository.FALLBACK_SEASON
        }
        lastBundle?.let { modern[it.year]?.let { corrected -> records[it.year] = corrected } }
        val firstRemote = (archive.keys.maxOrNull() ?: (OPENF1_FIRST_SEASON - 1)) + 1
        // The static identity file ends in 2025. Discover subsequent participation from the actual grids.
        val years = (firstRemote until year).reversed()
        years.forEach { y -> modern[y]?.let { records[y] = it } }
        val matchedFacts = facts!!.filter { row -> row.getJSONArray(if (kind == ProfileKind.DRIVER) "driverIds" else "constructorIds").strings().contains(id) }.map { row ->
            ProfileFact(row.getString("id"), row.getString("title"), row.getString("text"), row.text("detail"),
                row.getJSONArray("sources").objects().map { FactSource(it.getString("title"), it.getString("url")) })
        }
        fun state(loading: Boolean, message: String? = null): CareerProfile? {
            val history = records.values.sortedBy { it.year }
            val recent = history.asReversed().firstNotNullOfOrNull {
                (if (driver) it.driverIdentities else it.constructorIdentities)[id]
            }
            val identity = (legacy ?: registry)?.identity() ?: recent ?: current ?: return null
            val seasons = archived + history.mapNotNull { (if (driver) it.drivers else it.constructors)[id] }
            val complete = years.all { it in records }
            return CareerProfile(kind, identity.copy(code = current?.code ?: recent?.code ?: identity.code),
                seasons, matchedFacts, coverageLabel = coverage(seasons, complete), complete = complete,
                loading = loading, message = message, active = current != null)
        }
        val pending = years.filter { refresh || it !in records }
        val initial = state(pending.isNotEmpty())
        if (initial != null) emit(initial)
        // A stewards' decision can revise a final classification after an app release.
        // The offline profile has already rendered. A missing optional revision is silent.
        if (lastBundle != null) {
            val correction = fetchSnapshot(lastBundle.year, refresh, lastBundle)
            if (correction != null && correction != records[lastBundle.year]) {
                records[lastBundle.year] = correction
                state(pending.isNotEmpty())?.let { emit(it) }
            }
        }
        if (pending.isEmpty()) {
            requireNotNull(initial ?: state(false)) { "Profile not found" }
            return@flow
        }
        val refreshed = withTimeoutOrNull(12_000L) {
            var success = true
            for (y in pending) {
                val fresh = fetchSnapshot(y, refresh)
                if (fresh != null) records[y] = fresh else success = false
            }
            success
        }
        val message = if (refreshed == true) null else "Some seasons could not refresh. Showing available records."
        emit(requireNotNull(state(false, message)) { "Profile not found" })
    }.flowOn(Dispatchers.IO)

    private suspend fun fetchSnapshot(
        year: Int, refresh: Boolean, baseline: ModernCareerSeason? = null
    ): ModernCareerSeason? = try {
        withTimeoutOrNull(5_000L) {
            modernLock.withLock {
                val cached = modern[year]
                if (baseline != null) {
                    val now = System.nanoTime()
                    val last = correctionCheckedAt
                    if (!refresh && last != null && now - last < 3_600_000_000_000L) return@withLock cached
                    correctionCheckedAt = now
                } else if (!refresh && cached != null) return@withLock cached
                loadModern(year, refresh, resolver!!).also {
                    require(it.year == year && it.message == null)
                    val previous = cached ?: baseline
                    if (previous != null) require(it.preserves(previous))
                    modern = modern + (year to it)
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    /** Final snapshots survive listener restarts. Only an unarchived season needs live aggregation. */
    suspend fun withCurrent(
        profile: CareerProfile, drivers: List<DashboardStanding>, constructors: List<ConstructorStanding>,
        races: List<Race>, results: Map<Int, RoundResults>
    ): CareerProfile = withContext(Dispatchers.IO) {
        initialize()
        val year = activeSeason()
        val ids = resolver!!
        val id = profile.identity.id
        val isDriver = profile.kind == ProfileKind.DRIVER
        val driver = if (isDriver) drivers.firstOrNull {
            val name = "${it.firstName} ${it.lastName}"
            name.isNotBlank() && ids.driver(name).id == id
        } else null
        val constructor = if (isDriver) null else constructors.firstOrNull {
            it.teamName.isNotBlank() && ids.constructor(it.teamName).id == id
        }
        val primaryCode = driver?.driverCode?.takeIf { it.isNotBlank() } ?: profile.identity.code
        val calendar = races.filter { it.sourceSeason == null || it.sourceSeason == year }
        val completed = calendar.filter { it.status == SessionStatus.COMPLETED }
        val rounds = completed.mapNotNull { race ->
            results[race.round]?.takeIf { it.sourceSeason == null || it.sourceSeason == year }
        }
        fun relevant(name: String, driverCode: String, team: String) = when {
            !isDriver -> team.isNotBlank() && ids.constructor(team).id == id
            name.isNotBlank() -> ids.driver(name).id == id
            else -> !primaryCode.isNullOrBlank() && driverCode == primaryCode
        }
        fun matches(row: RaceResult) = relevant(row.driverName, row.driverCode, row.team)
        val subject = rounds.flatMap { it.raceResults }.filter(::matches)
        val code = primaryCode ?: subject.firstOrNull()?.driverCode?.takeIf { isDriver && it.isNotBlank() }
        val final = profile.seasons.firstOrNull { it.year == year && it.completed }
        val knownCurrent = metadata!!.optInt("currentSeason") == year &&
            metadata!!.getJSONArray(if (isDriver) "currentDrivers" else "currentConstructors").strings().contains(id)
        if (driver == null && constructor == null && final == null && subject.isEmpty() && !knownCurrent)
            return@withContext profile

        val lapsLed = if (isDriver && code != null) rounds.mapNotNull { row ->
            (row.awardStats?.telemetry ?: row.telemetry).lapsLed.takeIf { it.isNotEmpty() }?.sumOf {
                if (it.driverCode == code) it.laps else 0
            }
        }.takeIf { it.isNotEmpty() }?.sum() else null
        val substitutes = if (isDriver && code != null) rounds.count { code in it.substituteDrivers } else 0
        val active = profile.copy(identity = profile.identity.copy(code = code), active = true)
        if (final != null) {
            return@withContext active.copy(seasons = profile.seasons.map {
                if (it.year == year) it.copy(lapsLed = lapsLed ?: it.lapsLed,
                    substituteEntries = maxOf(substitutes, it.substituteEntries)) else it
            })
        }
        // A pre-season roster or practice appearance is not a Grand Prix entry.
        if (completed.isEmpty() && driver == null && constructor == null) return@withContext active

        fun eligible(row: RaceResult) = row.status != "DSQ" && row.status != "DNS"
        val published = completed.isNotEmpty() && rounds.size == completed.size
        val covered = published && rounds.all { round ->
            round.raceResults.count { eligible(it) && it.position == 1 } == 1
        }
        val qualifying = published && rounds.all { round -> round.qualiResults.count { it.position == 1 } == 1 }
        val teams = if (isDriver) (subject.map { it.team } + listOfNotNull(driver?.constructorName))
            .filter { it.isNotBlank() }.map(ids::constructor).distinctBy { it.id } else emptyList()
        val roster = if (!isDriver) (subject.map { it.driverName } + drivers.filter {
            it.constructorName.isNotBlank() && ids.constructor(it.constructorName).id == id
        }.map { "${it.firstName} ${it.lastName}" })
            .filter { it.isNotBlank() }.map(ids::driver).distinctBy { it.id } else emptyList()
        val closed = covered && calendar.all {
            it.status == SessionStatus.COMPLETED || it.status == SessionStatus.CANCELLED
        } && (if (isDriver) drivers.count { it.position == 1 } else constructors.count { it.position == 1 }) == 1
        val season = CareerSeason(
            year = year,
            position = (driver?.position ?: constructor?.position)?.takeIf { it > 0 },
            points = driver?.points?.let { BigDecimal(it.toString()).stripTrailingZeros().toPlainString() }
                ?: constructor?.points?.takeIf { it.isNotBlank() },
            wins = if (covered) subject.count { eligible(it) && it.position == 1 } else null,
            podiums = if (covered) subject.count { eligible(it) && it.position in 1..3 } else null,
            qualifyingFirsts = if (qualifying) rounds.count { round ->
                round.qualiResults.any { it.position == 1 && relevant(it.driverName, it.driverCode, it.team) }
            } else null,
            entries = if (covered) rounds.count { it.raceResults.any(::matches) } else null,
            teams = teams, drivers = roster, completed = closed, source = "bff",
            lapsLed = lapsLed, substituteEntries = substitutes
        )
        val seasons = profile.seasons.filter { it.year != year } + season
        active.copy(seasons = seasons, coverageLabel = coverage(seasons, profile.complete),
            retryable = profile.message != null,
            message = profile.message ?: if (!covered && completed.isNotEmpty())
                "Race metrics are awaiting published classifications." else null)
    }
}

private fun coverage(seasons: List<CareerSeason>, complete: Boolean): String {
    if (seasons.isEmpty()) return "No completed seasons recorded"
    val first = seasons.first().year
    val last = seasons.last()
    val span = if (first == last.year) "$first" else "$first–${last.year}"
    return when {
        !complete -> "$span · recent history incomplete"
        !last.completed -> "$span · season in progress"
        seasons.size == 1 -> "$span · completed season"
        else -> "$span · completed seasons"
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
