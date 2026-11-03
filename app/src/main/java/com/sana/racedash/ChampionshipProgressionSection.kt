package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.Caption
import com.sana.racedash.ui.components.RD
import kotlin.math.roundToInt

/** Official post-round snapshots; the chart never accumulates race scores or derives positions. */
@Composable
internal fun ChampionshipProgressionSection(
    season: Int,
    category: ProgressionCategory,
    state: Result<ChampionshipProgression>,
    onCategoryChange: (ProgressionCategory) -> Unit,
    onRetry: () -> Unit
) {
    val saved = rememberSaveableStateHolder()
    Column(Modifier.fillMaxWidth().padding(top = 24.dp).testTag("championship-progression")) {
        HorizontalDivider(color = RD.hair)
        Text("Championship progression", Modifier.padding(top = 16.dp).semantics { heading() },
            color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Caption("Official points after each round · gaps mean no snapshot", Modifier.padding(top = 4.dp), maxLines = Int.MAX_VALUE)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressionCategory.entries.forEach { tab ->
                val selected = category == tab
                val ink by animateColorAsState(if (selected) RD.ink else RD.secondary, tween(160), label = "championship category")
                Column(Modifier.weight(1f).heightIn(min = 48.dp)
                    .testTag("progression-${tab.name.lowercase()}")
                    .selectable(selected, role = Role.Tab, onClick = { onCategoryChange(tab) }), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (tab == ProgressionCategory.DRIVERS) "Drivers" else "Constructors", color = ink,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp),
                        fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    HorizontalDivider(color = if (selected) RD.ink else RD.hair, thickness = if (selected) 2.dp else 1.dp)
                }
            }
        }
        val current = if (state is Result.Success && (state.data.season != season || state.data.category != category)) Result.Loading else state
        when (current) {
            Result.Loading -> ProgressionMessage("Loading progression", "Loading the selected championship's round snapshots.")
            is Result.Error -> ProgressionMessage("Progression unavailable", current.message, onRetry)
            is Result.Success -> {
                val data = current.data
                when {
                    !data.contested -> ProgressionMessage("Not contested · introduced in 1958")
                    data.rounds.isEmpty() || data.series.none { it.points.isNotEmpty() } -> ProgressionMessage(data.message ?: "No championship snapshots available yet")
                    else -> saved.SaveableStateProvider("$season-${category.name}") { ProgressionContent(data) }
                }
            }
        }
    }
}

