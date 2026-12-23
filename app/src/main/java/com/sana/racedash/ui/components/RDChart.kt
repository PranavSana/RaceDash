package com.sana.racedash.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A null [y] is a gap in the line, never an interpolated value. */
data class ChartPoint(val x: Float, val y: Float?)
data class ChartSeries(val label: String, val color: Color, val points: List<ChartPoint>, val dashed: Boolean = false)
/** A shaded x-range behind the lines, e.g. a safety car or rain. */
data class ChartBand(val from: Float, val to: Float, val color: Color, val label: String)

/** Categorical slots for series that have no team colour. Assigned in order and never cycled. */
val ChartSlotsLight = listOf(Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600), Color(0xFFEE7FAC))
val ChartSlotsDark = listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05), Color(0xFFE24D8B))
val chartSlots: List<Color> @Composable get() = if (RD.dark) ChartSlotsDark else ChartSlotsLight

/** Round 1-2-5 gridline values that fall inside the range. */
internal fun chartTicks(min: Float, max: Float, target: Int = 4): List<Float> {
    val span = max - min
    if (!span.isFinite() || span <= 0f) return listOf(min)
    val raw = span / target
    val magnitude = 10f.pow(floor(log10(raw)))
    val step = listOf(1f, 2f, 5f, 10f).first { it * magnitude >= raw * .999f } * magnitude
    val first = ceil(min / step - .001f).toInt()
    val last = floor(max / step + .001f).toInt()
    return (first..last).map { it * step }
}

/** Push overlapping labels apart by at least [gap], keeping their order and staying inside the plot. */
internal fun spreadLabels(wanted: List<Float>, gap: Float, min: Float, max: Float): List<Float> {
    if (wanted.isEmpty()) return wanted
    val order = wanted.indices.sortedBy { wanted[it] }
    val placed = FloatArray(wanted.size)
    order.forEachIndexed { rank, i -> placed[i] = if (rank == 0) maxOf(wanted[i], min) else maxOf(wanted[i], placed[order[rank - 1]] + gap) }
    var ceiling = max
    order.asReversed().forEach { i -> placed[i] = minOf(placed[i], ceiling); ceiling = placed[i] - gap }
    return placed.toList()
}

