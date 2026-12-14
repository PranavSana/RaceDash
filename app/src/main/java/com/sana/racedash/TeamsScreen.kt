package com.sana.racedash

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.CareerProfile
import com.sana.racedash.data.ProfileIdentity
import com.sana.racedash.data.ProfileKind
import com.sana.racedash.data.ConstructorStanding
import com.sana.racedash.data.RoundResults
import com.sana.racedash.data.calculateF1Points
import com.sana.racedash.data.calculateSprintPoints
import com.sana.racedash.ui.components.*

/* ─────────────────────────────────────────────
   TEAM MODEL  (11 teams, 2026)
───────────────────────────────────────────── */

/** Current identity metadata only; career records come from ProfileRepository. */
data class Team(
    val id: String,
    val name: String,
    val shortName: String,
    val base: String,
    val teamPrincipal: String,
    val color: Color,
    val accentColor: Color,
    val nationality: String,
    val nationalityFlag: String,
    val drivers: List<String>,
    val powerUnit: String
)

fun get2026Teams(): List<Team> = listOf(
    Team("mclaren","McLaren F1 Team","McLaren","Woking, UK","Andrea Stella",
        ConstructorBrand.resolve("mclaren").color,Color(0xFF000000),"British","🇬🇧",
        listOf("Lando Norris","Oscar Piastri"),"Mercedes"),
    Team("mercedes","Mercedes-AMG Petronas","Mercedes","Brackley, UK","Toto Wolff",
        ConstructorBrand.resolve("mercedes").color,Color(0xFF000000),"German","🇩🇪",
        listOf("Kimi Antonelli","George Russell"),"Mercedes"),
    Team("ferrari","Scuderia Ferrari","Ferrari","Maranello, Italy","Frédéric Vasseur",
        ConstructorBrand.resolve("ferrari").color,Color(0xFFFFD700),"Italian","🇮🇹",
        listOf("Charles Leclerc","Lewis Hamilton"),"Ferrari"),
    Team("red_bull","Oracle Red Bull Racing","Red Bull","Milton Keynes, UK","Laurent Mekies",
        ConstructorBrand.resolve("red_bull").color,Color(0xFFCC1E4A),"Austrian","🇦🇹",
        listOf("Max Verstappen","Isack Hadjar"),"Red Bull Ford"),
    Team("aston_martin","Aston Martin Aramco","Aston Martin","Silverstone, UK","Adrian Newey",
        ConstructorBrand.resolve("aston_martin").color,Color(0xFFCEDC00),"British","🇬🇧",
        listOf("Fernando Alonso","Lance Stroll"),"Red Bull Ford"),
    Team("alpine","BWT Alpine F1 Team","Alpine","Enstone, UK","Flavio Briatore · Steve Nielsen",
        ConstructorBrand.resolve("alpine").color,Color(0xFFFF87BC),"French","🇫🇷",
        listOf("Pierre Gasly","Franco Colapinto"),"Mercedes"),
    Team("williams","Williams Racing","Williams","Grove, UK","James Vowles",
        ConstructorBrand.resolve("williams").color,Color(0xFF002F5F),"British","🇬🇧",
        listOf("Carlos Sainz","Alexander Albon"),"Mercedes"),
    Team("haas","TGR Haas F1 Team","Haas","Kannapolis, USA","Ayao Komatsu",
        ConstructorBrand.resolve("haas").color,Color(0xFFE8002D),"American","🇺🇸",
        listOf("Esteban Ocon","Oliver Bearman"),"Ferrari"),
    Team("racing_bulls","Visa Cash App Racing Bulls","Racing Bulls","Faenza, Italy","Alan Permane",
        ConstructorBrand.resolve("racing_bulls").color,Color(0xFFFFFFFF),"Italian","🇮🇹",
        listOf("Liam Lawson","Arvid Lindblad"),"Red Bull Ford"),
    Team("audi","Audi F1 Team","Audi","Hinwil, Switzerland","Mattia Binotto",
        ConstructorBrand.resolve("audi").color,Color(0xFFBB0A30),"German","🇩🇪",
        listOf("Nico Hulkenberg","Gabriel Bortoleto"),"Audi"),
    Team("cadillac","Cadillac F1 Team","Cadillac","Silverstone, UK","Marcin Budkowski",
        ConstructorBrand.resolve("cadillac").color,Color(0xFFA71930),"American","🇺🇸",
        listOf("Valtteri Bottas","Sergio Perez"),"Ferrari")
)

