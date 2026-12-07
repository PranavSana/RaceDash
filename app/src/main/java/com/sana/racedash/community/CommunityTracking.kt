package com.sana.racedash.community

import com.sana.racedash.Race
import com.sana.racedash.data.ArchiveRace
import com.sana.racedash.data.CatalogRace
import com.sana.racedash.data.RaceIdentity
import java.time.LocalDate

internal const val VIEWING_NOTE_LIMIT = 1000

internal enum class ViewingMode(val value: String, val label: String) {
    LIVE("live", "Live"), REPLAY("replay", "Replay"), HIGHLIGHTS("highlights", "Highlights"), ATTENDED("attended", "Attended")
}

internal data class Viewing(
    val id: String,
    val raceId: String,
    val watchedOn: LocalDate,
    val mode: ViewingMode?,
    val note: String,
    val createdAt: Long = 0
)

internal data class QueuedRace(val raceId: String, val addedAt: Long)

/** The tracking UI only receives spoiler-safe catalog metadata. */
internal data class TrackingRace(
    val identity: RaceIdentity, val name: String, val date: LocalDate, val circuit: String,
    val location: String, val outlineKey: String?
) {
    val id get() = identity.id
    fun ticket() = ArchiveRace(identity, name, date, circuit, location, true, emptyList(), outlineKey)
}

internal fun ArchiveRace.trackingRace() = TrackingRace(identity, name, date, circuit, location, outlineKey)
internal fun CatalogRace.trackingRace() =
    TrackingRace(identity, name, date, circuit.name, circuit.location, circuit.outlineKey)

internal fun Race.trackingRace(year: Int) =
    TrackingRace(RaceIdentity(year, round), name, raceDateTime.toLocalDate(), circuitName, city, circuitName)

internal data class TrackingProgress(val watched: Int, val completed: Int) {
    val fraction get() = if (completed == 0) 0f else watched.toFloat() / completed
}

internal data class TrackingStats(
    val total: Int,
    val seasons: Map<Int, Int>,
    val modes: Map<ViewingMode, Int>,
    val circuit: Pair<String, Int>?,
    val first: LocalDate?
)

internal data class TrackingSnapshot(
    val viewings: List<Viewing> = emptyList(),
    val queue: List<QueuedRace> = emptyList(),
    val pending: Boolean = false,
    val fromCache: Boolean = false
) {
    val diary = viewings.sortedWith(compareByDescending<Viewing> { it.watchedOn }.thenByDescending { it.createdAt }.thenBy { it.id })
    val byRace = viewings.groupBy { it.raceId }
    val queued = queue.mapTo(mutableSetOf()) { it.raceId }

    fun shielded(raceId: String, revealed: Set<String> = emptySet()) =
        raceId in queued && raceId !in byRace && raceId !in revealed

    fun progress(completedIds: Iterable<String>): TrackingProgress {
        val unique = completedIds.toSet()
        return TrackingProgress(unique.count(byRace::containsKey), unique.size)
    }

    fun stats(circuits: Map<String, String>): TrackingStats {
        val seasons = byRace.keys.mapNotNull { RaceIdentity.parse(it)?.season }.groupingBy { it }.eachCount()
        val modes = viewings.mapNotNull { it.mode }.groupingBy { it }.eachCount()
        val circuit = viewings.mapNotNull { circuits[it.raceId]?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()?.let { it.key to it.value }
        return TrackingStats(viewings.size, seasons, modes, circuit, diary.lastOrNull()?.watchedOn)
    }
}
