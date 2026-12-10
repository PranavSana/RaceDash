package com.sana.racedash.community

import androidx.test.platform.app.InstrumentationRegistry
import com.sana.racedash.data.CatalogCircuit
import com.sana.racedash.data.CatalogRace
import com.sana.racedash.data.RaceCatalogSource
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.Result
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class CommunityDiscoverViewModelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val rated = race(1, 2)
    private val unrated = race(2, 0)

    @Test fun previewFiltersUnratedCoalescesLoadsAndMarksFailedRefreshStale() = runBlocking {
        val pending = CompletableDeferred<List<CommunityRace>>()
        val attempts = AtomicInteger()
        val model = CommunityDiscoverViewModel(MutableStateFlow(Result.Loading), 2022) { year ->
            assertEquals(2022, year)
            when (attempts.incrementAndGet()) {
                1 -> pending.await()
                2 -> error("Connection dropped")
                else -> listOf(unrated)
            }
        }
        instrumentation.runOnMainSync { repeat(3) { model.loadDiscover() } }
        assertEquals(1, attempts.get())
        pending.complete(listOf(rated, unrated))
        val fresh = withTimeout(5_000) { model.rankings.first { it.races.isNotEmpty() } }
        assertEquals(DiscoverRankings(listOf(rated)), fresh)
        instrumentation.runOnMainSync { model.loadDiscover() }
        val stale = withTimeout(5_000) { model.rankings.first { it.stale } }
        assertEquals(listOf(rated), stale.races)
        instrumentation.runOnMainSync { model.loadDiscover() }
        assertEquals(DiscoverRankings(), withTimeout(5_000) { model.rankings.first { it.races.isEmpty() } })
        assertEquals(3, attempts.get())
    }

    @Test fun failedInitialLoadLeavesThePreviewEmpty() {
        val attempts = AtomicInteger()
        val model = CommunityDiscoverViewModel(MutableStateFlow(Result.Loading), 2022) {
            attempts.incrementAndGet()
            error("Connection dropped")
        }
        instrumentation.runOnMainSync { model.loadDiscover() }
        instrumentation.waitForIdleSync()
        assertEquals(1, attempts.get())
        assertEquals(DiscoverRankings(), model.rankings.value)
    }

    private fun race(round: Int, ratingCount: Long) = CommunityRace(
        CatalogRace(RaceIdentity(2022, round), "Grand Prix $round", LocalDate.of(2022, 3, round),
            CatalogCircuit(null, "Circuit", "Location", "Country"), RaceCatalogSource.KAGGLE_LEGACY, true),
        0, 4.1, ratingCount, 0
    )
}
