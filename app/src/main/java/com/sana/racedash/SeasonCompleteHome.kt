package com.sana.racedash

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sana.racedash.community.LocalTracking
import com.sana.racedash.community.trackingRace
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.share.ChampionshipShareCard
import com.sana.racedash.ui.share.SharePreviewDialog
import com.sana.racedash.ui.share.driversChampionshipShareData
import com.sana.racedash.ui.theme.getTeamColorById
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val Champagne = Color(0xFFFFD990)
private val Night = Color(0xFF101217)

@Composable
private fun ChampionPoster(
    year: Int, champion: DashboardStanding, winningTeam: ConstructorStanding,
    portrait: List<String>, rounds: Int
) {
    val team = getTeamColorById(champion.constructorId)
    Column(Modifier.fillMaxWidth().clip(RD.Shape).background(Night)
        .border(1.dp, Champagne.copy(.32f), RD.Shape), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(212.dp).clipToBounds().drawBehind {
            val center = Offset(size.width / 2, size.height * .68f)
            drawRect(Brush.radialGradient(listOf(team.copy(.56f), Night), center, size.height * .95f))
            // Concentric foil rings and two mirrored sprays of laurel leaves.
            for (i in 0..4) {
                drawCircle(Champagne.copy(if (i == 1) .75f else .2f), size.height * (.49f + i * .03f),
                    center, style = Stroke((if (i == 1) 2.dp else 1.dp).toPx()))
            }
            for (side in listOf(-1, 1)) {
                for (i in 0..12) {
                    val angle = Math.toRadians(-37.0 + 6 * i)
                    val x = center.x + side * size.height * .54f * kotlin.math.cos(angle).toFloat()
                    val y = center.y + size.height * .54f * kotlin.math.sin(angle).toFloat()
                    rotate(side * (i * 6 - 4f), Offset(x, y)) {
                        drawOval(Champagne.copy(.85f), Offset(x - 2.dp.toPx(), y - 7.dp.toPx()),
                            Size(4.dp.toPx(), 14.dp.toPx()))
                    }
                }
            }
            repeat(38) { i ->
                val x = ((i * 43) % 101) * size.width / 101f
                val y = ((i * 71) % 97) * size.height / 97f
                drawLine(Champagne.copy(.3f + i % 4 * .14f), Offset(x, y),
                    Offset(x + (i % 5 - 2).dp.toPx(), y + (i % 6 + 2).dp.toPx()), 1.4.dp.toPx())
            }
        }, Alignment.BottomCenter) {
            if (year == 2026 && champion.driverCode == "ANT") {
                Image(painterResource(R.drawable.champion_2026), null, Modifier.size(184.dp),
                    contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
            } else {
                HeadshotImage(portrait, null, Modifier.size(184.dp), fallback = {
                    Box(Modifier.size(184.dp), Alignment.Center) {
                        Text(champion.driverCode, color = Champagne, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                    }
                })
            }
            Spacer(Modifier.fillMaxWidth().height(60.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Night))))
        }
        Text("$year World Champion", color = Champagne, fontSize = 13.sp, letterSpacing = 1.5.sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text("${champion.firstName} ${champion.lastName}".trim(), color = Color.White,
            fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-1.2).sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        Text("${standingPointsLabel(champion.points.toString())} points   ·   ${plural(champion.wins, "win")}   ·   ${plural(rounds, "round")}",
            color = Color.White.copy(.84f), textAlign = TextAlign.Center, fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 12.dp))
        HorizontalDivider(Modifier.padding(top = 18.dp), color = Champagne.copy(.3f))
        Row(Modifier.fillMaxWidth().background(Color.White.copy(.04f)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TeamLogo(ConstructorBrand.resolve(winningTeam.teamName), Modifier.size(58.dp))
            Column(Modifier.weight(1f)) {
                Text("Constructors’ champion", color = Champagne, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(winningTeam.teamName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("${standingPointsLabel(winningTeam.points)} points   ·   ${plural(winningTeam.wins.toIntOrNull() ?: 0, "win")}",
                    color = Color.White.copy(.8f), fontSize = 13.sp)
            }
        }
    }
}

internal fun homeName(name: String) = name.split(" ").joinToString(" ") { token ->
    if (token.length > 2 && token.all { !it.isLetter() || it.isUpperCase() })
        token.lowercase().replaceFirstChar { it.titlecase() } else token
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeasonCompleteHome(
    year: Int, held: Boolean, drivers: List<DashboardStanding>, teams: List<ConstructorStanding>,
    profiles: Map<String, DriverProfile>, results: Map<Int, RoundResults>, races: List<Race>,
    onNext: () -> Unit, onAwards: () -> Unit, onRecap: (() -> Unit)?
) {
    var sharing by remember(year) { mutableStateOf(false) }
    val champion = drivers.singleOrNull { it.position == 1 }
    val winningTeam = teams.singleOrNull { it.position == 1 }
    val share = if (held) null else driversChampionshipShareData(year, drivers, races.size, races.size)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (held) RDState("Results held", "Reveal the final race to see the champions.")
        else if (champion != null && winningTeam != null) {
            ChampionPoster(year, champion, winningTeam, profiles[champion.driverCode]?.headshots.orEmpty(), races.size)
        } else RDState("Championship pending", "The champions appear when final standings are published.")
        PillButton("See ${year + 1} season", onNext, Modifier.fillMaxWidth().heightIn(min = 56.dp),
            accent = true, wrapText = true)
        if (!held && champion != null && winningTeam != null) {
            SectionHeader("Season in numbers", onClick = onAwards)
            val leaders = remember(results, races) {
                val rounds = races.mapNotNull { results[it.round] }
                fun leader(codes: List<String>): String? {
                    if (codes.size != races.size) return null
                    val counts = codes.groupingBy { it }.eachCount()
                    val best = counts.values.maxOrNull() ?: return null
                    return counts.filterValues { it == best }.keys.sorted().joinToString(" / ") + "  ·  $best"
                }
                val mover = computeSeasonAwards(results, races).bestSingleRaceClimb
                listOfNotNull(
                    leader(rounds.mapNotNull { it.raceResults.singleOrNull { r -> r.position == 1 }?.driverCode })
                        ?.let { "Most wins" to it },
                    leader(rounds.mapNotNull { it.qualiResults.singleOrNull { r -> r.position == 1 }?.driverCode })
                        ?.let { "Qualifying P1" to it },
                    mover?.let { "Biggest climb" to "${homeName(it.driverName)}  ·  ${it.statLine}" }
                )
            }
            if (leaders.isNotEmpty()) RDCard(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onAwards)) {
                leaders.forEachIndexed { i, (title, value) ->
                    if (i > 0) HorizontalDivider(color = RD.hair)
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), color = RD.secondary, fontSize = 14.sp)
                        Text(value, Modifier.weight(1.25f), textAlign = TextAlign.End,
                            color = RD.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (share != null) PillButton("Share the season", { sharing = true }, wrapText = true)
                if (onRecap != null) PillButton("Your $year in review", onRecap, primary = false, wrapText = true)
            }
        }
    }
    if (sharing && share != null) SharePreviewDialog("championship_$year", { sharing = false }) { ChampionshipShareCard(share) }
}

@Composable
internal fun TestingHome(testing: List<TestingSession>, roundOne: Race?) {
    val dateFormat = DateTimeFormatter.ofPattern("EEE d MMM · HH:mm")
    RDCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RDLabel("Pre-season testing")
            testing.forEach { session ->
                Text(session.name, color = RD.ink, fontWeight = FontWeight.Medium)
                Caption(session.start.format(dateFormat))
                session.results.take(5).forEach { result ->
                    Caption(listOfNotNull(result.code, result.time,
                        result.laps?.let { plural(it, "lap") }).joinToString(" · "), maxLines = 2)
                }
            }
            roundOne?.let {
                val days = Duration.between(LocalDateTime.now(), it.raceDateTime).toDays().coerceAtLeast(0)
                Caption("Round 1 · ${it.shortName} · ${if (days > 0) plural(days.toInt(), "day") else "Today"}", maxLines = 2)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeRaceActions(race: Race, year: Int, onRate: (String) -> Unit) {
    val tracking = LocalTracking.current ?: return
    val uid = tracking.account.uid ?: return
    val row = race.trackingRace(year)
    val watched = tracking.snapshot?.byRace?.get(row.id).orEmpty().isNotEmpty()
    FlowRow(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!watched && tracking.account.trackingReady && tracking.snapshot != null) {
            PillButton("Watched", { tracking.model.quickWatch(uid, row, true) }, primary = false)
        }
        PillButton("Rate", { onRate(row.id) }, primary = false)
    }
}
