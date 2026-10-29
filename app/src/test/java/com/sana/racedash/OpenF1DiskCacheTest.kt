package com.sana.racedash

import com.sana.racedash.data.OpenF1DiskCache
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class OpenF1DiskCacheTest {
    @get:Rule val temporary = TemporaryFolder()
    private val path = "sessions?year=2025&session_name=Race"
    private val filename = "6cab4212c4cfbae7976b92acf328f4663a241891f8ee21989431a5599c2fe841.json"
    private fun payload(value: Int = 1) = JSONArray().put(JSONObject().put("session_key", value))
    private fun envelope(request: String = path): JSONObject = JSONObject()
        .put("schemaVersion", 1).put("path", request).put("fetchedAtEpochMs", 1234L).put("payload", payload())

    @Test fun newInstanceReadsVersionedEnvelopeWithExactKeyAndFractionalValues() {
        val directory = temporary.newFolder()
        val original = JSONArray("""[{"points":99.5,"text_points":"99.50","penalty":-0.5,"name":"Équipe","large":9007199254740991}]""")
        assertTrue(OpenF1DiskCache(directory, clock = { 1234L }).write(path, original))
        val entry = File(directory, filename)
        assertTrue(entry.isFile)
        val saved = JSONObject(entry.readText())
        assertEquals(1, saved.getInt("schemaVersion"))
        assertEquals(path, saved.getString("path"))
        assertEquals(1234L, saved.getLong("fetchedAtEpochMs"))
        val restored = requireNotNull(OpenF1DiskCache(directory).read(path)).getJSONObject(0)
        assertEquals(99.5, restored.getDouble("points"), 0.0)
        assertEquals("99.50", restored.getString("text_points"))
        assertEquals(-0.5, restored.getDouble("penalty"), 0.0)
        assertEquals("Équipe", restored.getString("name"))
        assertEquals(9007199254740991L, restored.getLong("large"))
    }

    @Test fun pathTraversalAndQueryOrderingCannotEscapeOrAliasEntries() {
        val directory = temporary.newFolder()
        val cache = OpenF1DiskCache(directory)
        val paths = listOf("../../outside.json", "drivers?a=1&b=2", "drivers?b=2&a=1", "drivers?name=Équipe")
        paths.forEachIndexed { index, request -> assertTrue(cache.write(request, payload(index))) }
        assertEquals(4, directory.listFiles()!!.size)
        assertTrue(directory.listFiles()!!.all { it.name.matches(Regex("[a-f0-9]{64}\\.json")) })
        paths.forEachIndexed { index, request -> assertEquals(index, cache.read(request)!!.getJSONObject(0).getInt("session_key")) }
        assertFalse(File(directory.parentFile, "outside.json").exists())
    }

    @Test fun corruptIncompatibleAndWrongShapeEntriesAreIndividualSafeMisses() {
        val directory = temporary.newFolder()
        val cache = OpenF1DiskCache(directory)
        assertTrue(cache.write("drivers?session_key=1", payload(9)))
        val badEntries = listOf(
            "{truncated", "[]", envelope().put("schemaVersion", 2).toString(),
            envelope().put("schemaVersion", 1.5).toString(), envelope("another-path").toString(),
            envelope().put("payload", JSONObject()).toString(), envelope().put("payload", JSONArray()).toString(),
            envelope().also { it.remove("payload") }.toString(),
            envelope().put("fetchedAtEpochMs", "invalid").toString()
        )
        badEntries.forEach { bad ->
            File(directory, filename).writeText(bad)
            assertNull(cache.read(path))
            assertFalse(File(directory, filename).exists())
            assertEquals(9, cache.read("drivers?session_key=1")!!.getJSONObject(0).getInt("session_key"))
        }
    }

    @Test fun emptyArrayCannotReplaceKnownGoodEntry() {
        val directory = temporary.newFolder()
        val cache = OpenF1DiskCache(directory)
        assertTrue(cache.write(path, payload()))
        val original = File(directory, filename).readBytes()
        assertFalse(cache.write(path, JSONArray()))
        assertArrayEquals(original, File(directory, filename).readBytes())
    }

    @Test fun failedAtomicReplacementPreservesPreviousBytesAndCleansTemporaryFile() {
        val directory = temporary.newFolder()
        assertTrue(OpenF1DiskCache(directory).write(path, payload()))
        val original = File(directory, filename).readBytes()
        val cache = OpenF1DiskCache(directory, replace = { temporary, target ->
            assertEquals(directory, temporary.parentFile)
            assertEquals(filename, target.name)
            assertEquals(2, JSONObject(temporary.readText()).getJSONArray("payload").getJSONObject(0).getInt("session_key"))
            false
        })
        assertFalse(cache.write(path, payload(2)))
        assertArrayEquals(original, File(directory, filename).readBytes())
        assertEquals(listOf(filename), directory.list()!!.toList())
    }

    @Test fun thrownReplacementFailureIsNonfatalAndKeepsPreviousEntry() {
        val directory = temporary.newFolder()
        assertTrue(OpenF1DiskCache(directory).write(path, payload()))
        val original = File(directory, filename).readBytes()
        assertFalse(OpenF1DiskCache(directory, replace = { _, _ -> throw IOException("disk full") }).write(path, payload(2)))
        assertArrayEquals(original, File(directory, filename).readBytes())
        assertEquals(1, directory.listFiles()!!.size)
    }

    @Test fun oversizedEntryIsSkippedBeforeReplacingOrEvictingKnownGoodData() {
        val directory = temporary.newFolder()
        assertTrue(OpenF1DiskCache(directory).write(path, payload()))
        val original = File(directory, filename).readBytes()
        val cache = OpenF1DiskCache(directory, maxBytes = original.size.toLong())
        assertFalse(cache.write(path, JSONArray().put("x".repeat(original.size * 2))))
        assertArrayEquals(original, File(directory, filename).readBytes())
        assertEquals(1, directory.listFiles()!!.size)
    }

    @Test fun diskAccessLruEvictsOldestEntryAndPreservesUnownedFiles() {
        val directory = temporary.newFolder()
        var now = 10_000L
        val cache = OpenF1DiskCache(directory, clock = { now })
        assertTrue(cache.write("a", payload()))
        now = 20_000L
        assertTrue(cache.write("b", payload()))
        val entrySize = directory.listFiles()!!.maxOf { it.length() }
        val external = temporary.newFile("outside.json").apply { writeText("outside") }
        val unowned = File(directory, "notes.json").apply { writeText("keep") }
        val unownedTemp = File(directory, "unrelated.tmp").apply { writeText("keep temp") }
        val nested = File(directory, "assets").apply { mkdir() }
        File(nested, filename).writeText("keep nested")
        now = 30_000L
        assertNotNull(cache.read("a"))
        now = 40_000L
        val bounded = OpenF1DiskCache(directory, maxBytes = entrySize * 2, clock = { now })
        assertTrue(bounded.write("c", payload()))
        assertNotNull(bounded.read("a"))
        assertNull(bounded.read("b"))
        assertNotNull(bounded.read("c"))
        assertTrue(directory.listFiles()!!.filter { it.name.matches(Regex("[a-f0-9]{64}\\.json")) }.sumOf { it.length() } <= entrySize * 2)
        assertEquals("outside", external.readText())
        assertEquals("keep", unowned.readText())
        assertEquals("keep temp", unownedTemp.readText())
        assertEquals("keep nested", File(nested, filename).readText())
    }

    @Test fun equalAccessTimesEvictByFilenameDeterministically() {
        val directory = temporary.newFolder()
        val cache = OpenF1DiskCache(directory, clock = { 10_000L })
        listOf("a", "b").forEach { assertTrue(cache.write(it, payload())) }
        val existing = directory.listFiles()!!.sortedBy { it.name }
        val expectedEvicted = existing.first()
        val budget = existing.sumOf { it.length() }
        // The new entry is newer, so ties between the original entries decide eviction.
        assertTrue(OpenF1DiskCache(directory, maxBytes = budget, clock = { 20_000L }).write("c", payload()))
        assertFalse(expectedEvicted.exists())
        assertTrue(existing.last().exists())
    }

    @Test fun staleOwnedTemporaryFilesAreCleanedOnlyDuringWrites() {
        val directory = temporary.newFolder()
        val stale = File(directory, "openf1-${filename.removeSuffix(".json")}-123.tmp").apply { writeText("partial"); setLastModified(1L) }
        val recent = File(directory, "openf1-${filename.removeSuffix(".json")}-456.tmp").apply { writeText("active"); setLastModified(172_800_000L) }
        val unrelated = File(directory, "someone-else.tmp").apply { writeText("keep"); setLastModified(1L) }
        val cache = OpenF1DiskCache(directory, clock = { 172_800_000L })
        assertNull(cache.read(path))
        assertTrue(stale.exists())
        assertTrue(cache.write(path, payload()))
        assertFalse(stale.exists())
        assertTrue(recent.exists())
        assertTrue(unrelated.exists())
    }

    @Test fun concurrentSameKeyWritesAcrossInstancesAlwaysProduceCompleteEnvelope() {
        val directory = temporary.newFolder()
        val executor = Executors.newFixedThreadPool(6)
        try {
            val writes = (1..24).map { value -> Callable { OpenF1DiskCache(directory).write(path, payload(value)) } }
            assertTrue(executor.invokeAll(writes).all { it.get(10, TimeUnit.SECONDS) })
            val result = requireNotNull(OpenF1DiskCache(directory).read(path))
            assertTrue(result.getJSONObject(0).getInt("session_key") in 1..24)
            assertEquals(1, directory.listFiles()!!.size)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun removeTargetsOnlyRequestedEntry() {
        val directory = temporary.newFolder()
        val cache = OpenF1DiskCache(directory)
        assertTrue(cache.write(path, payload()))
        assertTrue(cache.write("another", payload(2)))
        cache.remove(path)
        assertNull(cache.read(path))
        assertNotNull(cache.read("another"))
    }

    @Test fun unavailableDirectoryMakesReadWriteAndRemoveNonfatal() {
        val notDirectory = temporary.newFile().apply { writeText("unowned") }
        val cache = OpenF1DiskCache(notDirectory)
        assertNull(cache.read(path))
        assertFalse(cache.write(path, payload()))
        cache.remove(path)
        assertEquals("unowned", notDirectory.readText())
    }

    @Test fun constructorAndMissDoNotCreateStorage() {
        val directory = File(temporary.root, "not-created")
        val cache = OpenF1DiskCache(directory)
        assertFalse(directory.exists())
        assertNull(cache.read(path))
        assertFalse(directory.exists())
    }
}
