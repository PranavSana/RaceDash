package com.sana.racedash.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.RaceSeriesPoint
import kotlin.math.ceil

@Composable
fun RDSeriesChart(points: List<RaceSeriesPoint>, color: Color, description: String, inverted: Boolean = false, bars: Boolean = false, axisUnit: String? = null) {
    val ink = RD.secondary
    val grid = RD.hair
    val textMeasurer = rememberTextMeasurer()
    var selection by remember(points) { mutableIntStateOf(-1) }
    val selected = points.getOrNull(selection)
    val noun = if (axisUnit == null) "round" else "sample"
    fun title(point: RaceSeriesPoint): String =
        if (axisUnit == null) point.title else "${point.round} $axisUnit · ${point.raceName}"
    val xMax = (points.maxOfOrNull { it.round } ?: 1).coerceAtLeast(1)
    fun indexAt(fraction: Float): Int = if (axisUnit == null) {
        (fraction * points.size).toInt().coerceIn(points.indices)
    } else {
        points.indices.minByOrNull { kotlin.math.abs(points[it].round - fraction * xMax) } ?: 0
    }
    val maximum = if (inverted) (points.mapNotNull { it.value }.maxOrNull() ?: 20f).coerceAtLeast(20f)
        else (ceil((points.mapNotNull { it.value }.maxOrNull() ?: 1f) / 10f) * 10f).coerceAtLeast(10f)
    val ticks = if (inverted) listOf(1f, 5f, 10f, 15f, 20f) + listOf(maximum).filter { it > 20f }
        else listOf(maximum, maximum / 2f, 0f)
    val labelStyle = TextStyle(color = ink, fontSize = 10.sp)
    RDCard(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        if (points.isEmpty()) {
            Caption("No results published yet", Modifier.padding(16.dp))
            return@RDCard
        }
        Column(Modifier.padding(14.dp)) {
            // Fixed two-line readout keeps the chart from shifting while a point is dragged.
            Column(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(selected?.let(::title) ?: "Tap or drag to inspect a $noun", color = ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(selected?.valueLabel ?: " ", color = RD.ink, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(172.dp)
                .semantics {
                    contentDescription = description + if (inverted) ". P1 at top." else ""
                    stateDescription = selected?.let { "${title(it)} · ${it.valueLabel}" } ?: "${points.size} ${noun}s. No $noun selected."
                    customActions = listOf(
                        CustomAccessibilityAction("Next $noun") { selection = (selection + 1).coerceAtMost(points.lastIndex); true },
                        CustomAccessibilityAction("Previous $noun") { selection = (if (selection < 0) points.lastIndex else selection - 1).coerceAtLeast(0); true }
                    )
                }
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val left = 34.dp.toPx()
                        selection = indexAt((offset.x - left) / (size.width - left - 8.dp.toPx()).coerceAtLeast(1f))
                    }
                }
                .pointerInput(points) {
                    detectHorizontalDragGestures(onDragStart = { offset ->
                        val left = 34.dp.toPx()
                        selection = indexAt((offset.x - left) / (size.width - left - 8.dp.toPx()).coerceAtLeast(1f))
                    }) { change, _ ->
                        change.consume()
                        val left = 34.dp.toPx()
                        selection = indexAt((change.position.x - left) / (size.width - left - 8.dp.toPx()).coerceAtLeast(1f))
                    }
                }
            ) {
                val left = 34.dp.toPx()
                val top = 8.dp.toPx()
                val bottom = size.height - 24.dp.toPx()
                val width = (size.width - left - 8.dp.toPx()).coerceAtLeast(1f)
                val step = width / points.size
                fun y(value: Float) = top + (bottom - top) * if (inverted) (value - 1) / (maximum - 1) else 1 - value / maximum
                ticks.forEach { tick ->
                    val label = if (inverted) "P${tick.toInt()}" else tick.toInt().toString()
                    val measured = textMeasurer.measure(label, labelStyle)
                    drawText(measured, topLeft = Offset(0f, y(tick) - measured.size.height / 2f))
                    drawLine(grid, Offset(left, y(tick)), Offset(left + width, y(tick)), 1.dp.toPx())
                }
                val labelEvery = ceil(points.size / 5f).toInt().coerceAtLeast(1)
                var previous: Offset? = null
                points.forEachIndexed { i, point ->
                    val x = if (axisUnit == null) left + step * (i + .5f) else left + width * point.round / xMax
                    if (i % labelEvery == 0 || i == points.lastIndex) {
                        drawLine(grid, Offset(x, top), Offset(x, bottom), .5.dp.toPx())
                        // Leave room for the final round label on short and dense series.
                        if (i == points.lastIndex || points.lastIndex - i >= labelEvery) {
                            val label = textMeasurer.measure(if (axisUnit == null) "R${point.round}" else "${point.round}$axisUnit", labelStyle)
                            drawText(label, topLeft = Offset((x - label.size.width / 2f).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f)), bottom + 6.dp.toPx()))
                        }
                    }
                    if (i == selection) drawLine(ink, Offset(x, top), Offset(x, bottom), 1.dp.toPx())
                    val value = point.value
                    if (value == null) { previous = null; return@forEachIndexed }
                    val position = Offset(x, y(value))
                    if (bars) {
                        if (value == 0f) drawCircle(color, 3.dp.toPx(), position, style = Stroke(1.5.dp.toPx()))
                        else drawRect(color, Offset(x - step * .3f, position.y), Size(step * .6f, bottom - position.y))
                    } else {
                        previous?.let { drawLine(color, it, position, 2.dp.toPx()) }
                        if (axisUnit == null || previous == null) drawCircle(color, 3.dp.toPx(), position)
                        previous = position
                    }
                    if (i == selection) drawCircle(ink, 5.dp.toPx(), position, style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
}
