package com.sana.racedash

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.ui.theme.RaceDashTheme
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.theme.DarkSurface
import com.sana.racedash.ui.theme.TextSecondary
import com.sana.racedash.ui.components.UpNextBar

class MainActivity : ComponentActivity() {
    private val repository = FirebaseRepository()
    private var pendingWidgetIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWidgetIntent = intent
        setContent {
            val dashboardViewModel: DashboardViewModel = viewModel(
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return DashboardViewModel(repository, applicationContext) as T
                    }
                }
            )

            val activeThemeColor by dashboardViewModel.activeThemeColor.collectAsStateWithLifecycle()

            RaceDashTheme(dynamicPrimaryColor = activeThemeColor) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    App(
                        repository = repository,
                        dashboardViewModel = dashboardViewModel,
                        pendingWidgetIntent = pendingWidgetIntent,
                        onWidgetIntentConsumed = { pendingWidgetIntent = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetIntent = intent
    }
}

enum class BottomTab { HOME, RACES, DRIVERS, TEAMS, PROFILE }

@Composable
fun RouteFallbackState(
    calendarResult: com.sana.racedash.data.Result<List<Race>>,
    onBack: () -> Unit,
    notFoundTitle: String = "Race not found",
    notFoundSubtitle: String = "It may not be available yet, or there was a connection issue."
) {
    Scaffold(
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.Center
        ) {
            when (calendarResult) {
                is com.sana.racedash.data.Result.Loading -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Loading race data...",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
                else -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            notFoundTitle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            notFoundSubtitle,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun App(
    repository: FirebaseRepository,
    dashboardViewModel: DashboardViewModel,
    pendingWidgetIntent: Intent? = null,
    onWidgetIntentConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    var selectedTab by remember { mutableStateOf(BottomTab.HOME) }

    LaunchedEffect(pendingWidgetIntent) {
        val destination = pendingWidgetIntent?.getStringExtra(
            com.sana.racedash.widget.WIDGET_DESTINATION_EXTRA
        )
        if (destination != null) {
            when (destination) {
                "race_detail" -> {
                    val raceId = pendingWidgetIntent.getIntExtra(
                        com.sana.racedash.widget.WIDGET_RACE_ID_EXTRA, -1
                    )
                    if (raceId != -1) {
                        selectedTab = BottomTab.HOME
                        navController.navigate("race_detail/$raceId")
                    }
                }
                "drivers" -> selectedTab = BottomTab.DRIVERS
                "teams" -> selectedTab = BottomTab.TEAMS
                "home" -> selectedTab = BottomTab.HOME
                "season_awards" -> navController.navigate("season_awards")
            }
            onWidgetIntentConsumed()
        }
    }

    // Collect raw data for detail screens
    val calendarResult by dashboardViewModel.calendarResult.collectAsStateWithLifecycle()
    val races by dashboardViewModel.enrichedRaces.collectAsStateWithLifecycle()
    val resultsByRound by dashboardViewModel.resultsByRound.collectAsStateWithLifecycle()
    val constructorStandings by dashboardViewModel.constructorStandings.collectAsStateWithLifecycle()
    val driverStandings by dashboardViewModel.driverStandings.collectAsStateWithLifecycle()
    val spoilerFreeMode by dashboardViewModel.spoilerFreeMode.collectAsStateWithLifecycle()
    val useLocalTime by dashboardViewModel.useLocalTime.collectAsStateWithLifecycle()
    val notificationPrefs by dashboardViewModel.notificationPrefs.collectAsStateWithLifecycle()

    // Notification permission + scheduling
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && races.isNotEmpty()) {
            NotificationScheduler.scheduleForCalendar(context.applicationContext, races, notificationPrefs)
        }
    }

    // Schedule notifications when races load
    LaunchedEffect(races, notificationPrefs) {
        if (races.isEmpty()) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                NotificationScheduler.scheduleForCalendar(context.applicationContext, races, notificationPrefs)
            } else {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            // Android 12 and below — no runtime permission needed
            NotificationScheduler.scheduleForCalendar(context.applicationContext, races, notificationPrefs)
        }
    }
    
    val teams   = remember { get2026Teams() }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "home"
    val showBottomNav = currentRoute == "home"

    NavHost(navController = navController, startDestination = "home") {

        /* ── HOME ── */
        composable("home") {
            Scaffold(
                bottomBar = {
                    if (showBottomNav) {
                        Column {
                            UpNextBar(races = races, onClick = { navController.navigate("race_detail/$it") })
                            BottomNavBar(selectedTab = selectedTab) { selectedTab = it }
                        }
                    }
                },
                containerColor = MaterialTheme.colorScheme.background
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            BottomTab.HOME    -> DashboardScreen(
                                viewModel = dashboardViewModel,
                                onRaceClick = { raceEvent -> navController.navigate("race_detail/${raceEvent.id}") },
                                onSeasonAwardsClick = { navController.navigate("season_awards") },
                                onSeeMoreDriversClick = { selectedTab = BottomTab.DRIVERS },
                                onSeeMoreTeamsClick = { selectedTab = BottomTab.TEAMS }
                            )
                            BottomTab.RACES   -> RacesScreen(
                                viewModel = dashboardViewModel,
                                onRaceClick = { navController.navigate("race_detail/$it") },
                                spoilerFreeMode = spoilerFreeMode
                            )
                            BottomTab.DRIVERS -> DriversScreen(
                                onDriverClick = { driver -> navController.navigate("driver_detail/${driver.code}") },
                                onHeadToHeadClick = { navController.navigate("head_to_head") },
                                viewModel = dashboardViewModel,
                                spoilerFreeMode = spoilerFreeMode
                            )
                            BottomTab.TEAMS   -> TeamsScreen(
                                onTeamClick = { team -> navController.navigate("team_detail/${team.id}") },
                                viewModel = dashboardViewModel
                            )
                            BottomTab.PROFILE -> ProfileScreen(viewModel = dashboardViewModel)
                        }
                    }
                }
            }
        }

        /* ── SEASON AWARDS ── */
        composable("season_awards") {
            val awards = remember(resultsByRound, races) {
                com.sana.racedash.data.computeSeasonAwards(resultsByRound, races)
            }
            com.sana.racedash.ui.awards.SeasonAwardsScreen(
                awards = awards,
                onBack = { navController.popBackStack() }
            )
        }

        /* ── RACE DETAIL ── */
        composable(
            route = "race_detail/{raceId}",
            arguments = listOf(navArgument("raceId") { type = NavType.IntType })
        ) { back ->
            val id   = back.arguments?.getInt("raceId") ?: 1
            val race = races.find { it.id == id }
            if (race != null) {
                RaceDetailScreen(
                    race = race,
                    roundResults = resultsByRound[race.round],
                    onSessionClick = { sessionName ->
                        navController.navigate("session_result/${race.id}/$sessionName")
                    },
                    useLocalTime = useLocalTime,
                    onBack = { navController.popBackStack() }
                )
            } else {
                RouteFallbackState(calendarResult = calendarResult, onBack = { navController.popBackStack() })
            }
        }

        /* ── SESSION RESULT ── */
        composable(
            route = "session_result/{raceId}/{sessionName}",
            arguments = listOf(
                navArgument("raceId") { type = NavType.IntType },
                navArgument("sessionName") { type = NavType.StringType }
            )
        ) { back ->
            val id          = back.arguments?.getInt("raceId") ?: 1
            val sessionName = back.arguments?.getString("sessionName") ?: "Race"
            val race        = races.find { it.id == id }
            if (race != null) {
                SessionResultScreen(
                    race        = race,
                    sessionName = sessionName,
                    roundResults = resultsByRound[race.round],
                    onBack      = { navController.popBackStack() }
                )
            } else {
                RouteFallbackState(calendarResult = calendarResult, onBack = { navController.popBackStack() })
            }
        }

        /* ── HEAD TO HEAD ── */
        composable("head_to_head") {
            HeadToHeadScreen(
                viewModel = dashboardViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        /* ── DRIVER DETAIL ── */
        composable(
            route = "driver_detail/{driverCode}",
            arguments = listOf(navArgument("driverCode") { type = NavType.StringType })
        ) { back ->
            val code = back.arguments?.getString("driverCode") ?: return@composable
            val drivers = get2026Drivers()
            val driverExists = drivers.any { it.code == code }
            if (driverExists) {
                DriverProfileScreen(
                    driverCode = code,
                    viewModel = dashboardViewModel,
                    onBack = { navController.popBackStack() },
                    onCompareClick = { navController.navigate("head_to_head") }
                )
            } else {
                RouteFallbackState(
                    calendarResult = calendarResult,
                    onBack = { navController.popBackStack() },
                    notFoundTitle = "Driver not found",
                    notFoundSubtitle = "The driver code '$code' does not exist in the 2026 grid."
                )
            }
        }

        /* ── TEAM DETAIL ── */
        composable(
            route = "team_detail/{teamId}",
            arguments = listOf(navArgument("teamId") { type = NavType.StringType })
        ) { back ->
            val id   = back.arguments?.getString("teamId") ?: ""
            val team = teams.find { it.id == id }
            if (team != null) {
                TeamDetailScreen(
                    team = team,
                    races = races,
                    constructorStandings = constructorStandings,
                    driverStandings = driverStandings,
                    resultsByRound = resultsByRound,
                    profiles = dashboardViewModel.driverProfiles.collectAsStateWithLifecycle().value,
                    onDriverClick = { navController.navigate("driver_detail/$it") },
                    onBack = { navController.popBackStack() }
                )
            } else {
                RouteFallbackState(
                    calendarResult = calendarResult,
                    onBack = { navController.popBackStack() },
                    notFoundTitle = "Team not found",
                    notFoundSubtitle = "The team ID '$id' is not a valid 2026 constructor."
                )
            }
        }
    }
}

