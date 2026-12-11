package com.sana.racedash.data

import com.sana.racedash.Race
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale

internal fun utcRaceDate(start: String): LocalDate {
    if (start.length == 10) return LocalDate.parse(start)
    val value = DateTimeFormatter.ISO_DATE_TIME.parse(start)
    return if (value.isSupported(ChronoField.OFFSET_SECONDS)) {
        OffsetDateTime.from(value).withOffsetSameInstant(ZoneOffset.UTC).toLocalDate()
    } else LocalDate.from(value)
}

/** Shared by the normal archive, current BFF overlay and community projections. */
data class RaceIdentity(val season: Int, val round: Int) {
    init { require(season >= 1950 && round > 0) }
    val id: String get() = String.format(Locale.ROOT, "%04d-%02d-gp", season, round)
    companion object {
        fun parse(id: String): RaceIdentity? {
            val parts = Regex("([0-9]{4})-([0-9]{2,3})-gp").matchEntire(id)?.groupValues ?: return null
            val season = parts[1].toIntOrNull() ?: return null
            val round = parts[2].toIntOrNull() ?: return null
            return if (season >= 1950 && round > 0) RaceIdentity(season, round).takeIf { it.id == id } else null
        }
    }
}

enum class RaceCatalogSource(val marker: String) {
    KAGGLE_LEGACY("kaggle_legacy"), OPENF1("openf1"), BFF("bff"), RTDB_ARCHIVE("rtdb_archive");
    companion object {
        fun fromMarker(marker: String) = entries.firstOrNull { it.marker == marker }
            ?: throw IllegalArgumentException("Unknown race source")
    }
}

data class CatalogCircuit(val ref: String?, val name: String, val location: String, val country: String, val outlineKey: String? = null, val type: String = "")

data class CatalogRace(
    val identity: RaceIdentity, val name: String, val date: LocalDate,
    val circuit: CatalogCircuit, val source: RaceCatalogSource, val completed: Boolean,
    val sourceRaceId: Int? = null, val meetingKey: Int? = null, val raceSessionKey: Int? = null,
    val winnerCode: String? = null, val currentRace: Race? = null
) {
    val id get() = identity.id
    val season get() = identity.season
    val round get() = identity.round
    val decade get() = season / 10 * 10
    val shortName get() = name.removeSuffix(" Grand Prix").removeSuffix(" GP")
    val isSprintWeekend get() = currentRace?.isSprintWeekend == true
}

data class CatalogClassification(
    val id: String, val position: Int?, val positionOrder: Int, val positionText: String?,
    val driverId: Int, val driverRef: String, val driverCode: String?, val driverName: String,
    val constructorId: Int, val constructorRef: String, val constructorName: String,
    val grid: Int?, val points: String?, val laps: Int?, val status: String?, val time: String?,
    val fastestLap: Int?, val fastestLapTime: String?, val fastestLapSpeed: String?
)

data class CatalogSeason(val season: Int, val races: List<CatalogRace>, val classification: Map<String, List<CatalogClassification>> = emptyMap(), val championship: SeasonChampionship? = null, val progressions: Map<ProgressionCategory, ChampionshipProgression> = emptyMap(), val roundResults: Map<Int, RoundResults> = emptyMap())
data class CatalogRaceDetail(val race: CatalogRace, val classification: List<CatalogClassification>, val bffResults: RoundResults? = null)