@Composable
private fun ProgressionMessage(title: String, detail: String? = null, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
        Text(title, color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        detail?.let { Caption(it, Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE) }
        retry?.let { TextButton(it, Modifier.heightIn(min = 48.dp).testTag("progression-retry")) { Text("Retry progression", color = RD.ink) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProgressionContent(data: ChampionshipProgression) {
    var selectedIds by rememberSaveable { mutableStateOf(ArrayList(data.series.take(5).map { it.identity.id })) }
    var selectedRound by rememberSaveable { mutableIntStateOf(data.rounds.last().round) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val selected = data.series.filter { it.identity.id in selectedIds }
    val styles = remember(selected) { resolveProgressionStyles(selected.map { it.identity.id }) }
    val roundIndex = data.rounds.indexOfFirst { it.round == selectedRound }.takeIf { it >= 0 } ?: data.rounds.lastIndex
    val round = data.rounds[roundIndex]
    fun toggle(id: String) {
        selectedIds = ArrayList(if (id in selectedIds) selectedIds - id else if (selected.size < 5) selectedIds + id else selectedIds)
    }
    fun move(delta: Int): Boolean {
        val next = (roundIndex + delta).coerceIn(data.rounds.indices)
        selectedRound = data.rounds[next].round
        return next != roundIndex
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Caption(if (data.completed) "Season championship" else "Current championship", maxLines = Int.MAX_VALUE)
        data.message?.let { Caption(it, Modifier.padding(top = 6.dp), maxLines = Int.MAX_VALUE) }
        FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            selected.forEachIndexed { index, series ->
                val id = series.identity.id
                val label = if (data.category == ProgressionCategory.DRIVERS) series.identity.name.substringAfterLast(' ') else series.identity.name
                ProgressionChip("${index + 1} $label ×", styles.getValue(id), true, true, "progression-selected-$id", "Remove ${series.identity.name} from chart") { toggle(id) }
            }
        }
        TextButton(onClick = { choosing = !choosing }, modifier = Modifier.heightIn(min = 48.dp).testTag("progression-choose")
            .semantics { stateDescription = if (choosing) "Expanded" else "Collapsed" }) {
            Text(if (choosing) "Done choosing · ${selected.size}/5" else "Choose ${if (data.category == ProgressionCategory.DRIVERS) "drivers" else "constructors"} · ${selected.size}/5", color = RD.ink, fontSize = 12.sp)
        }
        if (choosing) {
            Caption("Select up to 5. Remove a selection to add another.", maxLines = Int.MAX_VALUE)
            FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.series.forEach { series ->
                    val id = series.identity.id
                    val checked = id in selectedIds
                    ProgressionChip(series.identity.name, styles[id] ?: progressionStyle(id), checked, checked || selected.size < 5,
                        "progression-choice-$id", null) { toggle(id) }
                }
            }
        }
        if (selected.isEmpty()) {
            Caption("Choose a competitor to show official championship points.", Modifier.padding(vertical = 12.dp), maxLines = Int.MAX_VALUE)
        } else {
            ProgressionPlot(data.rounds, selected, styles, roundIndex, { selectedRound = data.rounds[it].round }, { move(-1) }, { move(1) })
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { move(-1) }, enabled = roundIndex > 0,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("progression-previous").semantics { contentDescription = "Previous round" }, contentPadding = PaddingValues(8.dp)) {
                    Text("‹", fontSize = 24.sp, color = if (roundIndex > 0) RD.ink else RD.tertiary)
                }
                Text("Round ${round.round} · ${round.name}", Modifier.weight(1f).testTag("progression-round").semantics { liveRegion = LiveRegionMode.Polite },
                    color = RD.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                TextButton(onClick = { move(1) }, enabled = roundIndex < data.rounds.lastIndex,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).testTag("progression-next").semantics { contentDescription = "Next round" }, contentPadding = PaddingValues(8.dp)) {
                    Text("›", fontSize = 24.sp, color = if (roundIndex < data.rounds.lastIndex) RD.ink else RD.tertiary)
                }
            }
            selected.sortedBy { series -> series.points.firstOrNull { it.round == round.round }?.position ?: Int.MAX_VALUE }.forEach { series ->
                val point = series.points.firstOrNull { it.round == round.round }
                Column(Modifier.fillMaxWidth().testTag("progression-detail-${series.identity.id}").semantics(mergeDescendants = true) {}.padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProgressionMarker(styles.getValue(series.identity.id))
                        Text("${selected.indexOf(series) + 1} · ${series.identity.name}", color = RD.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    }
                    Text(if (point == null) "No snapshot" else "${point.points} points · ${point.position?.let { "Position $it" } ?: "Position unavailable"}",
                        Modifier.padding(start = 32.dp, top = 3.dp), color = RD.secondary, fontSize = 12.sp)
                }
                HorizontalDivider(color = RD.hair)
            }
            Caption("Tap or drag the chart to inspect a round", Modifier.padding(top = 8.dp), maxLines = Int.MAX_VALUE)
        }
    }
}

@Composable
private fun ProgressionChip(label: String, style: Int, selected: Boolean, enabled: Boolean, tag: String, description: String?, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) RD.ink.copy(alpha = .08f) else Color.Transparent, tween(160), label = "chart selection")
    Row(Modifier.heightIn(min = 48.dp).testTag(tag)
        .background(fill, RD.Shape)
        .border(1.dp, RD.hair, RD.Shape)
        .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
        .semantics { description?.let { contentDescription = it } }
        .padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ProgressionMarker(style)
        Text(label, modifier = Modifier.weight(1f, fill = false), color = if (enabled) RD.ink else RD.tertiary, fontSize = 13.sp)
    }
}

// ID-based chart colors stay stable when selection/order changes; team liveries are unrelated.
private val ProgressionDarkColors = listOf(Color(0xFF81C8FF), Color(0xFFFFCF66), Color(0xFFC4A7FF), Color(0xFF6FDBBA), Color(0xFFFF9BAB))
private val ProgressionLightColors = listOf(Color(0xFF005CA8), Color(0xFF8C5400), Color(0xFF6944A3), Color(0xFF006D59), Color(0xFFA62959))
private fun progressionStyle(id: String) = Math.floorMod(id.hashCode(), 75)

/** Resolve the visible (at most five) styles in ID order, retaining each ID's color. */
internal fun resolveProgressionStyles(ids: List<String>): Map<String, Int> {
    val used = mutableSetOf<Int>()
    return ids.distinct().sorted().associateWith { id ->
        var style = progressionStyle(id)
        while (!used.add(style)) style = (style + 5) % 75
        style
    }
}

private fun progressionDash(style: Int, density: Float): PathEffect? = when (style / 25) {
    1 -> PathEffect.dashPathEffect(floatArrayOf(7 * density, 3 * density))
    2 -> PathEffect.dashPathEffect(floatArrayOf(2 * density, 3 * density))
    else -> null
}

@Composable
private fun ProgressionMarker(style: Int) {
    val color = (if (RD.dark) ProgressionDarkColors else ProgressionLightColors)[style % 5]
    Canvas(Modifier.width(24.dp).height(16.dp)) {
        drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), pathEffect = progressionDash(style, density))
        progressionMarker(style / 5 % 5, color, center, 4.dp.toPx())
    }
}

