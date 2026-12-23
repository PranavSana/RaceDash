package com.sana.racedash.ui.share

import com.sana.racedash.data.fmt
import com.sana.racedash.DashboardStanding
import com.sana.racedash.DeepLink
import com.sana.racedash.DeepLinkTarget
import com.sana.racedash.Race
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.FastestLapData
import com.sana.racedash.data.H2HSide
import com.sana.racedash.data.HeadToHeadComparison
import com.sana.racedash.data.RaceResult
import com.sana.racedash.data.betterPoints
import com.sana.racedash.data.betterSide
import com.sana.racedash.formatTeamPoints

/*
 * Card inputs are plain data mapped from models the app already trusts. Nothing here reads a repository and nothing is
 * recalculated: a missing value stays null (and is omitted by the card), never becoming 0 or a placeholder.
 */

/** Short caption sent with a race card: the existing race text and canonical link, exactly as configured. */
fun raceShareCaption(race: Race): String =
    DeepLink.shareText(DeepLinkTarget.Race(RaceIdentity(race.raceDateTime.year, race.round)), race.name)

/* ───────── Race result (podium) ───────── */

data class SharePodiumRow(val position: Int, val code: String, val name: String, val team: String)

data class RaceResultShareData(
    val season: Int, val raceName: String, val round: Int, val podium: List<SharePodiumRow>, val fastestLap: String?
) {
    val kicker get() = "$season · Round $round"
}

/** The real top classified finishers in order (max 3). Null when no classified result exists, so no card is offered. */
fun raceResultShareData(race: Race, results: List<RaceResult>, fastestLap: FastestLapData?): RaceResultShareData? {
    val podium = results.filter { it.isClassifiedFinish && it.position in 1..3 }
        .sortedBy { it.position }.distinctBy { it.position }
        .map { SharePodiumRow(it.position, it.driverCode, it.driverName, it.team) }
    if (podium.isEmpty()) return null
    return RaceResultShareData(race.raceDateTime.year, race.name, race.round, podium,
        fastestLap?.takeIf { it.driverName.isNotBlank() && it.lapTime.isNotBlank() }?.let { "${it.driverName} · ${it.lapTime}" })
}

/* ───────── Driver result ───────── */

data class DriverResultShareData(
    val season: Int, val raceName: String, val round: Int,
    /** "P2" for a classified finish; otherwise the actual status (DNF, DSQ, DNS, NC) — never an invented position. */
    val hero: String, val driverName: String, val team: String,
    val started: String?, val finished: String, val positionsGained: Int?, val points: Double?, val fastestLap: String?
) {
    val kicker get() = "$raceName · $season"
}

fun driverResultShareData(race: Race, result: RaceResult, points: Double?, fastestLaps: List<FastestLapData>): DriverResultShareData {
    val classified = result.isClassifiedFinish && result.position > 0
    val grid = result.grid.takeIf { it > 0 } // 0 means unknown/pit lane, not "P0"
    val label = if (classified) "P${result.position}" else result.status
    return DriverResultShareData(
        race.raceDateTime.year, race.name, race.round, label, result.driverName, result.team,
        started = grid?.let { "P$it" },
        finished = label,
        positionsGained = if (classified && grid != null) grid - result.position else null,
        points = points,
        fastestLap = fastestLaps.firstOrNull { it.driverCode.equals(result.driverCode, true) && it.lapTime.isNotBlank() }?.lapTime
    )
}

/* ───────── Head to head ───────── */

data class ShareMetric(val label: String, val left: String?, val right: String?, val better: H2HSide?)

data class HeadToHeadShareData(
    val season: Int, val left: ShareSide, val right: ShareSide,
    /** Race H2H score as decided rounds won; null when the comparison has none. */
    val raceScore: Pair<Int, Int>?, val raceScoreCaption: String?, val metrics: List<ShareMetric>
)

data class ShareSide(val code: String, val name: String, val team: String?)

/** Consumes the already-computed comparison; picks the few rows that read well and drops rows with nothing on either side. */
fun headToHeadShareData(c: HeadToHeadComparison): HeadToHeadShareData {
    val l = c.leftStats; val r = c.rightStats
    fun pos(v: Int?) = v?.let { "P$it" }
    fun dec(v: Double?) = v?.let { "%.1f".fmt(it) }
    val all = listOf(
        ShareMetric("Championship", pos(l.position), pos(r.position), betterSide(l.position, r.position, lowerIsBetter = true)),
        ShareMetric("Points", l.points, r.points, betterPoints(l.points, r.points)),
        ShareMetric("Wins", l.wins?.toString(), r.wins?.toString(), betterSide(l.wins, r.wins, lowerIsBetter = false)),
        ShareMetric("Podiums", l.podiums?.toString(), r.podiums?.toString(), betterSide(l.podiums, r.podiums, lowerIsBetter = false)),
        ShareMetric("Qualifying H2H", c.qualifyingScore?.left?.toString(), c.qualifyingScore?.right?.toString(),
            c.qualifyingScore?.let { betterSide(it.left, it.right, lowerIsBetter = false) }),
        ShareMetric("Avg finish", dec(l.averageFinish), dec(r.averageFinish), betterSide(l.averageFinish, r.averageFinish, lowerIsBetter = true))
    ).filter { it.left != null || it.right != null }
    return HeadToHeadShareData(
        c.season,
        ShareSide(code(c.left.code, c.left.name), c.left.name, c.left.team), ShareSide(code(c.right.code, c.right.name), c.right.name, c.right.team),
        c.raceScore?.let { it.left to it.right },
        c.raceScore?.let { "Race H2H · ${it.compared} ${if (it.compared == 1) "race" else "races"}" },
        all.take(5)
    )
}

private fun code(code: String?, name: String) = code ?: name.substringAfterLast(' ').take(3).uppercase()

/* ───────── Championship snapshot ───────── */

data class ChampionshipRow(val position: Int, val name: String, val team: String, val points: String, val gap: String?)

data class ChampionshipShareData(val season: Int, val title: String, val rows: List<ChampionshipRow>, val footer: String?)

/** Official standings exactly as held; the gap is plain arithmetic on two official point totals. Null when there is no standing. */
fun driversChampionshipShareData(season: Int, standings: List<DashboardStanding>, completedRounds: Int, totalRounds: Int): ChampionshipShareData? {
    val top = standings.filter { it.position > 0 }.sortedBy { it.position }.distinctBy { it.position }.take(3)
    val leader = top.firstOrNull() ?: return null
    return ChampionshipShareData(
        season, "Drivers’ Championship",
        top.map { s ->
            ChampionshipRow(s.position, "${s.firstName} ${s.lastName}".trim(), s.constructorName, formatTeamPoints(s.points),
                gap = (leader.points - s.points).takeIf { s.position != leader.position && it > 0f }?.let { "−" + formatTeamPoints(it) })
        },
        footer = if (totalRounds > 0) "After round $completedRounds of $totalRounds" else null
    )
}
