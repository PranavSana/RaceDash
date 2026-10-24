package com.sana.racedash

import com.sana.racedash.data.*
import org.junit.Assert.*
import org.junit.Test

class CircuitMediaTest {
    @Test fun distinctCircuitsResolveTheirOwnSeasonSource() {
        val tracks = listOf("Mexico City", "Singapore", "Monte Carlo", "Suzuka", "Catalunya", "Austin")
        val sources = tracks.associate { "2026:$it" to CircuitMedia("https://media.formula1.com/$it.webp") }
        tracks.forEach { track ->
            val media = CircuitMediaRepository.resolve(sources, 2026, track)
            assertEquals(sources["2026:$track"], media)
            assertEquals(CircuitMediaState.IMAGE, circuitMediaState(media.imageUrl))
            assertEquals(CircuitMediaState.OUTLINE, circuitMediaState(media.imageUrl, failed = true))
        }
    }

    @Test fun unknownCircuitAndMissingSeasonNeverBorrowAnotherSeasonsMap() {
        val sources = mapOf("2025:Singapore" to CircuitMedia("https://media.formula1.com/2025.webp"))
        assertNull(CircuitMediaRepository.resolve(sources, 2026, "Singapore").imageUrl)
        assertNull(CircuitMediaRepository.resolve(sources, 2025, "Unknown").imageUrl)
    }

    @Test fun missingInvalidAndFailedImagesAlwaysHaveOutlineState() {
        listOf(null, "", "null", "http://example.com/map.png").forEach {
            assertEquals(CircuitMediaState.OUTLINE, circuitMediaState(it))
        }
        assertEquals(CircuitMediaState.OUTLINE, circuitMediaState("https://media.formula1.com/map.webp", failed = true))
    }

    @Test fun loadingIsNeverReportedAsUnavailable() {
        val media = CircuitMedia("https://media.formula1.com/map.webp")
        // Source index still resolving, and remote image still in flight: both LOADING.
        assertEquals(CircuitMapPhase.LOADING, circuitMapPhase(null))
        assertEquals(CircuitMapPhase.LOADING, circuitMapPhase(media))
    }

    @Test fun successShowsImageAndOnlyRealFailureOrMissingSourceIsUnavailable() {
        val media = CircuitMedia("https://media.formula1.com/map.webp")
        assertEquals(CircuitMapPhase.IMAGE, circuitMapPhase(media, imageSucceeded = true))
        assertEquals(CircuitMapPhase.UNAVAILABLE, circuitMapPhase(media, imageFailed = true))
        assertEquals(CircuitMapPhase.UNAVAILABLE, circuitMapPhase(CircuitMedia(null)))
        assertEquals(CircuitMapPhase.UNAVAILABLE, circuitMapPhase(CircuitMedia("http://example.com/map.png")))
    }
}