private fun DrawScope.progressionMarker(style: Int, color: Color, point: Offset, radius: Float) {
    when (style) {
        0 -> drawCircle(color, radius, point)
        1 -> drawRect(color, point - Offset(radius, radius), Size(radius * 2, radius * 2))
        2 -> drawPath(Path().apply { moveTo(point.x, point.y - radius); lineTo(point.x + radius, point.y); lineTo(point.x, point.y + radius); lineTo(point.x - radius, point.y); close() }, color)
        3 -> drawPath(Path().apply { moveTo(point.x, point.y - radius); lineTo(point.x + radius, point.y + radius); lineTo(point.x - radius, point.y + radius); close() }, color)
        else -> {
            drawLine(color, point - Offset(radius, radius), point + Offset(radius, radius), 2.dp.toPx())
            drawLine(color, point + Offset(-radius, radius), point + Offset(radius, -radius), 2.dp.toPx())
        }
    }
}

@Composable
private fun ProgressionPlot(rounds: List<ProgressionRound>, series: List<ProgressionSeries>, styles: Map<String, Int>, selectedIndex: Int, onRound: (Int) -> Unit, previous: () -> Boolean, next: () -> Boolean) {
    val values = remember(series) { series.flatMap { it.points }.mapNotNull { it.points.toFloatOrNull()?.takeIf(Float::isFinite) } }
    val minimum = minOf(0f, values.minOrNull() ?: 0f)
    val maximum = maxOf(1f, values.maxOrNull() ?: 1f)
    val ink = RD.secondary
    val grid = RD.hair
    val colors = if (RD.dark) ProgressionDarkColors else ProgressionLightColors
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = ink, fontSize = 10.sp)
    val maximumLabel = measurer.measure(maximum.toString().removeSuffix(".0"), labelStyle)
    val minimumLabel = measurer.measure(minimum.toString().removeSuffix(".0"), labelStyle)
    val leftWidth = maxOf(maximumLabel.size.width, minimumLabel.size.width).toFloat()
    Canvas(Modifier.fillMaxWidth().height(168.dp).testTag("progression-plot")
        .semantics {
            contentDescription = "Official championship points after each round. Missing snapshots are gaps."
            stateDescription = "Round ${rounds[selectedIndex].round} · ${rounds[selectedIndex].name}"
            customActions = listOf(CustomAccessibilityAction("Previous round", previous), CustomAccessibilityAction("Next round", next))
        }
        .pointerInput(rounds, leftWidth) {
            detectTapGestures { offset ->
                val left = leftWidth + 8.dp.toPx()
                val width = (size.width - left - 8.dp.toPx()).coerceAtLeast(1f)
                onRound((((offset.x - left) / width) * rounds.lastIndex).roundToInt().coerceIn(rounds.indices))
            }
        }
        .pointerInput(rounds, leftWidth) {
            fun choose(x: Float) {
                val left = leftWidth + 8.dp.toPx()
                val width = (size.width - left - 8.dp.toPx()).coerceAtLeast(1f)
                onRound((((x - left) / width) * rounds.lastIndex).roundToInt().coerceIn(rounds.indices))
            }
            detectHorizontalDragGestures(onDragStart = { choose(it.x) }) { change, _ -> change.consume(); choose(change.position.x) }
        }) {
        val left = leftWidth + 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = maxOf(maximumLabel.size.height / 2f, 8.dp.toPx())
        val bottom = size.height - maximumLabel.size.height - 10.dp.toPx()
        fun x(index: Int) = if (rounds.size == 1) (left + right) / 2 else left + (right - left) * index / rounds.lastIndex
        fun y(value: Float) = bottom - (bottom - top) * (value - minimum) / (maximum - minimum)
        listOf(minimum, (maximum + minimum) / 2f, maximum).forEach { tick ->
            drawLine(grid, Offset(left, y(tick)), Offset(right, y(tick)), 1.dp.toPx())
        }
        drawText(maximumLabel, topLeft = Offset(0f, y(maximum) - maximumLabel.size.height / 2f))
        drawText(minimumLabel, topLeft = Offset(0f, y(minimum) - minimumLabel.size.height / 2f))
        listOf(0, rounds.lastIndex).distinct().forEach { index ->
            val label = measurer.measure("R${rounds[index].round}", labelStyle)
            drawText(label, topLeft = Offset((x(index) - label.size.width / 2).coerceIn(0f, (size.width - label.size.width).coerceAtLeast(0f)), bottom + 6.dp.toPx()))
        }
        drawLine(ink, Offset(x(selectedIndex), top), Offset(x(selectedIndex), bottom), 1.dp.toPx())
        series.forEach { competitor ->
            val style = styles.getValue(competitor.identity.id)
            val points = competitor.points.associateBy { it.round }
            val dash = progressionDash(style, density)
            var previousPoint: Offset? = null
            rounds.forEachIndexed { index, round ->
                val value = points[round.round]?.points?.toFloatOrNull()?.takeIf(Float::isFinite)
                if (value == null) { previousPoint = null; return@forEachIndexed }
                val point = Offset(x(index), y(value))
                previousPoint?.let { drawLine(colors[style % 5], it, point, 1.5.dp.toPx(), pathEffect = dash) }
                progressionMarker(style / 5 % 5, colors[style % 5], point, if (index == selectedIndex) 4.dp.toPx() else 2.dp.toPx())
                if (index == selectedIndex) drawCircle(ink, 6.dp.toPx(), point, style = Stroke(1.dp.toPx()))
                previousPoint = point
            }
        }
    }
}
