package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*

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
        Caption("Official points after each round", Modifier.padding(top = 4.dp), maxLines = Int.MAX_VALUE)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ProgressionCategory.entries.forEach { tab ->
                val selected = category == tab
                Box(Modifier.weight(1f).heightIn(min = 48.dp)
                    .testTag("progression-${tab.name.lowercase()}")
                    .background(if (selected) RD.ink.copy(alpha = .08f) else Color.Transparent, RD.Shape)
                    .selectable(selected, role = Role.Tab, onClick = { onCategoryChange(tab) })
                    .padding(horizontal = 12.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(if (tab == ProgressionCategory.DRIVERS) "Drivers" else "Constructors", color = RD.ink,
                        fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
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
    // Index = colour slot. Removing a competitor leaves "" behind, so nobody else changes colour.
    var slots by rememberSaveable { mutableStateOf(ArrayList(data.series.take(5).map { it.identity.id })) }
    var selectedRound by rememberSaveable { mutableIntStateOf(data.rounds.last().round) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val selected = data.series.filter { it.identity.id in slots }
    val palette = chartSlots
    fun colorOf(id: String): Color? = palette.getOrNull(slots.indexOf(id))
    val roundIndex = data.rounds.indexOfFirst { it.round == selectedRound }.takeIf { it >= 0 } ?: data.rounds.lastIndex
    val round = data.rounds[roundIndex]
    fun toggle(id: String) {
        slots = ArrayList(toggleSlot(slots, id))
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
            selected.forEach { series ->
                val id = series.identity.id
                val label = if (data.category == ProgressionCategory.DRIVERS) series.identity.name.substringAfterLast(' ') else series.identity.name
                ProgressionChip("$label  ×", colorOf(id), true, true, "progression-selected-$id", "Remove ${series.identity.name} from chart") { toggle(id) }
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
                    val checked = id in slots
                    ProgressionChip(series.identity.name, colorOf(id), checked, checked || selected.size < 5,
                        "progression-choice-$id", null) { toggle(id) }
                }
            }
        }
        if (selected.isEmpty()) {
            Caption("Choose a competitor to show official championship points.", Modifier.padding(vertical = 12.dp), maxLines = Int.MAX_VALUE)
        } else {
            val names = remember(data) { data.rounds.associate { it.round.toFloat() to it } }
            val lines = selected.map { series ->
                val points = series.points.associateBy { it.round }
                val id = series.identity
                ChartSeries(if (data.category == ProgressionCategory.DRIVERS) id.name.substringAfterLast(' ') else id.name, colorOf(id.id) ?: palette.first(),
                    data.rounds.map { ChartPoint(it.round.toFloat(), points[it.round]?.points?.toFloatOrNull()?.takeIf(Float::isFinite)) })
            }
            RDCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                RDChart(lines, "Official championship points after each round. Missing snapshots are gaps.",
                    xLabel = { "R${it.toInt()}" }, yLabel = { it.toString().removeSuffix(".0") }, modifier = Modifier.padding(16.dp),
                    xTitle = { names[it]?.let { r -> "Round ${r.round} · ${r.name}" }.orEmpty() }, noun = "round", height = 220.dp,
                    cursor = round.round.toFloat(), onCursor = { selectedRound = it.toInt() }, plotModifier = Modifier.testTag("progression-plot"))
            }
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
                FlowRow(Modifier.fillMaxWidth().testTag("progression-detail-${series.identity.id}").semantics(mergeDescendants = true) {}.padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChartSwatch(colorOf(series.identity.id) ?: palette.first())
                        Text(series.identity.name, color = RD.ink, fontSize = 14.sp)
                    }
                    Text(if (point == null) "No points published" else listOfNotNull("${point.points} points", point.position?.let { "Position $it" }).joinToString(" · "),
                        color = RD.secondary, fontSize = 13.sp)
                }
                HorizontalDivider(color = RD.hair)
            }
        }
    }
}

@Composable
private fun ProgressionChip(label: String, color: Color?, selected: Boolean, enabled: Boolean, tag: String, description: String?, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = 48.dp).testTag(tag)
        .background(if (selected) RD.ink.copy(alpha = .06f) else Color.Transparent, RD.Shape)
        .border(1.dp, RD.hair, RD.Shape)
        .toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
        .semantics { description?.let { contentDescription = it } }
        .padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        color?.let { ChartSwatch(it) }
        Text(label, color = if (enabled) RD.ink else RD.tertiary, fontSize = 12.sp)
    }
}

/** Five colour slots: removing frees a slot in place, adding fills the first free one. */
internal fun toggleSlot(slots: List<String>, id: String, size: Int = 5): List<String> {
    if (id in slots) return slots.map { if (it == id) "" else it }
    val free = slots.indexOf("")
    return if (free >= 0) slots.mapIndexed { i, old -> if (i == free) id else old } else if (slots.size < size) slots + id else slots
}
