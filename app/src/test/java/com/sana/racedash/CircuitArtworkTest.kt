package com.sana.racedash

import com.sana.racedash.data.CircuitRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class CircuitArtworkTest {
    private val cdn = "https://media.formula1.com/content/dam/fom-website/2018-redesign-assets/Track%20icons%204x3/"

    private fun race(url: String, meeting: Int = 1287) = Race(
        7, "Barcelona Grand Prix", "Barcelona", "Spain", "Barcelona", "Catalunya",
        0, 0.0, 0, LocalDateTime.of(2026, 6, 14, 13, 0), 0, "2026-06-14",
        false, "", 0, "🇪🇸", 7, meetingKey = meeting, circuitImageUrl = url
    )

    @Test fun brokenBarcelonaArtworkUsesExistingSpainAsset() {
        assertEquals(cdn + "Spain%20carbon.png",
            CircuitRepository.enrich(race(cdn + "Barcelona-Catalunya%20carbon.png")).circuitImageUrl)
    }

    @Test fun validAndMissingArtworkArePreserved() {
        for (url in listOf(cdn + "Spain%20carbon.png", cdn + "Singapore%20carbon.png", "")) {
            assertEquals(url, CircuitRepository.enrich(race(url)).circuitImageUrl)
        }
    }

    @Test fun historicalMeetingWithoutStaticFactsStillGetsWorkingArtwork() {
        val source = cdn + "Barcelona-Catalunya%20carbon.png"
        assertEquals(cdn + "Spain%20carbon.png", CircuitRepository.imageUrl(source))
        assertEquals(cdn + "Spain%20carbon.png",
            CircuitRepository.enrich(race(source, meeting = 9999)).circuitImageUrl)
        val unrelated = "https://example.com/Barcelona-Catalunya%20carbon.png"
        assertEquals(unrelated, CircuitRepository.imageUrl(unrelated))
    }
}