/**
 * The one chart used across RaceDash: labelled axes, a legend that doubles as the readout, and tap/drag inspection.
 * Pass [cursor] and [onCursor] to link several charts to one crosshair; otherwise the chart keeps its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RDChart(
    series: List<ChartSeries>,
    description: String,
    xLabel: (Float) -> String,
    yLabel: (Float) -> String,
    modifier: Modifier = Modifier,
    xTitle: (Float) -> String = xLabel,
    value: (ChartSeries, ChartPoint) -> String = { _, point -> point.y?.let(yLabel) ?: "—" },
    inverted: Boolean = false,
    bars: Boolean = false,
    yRange: ClosedFloatingPointRange<Float>? = null,
    yTicks: List<Float>? = null,
    xTicks: List<Float>? = null,
    bands: List<ChartBand> = emptyList(),
    height: Dp = 208.dp,
    endLabels: Boolean = false,
    dots: Boolean = false,
    noun: String = "point",
    /** Draw this value as a line and fill to it, for series that cross zero. */
    baseline: Float? = null,
    cursor: Float? = null,
    onCursor: ((Float) -> Unit)? = null,
    plotModifier: Modifier = Modifier
) {
    val xs = remember(series) { series.flatMap { s -> s.points.map { it.x } }.distinct().sorted() }
    val values = remember(series) { series.flatMap { s -> s.points.mapNotNull { it.y } } }
    if (xs.isEmpty() || values.isEmpty()) {
        Caption("No data to chart yet", modifier.padding(vertical = 16.dp))
        return
    }
    var own by remember(series) { mutableStateOf<Float?>(null) }
    val picked = if (onCursor != null) cursor else own
    // Open on the last point most lines still have, so the first readout is not a row of dashes.
    val opening = remember(series) { xs.lastOrNull { x -> series.count { s -> s.points.any { it.x == x && it.y != null } } * 2 > series.size } ?: xs.last() }
    val at = picked?.let { target -> xs.minBy { abs(it - target) } } ?: opening
    val tick = rememberHapticClick(RDHaptic.Tick) {}
    val currentAt by rememberUpdatedState(at)
    val currentPicked by rememberUpdatedState(picked)
    val emit by rememberUpdatedState(onCursor ?: { x: Float -> own = x })
    fun select(x: Float) { if (x != currentAt || currentPicked == null) { tick(); emit(x) } }
    fun step(delta: Int): Boolean {
        val index = xs.indexOf(currentAt)
        val next = (index + delta).coerceIn(xs.indices)
        select(xs[next])
        return next != index
    }

    val lines = remember(series, at) { series.map { s -> s to s.points.firstOrNull { it.x == at } } }
    val low = yRange?.start ?: values.min().let { if (bars) minOf(0f, it) else it }
    val high = yRange?.endInclusive ?: values.max()
    val pad = if (yRange != null) 0f else ((high - low) * .06f).coerceAtLeast(if (high == low) 1f else 0f)
    val yLow = if (bars) low else low - pad
    val yHigh = high + pad

    val ink = RD.ink
    val muted = RD.secondary
    val grid = RD.hair
    val surface = MaterialTheme.colorScheme.surface
    val style = MaterialTheme.typography.labelMedium.copy(color = muted, fontWeight = FontWeight.Normal)
    val measurer = rememberTextMeasurer()
    val yAxis = remember(yLow, yHigh, yTicks, style) { (yTicks ?: chartTicks(yLow, yHigh)).map { it to measurer.measure(yLabel(it), style) } }
    val xAxis = remember(xs, xTicks, style, bars) {
        (xTicks ?: if (xs.size <= 6) xs else chartTicks(xs.first(), xs.last()).filter { it >= xs.first() }).map { it to measurer.measure(xLabel(it), style) }
    }
    val ends = remember(series, endLabels, style) {
        if (!endLabels) emptyList() else series.mapNotNull { s -> s.points.lastOrNull { it.y != null }?.let { Triple(s, it, measurer.measure(s.label, style.copy(color = ink, fontWeight = FontWeight.SemiBold))) } }
    }

    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(xTitle(at), Modifier.weight(1f), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (picked == null) Text("Drag to inspect", color = RD.tertiary, fontSize = 12.sp)
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.forEach { (s, point) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChartSwatch(s.color, s.dashed)
                    if (s.label.isNotEmpty()) Text(s.label, color = muted, fontSize = 13.sp)
                    Text(point?.let { value(s, it) } ?: "—", color = ink, fontSize = if (series.size == 1) 18.sp else 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(height).then(plotModifier)
            .semantics {
                contentDescription = description
                stateDescription = xTitle(at) + ". " + lines.joinToString { (s, p) -> "${s.label} ${p?.let { value(s, it) } ?: "no data"}".trim() }
                customActions = listOf(
                    CustomAccessibilityAction("Next $noun") { step(1) },
                    CustomAccessibilityAction("Previous $noun") { step(-1) })
            }
            .pointerInput(xs, yAxis, ends) {
                val left = plotLeft(yAxis.maxOfOrNull { it.second.size.width } ?: 0, 8.dp.toPx())
                val right = plotRight(size.width.toFloat(), ends.maxOfOrNull { it.third.size.width } ?: 0, 10.dp.toPx())
                detectTapGestures { select(nearestX(xs, it.x, left, right, bars)) }
            }
            .pointerInput(xs, yAxis, ends) {
                val left = plotLeft(yAxis.maxOfOrNull { it.second.size.width } ?: 0, 8.dp.toPx())
                val right = plotRight(size.width.toFloat(), ends.maxOfOrNull { it.third.size.width } ?: 0, 10.dp.toPx())
                detectHorizontalDragGestures(onDragStart = { select(nearestX(xs, it.x, left, right, bars)) }) { change, _ ->
                    change.consume()
                    select(nearestX(xs, change.position.x, left, right, bars))
                }
            }) {
            val left = plotLeft(yAxis.maxOfOrNull { it.second.size.width } ?: 0, 8.dp.toPx())
            val right = plotRight(size.width, ends.maxOfOrNull { it.third.size.width } ?: 0, 10.dp.toPx())
            val labelHeight = (yAxis.firstOrNull()?.second?.size?.height ?: 0).toFloat()
            val top = labelHeight / 2
            val bottom = size.height - labelHeight - 8.dp.toPx()
            val slot = (right - left) / xs.size
            val span = (xs.last() - xs.first()).takeIf { it > 0 }
            fun px(x: Float) = if (bars) left + slot * (xs.indexOf(x) + .5f) else if (span == null) (left + right) / 2 else left + (right - left) * (x - xs.first()) / span
            fun py(y: Float): Float {
                val f = ((y - yLow) / (yHigh - yLow)).coerceIn(0f, 1f)
                return if (inverted) top + (bottom - top) * f else bottom - (bottom - top) * f
            }

            bands.forEach { band ->
                val from = px(band.from.coerceIn(xs.first(), xs.last()))
                val to = px(band.to.coerceIn(xs.first(), xs.last())).coerceAtLeast(from + 2.dp.toPx())
                drawRect(band.color.copy(alpha = .16f), Offset(from, top), Size(to - from, bottom - top))
            }
            yAxis.forEach { (v, text) ->
                val y = py(v)
                drawLine(grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
                drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2f))
            }
            var occupied = Float.NEGATIVE_INFINITY
            xAxis.forEach { (v, text) ->
                if (bars && v !in xs) return@forEach
                val x = (px(v) - text.size.width / 2f).coerceIn(0f, size.width - text.size.width)
                if (x < occupied) return@forEach
                drawText(text, topLeft = Offset(x, bottom + 8.dp.toPx()))
                occupied = x + text.size.width + 8.dp.toPx()
            }

            val floor = baseline?.let { py(it) } ?: bottom
            if (baseline != null) drawLine(muted, Offset(left, floor), Offset(right, floor), 1.dp.toPx())
            val lineWidth = 2.dp.toPx()
            if (bars) series.firstOrNull()?.let { s ->
                val zero = py(0f.coerceIn(yLow, yHigh))
                s.points.forEach { p ->
                    val v = p.y ?: return@forEach
                    val width = (slot * .62f).coerceAtMost(28.dp.toPx())
                    val y = py(v)
                    val color = if (picked == null || p.x == at) s.color else s.color.copy(alpha = .45f)
                    if (abs(zero - y) < 1f) drawCircle(color, 2.dp.toPx(), Offset(px(p.x), zero - 2.dp.toPx()))
                    else {
                        val r = CornerRadius(minOf(4.dp.toPx(), width / 2))
                        drawPath(Path().apply { addRoundRect(RoundRect(Rect(px(p.x) - width / 2, minOf(y, zero), px(p.x) + width / 2, maxOf(y, zero)), r, r, CornerRadius.Zero, CornerRadius.Zero)) }, color)
                    }
                }
            } else {
                if (picked != null) drawLine(muted, Offset(px(at), top), Offset(px(at), bottom), 1.dp.toPx())
                series.forEach { s ->
                    val path = Path()
                    val area = Path()
                    var start: Offset? = null
                    var last: Offset? = null
                    fun closeArea() {
                        val a = start; val b = last
                        if (a != null && b != null) { area.lineTo(b.x, floor); area.lineTo(a.x, floor); area.close() }
                        start = null
                    }
                    s.points.forEach { p ->
                        val v = p.y
                        if (v == null) { closeArea(); return@forEach }
                        val o = Offset(px(p.x), py(v))
                        if (start == null) { path.moveTo(o.x, o.y); area.moveTo(o.x, o.y); start = o } else { path.lineTo(o.x, o.y); area.lineTo(o.x, o.y) }
                        last = o
                    }
                    closeArea()
                    if (series.size == 1) drawPath(area, if (baseline != null) SolidColor(s.color.copy(alpha = .16f)) else Brush.verticalGradient(listOf(s.color.copy(alpha = .22f), s.color.copy(alpha = 0f)), top, bottom))
                    drawPath(path, s.color, style = Stroke(lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round,
                        pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null))
                    s.points.forEachIndexed { i, p ->
                        val v = p.y ?: return@forEachIndexed
                        // A lone point between two gaps would otherwise be invisible.
                        val alone = s.points.getOrNull(i - 1)?.y == null && s.points.getOrNull(i + 1)?.y == null
                        if (dots || alone) drawCircle(s.color, 3.dp.toPx(), Offset(px(p.x), py(v)))
                    }
                }
                if (picked != null) lines.forEach { (s, p) ->
                    val v = p?.y ?: return@forEach
                    drawCircle(surface, 7.dp.toPx(), Offset(px(at), py(v)))
                    drawCircle(s.color, 5.dp.toPx(), Offset(px(at), py(v)))
                }
            }
            if (ends.isNotEmpty()) {
                val placed = spreadLabels(ends.map { py(it.second.y!!) }, labelHeight, top, bottom)
                ends.forEachIndexed { i, (s, p, text) ->
                    val end = Offset(px(p.x), py(p.y!!))
                    if (picked == null) drawCircle(s.color, 3.5.dp.toPx(), end)
                    if (p.x < xs.last()) drawLine(s.color.copy(alpha = .35f), end, Offset(right, end.y), 1.dp.toPx())
                    drawText(text, topLeft = Offset(right + 8.dp.toPx(), placed[i] - text.size.height / 2f))
                }
            }
        }
        if (bands.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            bands.distinctBy { it.label }.forEach { band ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Canvas(Modifier.size(12.dp)) { drawRoundRect(band.color.copy(alpha = .4f), cornerRadius = CornerRadius(2.dp.toPx())) }
                    Text(band.label, color = muted, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun plotLeft(labelWidth: Int, gap: Float) = labelWidth + gap
private fun plotRight(width: Float, endLabelWidth: Int, gap: Float) = if (endLabelWidth == 0) width - gap / 2 else width - endLabelWidth - gap

private fun nearestX(xs: List<Float>, touch: Float, left: Float, right: Float, bars: Boolean): Float {
    val f = ((touch - left) / (right - left).coerceAtLeast(1f)).coerceIn(0f, 1f)
    return if (bars) xs[(f * xs.size).toInt().coerceIn(xs.indices)]
    else (xs.first() + f * (xs.last() - xs.first())).let { target -> xs.minBy { abs(it - target) } }
}

/** Short line sample used in legends and pickers. */
@Composable
fun ChartSwatch(color: Color, dashed: Boolean = false, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp, 10.dp)) {
        drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 3.dp.toPx(), cap = if (dashed) StrokeCap.Butt else StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null)
    }
}
