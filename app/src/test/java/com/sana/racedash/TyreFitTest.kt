package com.sana.racedash

import com.sana.racedash.data.DriverLapTimes
import com.sana.racedash.data.PitStopData
import com.sana.racedash.data.StintData
import org.junit.Assert.*
import org.junit.Test

class TyreFitTest {
    private val fuel = -0.03
    private val wear = mapOf("SOFT" to 0.08, "MEDIUM" to 0.04, "HARD" to 0.02)
    private val offset = mapOf("SOFT" to -0.6, "MEDIUM" to 0.0, "HARD" to 0.5)
    private val car = mapOf("AAA" to 90.0, "BBB" to 90.4, "CCC" to 89.8, "DDD" to 90.9)

    /** (driver, compound, firstLap, lastLap) — every stint starts on new tyres (age 0). */
    private val plan = listOf(
        listOf("AAA", "SOFT", 1, 15), listOf("AAA", "HARD", 16, 50),
        listOf("BBB", "MEDIUM", 1, 25), listOf("BBB", "SOFT", 26, 50),
        listOf("CCC", "HARD", 1, 20), listOf("CCC", "MEDIUM", 21, 50),
        listOf("DDD", "SOFT", 1, 12), listOf("DDD", "MEDIUM", 13, 38), listOf("DDD", "HARD", 39, 50)
    )

    private fun stints() = plan.mapIndexed { i, (d, c, a, b) ->
        StintData(driverCode = d as String, compound = c as String, lapStart = a as Int, lapEnd = b as Int, tyreAge = 0, stintNumber = i % 3 + 1)
    }

    private fun laps(outlierAt: Pair<String, Int>? = null): List<DriverLapTimes> = car.keys.map { d ->
        val times = MutableList(50) { 0.0 }
        plan.filter { it[0] == d }.forEach { (_, c, a, b) ->
            for (lap in (a as Int)..(b as Int)) {
                val age = lap - a
                times[lap - 1] = car.getValue(d) + offset.getValue(c as String) + fuel * (lap - 25) + wear.getValue(c) * age
            }
        }
        if (outlierAt?.first == d) times[outlierAt.second - 1] += 5.0
        DriverLapTimes(d, "Team", times)
    }

    @Test fun recoversFuelAndWearSlopesFromNoiselessData() {
        val fit = fitTyreModel(stints(), laps())!!
        assertEquals(fuel, fit.fuelPerLap, 1e-6)
        wear.forEach { (c, w) -> assertEquals("wear $c", w, fit.compounds.single { it.compound == c }.wearPerLap, 1e-6) }
        assertEquals(4, fit.drivers)
        assertEquals(0, fit.dropped)
        assertEquals(fit.reference, fit.compounds.maxByOrNull { it.samples }!!.compound)
    }

    @Test fun compoundOffsetsAreRelativeToTheReferenceCompound() {
        val fit = fitTyreModel(stints(), laps())!!
        val ref = fit.reference
        fit.compounds.forEach { cf ->
            if (cf.compound != ref) {
                // inputs are centred, so the offset is the compound gap evaluated at the samples' mean tyre age
                val expected = offset.getValue(cf.compound) - offset.getValue(ref) + (wear.getValue(cf.compound) - wear.getValue(ref)) * fit.tyreAgeCenter
                assertEquals(expected, cf.offset, 1e-6)
            }
            else assertEquals(0.0, cf.offset, 0.0)
        }
    }

    @Test fun residualFilterDropsAnOutlierAndRefits() {
        val fit = fitTyreModel(stints(), laps(outlierAt = "BBB" to 10))!!
        assertEquals(1, fit.dropped)
        assertEquals(fuel, fit.fuelPerLap, 1e-6)
        assertTrue(fit.scale < 1e-6)
    }

    @Test fun aReportedPitStopInsideAStintExcludesBothAffectedLapsBeforeFitting() {
        val baseline = fitTyreModel(stints(), laps())!!
        val withStop = fitTyreModel(stints(), laps(outlierAt = "BBB" to 10), listOf(PitStopData(driverCode = "BBB", lap = 10)))!!
        assertEquals(baseline.samples - 2, withStop.samples)
        assertEquals(0, withStop.dropped)
        assertEquals(fuel, withStop.fuelPerLap, 1e-6)
    }

    @Test fun collinearFuelAndAgeGivesNoFit() {
        val stints = listOf("AAA", "BBB").map { StintData(driverCode = it, compound = "SOFT", lapStart = 1, lapEnd = 40, tyreAge = 0) }
        val laps = listOf("AAA", "BBB").map { d -> DriverLapTimes(d, "T", List(40) { 90.0 + 0.05 * it }) }
        assertNull(fitTyreModel(stints, laps))
    }

    @Test fun tooFewSamplesOrMissingStintsGiveNoFit() {
        assertNull(fitTyreModel(stints(), emptyList()))
        assertNull(fitTyreModel(emptyList(), laps()))
        val short = listOf(StintData(driverCode = "AAA", compound = "SOFT", lapStart = 1, lapEnd = 12, tyreAge = 0))
        assertNull(fitTyreModel(short, listOf(DriverLapTimes("AAA", "T", List(12) { 90.0 + it * 0.01 }))))
    }

    @Test fun compoundNormalisationKeepsOnlyDrySlicks() {
        assertEquals("SOFT", normalizeCompound(" soft "))
        assertEquals("MEDIUM", normalizeCompound("Medium"))
        assertEquals("HARD", normalizeCompound("HARD"))
        listOf("INTERMEDIATE", "WET", "UNKNOWN", "", "TEST_UNKNOWN").forEach { assertNull(it, normalizeCompound(it)) }
    }

    @Test fun wetStintsNeverEnterTheDryFit() {
        val withWet = stints() + StintData(driverCode = "AAA", compound = "WET", lapStart = 51, lapEnd = 60, tyreAge = 0)
        val extended = laps().map { if (it.driverCode == "AAA") it.copy(laps = it.laps + List(10) { 120.0 }) else it }
        val fit = fitTyreModel(withWet, extended)!!
        assertEquals(fuel, fit.fuelPerLap, 1e-6)
    }
}
