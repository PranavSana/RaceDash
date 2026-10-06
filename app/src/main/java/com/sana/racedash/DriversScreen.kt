package com.sana.racedash

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.sana.racedash.data.ErgastRepository
import com.sana.racedash.data.FALLBACK_DRIVER_STANDINGS
import com.sana.racedash.data.RaceResult
import com.sana.racedash.ui.components.DriverAvatar
import com.sana.racedash.ui.components.MoveChip
import java.time.LocalDateTime

/* ─────────────────────────────────────────────
   DRIVER MODEL  (2026 grid — identity only)
   Numbers, teams and colours mirror OpenF1's driver profiles. Season and career
   statistics are deliberately NOT stored here: they go stale, so they are
   computed from live race results or kept in data/DriverCareerStats.kt.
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

@Composable
fun DriversScreen(
    onDriverClick: (Driver) -> Unit,
    onHeadToHeadClick: () -> Unit,
    viewModel: DashboardViewModel,
    spoilerFreeMode: Boolean
) {
    val allDrivers = remember { get2026Drivers() }
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val standingsResult by viewModel.standingsResult.collectAsStateWithLifecycle()
    val firebaseStandings by viewModel.driverStandings.collectAsStateWithLifecycle()
    val standings = if (firebaseStandings.isNotEmpty()) {
        firebaseStandings.map { s ->
            DriverStanding(
                position = s.position,
                driverCode = s.driverCode,
                driverName = "${s.firstName} ${s.lastName}",
                team = s.constructorName,
                points = s.points.toInt().toString(),
                wins = s.wins.toString(),
                positionStart = s.positionStart
            )
        }
    } else FALLBACK_DRIVER_STANDINGS

    var shareDriver by remember { mutableStateOf<Driver?>(null) }

    val sortedDrivers = remember(standings) {
        allDrivers.sortedBy { driver ->
            standings.find { it.driverCode == driver.code }?.position ?: 99
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFE10600).copy(alpha = 0.15f), Color.Transparent)))
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Column {
                Text("DRIVERS", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE10600), letterSpacing = 2.sp)
                Text("2026 Season", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("${sortedDrivers.size} drivers · ${sortedDrivers.map { it.team }.distinct().size} teams · sorted by championship points",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onHeadToHeadClick,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Compare Drivers")
                }
            }
        }

        if (standingsResult is com.sana.racedash.data.Result.Error && firebaseStandings.isEmpty()) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Showing preseason data — live sync unavailable",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(sortedDrivers) { _, driver ->
                val standing = standings.find { it.driverCode == driver.code }
                DriverListRow(
                    driver = driver,
                    standing = standing,
                    headshotUrl = profiles[driver.code]?.headshotUrl,
                    onClick = { onDriverClick(driver) },
                    spoilerFreeMode = spoilerFreeMode,
                    onShareClick = { shareDriver = driver }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        shareDriver?.let { driver ->
            val standing = standings.find { it.driverCode == driver.code }
            com.sana.racedash.ui.share.SharePreviewDialog(
                fileLabel = "driver_${driver.code}_standing",
                onDismiss = { shareDriver = null }
            ) {
                com.sana.racedash.ui.share.DriverStandingShareCard(driver = driver, standing = standing)
            }
        }
    }
}

/* ─────────────────────────────────────────────
   DRIVER LIST ROW
───────────────────────────────────────────── */

@Composable
fun DriverListRow(
    driver: Driver,
    standing: DriverStanding?,
    headshotUrl: String? = null,
    onClick: () -> Unit,
    spoilerFreeMode: Boolean,
    onShareClick: (() -> Unit)? = null
) {
    val posColor = when (standing?.position) {
        1 -> Color(0xFFFFD700); 2 -> Color(0xFFC0C0C0); 3 -> Color(0xFFCD7F32)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row {
            Box(
                Modifier.width(4.dp).fillMaxHeight()
                    .background(
                        Brush.verticalGradient(listOf(driver.teamColor, driver.teamColor.copy(alpha = 0.3f))),
                        shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                    )
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (standing != null) "${standing.position}" else "—",
                        fontSize = 18.sp, fontWeight = FontWeight.Bold,
                        color = posColor, textAlign = TextAlign.Center
                    )
                    if (standing != null && !spoilerFreeMode) MoveChip(standing.movement)
                }
                Spacer(Modifier.width(10.dp))
                DriverAvatar(headshotUrl, driver.code, driver.teamColor, 44.dp, showPhoto = !spoilerFreeMode)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(driver.nationalityFlag, fontSize = 14.sp)
                        Spacer(Modifier.width(5.dp))
                        Text(if (spoilerFreeMode) "${driver.firstName} ??????" else "${driver.firstName} ${driver.lastName}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("${driver.team} · ${driver.code}", fontSize = 12.sp, color = driver.teamColor, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (standing != null) standing.points else "0", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("PTS", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), letterSpacing = 0.8.sp)
                }
                if (onShareClick != null) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onShareClick) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share standing",
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
