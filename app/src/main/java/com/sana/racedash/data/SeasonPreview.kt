package com.sana.racedash.data

import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

internal data class PreviewSession(val name: String, val start: Instant)

internal data class PreviewEvent(
    val key: Int, val name: String, val testing: Boolean, val circuit: String, val country: String,
    val offset: Int?, val start: Instant, val sessions: List<PreviewSession>
) {
    val race get() = sessions.firstOrNull { it.name == "Race" }
    val sprint get() = sessions.any { it.name == "Sprint" }
}

internal data class SeasonPreview(val year: Int, val events: List<PreviewEvent>) {
    val rounds = events.filterNot { it.testing }
    val tests = events.filter { it.testing }
}

internal fun parseSeasonPreview(json: JSONObject): SeasonPreview {
    val year = json.getInt("year")
    val events = json.getJSONArray("events")
    val rows = List(events.length()) { i ->
        val row = events.getJSONObject(i)
        val sessions = row.optJSONArray("sessions")
        PreviewEvent(
            row.getInt("key"), row.getString("name"), row.getBoolean("testing"),
            row.optString("circuit"), row.optString("country"), parseGmtOffsetSeconds(row.optString("offset"))?.takeIf { it in -64800..64800 },
            OffsetDateTime.parse(row.getString("start")).toInstant(),
            List(sessions?.length() ?: 0) { index ->
                val session = requireNotNull(sessions).getJSONObject(index)
                PreviewSession(session.getString("name"), OffsetDateTime.parse(session.getString("start")).toInstant())
            }.sortedBy { it.start }
        )
    }.sortedBy { it.start }
    require(rows.isNotEmpty() && rows.distinctBy { it.key }.size == rows.size)
    return SeasonPreview(year, rows)
}
