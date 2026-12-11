package com.sana.racedash.data

import java.math.BigDecimal
import com.sana.racedash.DashboardStanding

/** BFF fetch_championship_swing copies OpenF1 points_current; pointsGained includes sprint context and is never added here. */
internal fun currentDriverProgression(season: CatalogSeason, results: Map<Int, RoundResults>, championship: SeasonChampionship?, resolver: ProfileIdentityResolver): ChampionshipProgression {
    require(season.races.all { it.source == RaceCatalogSource.BFF || it.source == RaceCatalogSource.RTDB_ARCHIVE })
    val completed = season.races.filter { it.completed }.sortedBy { it.round }
    val identities = linkedMapOf<String,ProfileIdentity>()
    val points = linkedMapOf<String,MutableList<ProgressionPoint>>()
    val officialOrder = championship?.takeIf { it.season == season.season }?.drivers.orEmpty().associate { row -> resolver.driver(row.name).id to row.position }
    completed.forEach { race ->
        val seen = mutableSetOf<String>()
        results[race.round]?.championshipSwing?.drivers.orEmpty().filter { it.hasSnapshot && it.pointsCurrent.isFinite() && it.driverName.isNotBlank() && !it.driverName.matches(Regex("Driver \\d+")) }.forEach { row ->
            val identity=resolver.driver(row.driverName)
            require(seen.add(identity.id)) { "Duplicate current championship identity" }
            identities[identity.id]=identity.copy(code=row.driverCode.takeIf { it.isNotBlank() })
            val position=officialOrder[identity.id].takeIf { championship?.snapshotRound == race.round }
            points.getOrPut(identity.id) { mutableListOf() }.add(ProgressionPoint(race.round,BigDecimal(row.pointsCurrent.toString()).stripTrailingZeros().toPlainString(),position))
        }
    }
    if (identities.isNotEmpty() && officialOrder.isEmpty()) return ChampionshipProgression(season.season, ProgressionCategory.DRIVERS,
        completed.map { ProgressionRound(it.round,it.name) }, emptyList(), completed=false,
        message="Current championship order is unavailable. Point snapshots are preserved; try again when standings are available.")
    val series=identities.values.map { ProgressionSeries(it,points.getValue(it.id)) }
        .sortedWith(compareBy<ProgressionSeries> { officialOrder[it.identity.id] ?: Int.MAX_VALUE }.thenBy { it.identity.id })
    val missing = completed.count { race -> results[race.round]?.championshipSwing?.drivers?.none { it.hasSnapshot } != false }
    return ChampionshipProgression(season.season,ProgressionCategory.DRIVERS,completed.map { ProgressionRound(it.round,it.name) },series,
        completed=championship?.completed == true,
        message=when {
            series.isEmpty() -> "Official driver point snapshots are not available yet."
            missing > 0 -> "Some round snapshots are unavailable. Gaps are left unfilled. Round positions are unavailable from this feed."
            else -> "Points are official post-race snapshots. Round positions are unavailable from this feed."
        })
}

/** Current classification orders defaults; it carries no historical per-round rank attribution. */
internal fun bffProgressionOrder(season: Int, standings: List<DashboardStanding>, completed: Boolean): SeasonChampionship =
    SeasonChampionship(season, completed, standings.filter { it.position > 0 }.map { row ->
        ChampionshipStanding(row.driverCode, row.position, "${row.firstName} ${row.lastName}".trim(), row.driverCode,
            row.constructorName, BigDecimal(row.points.toString()).stripTrailingZeros().toPlainString())
    }.sortedBy { it.position }, emptyList())
