package com.sana.racedash.data

import java.math.BigDecimal

/**
 * Season-scoped head-to-head model. Sources (live BFF, Ergast archive, OpenF1) are adapted into [H2HSeason] once;
 * everything below is pure so the motorsport semantics can be tested without Android or Firebase.
 *
 * Unavailable is never zero: missing facts stay null/absent and are never turned into a loss, a 0 or an average of 0.
 */
enum class H2HOutcome { CLASSIFIED, RETIRED, NOT_CLASSIFIED, DISQUALIFIED, DID_NOT_START }

/** [position] is only meaningful for [H2HOutcome.CLASSIFIED]; [grid] is the official start slot (null if unknown or pit lane). */
data class H2HEntry(val outcome: H2HOutcome, val position: Int? = null, val grid: Int? = null) {
    val classifiedPosition: Int? get() = position?.takeIf { outcome == H2HOutcome.CLASSIFIED && it > 0 }
    val started: Boolean get() = outcome != H2HOutcome.DID_NOT_START
}

/** [id] is the canonical career-profile identity (never a code or number); [code] is display only. */
data class H2HDriver(val id: String, val name: String, val code: String?, val team: String?)
data class H2HRace(val round: Int, val name: String, val flag: String = "🏁")
/** Official standings row; [points] stays decimal text exactly as published. */
data class H2HStanding(val position: Int, val points: String)

data class H2HSeason(
    val season: Int,
    val drivers: List<H2HDriver>,
    /** Rounds that have race data, in calendar order. */
    val races: List<H2HRace>,
    /** driverId -> round -> race entry. A missing round means "no data", not a result. */
    val results: Map<String, Map<Int, H2HEntry>>,
    /** driverId -> round -> qualifying position (>0). Null when the source has no qualifying data at all. */
    val qualifying: Map<String, Map<Int, Int>>?,
    /** Official standings by driverId. Null when unavailable; never reconstructed from race points. */
    val standings: Map<String, H2HStanding>?
) {
    fun driver(id: String?) = drivers.firstOrNull { it.id == id }

    /** Standings order when official standings exist, otherwise alphabetical; stable and duplicate-free. */
    val ordered: List<H2HDriver> by lazy {
        drivers.distinctBy { it.id }.sortedWith(compareBy<H2HDriver> { standings?.get(it.id)?.position ?: Int.MAX_VALUE }.thenBy { it.name })
    }

    /**
     * Who to pre-select. Official standings when available; otherwise race wins then podiums, so a season without
     * standings still opens on the front-runners. Only used to choose defaults, never shown as a championship order.
     */
    val suggested: List<H2HDriver> by lazy {
        if (standings != null) ordered else {
            fun wins(id: String) = results[id].orEmpty().values.count { it.classifiedPosition == 1 }
            fun podiums(id: String) = results[id].orEmpty().values.count { it.classifiedPosition in 1..3 }
            ordered.sortedWith(compareByDescending<H2HDriver> { wins(it.id) }.thenByDescending { podiums(it.id) }.thenBy { it.name })
        }
    }
}

enum class H2HSide { LEFT, RIGHT }

/** [left]/[right] are decided rounds won; [compared] also counts drawn rounds. */
data class H2HScore(val left: Int, val right: Int, val compared: Int)

data class H2HStats(
    val position: Int? = null, val points: String? = null,
    val starts: Int? = null, val wins: Int? = null, val podiums: Int? = null,
    val bestFinish: Int? = null, val averageFinish: Double? = null, val averageGrid: Double? = null,
    val dnfs: Int? = null, val poles: Int? = null
)

data class H2HRound(val round: Int, val name: String, val flag: String, val left: H2HEntry?, val right: H2HEntry?, val winner: H2HSide?)

data class HeadToHeadComparison(
    val season: Int, val left: H2HDriver, val right: H2HDriver,
    val leftStats: H2HStats, val rightStats: H2HStats,
    val raceScore: H2HScore?, val qualifyingScore: H2HScore?,
    val rounds: List<H2HRound>,
    /** True when the source has no usable qualifying data for this season (shown once, not as rows of dashes). */
    val qualifyingUnavailable: Boolean
)

/** Null when either driver is unknown for the season or both sides are the same identity. */
fun compareHeadToHead(season: H2HSeason, leftId: String, rightId: String): HeadToHeadComparison? {
    val left = season.driver(leftId) ?: return null
    val right = season.driver(rightId) ?: return null
    if (left.id == right.id) return null
    val rounds = season.races.map { it.round }.toSet()
    fun entries(id: String) = season.results[id].orEmpty().filterKeys { it in rounds }
    val poleRounds = polesAreReliable(season)
    val rows = season.races.mapNotNull { race ->
        val l = entries(left.id)[race.round]
        val r = entries(right.id)[race.round]
        if (l == null && r == null) null else H2HRound(race.round, race.name, race.flag, l, r, raceWinner(l, r))
    }
    val qLeft = season.qualifying?.get(left.id).orEmpty().filterKeys { it in rounds }
    val qRight = season.qualifying?.get(right.id).orEmpty().filterKeys { it in rounds }
    val qualifyingRounds = qLeft.keys.intersect(qRight.keys).filter { qLeft.getValue(it) > 0 && qRight.getValue(it) > 0 }
    return HeadToHeadComparison(
        season.season, left, right,
        stats(season, left.id, ::entries, poleRounds), stats(season, right.id, ::entries, poleRounds),
        raceScore = rows.filter { raceRank(it.left) != null && raceRank(it.right) != null }.takeIf { it.isNotEmpty() }?.let { shared ->
            H2HScore(shared.count { it.winner == H2HSide.LEFT }, shared.count { it.winner == H2HSide.RIGHT }, shared.size)
        },
        qualifyingScore = qualifyingRounds.takeIf { it.isNotEmpty() }?.let { shared ->
            H2HScore(shared.count { qLeft.getValue(it) < qRight.getValue(it) }, shared.count { qRight.getValue(it) < qLeft.getValue(it) }, shared.size)
        },
        rounds = rows,
        qualifyingUnavailable = season.qualifying == null || season.qualifying.values.all { it.isEmpty() }
    )
}

