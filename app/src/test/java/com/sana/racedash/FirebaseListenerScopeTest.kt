package com.sana.racedash

import com.google.firebase.database.RecordingDatabaseReference
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.data.Result
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test

class FirebaseListenerScopeTest {
    private val keys = listOf("calendar", "driverStandings", "constructorStandings", "driverProfiles", "resultsByRound", "lastUpdated")

    @Test fun timestampUpdatesLeaveLargeChildrenUntouchedAndListenersCleanUp() = runBlocking {
        val root = RecordingDatabaseReference()
        val repository = FirebaseRepository(root)
        val flows = listOf(repository.getCalendarFlow(), repository.getStandingsFlow(),
            repository.getConstructorStandingsFlow(), repository.getDriverProfilesFlow(),
            repository.getResultsByRoundFlow(), repository.getLastUpdatedFlow())
        val channels = flows.map { Channel<Any>(Channel.UNLIMITED) }
        val jobs = flows.mapIndexed { i, flow -> launch { flow.collect { channels[i].send(it) } } }
        try {
            withTimeout(5000) { channels.forEach { assertEquals(Result.Loading, it.receive()) } }
            assertFalse("Root must not keep syncing all data", root.synced)
            assertEquals(0, root.attached)
            keys.forEach { assertEquals(1, root.children[it]!!.attached); assertTrue(root.children[it]!!.synced) }
            val fixtures = listOf(
                listOf(mapOf("round" to 1, "raceName" to "Australian Grand Prix", "date" to "2026-03-08T04:00:00")),
                listOf(mapOf("position" to 1, "code" to "NOR", "points" to 25)),
                listOf(mapOf("position" to 1, "name" to "McLaren", "points" to 40)),
                mapOf("NOR" to mapOf("driverNumber" to "1", "teamName" to "McLaren")),
                mapOf("1" to mapOf("raceResults" to listOf(mapOf("position" to 1, "driverCode" to "NOR")))),
                "first"
            )
            keys.forEachIndexed { i, key -> root.children[key]!!.emit(fixtures[i]) }
            val initial = withTimeout(5000) { channels.map { (it.receive() as Result.Success<*>).data } }
            assertEquals("Australian Grand Prix", (initial[0] as List<*>).single().let { (it as Race).name })
            assertEquals("NOR", ((initial[1] as List<*>).single() as com.sana.racedash.data.DriverStanding).driverCode)
            assertEquals("McLaren", ((initial[2] as List<*>).single() as com.sana.racedash.data.ConstructorStanding).teamName)
            assertEquals(setOf("NOR"), (initial[3] as Map<*, *>).keys)
            assertEquals("NOR", ((initial[4] as Map<*, *>)[1] as com.sana.racedash.data.RoundResults).raceResults.single().driverCode)
            assertEquals("first", initial[5])
            root.children["lastUpdated"]!!.emit("second")
            assertEquals(Result.Success("second"), withTimeout(5000) { channels.last().receive() })
            channels.dropLast(1).forEach { assertTrue("Timestamp must not emit another child", it.tryReceive().isFailure) }
            root.children["resultsByRound"]!!.emit(mapOf("1" to mapOf("raceResults" to emptyList<Any>())))
            assertTrue(withTimeout(5000) { channels[4].receive() } is Result.Success<*>)
            listOf(0, 1, 2, 3, 5).forEach { assertTrue(channels[it].tryReceive().isFailure) }
            root.children["driverProfiles"]!!.fail()
            assertTrue(withTimeout(5000) { channels[3].receive() } is Result.Error)
            listOf(0, 1, 2, 4, 5).forEach { assertTrue(channels[it].tryReceive().isFailure) }
        } finally {
            jobs.forEach { it.cancelAndJoin() }
        }
        keys.forEach { assertEquals(root.children[it]!!.attached, root.children[it]!!.removed) }
    }

    @Test fun widgetReadsAttachAndCancelOnlyTheirChild() = runBlocking {
        val root = RecordingDatabaseReference()
        val repository = FirebaseRepository(root)
        val jobs = listOf(launch { repository.getCalendarOnce() }, launch { repository.getNextRaceOnce() },
            launch { repository.getStandingsOnce() }, launch { repository.getConstructorStandingsOnce() })
        yield()
        try {
            assertEquals(0, root.attached)
            assertEquals(2, root.children["calendar"]!!.attached)
            assertEquals(1, root.children["driverStandings"]!!.attached)
            assertEquals(1, root.children["constructorStandings"]!!.attached)
        } finally { jobs.forEach { it.cancelAndJoin() } }
        root.children.values.forEach { assertEquals(it.attached, it.removed) }
    }
}
