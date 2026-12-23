package com.sana.racedash

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.data.DriverStanding
import com.sana.racedash.data.RaceResult
import com.sana.racedash.ui.components.*
import java.time.LocalDateTime

/* ─────────────────────────────────────────────
   DRIVER MODEL  (2026 grid — identity only)
   Numbers, teams and colours mirror OpenF1's driver profiles. Season and career
   statistics are deliberately NOT stored here: they go stale, so they are
   computed from published race results and the generated career-profile repository.
───────────────────────────────────────────── */

data class Driver(
    val code: String,
    val firstName: String,
    val lastName: String,
    val number: Int,
    val nationality: String,
    val nationalityFlag: String,
    val team: String,
    val teamColor: Color
)

fun get2026Drivers(): List<Driver> = listOf(
    Driver("NOR", "Lando", "Norris", 1, "British", "🇬🇧", "McLaren", Color(0xFFFF8000)),
    Driver("PIA", "Oscar", "Piastri", 81, "Australian", "🇦🇺", "McLaren", Color(0xFFFF8000)),
    Driver("ANT", "Kimi", "Antonelli", 12, "Italian", "🇮🇹", "Mercedes", Color(0xFF27F4D2)),
    Driver("RUS", "George", "Russell", 63, "British", "🇬🇧", "Mercedes", Color(0xFF27F4D2)),
    Driver("VER", "Max", "Verstappen", 3, "Dutch", "🇳🇱", "Red Bull Racing", Color(0xFF3671C6)),
    Driver("HAD", "Isack", "Hadjar", 6, "French", "🇫🇷", "Red Bull Racing", Color(0xFF3671C6)),
    Driver("LEC", "Charles", "Leclerc", 16, "Monégasque", "🇲🇨", "Ferrari", Color(0xFFE80020)),
    Driver("HAM", "Lewis", "Hamilton", 44, "British", "🇬🇧", "Ferrari", Color(0xFFE80020)),
    Driver("GAS", "Pierre", "Gasly", 10, "French", "🇫🇷", "Alpine", Color(0xFFFF87BC)),
    Driver("COL", "Franco", "Colapinto", 43, "Argentinian", "🇦🇷", "Alpine", Color(0xFFFF87BC)),
    Driver("OCO", "Esteban", "Ocon", 31, "French", "🇫🇷", "Haas F1 Team", Color(0xFFB6BABD)),
    Driver("BEA", "Oliver", "Bearman", 87, "British", "🇬🇧", "Haas F1 Team", Color(0xFFB6BABD)),
    Driver("TSU", "Yuki", "Tsunoda", 22, "Japanese", "🇯🇵", "Racing Bulls", Color(0xFF6692FF)),
    Driver("LAW", "Liam", "Lawson", 30, "New Zealander", "🇳🇿", "Racing Bulls", Color(0xFF6692FF)),
    Driver("LIN", "Arvid", "Lindblad", 41, "British", "🇬🇧", "Racing Bulls", Color(0xFF6692FF)),
    Driver("SAI", "Carlos", "Sainz", 55, "Spanish", "🇪🇸", "Williams", Color(0xFF64C4FF)),
    Driver("ALB", "Alexander", "Albon", 23, "Thai", "🇹🇭", "Williams", Color(0xFF64C4FF)),
    Driver("HUL", "Nico", "Hulkenberg", 27, "German", "🇩🇪", "Audi", Color(0xFF999999)),
    Driver("BOR", "Gabriel", "Bortoleto", 5, "Brazilian", "🇧🇷", "Audi", Color(0xFF999999)),
    Driver("PER", "Sergio", "Perez", 11, "Mexican", "🇲🇽", "Cadillac", Color(0xFFFFFFFF)),
    Driver("BOT", "Valtteri", "Bottas", 77, "Finnish", "🇫🇮", "Cadillac", Color(0xFFFFFFFF)),
    Driver("ALO", "Fernando", "Alonso", 14, "Spanish", "🇪🇸", "Aston Martin", Color(0xFF229971)),
    Driver("STR", "Lance", "Stroll", 18, "Canadian", "🇨🇦", "Aston Martin", Color(0xFF229971))
)


