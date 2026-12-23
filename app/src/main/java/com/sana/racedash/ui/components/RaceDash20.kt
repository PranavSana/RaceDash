package com.sana.racedash.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sana.racedash.*
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.theme.LocalRDPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.sana.racedash.data.CircuitPaths

val LocalRDSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

object RD {
    val Red = Color(0xFFE10600)
    val RedHi = Color(0xFFFF2B1C)
    val Shape = RoundedCornerShape(6.dp)
    val dark: Boolean @Composable get() = MaterialTheme.colorScheme.background.luminance() < .5f
    val ink: Color @Composable get() = MaterialTheme.colorScheme.onBackground
    val secondary: Color @Composable get() = ink.copy(alpha = .68f)
    val tertiary: Color @Composable get() = ink.copy(alpha = .55f)
    val hair: Color @Composable get() = ink.copy(alpha = LocalRDPalette.current.hairAlpha)
    /** Better / worse, legible as text on every theme. Always paired with an arrow or a sign. */
    val gain: Color @Composable get() = if (dark) Color(0xFF5FD38A) else Color(0xFF1B7A3A)
    val loss: Color @Composable get() = if (dark) Color(0xFFFF8A80) else Color(0xFFC0261B)
    /** Timing-screen purple, for the fastest lap or sector. */
    val fastest: Color @Composable get() = if (dark) Color(0xFFC08CFF) else Color(0xFF7A2FC9)
    val top: Color @Composable get() = LocalRDPalette.current.top
    val background: Brush @Composable get() = Brush.verticalGradient(listOf(top, LocalRDPalette.current.mid, MaterialTheme.colorScheme.background))
}

@Composable
fun RDCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(RD.Shape).background(MaterialTheme.colorScheme.surface).border(1.dp, RD.hair, RD.Shape), content = content)
}

@Composable
fun RDLabel(text: String, modifier: Modifier = Modifier, uppercase: Boolean = true) {
    Text(if (uppercase) text.uppercase() else text, modifier, color = RD.secondary, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
}

@Composable
fun RDDisplay(text: String, modifier: Modifier = Modifier, size: Int = 58, centered: Boolean = false) {
    Text(text, modifier.semantics { heading() }, color = RD.ink, fontSize = size.sp, textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start, lineHeight = (size * .98).sp, letterSpacing = (-size * .045).sp, fontWeight = FontWeight.Medium)
}

@Composable
fun RDTopBar(title: String, onBack: (() -> Unit)? = null, onSettings: (() -> Unit)? = LocalRDSettings.current, onTitleClick: (() -> Unit)? = null, onShare: (() -> Unit)? = null, shareLabel: String = "Share race") {
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(RD.top, RD.top.copy(alpha = .94f), RD.top.copy(alpha = 0f)))).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = "Back", onClick = rememberHapticClick(RDHaptic.Tick, onBack)), Alignment.Center) {
                Box(Modifier.size(38.dp).background(RD.ink.copy(alpha = .10f), RD.Shape), Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", Modifier.size(18.dp), tint = RD.ink)
                }
            }
        }
        Row(Modifier.weight(1f).heightIn(min = 48.dp)
            .then(if (onTitleClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Choose season", onClick = rememberHapticClick(RDHaptic.Tick, onTitleClick)) else Modifier)
            .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
            Text(title, Modifier.weight(1f, fill = false), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                color = RD.ink, maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (onTitleClick != null) Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(start = 6.dp).size(16.dp), tint = RD.secondary)
        }
        if (onShare != null) {
            Box(Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = shareLabel, onClick = rememberHapticClick(RDHaptic.Tick, onShare)), Alignment.Center) {
                Box(Modifier.size(38.dp).background(RD.ink.copy(alpha = .10f), RD.Shape), Alignment.Center) { Icon(Icons.Outlined.Share, shareLabel, Modifier.size(18.dp), tint = RD.ink) }
            }
        }
        if (onSettings != null) {
            Box(Modifier.size(48.dp).clickable(role = Role.Button, onClickLabel = "Settings", onClick = rememberHapticClick(RDHaptic.Tick, onSettings)), Alignment.Center) {
                Box(Modifier.size(38.dp).background(RD.ink.copy(alpha = .10f), RD.Shape), Alignment.Center) { Icon(Icons.Outlined.Settings, "Settings", Modifier.size(18.dp), tint = RD.ink) }
            }
        }
    }
}

