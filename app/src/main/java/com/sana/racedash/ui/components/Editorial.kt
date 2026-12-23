package com.sana.racedash.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.sana.racedash.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.ui.theme.AccentRed

/*
 * RaceDash 2.0 shared compatibility primitives.
 * HTML tokens govern type, compact card geometry and spacing.
 * Existing callers retain their state/navigation behavior.
 */

val ScreenPadding = 16.dp

/** Big bold screen title with a hairline underneath, optional trailing content (logo, button…). */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = { RaceDashLogo() }) {
    RDTopBar(title)
}

/** The RaceDash wordmark ("RACE DASH", horizontal), top-right of every tab title. DASH flips to dark on light theme. */
@Composable
fun RaceDashLogo(modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Image(
        painter = painterResource(if (dark) R.drawable.logo_racedash else R.drawable.logo_racedash_light),
        contentDescription = "RaceDash", contentScale = ContentScale.Fit, modifier = modifier.height(13.dp)
    )
}

/** Section title; shows a chevron and becomes tappable when [onClick] is given ("See all ›"). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, inset: androidx.compose.ui.unit.Dp = ScreenPadding, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(top = 14.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = rememberHapticClick(onClick = onClick)) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = inset),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
        if (onClick != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "See all", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
    }
}

/** Secondary caption text: 13sp, 60% white. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines: Int = 1) {
    Text(text, fontSize = 13.sp, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/**
 * Primary pill action (white fill, black label) or secondary (grey fill). Min 48dp tall = comfortable tap target.
 * [selected] == null is a plain action (Click); non-null makes it a selector (Tick, silent when already selected).
 */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, accent: Boolean = false, horizontalPadding: Dp = 20.dp, selected: Boolean? = null, wrapText: Boolean = false) {
    val tap = if (selected == null) rememberHapticClick(onClick = onClick) else rememberHapticSelect(selected, onClick)
    val bg = when { accent -> AccentRed; primary -> MaterialTheme.colorScheme.onBackground; else -> MaterialTheme.colorScheme.surfaceVariant }
    val fg = when { accent -> Color.White; primary -> MaterialTheme.colorScheme.background; else -> MaterialTheme.colorScheme.onSurface }
    Box(
        modifier.heightIn(min = 48.dp).clip48(bg).clickable(onClick = tap).padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = fg,
            maxLines = if (wrapText) 2 else 1, softWrap = wrapText, overflow = TextOverflow.Ellipsis)
    }
}

private fun Modifier.clip48(bg: Color) = this.then(
    Modifier.background(bg, RoundedCornerShape(4.dp))
)

/**
 * A row of single-line pills at their natural width that scrolls horizontally when it doesn't fit, and keeps the
 * selected pill fully on screen (scrolling it into view only when it is partly or fully hidden).
 */
@Composable
fun ScrollablePills(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, navigates: Boolean = false) {
    val state = rememberLazyListState()
    LaunchedEffect(selected, labels) {
        if (selected !in labels.indices) return@LaunchedEffect
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > selected }
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == selected }
        val fullyVisible = item != null && item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
        if (!fullyVisible) state.animateScrollToItem(selected)
    }
    LazyRow(state = state, modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Pills that open another screen are actions (Click) even though one looks highlighted.
        itemsIndexed(labels) { i, label -> PillButton(label, { onSelect(i) }, primary = i == selected, selected = if (navigates) null else i == selected) }
    }
}

/** Small red "LIVE"-style / neutral status pill. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (highlighted) AccentRed else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f),
        modifier = modifier
    ) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = if (highlighted) Color.White else MaterialTheme.colorScheme.onBackground, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

/** [color] moved toward black or white only as far as needed to reach [ratio] contrast on [surface]. */
internal fun legible(color: Color, surface: Color, ratio: Float): Color {
    fun contrast(c: Color): Float { val a = c.luminance() + .05f; val b = surface.luminance() + .05f; return maxOf(a, b) / minOf(a, b) }
    val toward = if (surface.luminance() > .5f) Color.Black else Color.White
    return (0..20).asSequence().map { androidx.compose.ui.graphics.lerp(color, toward, it / 20f) }.first { contrast(it) >= ratio || it == toward }
}

/** Team colour as text (4.5:1). Pale teams darken on light themes; navy ones lighten on dark. */
@Composable
fun readableTeamColor(c: Color): Color = MaterialTheme.colorScheme.background.let { surface -> remember(c, surface) { legible(c, surface, 4.5f) } }

/** Team colour as a line or mark (3:1), so it stays closer to the real livery. */
@Composable
fun markTeamColor(c: Color): Color = MaterialTheme.colorScheme.background.let { surface -> remember(c, surface) { legible(c, surface, 3f) } }

/** Code and separator keep their width; only the full name yields space to result data. */
@Composable
fun ResultDriverIdentity(code: String, name: String, teamColor: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(code, color = readableTeamColor(teamColor), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.requiredSize(width = 1.dp, height = 12.dp).background(RD.hair))
        Spacer(Modifier.width(8.dp))
        Text(name, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
