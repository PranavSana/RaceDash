package com.sana.racedash.data

import com.google.firebase.database.DataSnapshot

data class RaceGapPoint(val lap: Int, val seconds: Double?, val lapped: String?)
data class RaceGapSeries(val driverCode: String, val points: List<RaceGapPoint>)
data class DriverLapLead(val driverCode: String, val laps: Int)
data class DriverOvertakes(val driverCode: String, val gained: Int, val lost: Int)
data class PenaltyEvent(val kind: String, val message: String, val driverCode: String, val lap: Int?, val phase: Int?)
data class PenaltyDigest(val timePenalties: Int, val lapDeletions: Int, val events: List<PenaltyEvent>)
data class SectorDelta(val sector: Int, val seconds: Double)
data class QualifyingLap(val driverCode: String, val phase: Int, val lap: Int, val duration: Double, val sectors: List<SectorDelta>)
data class PoleSector(val sector: Int, val segments: List<Int>)
data class SpeedSample(val metres: Int, val speed: Float, val throttle: Float?)
data class SpeedTrace(val driverCode: String, val points: List<SpeedSample>)
data class QualifyingAnalysis(
    val phaseLaps: List<QualifyingLap>, val poleSectors: List<PoleSector>,
    val speedTraces: List<SpeedTrace>, val events: List<PenaltyEvent>,
    val sectorBests: List<SectorBest>, val topSpeeds: List<TopSpeed>,
    val trackTemperature: Double?, val wasWet: Boolean?
)
data class PracticeRun(val driverCode: String, val compound: String, val laps: Int,
    val medianSeconds: Double, val lapTimes: List<Double>)
data class PracticePace(val session: String, val drivers: List<PracticeRun>)

private fun DataSnapshot.text(name: String): String = (child(name).value as? String).orEmpty()
private fun DataSnapshot.number(name: String): Number? = child(name).value as? Number
private fun DataSnapshot.integer(name: String): Int? = number(name)?.toInt()
private fun DataSnapshot.decimal(name: String): Double? = number(name)?.toDouble()?.takeIf { it.isFinite() }

internal fun parseRaceGaps(snap: DataSnapshot) = snap.children.mapNotNull { series ->
    val code = series.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
    val points = series.child("points").children.mapNotNull point@{ row ->
        val lap = row.integer("lap")?.takeIf { it > 0 } ?: return@point null
        val seconds = row.decimal("seconds")
        val lapped = row.text("lapped").takeIf { it.isNotBlank() }
        if (seconds != null || lapped != null) RaceGapPoint(lap, seconds, lapped) else null
    }.sortedBy { it.lap }
    RaceGapSeries(code, points).takeIf { points.isNotEmpty() }
}

internal fun parseLapsLed(snap: DataSnapshot) = snap.children.mapNotNull { row ->
    val code = row.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
    row.integer("laps")?.takeIf { it > 0 }?.let { DriverLapLead(code, it) }
}

internal fun parseOvertakeBreakdown(snap: DataSnapshot) = snap.children.mapNotNull { row ->
    val code = row.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
    DriverOvertakes(code, row.integer("gained") ?: 0, row.integer("lost") ?: 0)
}

private fun parsePenaltyEvents(snap: DataSnapshot) = snap.children.mapNotNull { row ->
    val kind = row.text("kind").takeIf { it.isNotBlank() } ?: return@mapNotNull null
    PenaltyEvent(kind, row.text("message"), row.text("driverCode"), row.integer("lap"), row.integer("phase"))
}

internal fun parsePenaltyDigest(snap: DataSnapshot): PenaltyDigest? = if (!snap.exists()) null else
    PenaltyDigest(snap.integer("timePenalties") ?: 0, snap.integer("lapDeletions") ?: 0, parsePenaltyEvents(snap.child("events")))

internal fun parseQualifying(snap: DataSnapshot): QualifyingAnalysis? {
    if (!snap.exists()) return null
    val laps = snap.child("phaseLaps").children.mapNotNull { row ->
        val code = row.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val phase = row.integer("phase")?.takeIf { it in 1..3 } ?: return@mapNotNull null
        val lap = row.integer("lap") ?: return@mapNotNull null
        val duration = row.decimal("duration") ?: return@mapNotNull null
        QualifyingLap(code, phase, lap, duration, row.child("sectors").children.mapNotNull sector@{
            SectorDelta(it.integer("sector") ?: return@sector null, it.decimal("delta") ?: return@sector null)
        })
    }
    val segments = snap.child("poleSegments").children.mapNotNull { row ->
        val sector = row.integer("sector") ?: return@mapNotNull null
        PoleSector(sector, row.child("values").children.mapNotNull { (it.value as? Number)?.toInt() })
    }
    val traces = snap.child("speedTraces").children.mapNotNull { row ->
        val code = row.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        SpeedTrace(code, row.child("points").children.mapNotNull point@{
            SpeedSample(it.integer("metres") ?: return@point null, it.decimal("speed")?.toFloat() ?: return@point null,
                it.decimal("throttle")?.toFloat())
        }).takeIf { it.points.size > 1 }
    }
    val bests = snap.child("sectorBests").children.mapNotNull { row ->
        SectorBest(row.text("driverCode"), row.text("team"), row.decimal("s1") ?: return@mapNotNull null,
            row.decimal("s2") ?: return@mapNotNull null, row.decimal("s3") ?: return@mapNotNull null,
            row.decimal("ideal") ?: return@mapNotNull null)
    }
    val speeds = snap.child("topSpeeds").children.map { row ->
        TopSpeed(row.text("driverCode"), row.text("team"), row.integer("speedTrap") ?: 0,
            row.integer("i1") ?: 0, row.integer("i2") ?: 0)
    }
    val weather = snap.child("weather")
    return QualifyingAnalysis(laps, segments, traces, parsePenaltyEvents(snap.child("deletions")), bests, speeds,
        weather.decimal("maxTrackTemp")?.takeIf { it > 0 }, weather.child("wasWetRace").value as? Boolean)
}

internal fun parsePracticePace(snap: DataSnapshot): PracticePace? {
    val rows = snap.child("drivers").children.mapNotNull { row ->
        val code = row.text("driverCode").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val laps = row.integer("laps")?.takeIf { it >= 6 } ?: return@mapNotNull null
        PracticeRun(code, row.text("compound"), laps, row.decimal("medianSeconds") ?: return@mapNotNull null,
            row.child("lapTimes").children.mapNotNull { (it.value as? Number)?.toDouble()?.takeIf(Double::isFinite) })
    }
    return PracticePace(snap.text("session"), rows).takeIf { rows.isNotEmpty() }
}
