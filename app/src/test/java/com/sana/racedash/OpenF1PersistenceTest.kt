package com.sana.racedash

import com.sana.racedash.data.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class OpenF1PersistenceTest {
    @get:Rule val files = TemporaryFolder()
    private fun disk() = OpenF1DiskCache(files.root)
    private val path = "meetings?year=2025"

    @Test fun firstMissSavesDiskAndRamThenFreshOfflineClientReusesDisk() = runBlocking {
        var calls = 0
        val client = OpenF1Client(request = { calls++; 200 to "[{\"value\":7}]" }, pause = {}, disk = disk())
        assertEquals(7, client.get(path).getJSONObject(0).getInt("value"))
        assertEquals(7, client.get(path).getJSONObject(0).getInt("value"))
        assertEquals(1, calls)
        assertNotNull(disk().read(path))
        val offline = OpenF1Client(request = { error("Disk hit must not require network") }, disk = disk())
        assertEquals(7, offline.get(path).getJSONObject(0).getInt("value"))
        disk().remove(path)
        assertEquals(7, offline.get(path).getJSONObject(0).getInt("value"))
    }

    @Test fun refreshBypassesBothCachesAndPersistsFreshValue() = runBlocking {
        var value = 1
        val client = OpenF1Client(request = { 200 to "[{\"value\":$value}]" }, disk = disk())
        client.get(path); value = 2
        assertEquals(2, client.get(path, refresh = true).getJSONObject(0).getInt("value"))
        assertEquals(2, OpenF1Client(request = { error("offline") }, disk = disk()).get(path).getJSONObject(0).getInt("value"))
    }

    @Test fun failedRefreshLeavesKnownGoodDiskBytesAndLaterNormalBrowsingIntact() = runBlocking {
        var networkFails = false
        val client = OpenF1Client(request = { if (networkFails) throw IOException("offline") else 200 to "[{\"value\":1}]" }, pause = {}, disk = disk())
        client.get(path)
        val file = files.root.listFiles()!!.single()
        val before = file.readBytes()
        networkFails = true
        try { client.get(path, refresh = true); fail("Refresh must report failure") } catch (_: IOException) { }
        assertArrayEquals(before, file.readBytes())
        assertEquals(1, client.get(path).getJSONObject(0).getInt("value"))
        assertEquals(1, OpenF1Client(request = { error("offline") }, disk = disk()).get(path).getJSONObject(0).getInt("value"))
    }

    @Test fun emptyErrorsAndMalformedJsonNeverReplaceKnownGoodDisk() = runBlocking {
        disk().write(path, JSONArray("[{\"old\":true}]"))
        val file = files.root.listFiles()!!.single(); val old = file.readBytes()
        for ((status, body) in listOf(404 to "", 200 to "[]", 200 to "[broken", 200 to "{}", 503 to "")) {
            val client = OpenF1Client(request = { status to body }, pause = {}, disk = disk())
            try { client.get(path, refresh = true) } catch (_: Exception) { }
            assertArrayEquals("$status $body", old, file.readBytes())
        }
    }

    @Test fun durableBypassForActiveSeasonNeitherReadsNorWritesDisk() = runBlocking {
        disk().write(path, JSONArray("[{\"value\":1}]"))
        val file = files.root.listFiles()!!.single(); val old = file.readBytes()
        val client = OpenF1Client(request = { 200 to "[{\"value\":2}]" }, disk = disk())
        assertEquals(2, client.get(path, durable = false).getJSONObject(0).getInt("value"))
        assertArrayEquals(old, file.readBytes())
        val current = "championship_drivers?session_key=999"
        client.get(current, durable = false)
        assertNull(disk().read(current))
    }

    @Test fun concurrentSamePathMissesShareOneNetworkRequest() = runBlocking {
        var calls = 0
        val client = OpenF1Client(request = { calls++; delay(30); 200 to "[{\"value\":3}]" }, disk = disk())
        val values = coroutineScope { List(12) { async { client.get(path).getJSONObject(0).getInt("value") } }.awaitAll() }
        assertEquals(List(12) { 3 }, values)
        assertEquals(1, calls)
        assertEquals(3, disk().read(path)!!.getJSONObject(0).getInt("value"))
    }

    @Test fun unrelatedPathsDoNotWaitForAnotherNetworkRequest() = runBlocking {
        val firstEntered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        val client = OpenF1Client(request = { p ->
            if (p == "first") { firstEntered.complete(Unit); release.await() }
            200 to "[{\"value\":1}]"
        }, disk = disk())
        val slow = async { client.get("first") }; firstEntered.await()
        try { withTimeout(1000) { client.get("second") } } finally { release.complete(Unit) }
        slow.await(); Unit
    }

    @Test fun rejectedNormalizedBatchNeverReplacesKnownGoodResponses() = runBlocking {
        disk().write(path, JSONArray("[{\"value\":1}]"))
        val file = files.root.listFiles()!!.single(); val before = file.readBytes()
        val client = OpenF1Client(request = { 200 to "[{\"value\":2}]" }, disk = disk())
        try {
            client.validatedBatch(true) { fetch -> fetch(path, true); throw IllegalArgumentException("Invalid championship") }
            fail("Normalization must fail")
        } catch (_: IllegalArgumentException) { }
        assertArrayEquals(before, file.readBytes())
        assertEquals(1, client.get(path).getJSONObject(0).getInt("value"))
        client.validatedBatch(true) { fetch -> fetch(path, true) }
        assertEquals(2, disk().read(path)!!.getJSONObject(0).getInt("value"))
    }

    @Test fun cacheAndRepositoryConstructionDoNotPrefetch() {
        var calls = 0
        val client = OpenF1Client(request = { calls++; error("No startup network") }, disk = disk())
        HistoricalRepository(client)
        assertEquals(0, calls)
        assertTrue(files.root.listFiles().orEmpty().isEmpty())
    }
}