/** Lower is better. A classified finisher beats any started non-classified driver; a DNS has no rank (no decision). */
private fun raceRank(entry: H2HEntry?): Int? = when {
    entry == null || !entry.started -> null
    entry.outcome == H2HOutcome.CLASSIFIED -> entry.classifiedPosition
    else -> Int.MAX_VALUE
}

private fun raceWinner(left: H2HEntry?, right: H2HEntry?): H2HSide? {
    val l = raceRank(left) ?: return null
    val r = raceRank(right) ?: return null
    // Two non-classified drivers cannot be ordered from the data: a draw, not an invented order.
    return when { l < r -> H2HSide.LEFT; r < l -> H2HSide.RIGHT; else -> null }
}

/** Poles are only reported when every raced round has an identified pole sitter; otherwise they could be under-counted. */
private fun polesAreReliable(season: H2HSeason): Boolean {
    val q = season.qualifying ?: return false
    val raced = season.races.map { it.round }.toSet()
    if (raced.isEmpty()) return false
    val withPole = q.values.flatMap { rounds -> rounds.filterValues { it == 1 }.keys }.toSet()
    return raced.all { it in withPole }
}

private fun stats(season: H2HSeason, id: String, entries: (String) -> Map<Int, H2HEntry>, polesReliable: Boolean): H2HStats {
    val rows = entries(id).values
    val official = season.standings?.get(id)
    val classified = rows.mapNotNull { it.classifiedPosition }
    val grids = rows.filter { it.started }.mapNotNull { it.grid?.takeIf { g -> g > 0 } }
    val haveRaces = rows.isNotEmpty()
    return H2HStats(
        position = official?.position, points = official?.points,
        starts = if (haveRaces) rows.count { it.started } else null,
        wins = if (haveRaces) classified.count { it == 1 } else null,
        podiums = if (haveRaces) classified.count { it in 1..3 } else null,
        bestFinish = classified.minOrNull(),
        averageFinish = classified.takeIf { it.isNotEmpty() }?.average(),
        averageGrid = grids.takeIf { it.isNotEmpty() }?.average(),
        dnfs = if (haveRaces) rows.count { it.outcome == H2HOutcome.RETIRED } else null,
        poles = if (polesReliable) season.qualifying?.get(id).orEmpty().count { (round, pos) -> pos == 1 && season.races.any { it.round == round } } else null
    )
}

/** Which side is better for a metric; null for ties and whenever either value is unavailable. */
fun betterSide(left: Double?, right: Double?, lowerIsBetter: Boolean): H2HSide? {
    if (left == null || right == null || left == right) return null
    return if ((left < right) == lowerIsBetter) H2HSide.LEFT else H2HSide.RIGHT
}

fun betterSide(left: Int?, right: Int?, lowerIsBetter: Boolean) = betterSide(left?.toDouble(), right?.toDouble(), lowerIsBetter)

/** Points are decimal text; compare numerically, never as strings. */
fun betterPoints(left: String?, right: String?): H2HSide? {
    val l = left?.toBigDecimalOrNull() ?: return null
    val r = right?.toBigDecimalOrNull() ?: return null
    return when { l > r -> H2HSide.LEFT; r > l -> H2HSide.RIGHT; else -> null }
}

/** Defaults: the two best-placed drivers (or the first two alphabetically without official standings). */
fun defaultPair(season: H2HSeason): Pair<String?, String?> = season.suggested.let { it.getOrNull(0)?.id to it.getOrNull(1)?.id }

/** Keeps a still-valid, distinct selection; replaces invalid or duplicated sides with the best remaining drivers. */
fun reconcilePair(season: H2HSeason, left: String?, right: String?): Pair<String?, String?> {
    val valid = season.ordered.map { it.id }.toSet()
    val l = left?.takeIf { it in valid }
    val r = right?.takeIf { it in valid && it != l }
    val fill = season.suggested.map { it.id }
    val newLeft = l ?: fill.firstOrNull { it != r }
    val newRight = r ?: fill.firstOrNull { it != newLeft }
    return newLeft to newRight
}

/** Picking the driver already on the other side swaps the sides instead of producing a same-driver comparison. */
fun selectDriver(season: H2HSeason, side: H2HSide, id: String, left: String?, right: String?): Pair<String?, String?> {
    if (season.driver(id) == null) return left to right
    return if (side == H2HSide.LEFT) (id to (if (right == id) left else right)) else ((if (left == id) right else left) to id)
}

internal fun BigDecimal.displayPoints(): String = stripTrailingZeros().toPlainString()
