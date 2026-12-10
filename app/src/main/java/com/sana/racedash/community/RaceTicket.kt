package com.sana.racedash.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sana.racedash.data.ArchiveRace
import com.sana.racedash.ui.components.*
import java.time.format.DateTimeFormatter

private val ticketDate = DateTimeFormatter.ofPattern("d MMMM")

@Composable
internal fun FeaturedRaceTicket(race: ArchiveRace, onClick: (() -> Unit)?) {
    val action = if (onClick == null) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = "Open Grand Prix in Community", onClick = rememberHapticClick(onClick = onClick)
    )
    RDCard(Modifier.fillMaxWidth().testTag("community-feature-ticket").then(action)) {
        BoxWithConstraints(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)) {
            val inlineArt = maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.4f
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(race.identity.season.toString(), color = RD.ink, style = MaterialTheme.typography.displayMedium)
                    Text("${race.date.format(ticketDate)} · Round ${race.identity.round}",
                        color = RD.secondary, style = MaterialTheme.typography.bodyMedium)
                }
                if (inlineArt) {
                    val slot = Modifier.size(146.dp, 78.dp).clearAndSetSemantics {}
                    val eraArt: @Composable (Modifier) -> Unit = { modifier ->
                        if (LocalEraPlatesEnabled.current) {
                            RDEraPlate(race.identity.season, modifier, RoundedCornerShape(8.dp))
                        }
                    }
                    val outline = race.outlineKey
                    if (outline != null) {
                        RDCircuit(outline, slot, unavailable = { eraArt(Modifier.fillMaxSize()) })
                    } else {
                        eraArt(slot)
                    }
                }
            }
        }
        TicketPerforation()
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(race.name, style = MaterialTheme.typography.headlineMedium, color = RD.ink)
            Caption(race.circuit, color = RD.secondary, maxLines = Int.MAX_VALUE)
            if (onClick != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Open in Community", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                CommunityArrow()
            }
        }
    }
}

@Composable
internal fun RaceTicket(race: ArchiveRace, note: String? = null, watched: Boolean = false, onClick: () -> Unit) {
    HorizontalDivider(color = RD.hair)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(
            role = Role.Button, onClickLabel = "Open Grand Prix in Community", onClick = rememberHapticClick(onClick = onClick)
        ).padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.widthIn(min = 54.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(race.identity.season.toString(), style = MaterialTheme.typography.titleLarge, color = RD.ink)
            Caption("Round ${race.identity.round}", color = RD.secondary, maxLines = Int.MAX_VALUE)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(race.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = RD.ink)
            Caption(race.circuit, color = RD.secondary, maxLines = Int.MAX_VALUE)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = RD.secondary)
            if (watched) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(Icons.Outlined.CheckCircle, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Caption("Watched", maxLines = Int.MAX_VALUE)
            }
        }
        CommunityArrow()
    }
}

@Composable
private fun TicketPerforation() {
    val line = RD.hair
    Box(Modifier.fillMaxWidth().height(12.dp).drawWithCache {
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))
        val y = size.height / 2f
        val inset = 9.dp.toPx()
        onDrawBehind {
            drawLine(line, Offset(inset, y), Offset(size.width - inset, y), strokeWidth = 1.dp.toPx(), pathEffect = dash)
        }
    })
}
