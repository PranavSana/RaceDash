package com.sana.racedash.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.Race
import com.sana.racedash.SessionStatus
import com.sana.racedash.daysAway
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * Persistent "now playing"-style bar above the tab bar: shows the live session if there is one,
 * otherwise the next race, so the most important thing right now is always one tap away.
 */
@Composable
fun UpNextBar(races: List<Race>, onClick: (Int) -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = LocalDateTime.now() } }

    val live = races.firstNotNullOfOrNull { r -> r.sessions.firstOrNull { it.statusAt(now) == SessionStatus.LIVE }?.let { r to it } }
    val next = races.filter { it.raceDateTime.isAfter(now) && it.status != SessionStatus.COMPLETED }.minByOrNull { it.raceDateTime }
    val race = live?.first ?: next ?: return

    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).clickable { onClick(race.id) }
            .heightIn(min = 64.dp).padding(horizontal = ScreenPaddingDp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(race.flagEmoji, fontSize = 28.sp, modifier = Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            Text(race.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Caption(if (live != null) "${live.second.name} in progress" else "Up next · R${race.round}")
        }
        if (live != null) StatusPill("● LIVE", highlighted = true)
        else Text(daysAway(race, now), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    }
}

private val ScreenPaddingDp = 16.dp
