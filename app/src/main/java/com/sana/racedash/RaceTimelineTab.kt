package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

/** Timeline sub-sections: each kind of event gets its own view instead of one mixed list. */
internal enum class TimelineSection(val label: String) {
    RaceControl("Race control"), PitStops("Pit stops"), Overtakes("Overtakes"), Weather("Weather"), Strategy("Strategy")
}

internal fun LazyListScope.raceTimelineTab(telemetry: TelemetryData, results: List<RaceResult>,
    raceIsCompleted: Boolean, totalLaps: Int, timelineSection: TimelineSection, onSection: (TimelineSection) -> Unit) {
    telemetry.penaltyDigest?.let { digest -> item { PenaltyDigestCard(digest) } }
    val sections = TimelineSection.values().filter { sec ->
        when (sec) {
            TimelineSection.RaceControl -> telemetry.raceControl.isNotEmpty()
            TimelineSection.PitStops -> telemetry.pitStops.isNotEmpty()
            TimelineSection.Overtakes -> telemetry.overtakes != null || telemetry.positions.isNotEmpty()
            TimelineSection.Weather -> telemetry.weather != null
            TimelineSection.Strategy -> telemetry.stints.isNotEmpty()
        }
    }
    if (sections.isEmpty()) {
        item { EmptyHint(if (!raceIsCompleted) "Timeline available after the race" else "Timeline data not available for this race") }
    } else {
        val active = if (timelineSection in sections) timelineSection else sections.first()
        item {
            RDTabs(
                labels = sections.map { it.label },
                selected = sections.indexOf(active),
                onSelect = { onSection(sections[it]) }
            )
            Spacer(Modifier.height(8.dp))
        }
        when (active) {
            TimelineSection.RaceControl -> {
                item { Caption("${telemetry.raceControl.size} key events, in race order", modifier = Modifier.padding(vertical = 4.dp)) }
                items(telemetry.raceControl.sortedBy { it.lap }, key = { "${it.lap}-${it.category}-${it.message}" }) { RaceIncidentRow(it) }
            }
            TimelineSection.PitStops -> {
                item { PitStopLeaderboard(pitStops = telemetry.pitStops) }
                item { TelemetrySectionHeader(title = "ALL STOPS BY LAP") }
                items(
                    telemetry.pitStops.sortedWith(compareBy<PitStopData> { it.lap }.thenBy { it.driverCode }),
                    key = { "${it.driverCode}-${it.lap}-${it.stopDuration}" }
                ) { TimelinePitStopRow(it) }
            }
            TimelineSection.Overtakes -> {
                telemetry.overtakes?.let { o ->
                    item { OvertakesCard(o) }
                }
                item { PositionSection(telemetry.positions, results) }
            }
            TimelineSection.Weather -> item { telemetry.weather?.let { WeatherTimelineCard(it) } }
            TimelineSection.Strategy -> {
                item { TelemetrySectionHeader(title = "TYRE STRATEGY") }
                item { TyreStrategyChart(stints = telemetry.stints, totalLaps = totalLaps) }
                item {
                    TelemetrySectionHeader(title = "RACE REPLAY")
                    RaceReplayStintChart(stints = telemetry.stints, raceResults = results, totalLaps = totalLaps)
                }
                if (telemetry.lapTimes.isNotEmpty()) {
                    item { TelemetrySectionHeader(title = "TYRE PACE TREND") }
                    item { TyreDegradationCard(telemetry.stints, telemetry.lapTimes) }
                }
            }
        }
    }
}
