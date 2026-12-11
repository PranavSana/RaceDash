package com.sana.racedash.data

import java.time.LocalDate
import kotlin.random.Random

/** One bundled archive race reduced to what discovery needs. [winners] are canonical (driverRef, name); a shared drive has two. */
data class ArchiveRace(
    val identity: RaceIdentity, val name: String, val date: LocalDate, val circuit: String, val location: String,
    val completed: Boolean, val winners: List<Pair<String, String>>, val outlineKey: String? = null,
    val circuitRef: String? = null, val country: String = "", val circuitType: String = "",
    val winningConstructors: List<String> = emptyList()
) { val id get() = identity.id }

enum class DiscoveryCategory(val label: String) {
    ON_THIS_DAY("On this day"), ARCHIVE("From the archive"), CLASSIC("Classic race"), TITLE("Title decider"), MAIDEN("Maiden win")
}

/** [raceId] is the canonical catalog id, so "View race" reuses the existing race route. */
data class DiscoveryItem(
    val id: String, val year: Int, val date: LocalDate, val title: String, val context: String, val detail: String,
    val category: DiscoveryCategory, val raceId: String?
)

/** [items] start at the day's default; [exact] is false when no race happened on today's month/day (the archive fallback). */
data class DiscoveryDay(val today: LocalDate, val items: List<DiscoveryItem>, val exact: Boolean) {
    val kicker get() = if (exact) "Today in F1" else "From the archive"
}

internal fun archiveRaces(season: CatalogSeason): List<ArchiveRace> = season.races.map { race ->
    val winners = season.classification[race.id].orEmpty().filter { it.position == 1 }.map { it.driverRef to it.driverName }
    val published = season.roundResults[race.round]?.raceResults.orEmpty().filter { it.position == 1 }
    val constructors = season.classification[race.id].orEmpty().filter { it.position == 1 }.map { it.constructorName }
    ArchiveRace(race.identity, race.name, race.date, race.circuit.name, race.circuit.location, race.completed,
        winners.ifEmpty { published.map { it.driverCode to it.driverName } }, race.circuit.outlineKey,
        race.circuit.ref, race.circuit.country, race.circuit.type, constructors.ifEmpty { published.map { it.team } })
}

internal fun ArchiveRace.toItem(category: DiscoveryCategory, note: String? = null, id: String = this.id): DiscoveryItem {
    val where = location.ifBlank { circuit }
    val winner = winners.joinToString(" and ") { it.second }
    val context = note ?: if (winner.isBlank()) circuit else "$winner won at $where."
    return DiscoveryItem(id, identity.season, date, name, context, "Round ${identity.round} · $where", category, this.id)
}

private fun List<ArchiveRace>.past(today: LocalDate) = filter { it.completed && !it.date.isAfter(today) }

/**
 * Races that happened on today's month/day (any year), rotated to a default that depends only on the calendar day,
 * so every launch that day shows the same item. With no match: a few archive picks, labelled as such.
 */
fun discoveryForDay(archive: List<ArchiveRace>, today: LocalDate, notes: Map<String, String> = CURATED_NOTES): DiscoveryDay {
    val random = Random(today.toEpochDay())
    val same = archive.past(today).filter { it.date.month == today.month && it.date.dayOfMonth == today.dayOfMonth }.sortedBy { it.date }
    if (same.isNotEmpty()) {
        val start = random.nextInt(same.size)
        return DiscoveryDay(today, (same.drop(start) + same.take(start)).map { it.toItem(DiscoveryCategory.ON_THIS_DAY, notes[it.id]) }, true)
    }
    return DiscoveryDay(today, archive.past(today).shuffled(random).take(5).map { it.toItem(DiscoveryCategory.ARCHIVE, notes[it.id]) }, false)
}

/** Each canonical driver's first race win in date order, newest first. Shared drives count for both drivers. */
fun maidenWins(archive: List<ArchiveRace>): List<DiscoveryItem> {
    val seen = mutableSetOf<String>()
    return archive.filter { it.completed }.sortedWith(compareBy({ it.date }, { it.identity.round })).flatMap { race ->
        race.winners.filter { seen.add(it.first) }.map { (ref, name) -> race.toItem(DiscoveryCategory.MAIDEN, "$name’s first Grand Prix win.", "${race.id}-$ref") }
    }.reversed()
}

/** Curated ids that no longer resolve are dropped rather than shown broken. */
internal fun curated(archive: List<ArchiveRace>, entries: List<Curated>, category: DiscoveryCategory): List<DiscoveryItem> {
    val byId = archive.associateBy { it.id }
    return entries.mapNotNull { byId[it.raceId]?.toItem(category, it.note) }
}

fun discoveryCollection(archive: List<ArchiveRace>, category: DiscoveryCategory): List<DiscoveryItem> = when (category) {
    DiscoveryCategory.CLASSIC -> curated(archive, CLASSIC_RACES, category)
    DiscoveryCategory.TITLE -> curated(archive, TITLE_DECIDERS, category)
    DiscoveryCategory.MAIDEN -> maidenWins(archive)
    else -> emptyList()
}

/** Only completed, non-future races whose canonical id parses back to the same identity (i.e. the catalog can open it). */
fun randomRace(archive: List<ArchiveRace>, today: LocalDate, random: Random = Random): String? =
    archive.past(today).filter { RaceIdentity.parse(it.id) == it.identity }.randomOrNull(random)?.id