/* ─────────────────────────────────────────────
   BOTTOM NAV
───────────────────────────────────────────── */

@Composable
fun BottomNavBar(selectedTab: BottomTab, onTabSelected: (BottomTab) -> Unit) {
    val items = listOf(
        Triple(BottomTab.HOME, Icons.Filled.Home, "Home"),
        Triple(BottomTab.RACES, Icons.Filled.CalendarMonth, "Races"),
        Triple(BottomTab.DRIVERS, Icons.Filled.Person, "Drivers"),
        Triple(BottomTab.TEAMS, Icons.Filled.Groups, "Teams"),
        Triple(BottomTab.PROFILE, Icons.Filled.Settings, "Settings")
    )
    NavigationBar(containerColor = DarkSurface) {
        items.forEach { (tab, icon, label) ->
            NavigationBarItem(
                selected = selectedTab == tab,
                onClick = { onTabSelected(tab) },
                icon = { Icon(icon, label) },
                label = { Text(label, fontSize = 12.sp) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = AccentRed, selectedTextColor = AccentRed,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = TextSecondary, unselectedTextColor = TextSecondary
                )
            )
        }
    }
}

/* ─────────────────────────────────────────────
   PROFILE / SETTINGS SCREEN
───────────────────────────────────────────── */

/* ─────────────────────────────────────────────
   PROFILE / SETTINGS SCREEN
───────────────────────────────────────────── */