/* ─────────────────────────────────────────────
   DRIVERS LIST SCREEN  (instant load, sorted)
───────────────────────────────────────────── */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DriversScreen(onDriverClick: (Driver) -> Unit, onHeadToHeadClick: () -> Unit, viewModel: DashboardViewModel, seasonCatalog: RaceCatalogViewModel? = null) {
    val live by viewModel.driverStandings.collectAsStateWithLifecycle()
    val state by viewModel.standingsResult.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val activeYear = viewModel.raceCatalog.seasonUpdates?.collectAsStateWithLifecycle()?.value
        ?: viewModel.raceCatalog.activeSeason
    val catalog = remember(activeYear) { if (activeYear == 2026) get2026Drivers().associateBy { it.code } else emptyMap() }
    val resultsHeld = com.sana.racedash.community.LocalTracking.current?.heldRaceId != null
    val scheduledRounds = races.count { it.status != SessionStatus.CANCELLED }
    val completedRounds = races.count { it.status == SessionStatus.COMPLETED }
    var sharing by remember { mutableStateOf<Driver?>(null) }
    var sharingChampionship by remember { mutableStateOf(false) }
    val championshipCard = remember(live, races, activeYear, resultsHeld) {
        if (resultsHeld) null else com.sana.racedash.ui.share.driversChampionshipShareData(
            activeYear, live, completedRounds, scheduledRounds)
    }
    // Resolve the offline portrait by name, never by a number or an acronym from another grid.
    val portraits by produceState<Map<String, String>>(emptyMap(), live, activeYear) {
        if (live.isNotEmpty()) {
            val resolver = viewModel.careerProfiles.identityResolver()
            value = live.mapNotNull { driver ->
                val name = "${driver.firstName} ${driver.lastName}".trim()
                if (name.isBlank()) null else driver.driverCode to resolver.driver(name).id
            }.toMap()
        } else value = emptyMap()
    }
    fun identity(standing: DashboardStanding): Driver {
        val profile = profiles[standing.driverCode]
        val fallback = catalog[standing.driverCode]
        val color = profile.teamColorOrDefault(standing.constructorName)
        return Driver(standing.driverCode, standing.firstName, standing.lastName, profile?.number ?: fallback?.number ?: 0,
            fallback?.nationality.orEmpty(), fallback?.nationalityFlag.orEmpty(), standing.constructorName, color)
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar("Drivers' championship", onShare = championshipCard?.let { { sharingChampionship = true } }, shareLabel = "Share championship card")
        if (resultsHeld) {
            RDState("Results held", "Reveal race results to see driver standings.")
            return@Column
        }
        if (live.isEmpty()) {
            when (val result = state) {
                is com.sana.racedash.data.Result.Error -> RDState("Standings unavailable", result.message, viewModel::refresh)
                is com.sana.racedash.data.Result.Success -> RDState("Standings start after round 1", "Championship data will appear after it is published.")
                else -> RDState("Loading standings", "Connecting to the championship standings.")
            }
            return@Column
        }
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), modifier = Modifier.fillMaxSize()) {
            item {
                RDLabel(when {
                    scheduledRounds == 0 -> "$activeYear season"
                    completedRounds == scheduledRounds -> "$activeYear · Final classification"
                    else -> "$activeYear · After round $completedRounds of $scheduledRounds"
                })
                RDDisplay("Standings", Modifier.padding(top = 10.dp, bottom = 18.dp))
            }
            item {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val largeText = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.5f
                    val compact = maxWidth < 360.dp
                    if (largeText) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            live.take(3).forEach { standing ->
                                val driver = identity(standing)
                                RDCard(Modifier.fillMaxWidth().clickable { onDriverClick(driver) }) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        RDPortrait(profiles[standing.driverCode]?.headshots.orEmpty(), standing.driverCode,
                                            driver.teamColor, Modifier.size(56.dp), canonicalId = portraits[standing.driverCode])
                                        Column(Modifier.weight(1f)) {
                                            Text("P${standing.position} · ${standing.lastName}", color = RD.ink,
                                                fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Caption(standing.constructorName, maxLines = 3)
                                            Caption("${formatTeamPoints(standing.points)} pts")
                                        }
                                    }
                                }
                            }
                        }
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(live.getOrNull(1), live.getOrNull(0), live.getOrNull(2)).forEach { d ->
                            val driver = identity(d)
                            RDCard(Modifier.weight(if (d.position == 1) 1.15f else 1f).clickable { onDriverClick(driver) }) {
                                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (compact) StatusPill("P${d.position}", highlighted = d.position == 1)
                                    Box {
                                        RDPortrait(profiles[d.driverCode]?.headshots.orEmpty(), d.driverCode, driver.teamColor, Modifier.fillMaxWidth().height(if (d.position == 1) 122.dp else 102.dp), canonicalId = portraits[d.driverCode])
                                        if (!compact) StatusPill("P${d.position}", highlighted = d.position == 1, modifier = Modifier.padding(4.dp))
                                    }
                                    Text(d.lastName, fontSize = 13.sp, color = RD.ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp), maxLines = 3, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    Text(ConstructorBrand.resolve(d.constructorName).displayName, color = RD.secondary, fontSize = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(formatTeamPoints(d.points) + if (compact) "" else " pts", maxLines = 1, softWrap = false, fontSize = 22.sp, color = RD.ink, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                                    if (compact) Caption("PTS")
                                }
                            }
                        }
                    }
                }
                PillButton("⇄  Compare drivers", onHeadToHeadClick, Modifier.fillMaxWidth().padding(vertical = 12.dp), primary = false)
            }
            items(live.drop(3), key = { it.driverCode }) { d ->
                val driver = identity(d)
                RDCard(Modifier.fillMaxWidth().combinedClickable(onClick = rememberHapticClick { onDriverClick(driver) }, onLongClick = { sharing = driver })) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.position}", color = RD.tertiary, fontSize = 13.sp, modifier = Modifier.width(22.dp))
                        RDPortrait(profiles[d.driverCode]?.headshots.orEmpty(), d.driverCode, driver.teamColor, Modifier.padding(start = 12.dp).size(42.dp), canonicalId = portraits[d.driverCode])
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("${d.firstName} ${d.lastName}", color = RD.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            TeamCaption(d.constructorName, driver.teamColor)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatTeamPoints(d.points), fontSize = 17.sp, color = RD.ink)
                            val gap = live.first().points - d.points
                            Caption(if (gap == 0f) "Level" else "−${formatTeamPoints(gap)}")
                        }
                    }
                }
            }
            // Championship progression follows the complete standings list; the Races tab no longer hosts it.
            if (seasonCatalog != null) item(key = "championship-progression", contentType = "championship-progression") {
                val progression by seasonCatalog.progression.collectAsStateWithLifecycle()
                val category by seasonCatalog.progressionCategory.collectAsStateWithLifecycle()
                ChampionshipProgressionSection(activeYear, category, progression,
                    seasonCatalog::selectProgressionCategory, seasonCatalog::retryProgression)
            }
            item { DataFreshness(viewModel.lastUpdated.collectAsStateWithLifecycle().value); Spacer(Modifier.height(24.dp)) }
        }
    }
    if (sharingChampionship) {
        if (championshipCard != null) {
            com.sana.racedash.ui.share.SharePreviewDialog(
                "drivers_championship_${championshipCard.season}", { sharingChampionship = false },
                shareText = DeepLink.shareText(DeepLinkTarget.Season(championshipCard.season), "")
            ) { com.sana.racedash.ui.share.ChampionshipShareCard(championshipCard) }
        } else sharingChampionship = false
    }
    sharing?.let { driver ->
        com.sana.racedash.ui.share.SharePreviewDialog("driver_${driver.code}_standing", { sharing = null }) {
            com.sana.racedash.ui.share.DriverStandingShareCard(driver, live.find { it.driverCode == driver.code }?.let { DriverStanding(it.position, it.driverCode, "${it.firstName} ${it.lastName}", it.constructorName, formatTeamPoints(it.points), it.wins.toString()) })
        }
    }
}