@Composable
fun RDState(title: String, detail: String, retry: (() -> Unit)? = null, art: StateArtwork? = null) {
    RDCard(Modifier.fillMaxWidth().padding(16.dp)) {
        Column(Modifier.padding(20.dp)) {
            art?.let {
                RDStateIllustration(it, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp))
            }
            Text(title, color = RD.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            if (retry != null) PillButton("Try again", retry, Modifier.padding(top = 12.dp), primary = false)
        }
    }
}

@Composable
fun RDPortrait(urls: List<String>, code: String, teamColor: Color, modifier: Modifier = Modifier, classic: Boolean = false, canonicalId: String? = null) {
    Box(modifier.clip(RoundedCornerShape(5.dp)).background(Brush.radialGradient(listOf(teamColor.copy(alpha = .6f), MaterialTheme.colorScheme.surface))), Alignment.TopCenter) {
        val context = LocalContext.current
        val bundled = remember(context, canonicalId) {
            canonicalId?.let { com.sana.racedash.widget.WidgetArtwork.portrait(context, it) } ?: 0
        }
        HeadshotImage(urls, code, Modifier.fillMaxSize(), fallback = {
            if (bundled != 0) Image(
                androidx.compose.ui.res.painterResource(bundled), null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, alignment = Alignment.TopCenter
            ) else RDDriverFallback(code, teamColor, Modifier.fillMaxSize(), classic)
        })
    }
}

