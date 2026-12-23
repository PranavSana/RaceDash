package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.PreviewEvent
import com.sana.racedash.data.SeasonPreview
import com.sana.racedash.ui.components.*
import java.time.*
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

internal val homeCutover: LocalDate = LocalDate.of(2026, 12, 20)

internal fun upcomingByDefault(year: Int, day: LocalDate) = year == 2026 && day >= homeCutover

/** Re-evaluate at local midnight even with Home open. Re-read clock and zone after resume. */
@Composable
internal fun rememberHomeDay(): LocalDate {
    var day by remember { mutableStateOf(LocalDate.now()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        day = LocalDate.now()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        while (true) {
            val now = ZonedDateTime.now()
            day = now.toLocalDate()
            val midnight = day.plusDays(1).atStartOfDay(now.zone)
            delay(Duration.between(now, midnight).toMillis().coerceIn(1L, 60_000L))
        }
    }
    return day
}

private fun PreviewEvent.display(instant: Instant, local: Boolean): String {
    val zone = if (local || offset == null) ZoneId.systemDefault() else ZoneOffset.ofTotalSeconds(offset)
    return instant.atZone(zone).format(DateTimeFormatter.ofPattern("EEE d MMM  ·  HH:mm"))
}

@Composable
internal fun UpcomingSeasonHome(
    year: Int, preview: SeasonPreview?, local: Boolean, online: Boolean, relive: (@Composable () -> Unit)? = null, onCompleted: () -> Unit
) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Instant.now()
            delay(1000)
        }
    }
    val next = preview?.events?.firstOrNull { event ->
        event.start > now || event.sessions.any { it.start > now }
    }
    var expanded by rememberSaveable(year) { mutableStateOf<Int?>(null) }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp)) {
        item {
            if (!online) Caption("Offline · Saved calendar")
            if (next != null) {
                val session = if (next.testing) next.sessions.firstOrNull { it.start > now } else next.race
                val target = session?.start ?: next.start
                val left = Duration.between(now, target).seconds.coerceAtLeast(0)
                Column(Modifier.fillMaxWidth().clip(RD.Shape).background(Brush.linearGradient(
                    listOf(Color(0xFF481113), Color(0xFF1D1013), Color(0xFF0D0D10)))).padding(18.dp)) {
                    Text("$year   /   NEXT EVENT", color = Color(0xFFFFADA5), fontSize = 12.sp,
                        letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                    Text(if (next.testing) "Pre-season testing" else next.name, color = Color.White,
                        fontSize = 32.sp, lineHeight = 35.sp, letterSpacing = (-1).sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp).semantics { heading() })
                    Text(listOf(next.circuit, next.country).filter { it.isNotBlank() }.distinct().joinToString("  ·  "),
                        color = Color.White.copy(.8f), fontSize = 15.sp)
                    RDCircuit(next.circuit, Modifier.fillMaxWidth().height(148.dp).padding(12.dp)
                        .clearAndSetSemantics {}, hero = true, outlineTint = Color.White,
                        unavailable = { Text(next.country, color = Color.White) })
                    Text(when {
                        next.testing -> session?.name ?: "Testing starts"
                        session != null -> "Lights out in"
                        else -> "Weekend starts"
                    }, color = Color(0xFFFFADA5), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text(if (left < 86400) "${left / 3600}h  ${left / 60 % 60}m  ${left % 60}s"
                        else "${left / 86400}d  ${left / 3600 % 24}h  ${left / 60 % 60}m",
                        color = Color.White, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                    Text(next.display(target, local) + if (local || next.offset == null) "  ·  Your time" else "  ·  Track time",
                        color = Color.White.copy(.8f), fontSize = 13.sp)
                }
            } else if (preview == null) {
                RDState("$year season", "The schedule will appear when dates are available.")
            }
            PillButton("View ${year - 1} season", onCompleted, Modifier.fillMaxWidth().padding(vertical = 12.dp),
                primary = false, wrapText = true)
        }
        if (relive != null) item(key = "relive") { Column(Modifier.padding(bottom = 20.dp)) { relive() } }
        if (preview != null) {
            item {
                RDDisplay("$year calendar", size = 30)
                val sprints = preview.rounds.count { it.sprint }
                Caption(listOfNotNull(plural(preview.rounds.size, "round"),
                    if (sprints > 0) plural(sprints, "sprint") else null,
                    if (local) "Race starts in your time" else "Race starts in track time").joinToString("  ·  "), maxLines = 3)
                Spacer(Modifier.height(12.dp))
            }
            itemsIndexed(preview.events, key = { _, event -> event.key }) { _, event ->
                val open = event.testing || expanded == event.key
                val label = if (event.testing) "Testing" else "R${preview.rounds.indexOf(event) + 1}"
                val name = if (event.testing) "Pre-season testing" else event.name
                HorizontalDivider(color = RD.hair)
                Column(Modifier.fillMaxWidth().then(if (event.testing) Modifier else Modifier
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .clickable(role = Role.Button) { expanded = if (open) null else event.key })
                    .padding(vertical = 14.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RDCircuit(event.circuit, Modifier.size(48.dp, 40.dp).clearAndSetSemantics {},
                            unavailable = { Icon(Icons.Outlined.Flag, null, Modifier.size(22.dp), tint = RD.tertiary) })
                        Column(Modifier.weight(1f)) {
                            RDLabel(listOfNotNull(label, event.circuit.takeIf { it.isNotBlank() },
                                if (event.sprint) "Sprint" else null).joinToString("  ·  "))
                            Text(name, style = MaterialTheme.typography.titleMedium, color = RD.ink)
                            if (!open) Caption(event.display(event.race?.start ?: event.start, local) +
                                if (event.race == null) "  ·  Weekend start" else "", maxLines = 2)
                        }
                        if (!event.testing) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(22.dp).rotate(if (open) 180f else 0f), tint = RD.secondary)
                    }
                    if (open) Column(Modifier.padding(start = 62.dp, top = 4.dp)) {
                        if (event.sessions.isEmpty()) Caption(event.display(event.start, local) + "  ·  Sessions pending", maxLines = 3)
                        event.sessions.forEach { session ->
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(session.name, Modifier.weight(1f), color = RD.ink, style = MaterialTheme.typography.bodyMedium)
                                Text(event.display(session.start, local), color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            item { Caption("Schedule via OpenF1 · Dates and session times may change.", maxLines = 3) }
        }
    }
}