@Composable
fun ProfileScreen(viewModel: DashboardViewModel) {
    val spoilerFree   by viewModel.spoilerFreeMode.collectAsStateWithLifecycle()
    val useLocalTime  by viewModel.useLocalTime.collectAsStateWithLifecycle()
    val accentLocked  by viewModel.accentLocked.collectAsStateWithLifecycle()
    val activeColor   by viewModel.activeThemeColor.collectAsStateWithLifecycle()
    val lastUpdated   by viewModel.lastUpdated.collectAsStateWithLifecycle()
    val notificationPrefs by viewModel.notificationPrefs.collectAsStateWithLifecycle()
    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
    val context = LocalContext.current

    fun rescheduleNotifications(updatedPrefs: NotificationPrefs) {
        NotificationScheduler.scheduleForCalendar(context.applicationContext, races, updatedPrefs)
    }

    // Format lastUpdated timestamp nicely
    val lastUpdatedFormatted = remember(lastUpdated) {
        if (lastUpdated.isEmpty()) "Never"
        else try {
            val dt = java.time.LocalDateTime.parse(
                lastUpdated.substringBefore("."),
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
            ).atZone(java.time.ZoneOffset.UTC)
             .withZoneSameInstant(java.time.ZoneId.systemDefault())
             .toLocalDateTime()
            val now = java.time.LocalDateTime.now()
            val mins = java.time.Duration.between(dt, now).toMinutes()
            when {
                mins < 2    -> "Just now"
                mins < 60   -> "$mins minutes ago"
                mins < 1440 -> "${mins / 60}h ago"
                else        -> "${mins / 1440}d ago"
            }
        } catch (_: Exception) { lastUpdated.substringBefore("T") }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
            com.sana.racedash.ui.components.RaceDashLogo()
        }
        HorizontalDivider(color = com.sana.racedash.ui.theme.Hairline)
        Spacer(Modifier.height(16.dp))

        // ── DATA STATUS ───────────────────────────────────────────────
        SettingsSection("Data") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.CloudDone, null,
                    tint = if (lastUpdated.isEmpty()) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                           else Color(0xFF4CAF50),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Last Synced", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        lastUpdatedFormatted,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
                // Live indicator dot
                if (lastUpdated.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(Color(0xFF4CAF50), androidx.compose.foundation.shape.CircleShape)
                    )
                }
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsClickItem(
                icon = Icons.Filled.Storage,
                title = "Data Source",
                subtitle = "OpenF1 API → Firebase Realtime DB",
                onClick = { }
            )
        }

        // ── EXPERIENCE ────────────────────────────────────────────────
        SettingsSection("Experience") {
            SettingsSwitchItem(
                icon = Icons.Filled.VisibilityOff,
                title = "Spoiler-Free Mode",
                subtitle = if (spoilerFree) "Results hidden — tap to reveal" else "Standings shown normally",
                checked = spoilerFree,
                onCheckedChange = { viewModel.toggleSpoilerFree() }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsSwitchItem(
                icon = Icons.Filled.Schedule,
                title = "Session Times",
                subtitle = if (useLocalTime) "Showing your local time" else "Showing track local time",
                checked = useLocalTime,
                onCheckedChange = { viewModel.toggleLocalTime() }
            )
        }

        // ── NOTIFICATIONS ────────────────────────────────────────────
        SettingsSection("Notifications") {
            SettingsSwitchItem(
                icon = Icons.Filled.Notifications,
                title = "Race",
                subtitle = "1 hour before race start",
                checked = notificationPrefs.notifyRace,
                onCheckedChange = {
                    viewModel.setNotifyRace(it)
                    rescheduleNotifications(notificationPrefs.copy(notifyRace = it))
                }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsSwitchItem(
                icon = Icons.Filled.Notifications,
                title = "Qualifying",
                subtitle = "1 hour before qualifying",
                checked = notificationPrefs.notifyQualifying,
                onCheckedChange = {
                    viewModel.setNotifyQualifying(it)
                    rescheduleNotifications(notificationPrefs.copy(notifyQualifying = it))
                }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsSwitchItem(
                icon = Icons.Filled.Notifications,
                title = "Sprint",
                subtitle = "1 hour before sprint race",
                checked = notificationPrefs.notifySprint,
                onCheckedChange = {
                    viewModel.setNotifySprint(it)
                    rescheduleNotifications(notificationPrefs.copy(notifySprint = it))
                }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsSwitchItem(
                icon = Icons.Filled.Notifications,
                title = "Sprint Qualifying",
                subtitle = "1 hour before sprint qualifying",
                checked = notificationPrefs.notifySprintQualifying,
                onCheckedChange = {
                    viewModel.setNotifySprintQualifying(it)
                    rescheduleNotifications(notificationPrefs.copy(notifySprintQualifying = it))
                }
            )
        }

        // ── THEME ─────────────────────────────────────────────────────
        SettingsSection("Theme") {
            // Current accent color preview
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Palette, null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Accent Color", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (accentLocked) "Locked — tap driver to unlock" else "Tap any driver to change",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
                // Color swatch
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .background(
                            activeColor,
                            androidx.compose.foundation.shape.CircleShape
                        )
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsSwitchItem(
                icon = Icons.Filled.Lock,
                title = "Lock Accent Color",
                subtitle = "Prevent driver taps from changing theme",
                checked = accentLocked,
                onCheckedChange = { viewModel.toggleAccentLock() }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsClickItem(
                icon = Icons.Filled.Refresh,
                title = "Reset to F1 Red",
                subtitle = "Restore default accent color",
                onClick = { viewModel.resetThemeColor() }
            )
        }

        // ── ABOUT ─────────────────────────────────────────────────────
        SettingsSection("About") {
            SettingsClickItem(
                icon = Icons.Filled.Info,
                title = "Version",
                subtitle = "1.0.0 (Beta)",
                onClick = { }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SettingsClickItem(
                icon = Icons.Filled.Code,
                title = "Data Source",
                subtitle = "openf1.org — free & open source",
                onClick = { }
            )
        }

        Spacer(Modifier.height(24.dp))

        // ── FOOTER CARD ───────────────────────────────────────────────
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("RaceDash", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    ) {
                        Text(
                            "BETA",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Free forever · No ads · No subscriptions",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Powered by OpenF1 · Data via Firebase",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                )
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(
            text = title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 0.dp, vertical = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                content()
            }
        }
    }
}

@Composable
fun SettingsClickItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
        Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
    }
}

@Composable
fun SettingsSwitchItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String? = null, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentRed, uncheckedTrackColor = com.sana.racedash.ui.theme.DarkSurfaceHigh, uncheckedThumbColor = TextSecondary, uncheckedBorderColor = Color.Transparent)
        )
    }
}