/** Observes the platform animator setting again when returning from Android accessibility settings. */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    fun animationsEnabled() = if (android.os.Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled() else android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    var enabled by remember { mutableStateOf(animationsEnabled()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) enabled = animationsEnabled() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return enabled
}

/** Real circuit centerline, cached once; all animated values are read during drawing, not composition. */
@Composable
fun RDCircuit(
    circuit: String,
    modifier: Modifier = Modifier,
    hero: Boolean = false,
    results: Boolean = false,
    outlineTint: Color? = null,
    placeholder: (@Composable () -> Unit)? = null,
    unavailable: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current.applicationContext
    val points by produceState<List<Offset>?>(null, circuit) {
        value = withContext(Dispatchers.IO) { runCatching { CircuitPaths.load(context)[circuit].orEmpty() }.getOrDefault(emptyList()) }
    }
    if (points == null || points!!.isEmpty()) {
        Box(modifier, Alignment.Center) {
            if (points != null && unavailable != null) unavailable()
            else if (placeholder != null) placeholder()
            else if (points == null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
            else Text("Layout unavailable", color = RD.secondary, fontSize = 10.sp)
        }
        return
    }
    val geometry = points.orEmpty()
    val prominent = hero || results
    val glowStrength = if (results) .6f else 1f
    val animated = prominent && rememberMotionEnabled()
    val phase = if (animated) rememberInfiniteTransition(label = "track light").animateFloat(0f, 1f, infiniteRepeatable(tween(5500, easing = LinearEasing)), label = "highlight") else rememberUpdatedState(.35f)
    val trackColor = outlineTint ?: if (results || RD.dark) Color(0xFFF5F5F6) else Color(0xFF1A1A1D)
    val trackBackground = if (RD.dark) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.inverseSurface
    Box(modifier.then(if (results) Modifier.clip(RD.Shape).background(trackBackground) else Modifier).semantics { contentDescription = "$circuit circuit layout" }.drawWithCache {
        val maxX = geometry.maxOf { it.x }; val maxY = geometry.maxOf { it.y }
        val w = size.width * (if (hero) .84f else .8f)
        val scale = minOf(w / maxX.coerceAtLeast(.01f), size.height * (if (hero) .9f else .8f) / maxY.coerceAtLeast(.01f))
        val path = Path()
        if (hero && !results) {
            val projected = geometry.map { p -> Offset(p.x + p.y * .16f, p.y * .58f - p.x * .12f) }
            val bounds = Rect(
                projected.minOf { it.x }, projected.minOf { it.y },
                projected.maxOf { it.x }, projected.maxOf { it.y }
            )
            // Fit after perspective, keeping the established width where the full glow still fits.
            val glowPadding = 18.dp.toPx()
            val width = minOf(maxOf(w, bounds.width * scale), size.width - glowPadding)
            val height = minOf(size.height * .86f, size.height - 24.dp.toPx())
            val fit = minOf(width / bounds.width.coerceAtLeast(.01f), height / bounds.height.coerceAtLeast(.01f))
                .coerceAtLeast(0f)
            projected.forEachIndexed { i, point ->
                val position = size.center + (point - bounds.center) * fit
                if (i == 0) path.moveTo(position.x, position.y) else path.lineTo(position.x, position.y)
            }
        } else {
            geometry.forEachIndexed { i, p ->
                val x = (p.x - maxX / 2) * scale
                val y = (p.y - maxY / 2) * scale
                val px = size.width / 2 + x + (if (hero) y * .16f else 0f)
                val py = size.height * .5f + y * (if (hero) .58f else 1f) - (if (hero) x * .12f else 0f)
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
        }
        path.close()
        val measure = PathMeasure().apply { setPath(path, true) }
        val segment = Path()
        onDrawBehind {
        if (prominent) {
            drawOval(Brush.radialGradient(listOf(RD.Red.copy(alpha = .34f * glowStrength), Color.Transparent), Offset(size.width * .52f, size.height * .76f), size.width * .43f), topLeft = Offset(-size.width * .1f, size.height * .25f), size = androidx.compose.ui.geometry.Size(size.width * 1.2f, size.height))
        }
        if (hero && !results) {
            repeat(7) { i ->
                val x = ((phase.value * 2.5f + i * .27f) % 1.6f - .6f) * size.width
                val y = size.height * (.12f + i * .12f)
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, RD.RedHi.copy(alpha = .22f + (i % 3) * .08f), Color.Transparent), x, x + size.width * .48f), Offset(x, y), Offset(x + size.width * .48f, y), 1.dp.toPx())
            }
        }

        if (prominent) {
            for (width in listOf(18f, 12f, 7f)) drawPath(path, RD.Red.copy(alpha = .09f * glowStrength), style = Stroke((width * glowStrength).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, RD.RedHi.copy(alpha = glowStrength), style = Stroke((if (results) 3.5f else 5f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(path, trackColor, style = Stroke((if (prominent) 2f else 1.5f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (prominent) {
            segment.reset()
            val start = measure.length * phase.value
            val end = start + measure.length * .10f
            measure.getSegment(start, minOf(end, measure.length), segment, true)
            // Continue across the start/finish seam instead of shrinking the moving highlight.
            measure.getSegment(0f, (end - measure.length).coerceAtLeast(0f), segment, true)
            drawPath(segment, RD.RedHi, style = Stroke((if (results) 2.5f else 3f).dp.toPx(), cap = StrokeCap.Round))
        }
    }
    })
}

@Composable
fun RDStatGrid(stats: List<Pair<String, String>>) {
    RDCard(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth()) {
        stats.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f).padding(14.dp)) { RDLabel(label); Text(value, color = RD.ink, fontSize = 28.sp, fontWeight = FontWeight.Medium) }
                }
            }
        }
    }
}

@Composable
fun RDTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selected) {
        val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == selected }
        if (item == null || item.offset < state.layoutInfo.viewportStartOffset || item.offset + item.size > state.layoutInfo.viewportEndOffset) state.animateScrollToItem(selected)
    }
    androidx.compose.foundation.lazy.LazyRow(state = state, modifier = modifier.fillMaxWidth()) {
        items(labels.size) { index ->
            val select = rememberHapticSelect(index == selected) { onSelect(index) }
            Column(Modifier.heightIn(min = 48.dp).clickable(role = Role.Tab, onClick = select).semantics { this.selected = index == selected }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(labels[index], Modifier.padding(horizontal = 16.dp, vertical = 14.dp), color = if (index == selected) RD.ink else RD.secondary, fontSize = 13.sp, maxLines = 1)
                Box(Modifier.width(40.dp).height(2.dp).background(if (index == selected) RD.Red else Color.Transparent))
            }
        }
    }
}
