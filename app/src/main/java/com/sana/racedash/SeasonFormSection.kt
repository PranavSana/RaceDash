package com.sana.racedash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.RoundResults
import com.sana.racedash.ui.components.*

private enum class FormMetric(val label: String) { Points("Points per round"), Qualifying("Qualifying gap") }

/**
 * Season Form for the championship area (Drivers tab and the Home → Explore route). Coverage is stated on screen: it is
 * built from the active season's published race/sprint points and qualifying lap times; the bundled 1950–2022 archive
 * carries classification rows but no qualifying times, so no gaps are ever shown for those seasons.
 */
@Composable
internal fun SeasonFormSection(results: Map<Int, RoundResults>, races: List<Race>, modifier: Modifier = Modifier) {
    val calendar = remember(races) { races.associateBy { it.round } }
    val form = remember(results, calendar) { buildSeasonForm(formInputs(results, calendar)) }
    var metric by rememberSaveable { mutableStateOf(FormMetric.Points) }
    Column(modifier.fillMaxWidth().padding(top = 24.dp).testTag("season-form")) {
        HorizontalDivider(color = RD.hair)
        Text("Season Form", Modifier.padding(top = 16.dp).semantics { heading() }, color = RD.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Caption("Published points per round and gap to the quickest qualifying lap · ${com.sana.racedash.data.FirebaseRepository.ACTIVE_SEASON} season", Modifier.padding(top = 4.dp), maxLines = Int.MAX_VALUE)
        if (form.rounds.isEmpty()) {
            Caption("Season Form appears when session results are available.", Modifier.padding(top = 12.dp), maxLines = Int.MAX_VALUE)
            return@Column
        }
        val order = remember(form) { form.drivers.map { it.code } }
        val selected = remember(form.drivers.size) { mutableStateOf(order.take(3).toSet()) }
        Spacer(Modifier.height(10.dp))
        RDTabs(FormMetric.entries.map { it.label }, metric.ordinal, { metric = FormMetric.entries[it] })
        Spacer(Modifier.height(10.dp))
        DriverChipRow(order, { c -> form.drivers.first { it.code == c }.team }, selected)
        Spacer(Modifier.height(8.dp))
        val shown = form.drivers.filter { it.code in selected.value }
        if (metric == FormMetric.Qualifying && form.rounds.none { it.hasQualifyingTimes }) {
            Caption("No qualifying lap times are published for this season yet, so no gaps are shown.", Modifier.padding(vertical = 8.dp), maxLines = Int.MAX_VALUE)
        } else FormChart(shown, form.rounds.map { it.round }, metric)
        shown.forEach { FormSummaryRow(it, metric) }
        val unknown = form.drivers.sumOf { it.unknownRounds }
        if (unknown > 0) Caption("$unknown driver-round(s) have incomplete points. Available session points still count toward the totals.", Modifier.padding(top = 8.dp), maxLines = Int.MAX_VALUE)
        Caption("Totals use available race and sprint points and can differ from official standings. The feed uses zero for both zero points and missing points.", Modifier.padding(top = 4.dp), maxLines = Int.MAX_VALUE)
    }
}

@Composable
private fun FormChart(drivers: List<FormDriver>, rounds: List<Int>, metric: FormMetric) {
    fun value(p: FormPoint): Double? = if (metric == FormMetric.Points) p.availablePoints else p.qualiGap
    val all = drivers.flatMap { d -> d.points.mapNotNull(::value) }
    if (all.isEmpty()) {
        Caption("Select a driver with published ${if (metric == FormMetric.Points) "points" else "qualifying times"}.", Modifier.padding(vertical = 8.dp), maxLines = 2)
        return
    }
    val lo = 0.0
    val hi = all.max().coerceAtLeast(if (metric == FormMetric.Points) 1.0 else 0.5)
    val grid = RD.hair
    val description = "${metric.label} by round for ${drivers.joinToString { it.code }}. Round ${rounds.first()} to ${rounds.last()}."
    Canvas(Modifier.fillMaxWidth().height(170.dp).semantics { contentDescription = description }) {
        listOf(0f, .5f, 1f).forEach { f -> drawLine(grid, Offset(0f, size.height * f), Offset(size.width, size.height * f)) }
        val steps = (rounds.size - 1).coerceAtLeast(1)
        drivers.forEach { d ->
            val color = getTeamColor(d.team)
            val byRound = d.points.associateBy { it.round }
            val path = Path()
            var open = false
            rounds.forEachIndexed { i, r ->
                val observation = byRound[r]
                val v = observation?.let(::value)
                if (v == null) { open = false; return@forEachIndexed }
                val x = size.width * i / steps
                val frac = ((v - lo) / (hi - lo)).toFloat()
                // points: more is better → top; gap: smaller is better → top
                val y = size.height * (if (metric == FormMetric.Points) 1f - frac else frac)
                if (metric == FormMetric.Points && observation?.scored == null) {
                    open = false
                    drawCircle(color, 4.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
                } else {
                    if (!open) { path.moveTo(x, y); open = true } else path.lineTo(x, y)
                    drawCircle(color, 4.dp.toPx(), Offset(x, y))
                }
            }
            drawPath(path, color, style = Stroke(width = 3f))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("R${rounds.first()}", fontSize = 10.sp, color = RD.tertiary)
        Text(if (metric == FormMetric.Points) "0–%.0f pts · outlined dots = partial points".format(hi) else "quickest lap 0.000 → %.3f s · gaps = no time".format(hi), fontSize = 10.sp, color = RD.tertiary)
        Text("R${rounds.last()}", fontSize = 10.sp, color = RD.tertiary)
    }
}

@Composable
private fun FormSummaryRow(d: FormDriver, metric: FormMetric) {
    val text = when (metric) {
        FormMetric.Points -> (d.totalPoints?.let { "${formatTeamPoints(it.toFloat())} pts" } ?: "Points unavailable") +
            if (d.unknownRounds > 0) " · ${d.unknownRounds} incomplete round(s)" else ""
        FormMetric.Qualifying -> d.avgQualiGap?.let { avg ->
            "avg +%.3f s · ${d.qualiSamples} rounds".format(avg) + (d.qualiTrend?.let { t ->
                when { t < -0.005 -> " · closing" ; t > 0.005 -> " · opening"; else -> " · steady" }
            } ?: "")
        } ?: "no qualifying times"
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics(mergeDescendants = true) { contentDescription = "${d.name}: $text" }, verticalAlignment = Alignment.CenterVertically) {
        Text(d.code, Modifier.width(52.dp), fontWeight = FontWeight.Bold, fontSize = 13.sp, color = readableTeamColor(getTeamColor(d.team)))
        Text(d.name, Modifier.weight(1f), fontSize = 13.sp, color = RD.ink, maxLines = 1)
        Text(text, fontSize = 12.sp, color = RD.secondary)
    }
}

/** Full-screen Season Form, opened from Home → Explore. Back returns to Home. */
@Composable
fun SeasonFormScreen(viewModel: DashboardViewModel, onBack: () -> Unit) {
    val results by viewModel.resultsByRound.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Season Form", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            SeasonFormSection(results, races, Modifier.padding(top = 0.dp))
        }
    }
}