/* ─────────────────────────────────────────────
   TEAMS LIST SCREEN  (instant load, sorted)
───────────────────────────────────────────── */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun TeamsScreen(onTeamClick: (Team) -> Unit, viewModel: DashboardViewModel) {
    val activeYear = viewModel.raceCatalog.seasonUpdates?.collectAsStateWithLifecycle()?.value
        ?: viewModel.raceCatalog.activeSeason
    val state by viewModel.constructorStandingsResult.collectAsStateWithLifecycle()
    val standings by viewModel.constructorStandings.collectAsStateWithLifecycle()
    val drivers by viewModel.driverStandings.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val teams = remember(profiles, standings, activeYear) {
        val fallback = get2026Teams().takeIf { activeYear == 2026 }.orEmpty().associateBy { ConstructorBrand.resolve(it.id).id }
        val names = (profiles.values.map { it.teamName } + standings.map { it.teamName }).filter { it.isNotBlank() }.distinct()
        if (names.isEmpty()) fallback.values.toList() else names.map { name ->
            val brand = ConstructorBrand.resolve(name)
            val members = profiles.values.filter { ConstructorBrand.resolve(it.teamName).id == brand.id }
            val roster = members.map { it.fullName }.filter { it.isNotBlank() }
            val color = members.firstOrNull().teamColorOrDefault(name)
            fallback[brand.id]?.let { team -> team.copy(color = color, drivers = roster.ifEmpty { team.drivers }) }
                ?: Team(brand.id, name, name, "", "", color, color, "", "", roster, "")
        }
    }
    val resultsHeld = com.sana.racedash.community.LocalTracking.current?.heldRaceId != null
    var sharing by remember { mutableStateOf<Team?>(null) }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Constructors' championship")
        if (resultsHeld) {
            RDState("Results held", "Reveal race results to see constructor standings.")
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxSize()) {
            item { RDLabel("${standings.size} teams · $activeYear"); RDDisplay("Teams", Modifier.padding(top = 10.dp, bottom = 18.dp)) }
            if (standings.isEmpty()) item {
                when (val result = state) {
                    is com.sana.racedash.data.Result.Error -> RDState("Constructors unavailable", result.message, viewModel::refresh)
                    is com.sana.racedash.data.Result.Success -> RDState("Standings start after round 1", "Constructor standings will appear after publication.")
                    else -> RDState("Loading constructors", "Waiting for championship data.")
                }
            }
            items(standings, key = { it.teamName }) { s ->
                val team = teams.find { ConstructorBrand.resolve(it.id).id == ConstructorBrand.resolve(s.teamName).id }
                if (team != null) RDCard(Modifier.fillMaxWidth().combinedClickable(onClick = rememberHapticClick { onTeamClick(team) }, onLongClick = { sharing = team })) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 106.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).height(84.dp).background(team.color))
                        Column(Modifier.weight(1f).padding(14.dp)) {
                            Text("${s.position}   ${team.shortName}", color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            val teamDrivers = drivers.filter { ConstructorBrand.resolve(it.constructorId).id == ConstructorBrand.resolve(team.id).id }.take(2)
                            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                teamDrivers.forEach { d -> RDPortrait(profiles[d.driverCode]?.headshots.orEmpty(), d.driverCode, team.color, Modifier.padding(end = 4.dp).size(24.dp)) }
                                Caption(teamDrivers.joinToString(" · ") { it.lastName }, Modifier.weight(1f), maxLines = 2)
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.fillMaxWidth().height(3.dp).background(RD.hair)) { Box(Modifier.fillMaxWidth(((s.points.toFloatOrNull() ?: 0f) / (standings.firstOrNull()?.points?.toFloatOrNull() ?: 1f).coerceAtLeast(1f)).coerceIn(0f, 1f)).fillMaxHeight().background(team.color)) }
                        }
                        Column(Modifier.padding(end = 14.dp).widthIn(min = 72.dp), horizontalAlignment = Alignment.End) {
                            TeamLogo(ConstructorBrand.resolve(team.id), Modifier.padding(bottom = 6.dp).size(width = 72.dp, height = 48.dp))
                            Text(standingPointsLabel(s.points), color = RD.ink, fontSize = 20.sp)
                            s.wins.toIntOrNull()?.let { Caption(plural(it, "win")) }
                        }
                    }
                } else RDCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${s.position}   ${s.teamName}", color = RD.ink, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Caption("${s.points} pts · ${s.wins} wins", Modifier.padding(top = 8.dp))
                        }
                        TeamLogo(ConstructorBrand.resolve(s.teamName), Modifier.size(width = 72.dp, height = 48.dp))
                    }
                }
            }
            item { DataFreshness(viewModel.lastUpdated.collectAsStateWithLifecycle().value) }
        }
    }
    sharing?.let { team -> com.sana.racedash.ui.share.SharePreviewDialog("team_${team.id}", { sharing = null }) { com.sana.racedash.ui.share.ConstructorShareCard(team, standings.find { ConstructorBrand.resolve(it.teamName).id == ConstructorBrand.resolve(team.id).id }) } }
}

