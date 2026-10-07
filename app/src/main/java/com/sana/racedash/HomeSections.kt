package com.sana.racedash

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val CardShape = RoundedCornerShape(24.dp)
private val HeroDate = DateTimeFormatter.ofPattern("EEE d MMM")

/** Horizontal, snapping carousel of rounds; opens on the live/next race. */
@Composable
fun RaceHeroCarousel(races: List<Race>, spoilerFreeMode: Boolean, winnerOf: (Race) -> String?, onRaceClick: (Race) -> Unit) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = LocalDateTime.now() } }
    val sorted = remember(races) { races.sortedBy { it.round } }
    val nextIndex = remember(sorted) { sorted.indexOfFirst { it.status != SessionStatus.COMPLETED }.coerceAtLeast(0) }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = nextIndex)
    LazyRow(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state),
        contentPadding = PaddingValues(horizontal = ScreenPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(sorted, key = { _, r -> r.id }) { i, race ->
            RaceHeroCard(race, now, isNext = i == nextIndex, winner = winnerOf(race).takeIf { !spoilerFreeMode }) { onRaceClick(race) }
        }
    }
}

@Composable
private fun RaceHeroCard(race: Race, now: LocalDateTime, isNext: Boolean, winner: String?, onClick: () -> Unit) {
    val live = race.sessions.any { it.statusAt(now) == SessionStatus.LIVE }
    val completed = race.status == SessionStatus.COMPLETED
    val wash = when {
        live || isNext -> listOf(Color(0xFFC40500), Color(0xFF5A0200), Color(0xFF140000))
        else -> listOf(Color(0xFF3A3A3C), Color(0xFF1C1C1E), Color(0xFF0A0A0A))
    }
    Box(
        Modifier.width(244.dp).height(312.dp).clip(CardShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .background(Brush.verticalGradient(wash)).clickable(onClick = onClick)
    ) {
        if (race.circuitImageUrl.isNotBlank()) {
            // The track icon is a dark outline; tint it white so it reads as artwork on the colour wash.
            SubcomposeAsyncImage(
                model = race.circuitImageUrl, contentDescription = "${race.circuitName} layout",
                contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White.copy(alpha = if (completed) 0.35f else 0.55f), BlendMode.SrcIn),
                loading = {}, error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(race.flagEmoji, fontSize = 72.sp) } },
                modifier = Modifier.align(Alignment.Center).fillMaxWidth().height(150.dp).padding(horizontal = 20.dp)
            )
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ROUND ${race.round}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
            when {
                live -> StatusPill("● LIVE", highlighted = true)
                isNext -> StatusPill("UP NEXT", highlighted = true)
                completed -> StatusPill("FINISHED")
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(race.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Caption("${race.circuitName} · ${race.raceDateTime.format(HeroDate)}", color = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.height(8.dp))
            when {
                !completed && race.raceDateTime.isAfter(now) -> {
                    val cd = getCountdown(race.raceDateTime)
                    Text("${cd.days}d ${cd.hours}h ${cd.minutes}m", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
                winner != null -> Text("Winner · $winner", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

/** One calm line: "Round 15 of 23" with a thin red progress line. */
@Composable
fun SeasonLine(races: List<RaceEvent>) {
    val total = races.size.coerceAtLeast(1)
    val done = races.count { it.status == "COMPLETED" }
    Column(Modifier.padding(horizontal = ScreenPadding)) {
        Row {
            Text("Season progress", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("$done of $total rounds", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant)) {
            Box(Modifier.fillMaxWidth(done.toFloat() / total).fillMaxHeight().background(AccentRed))
        }
    }
}

/** Compact action tile (recap, awards). Icon is the only red element. */
@Composable
fun ActionTile(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(16.dp).heightIn(min = 112.dp)
    ) {
        Icon(icon, contentDescription = null, tint = AccentRed, modifier = Modifier.size(28.dp))
        Spacer(Modifier.weight(1f))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
        Caption(subtitle, maxLines = 2)
    }
}

/** Round 48dp icon button over artwork (back, share). */
@Composable
fun RoundIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Race detail header: wash + tinted circuit art, name, context line, countdown when upcoming. */
@Composable
fun RaceDetailHero(race: Race, now: LocalDateTime, live: Boolean, completed: Boolean) {
    val wash = if (live || !completed) listOf(Color(0xFFC40500), Color(0xFF5A0200), Color(0xFF140000))
               else listOf(Color(0xFF3A3A3C), Color(0xFF1C1C1E), Color(0xFF0A0A0A))
    Box(Modifier.fillMaxWidth().height(300.dp).clip(CardShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CardShape).background(Brush.verticalGradient(wash))) {
        SubcomposeAsyncImage(
            model = race.circuitImageUrl.ifBlank { null }, contentDescription = "${race.circuitName} layout",
            contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.5f), BlendMode.SrcIn),
            loading = {}, error = { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(race.flagEmoji, fontSize = 72.sp) } },
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().height(170.dp).padding(top = 24.dp, start = 24.dp, end = 24.dp)
        )
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("ROUND ${race.round}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
            when { live -> StatusPill("● LIVE", highlighted = true); completed -> StatusPill("FINISHED") }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(race.name, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 38.sp)
            Caption("${race.circuitName} · ${race.raceDateTime.format(HeroDate)}", color = Color.White.copy(alpha = 0.7f))
            if (!completed && race.raceDateTime.isAfter(now)) {
                val cd = getCountdown(race.raceDateTime)
                Spacer(Modifier.height(4.dp))
                Text("${cd.days}d ${cd.hours}h ${cd.minutes}m", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}
