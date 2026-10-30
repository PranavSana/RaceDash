package com.sana.racedash.data

import org.json.JSONObject
import java.math.BigDecimal

internal fun parseLegacyProgression(season: CatalogSeason, data: JSONObject, category: ProgressionCategory): ChampionshipProgression {
    require(season.season in 1950..2022 && data.getInt("season") == season.season)
    val source = data.getJSONObject("progression")
    require(source.getInt("schemaVersion") == 1)
    val contested = category == ProgressionCategory.DRIVERS || source.getBoolean("constructorsContested")
    require(source.getBoolean("constructorsContested") == (season.season >= 1958))
    val field = if (category == ProgressionCategory.DRIVERS) "drivers" else "constructors"
    val identities = source.getJSONArray(field).let { rows -> (0 until rows.length()).map { i ->
        val row = rows.getJSONObject(i)
        ProfileIdentity(row.getString("id"),row.getString("name"),if(row.isNull("code")) null else row.getString("code"))
            .also { require(it.id.isNotBlank() && it.name.isNotBlank()) }
    }}
    require(identities.map { it.id }.distinct().size == identities.size)
    val points = identities.associate { it.id to mutableListOf<ProgressionPoint>() }
    val rounds = source.getJSONArray("rounds").let { rows -> (0 until rows.length()).map { i ->
        val row = rows.getJSONObject(i)
        val race = requireNotNull(season.races.singleOrNull { it.round == row.getInt("round") }) { "Unknown progression round" }
        require(race.sourceRaceId == row.getInt("sourceRaceId")) { "Foreign progression race" }
        val seen = mutableSetOf<String>()
        val snapshot = row.getJSONArray(field)
        for (j in 0 until snapshot.length()) {
            val entry = snapshot.getJSONArray(j)
            require(entry.length() == 3)
            val id=entry.getString(0)
            require(seen.add(id) && id in points) { "Unknown or duplicate progression identity" }
            val position=entry.get(1).toString().toBigDecimal().intValueExact().also { require(it > 0) }
            val value=entry.getString(2)
            BigDecimal(value)
            points.getValue(id).add(ProgressionPoint(race.round,value,position))
        }
        require(if (contested) snapshot.length() > 0 else snapshot.length() == 0)
        ProgressionRound(race.round,race.name)
    }}
    require(rounds.map { it.round } == season.races.sortedBy { it.round }.map { it.round }) { "Incomplete progression rounds" }
    val latest=rounds.lastOrNull()?.round
    val series=identities.map { ProgressionSeries(it,points.getValue(it.id).toList()) }
        .sortedWith(compareBy<ProgressionSeries> { it.points.singleOrNull { p -> p.round == latest }?.position ?: Int.MAX_VALUE }.thenBy { it.identity.id })
    require(contested || series.isEmpty())
    return ChampionshipProgression(season.season,category,rounds,series,true,contested)
}
