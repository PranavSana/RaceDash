package com.sana.racedash.widget

import com.sana.racedash.DeepLinkTarget
import com.sana.racedash.SessionStatus
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.RoundResults

/**
 * Latest completed Grand Prix classification for the Last Race Podium / Top Results widgets.
 * Follows the recovered P1T behaviour (REA 2 / widgets-and-network.md F-043/F-044): podium = numeric classification
 * positions 1–3 sorted ascending; top results sorted by numeric position with 99 as the fallback for unparsable ranks.
 * [rows] holds the whole sorted classification (bounded to [MAX_ROWS]); the Last Session widget is unaffected.
 */
data class WidgetLastRace(val raceId: Int, val round: Int, val event: String, val date: Long, val rows: List<WidgetResult>) {
    fun podium(): List<WidgetResult> = rows.filter { (it.rank ?: 0) in 1..3 }.sortedBy { it.rank }
    fun hasFullPodium(): Boolean = podium().map { it.rank }.toSet() == setOf(1, 2, 3)
    fun topResults(count: Int): List<WidgetResult> = rows.sortedBy { it.rank ?: UNRANKED }.take(count)

    companion object {
        const val MAX_ROWS = 20
        const val UNRANKED = 99
    }
}

private fun raceRows(rows: List<RaceResult>): List<WidgetResult> = rows
    .filter { it.driverName.isNotBlank() || it.driverCode.isNotBlank() }
    .map { row ->
        val rank = row.position.takeIf { it > 0 && row.isClassifiedFinish }
        val value = if (row.isClassifiedFinish) row.time.takeIf { it.isNotBlank() } else row.status
        WidgetResult(rank, row.driverName, row.driverCode, row.team, value)
    }
    .sortedBy { it.rank ?: WidgetLastRace.UNRANKED }
    .take(WidgetLastRace.MAX_ROWS)

/**
 * The newest Grand Prix whose *Race* session has completed and whose published race classification names a winner.
 * Cancelled/postponed events are skipped; a completed race with no or provisional (winner-less) rows falls back to the
 * previous trustworthy race — the widget always names the race it shows. Qualifying/practice data is never consulted.
 */
internal fun latestWidgetRace(races: List<WidgetRace>, results: Map<Int, RoundResults>, now: Long): WidgetLastRace? =
    races.filter { it.status != SessionStatus.CANCELLED && it.status != SessionStatus.POSTPONED }
        .mapNotNull { race ->
            val session = race.sessions.firstOrNull { it.name.equals("Race", true) } ?: return@mapNotNull null
            if (widgetSessionStatus(session, now) != SessionStatus.COMPLETED) return@mapNotNull null
            val rows = raceRows(results[race.round]?.raceResults.orEmpty())
            if (rows.none { it.rank == 1 }) return@mapNotNull null
            session.start to WidgetLastRace(race.id, race.round, race.name, session.start, rows)
        }
        .maxByOrNull { it.first }?.second

internal fun lastRaceTarget(kind: WidgetKind, season: Int, last: WidgetLastRace?): DeepLinkTarget? =
    if (kind == WidgetKind.LAST_RACE_PODIUM || kind == WidgetKind.LAST_RACE_TOP_RESULTS) last?.let { DeepLinkTarget.Race(RaceIdentity(season, it.round)) } else null
