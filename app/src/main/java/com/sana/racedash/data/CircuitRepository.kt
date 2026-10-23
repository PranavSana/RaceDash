package com.sana.racedash.data

import com.sana.racedash.Race

data class CircuitDetails(
    val laps: Int,
    val lengthKm: Double,
    /** First year a Formula 1 World Championship race was held at this circuit. */
    val firstF1Year: Int
)

/**
 * Static circuit facts OpenF1 doesn't provide, keyed by OpenF1 `meeting_key`.
 * Keying by meeting (not round number) keeps the data correct when the calendar
 * is reshuffled — e.g. the Bahrain GP rescheduled to Sepang as round 16.
 */
object CircuitRepository {
    /** OpenF1's renamed Barcelona asset is a 404; the CDN still calls this layout Spain. */
    fun imageUrl(source: String): String {
        val tracks = "https://media.formula1.com/content/dam/fom-website/2018-redesign-assets/Track%20icons%204x3/"
        return if (source == "${tracks}Barcelona-Catalunya%20carbon.png") "${tracks}Spain%20carbon.png" else source
    }

    private val circuitDetails = mapOf(
        1279 to CircuitDetails(58, 5.278, 1996),   // Australia — Albert Park
        1280 to CircuitDetails(56, 5.451, 2004),   // China — Shanghai
        1281 to CircuitDetails(53, 5.807, 1987),   // Japan — Suzuka
        1284 to CircuitDetails(57, 5.412, 2022),   // Miami
        1285 to CircuitDetails(70, 4.361, 1978),   // Canada — Montréal
        1286 to CircuitDetails(78, 3.337, 1950),   // Monaco
        1287 to CircuitDetails(66, 4.657, 1991),   // Barcelona-Catalunya
        1288 to CircuitDetails(71, 4.318, 1970),   // Austria — Red Bull Ring
        1289 to CircuitDetails(52, 5.891, 1950),   // Britain — Silverstone
        1290 to CircuitDetails(44, 7.004, 1950),   // Belgium — Spa-Francorchamps
        1291 to CircuitDetails(70, 4.381, 1986),   // Hungary — Hungaroring
        1292 to CircuitDetails(72, 4.259, 1952),   // Netherlands — Zandvoort
        1293 to CircuitDetails(53, 5.793, 1950),   // Italy — Monza
        1294 to CircuitDetails(57, 5.416, 2026),   // Spain — Madrid (Madring)
        1295 to CircuitDetails(51, 6.003, 2016),   // Azerbaijan — Baku
        1308 to CircuitDetails(57, 5.543, 1999),   // Bahrain GP in Malaysia — Sepang
        1296 to CircuitDetails(62, 4.940, 2008),   // Singapore — Marina Bay (2023+ layout)
        1297 to CircuitDetails(56, 5.513, 2012),   // United States — COTA
        1298 to CircuitDetails(71, 4.304, 1963),   // Mexico City — Hermanos Rodríguez
        1299 to CircuitDetails(71, 4.309, 1973),   // São Paulo — Interlagos
        1300 to CircuitDetails(50, 6.201, 2023),   // Las Vegas
        1301 to CircuitDetails(57, 5.419, 2021),   // Qatar — Lusail
        1302 to CircuitDetails(58, 5.281, 2009)    // Abu Dhabi — Yas Marina
    )

    fun getDetails(meetingKey: Int): CircuitDetails? = circuitDetails[meetingKey]

    fun enrich(race: Race): Race {
        val withArtwork = race.copy(circuitImageUrl = imageUrl(race.circuitImageUrl))
        val details = getDetails(race.meetingKey) ?: return withArtwork
        return withArtwork.copy(
            laps = details.laps,
            circuitLengthKm = details.lengthKm,
            firstRaceYear = details.firstF1Year
        )
    }
}