/* ─────────────────────────────────────────────
   TEAM DETAIL SCREEN
───────────────────────────────────────────── */

data class TeamRacePoints(val round: Int, val raceShort: String, val flag: String, val points: Double, val bestPosition: Int?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamDetailScreen(
    team: Team,
    races: List<Race>,
    constructorStandings: List<ConstructorStanding> = emptyList(),
    driverStandings: List<DashboardStanding> = emptyList(),
    resultsByRound: Map<Int, RoundResults> = emptyMap(),
    profiles: Map<String, com.sana.racedash.data.DriverProfile> = emptyMap(),
    onDriverClick: (String) -> Unit = {},
    onBack: () -> Unit,
    career: CareerProfile? = null,
    onRetry: () -> Unit = {},
    onCareerDriver: (String) -> Unit = {},
    onCareerConstructor: (String) -> Unit = {},
    onShare: (() -> Unit)? = null,
    activeYear: Int = com.sana.racedash.data.FirebaseRepository.FALLBACK_SEASON
) {
    // Get standing from Firebase constructor standings
    val brand = ConstructorBrand.resolve(team.id)
    val standing = constructorStandings.find { ConstructorBrand.resolve(it.teamName).id == brand.id }
    val teamDrivers = driverStandings.filter { ConstructorBrand.resolve(it.constructorId).id == brand.id }.sortedBy { it.position }

    // Build race history from Firebase resultsByRound
    val raceHistory = remember(resultsByRound, races, team.id) {
        races.filter { it.status == SessionStatus.COMPLETED }
            .mapNotNull { race ->
                val roundData = resultsByRound[race.round] ?: return@mapNotNull null
                val teamResults = roundData.raceResults.filter { r ->
                    r.team.isNotBlank() && ConstructorBrand.resolve(r.team).id == brand.id
                }
                if (teamResults.isEmpty()) return@mapNotNull null
                val pts = teamResults.sumOf { r ->
                    (r.officialPoints
                        ?: calculateF1Points(r.position, !r.isClassifiedFinish, roundData.raceResults.size)).toDouble()
                }
                // Sprint points count towards the constructors' championship too.
                val sprintPts = roundData.sprintResults
                    .filter { r -> r.team.isNotBlank() && ConstructorBrand.resolve(r.team).id == brand.id }
                    .sumOf { r -> (r.officialPoints ?: calculateSprintPoints(r.position, !r.isClassifiedFinish)).toDouble() }
                val best = teamResults.filter { it.isClassifiedFinish }.minOfOrNull { it.position }
                TeamRacePoints(race.round, race.shortName, race.flagEmoji, pts + sprintPts, best)
            }
    }

    val resolvedCareer = career ?: CareerProfile(
        kind = ProfileKind.CONSTRUCTOR, identity = ProfileIdentity(team.id, team.name),
        seasons = emptyList(), coverageLabel = "Career history is loading", complete = false,
        loading = true, active = true
    )
    val current = resolvedCareer.seasons.firstOrNull { it.year == activeYear }
    val accent = profiles.values.firstOrNull { ConstructorBrand.resolve(it.teamName).id == brand.id }
        .teamColorOrDefault(team.id)
    CareerProfileScreen(
        teamColor = accent, profile = resolvedCareer, onBack = onBack, onRetry = onRetry,
        onDriver = onCareerDriver, onConstructor = onCareerConstructor, onShare = onShare,
        currentSummary = {
            Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 20.dp)) {
                RDLabel(if (current?.completed == true) "$activeYear · Final standings" else "$activeYear season")
                val position = current?.position ?: standing?.position?.takeIf { it > 0 }
                if (position != null) {
                    val points = current?.points ?: standing?.points.orEmpty()
                    Text("P$position · ${pointsWithUnit(points)}", color = RD.ink, fontSize = 24.sp, modifier = Modifier.padding(top = 10.dp))
                    (current?.wins ?: standing?.wins?.toIntOrNull())?.let {
                        Text(plural(it, "win"), color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                } else Text("$activeYear standings pending", color = RD.secondary, fontSize = 14.sp)
                HorizontalDivider(color = RD.hair, modifier = Modifier.padding(top = 16.dp))
            }
        },
        currentDetails = {
            Column {
                SectionHeader("$activeYear · points per race")
                if (raceHistory.isNotEmpty()) {
                    RDSeriesChart(
                        points = orderedSeriesPoints(
                            raceHistory.map { teamSeriesPoint(it.round, it.raceShort, it.points) },
                            races.filter { it.status == SessionStatus.COMPLETED }.associate { it.round to it.shortName }
                        ), color = accent, description = "Constructor points per round including sprints", bars = true
                    )
                    Caption("${plural(raceHistory.size, "race")} · ${formatCareerTeamPoints(raceHistory.sumOf { it.points })} pts incl. sprints", Modifier.padding(ScreenPadding), maxLines = 2)
                    raceHistory.forEach { rp ->
                        TeamRacePointsRow(rp = rp, teamColor = accent)
                        HorizontalDivider(color = RD.hair)
                    }
                } else Caption("Round-by-round results for $activeYear are unavailable.", Modifier.padding(ScreenPadding), maxLines = 3)
                if (teamDrivers.isNotEmpty()) {
                    SectionHeader("$activeYear drivers")
                    teamDrivers.forEach { driver ->
                        Row(Modifier.fillMaxWidth().clickable { onDriverClick(driver.driverCode) }.heightIn(min = 72.dp).padding(ScreenPadding), verticalAlignment = Alignment.CenterVertically) {
                            RDPortrait(profiles[driver.driverCode]?.headshots.orEmpty(), driver.driverCode, accent, Modifier.size(42.dp))
                            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                Text("${driver.firstName} ${driver.lastName}", fontSize = 14.sp, color = RD.ink)
                                Text("P${driver.position} · ${formatTeamPoints(driver.points)} pts", color = RD.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        HorizontalDivider(color = RD.hair, modifier = Modifier.padding(horizontal = ScreenPadding))
                    }
                }
                val details = listOf("Base" to team.base, "Team leadership" to team.teamPrincipal, "Power unit" to team.powerUnit)
                    .filter { it.second.isNotBlank() }
                if (details.isNotEmpty()) SectionHeader("$activeYear team")
                details.forEach { (label, value) ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 12.dp)) {
                        Text(label, color = RD.secondary, fontSize = 12.sp)
                        Text(value, color = RD.ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    )
}

private fun formatCareerTeamPoints(points: Double): String = if (points % 1.0 == 0.0) points.toInt().toString() else points.toString()

/* ─────────────────────────────────────────────
   TEAM RACE POINTS ROW
───────────────────────────────────────────── */

@Composable
fun TeamRacePointsRow(rp: TeamRacePoints, teamColor: Color) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = ScreenPadding, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(rp.flag, fontSize = 20.sp, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(rp.raceShort, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Caption("R${rp.round} · best ${rp.bestPosition?.let { "P$it" } ?: "—"}")
        }
        Text(if (rp.points > 0) "+${"%.0f".format(rp.points)}" else "0", fontSize = 14.sp, fontWeight = FontWeight.Medium,
            color = if (rp.points > 0) RD.ink else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/* ─────────────────────────────────────────────
   HELPERS
───────────────────────────────────────────── */

fun formatTeamPoints(points: Float): String {
    return if (points % 1 == 0f) points.toInt().toString() else points.toString()
}
