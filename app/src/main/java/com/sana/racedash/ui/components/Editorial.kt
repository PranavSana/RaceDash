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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.ui.theme.AccentRed

/*
 * RaceDash editorial design system (Apple-Music-style, F1 red).
 * Type: 4 sizes (34 / 22 / 16 / 13), 2 weights (Bold / Normal). Spacing on a 4/8 grid.
 * Color: black base 60% · grey surfaces 30% · red accent 10% (active, live, actionable only).
 */

val ScreenPadding = 16.dp

/** Big bold screen title with a hairline underneath, optional trailing content (logo, button…). */
@Composable
fun LargeTitle(title: String, modifier: Modifier = Modifier, eyebrow: String? = null, trailing: @Composable () -> Unit = { RaceDashLogo() }) {
    Column(modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            if (eyebrow != null) Text(eyebrow.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.3.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, fontSize = 40.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.6).sp, color = MaterialTheme.colorScheme.onBackground)
          }
            trailing()
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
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
fun SectionHeader(title: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = ScreenPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        if (onClick != null) {
            Text("See all", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

/** Secondary caption text: 13sp, 60% white. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines: Int = 1) {
    Text(text, fontSize = 13.sp, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** Primary pill action (white fill, black label) or secondary (grey fill). Min 48dp tall = comfortable tap target. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, accent: Boolean = false) {
    val bg = when { accent -> AccentRed; primary -> MaterialTheme.colorScheme.onBackground; else -> MaterialTheme.colorScheme.surfaceVariant }
    val fg = when { accent -> Color.White; primary -> MaterialTheme.colorScheme.background; else -> MaterialTheme.colorScheme.onSurface }
    Box(
        modifier.heightIn(min = 48.dp).clip48(bg).clickable(onClick = onClick).padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg, maxLines = 1, softWrap = false) }
}

private fun Modifier.clip48(bg: Color) = this.then(
    Modifier.background(bg, RoundedCornerShape(4.dp))
)

/**
 * A row of single-line pills at their natural width that scrolls horizontally when it doesn't fit, and keeps the
 * selected pill fully on screen (scrolling it into view only when it is partly or fully hidden).
 */
@Composable
fun ScrollablePills(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val state = rememberLazyListState()
    LaunchedEffect(selected, labels) {
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == selected }
        val fullyVisible = item != null && item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
        if (!fullyVisible) state.animateScrollToItem(selected)
    }
    Column(modifier.fillMaxWidth()) {
        LazyRow(state = state, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(labels) { i, label ->
                val on = i == selected
                Column(
                    Modifier.clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(i) }.heightIn(min = 48.dp).padding(horizontal = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom
                ) {
                    Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false,
                        color = if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp))
                    Box(Modifier.height(2.dp).fillMaxWidth().background(if (on) AccentRed else Color.Transparent))
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Small red "LIVE"-style / neutral status pill. */
@Composable
fun StatusPill(text: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(3.dp),
        color = if (highlighted) AccentRed else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f),
        modifier = modifier
    ) {
        Text(text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, color = if (highlighted) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

/** Team colours used as text: darkened on the light theme so pale teams (Mercedes mint, Williams blue) stay readable. */
@Composable
fun readableTeamColor(c: Color): Color =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) androidx.compose.ui.graphics.lerp(c, Color.Black, 0.4f) else c
