package com.sana.racedash

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.sana.racedash.ui.components.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.sana.racedash.community.*
import com.sana.racedash.legal.*
import com.sana.racedash.data.FirebaseRepository
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.data.ProfileKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.sana.racedash.ui.share.addToCalendar
import com.sana.racedash.ui.share.copyText
import com.sana.racedash.ui.share.shareText
import com.sana.racedash.ui.theme.RaceDashTheme
import com.sana.racedash.ui.theme.AccentRed
import com.sana.racedash.ui.components.UpNextBar
import com.sana.racedash.ui.components.RDState
import com.sana.racedash.ui.components.RDTopBar

class MainActivity : ComponentActivity() {
    private val repository by lazy { (application as RaceDashApplication).raceData }
    private var pendingWidgetIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ReminderReplan.ensureScheduled(this)
        // Recreation (rotation/process death) must not replay the launch intent's deep link.
        if (savedInstanceState == null) pendingWidgetIntent = intent
        setContent {
            val dashboardViewModel: DashboardViewModel = viewModel(
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                        return DashboardViewModel(repository, applicationContext) as T
                    }
                }
            )

            val settings by dashboardViewModel.userSettings.collectAsStateWithLifecycle()
            val themeMode = settings?.themeMode ?: return@setContent
            val hapticsEnabled by dashboardViewModel.hapticsEnabled.collectAsStateWithLifecycle()

            RaceDashTheme(themeMode = themeMode) {
                ProvideRDHaptics(hapticsEnabled) {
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetIntent = intent
    }
}

enum class BottomTab { HOME, RACES, DRIVERS, TEAMS, COMMUNITY }

internal const val REPLAY_ROUTE = "race_replay"
internal const val DUEL_ROUTE = "race_duel"
/** (route, OpenF1 meeting key, race title) */
typealias OpenFeature = (String, Int, String) -> Unit

internal fun highlightedBottomTab(
    route: String, selected: BottomTab, settings: BottomTab, fromCommunity: Boolean = false
): BottomTab = when {
    route == "settings" || route.startsWith("legal/") -> settings
    route.startsWith("community_") || fromCommunity -> BottomTab.COMMUNITY
    route.startsWith("race_") || route.startsWith("session_") || route.startsWith("history_") || route.startsWith("catalog_race") -> BottomTab.RACES
    route == "head_to_head" -> BottomTab.DRIVERS
    else -> selected
}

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
                    IconButton(onClick = rememberHapticClick(RDHaptic.Tick, onBack)) {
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
    val activeSeason by repository.season.collectAsStateWithLifecycle()
    val settings by dashboardViewModel.userSettings.collectAsStateWithLifecycle()
    var heldRaceId by remember { mutableStateOf<String?>(null) }
    val storedHold = settings?.heldRace()
    LaunchedEffect(storedHold, settings?.heldUntil) {
        heldRaceId = storedHold
        if (storedHold != null) {
            kotlinx.coroutines.delay(((settings?.heldUntil ?: 0) - System.currentTimeMillis()).coerceAtLeast(0))
            heldRaceId = null
            dashboardViewModel.revealResults(storedHold)
        }
    }

    val accountViewModel: AccountViewModel = viewModel()
    val catalogViewModel: RaceCatalogViewModel = viewModel(factory = communityFactory {
        RaceCatalogViewModel(dashboardViewModel.raceCatalog, dashboardViewModel.enrichedRaces,
            dashboardViewModel.resultsByRound, dashboardViewModel.calendarResult, dashboardViewModel.careerProfiles, dashboardViewModel.driverStandings)
    })
    val discoveryViewModel: HistoricalDiscoveryViewModel = viewModel(factory = communityFactory { HistoricalDiscoveryViewModel(dashboardViewModel.raceCatalog) })
    fun openCatalogRace(id: String) {
        val identity = RaceIdentity.parse(id) ?: return
        navController.navigate(raceRoute(identity, dashboardViewModel.raceCatalog.activeSeason))
    }
    fun openCircuit(ref: String) {
        navController.navigate("circuit/${android.net.Uri.encode(ref)}") { launchSingleTop = true }
    }
    /** Race replay and lap duel, for any race weekend OpenF1 has timing for. */
    fun openFeature(kind: String, meetingKey: Int, title: String) {
        navController.navigate("$kind/$meetingKey?title=${android.net.Uri.encode(title)}") { launchSingleTop = true }
    }
    var selectedTab by rememberSaveable { mutableStateOf(BottomTab.HOME) }
    var communityTab by rememberSaveable { mutableStateOf(CommunityTab.DISCOVER) }
    val discoverViewModel: CommunityDiscoverViewModel = viewModel(key = "discover-$activeSeason", factory = communityFactory {
        CommunityDiscoverViewModel(discoveryViewModel.archive, activeSeason ?: FirebaseRepository.FALLBACK_SEASON,
            fetchWetRaces = dashboardViewModel.raceCatalog::wetArchive)
    })
    val trackingViewModel: CommunityTrackingViewModel = viewModel(factory = communityFactory {
        CommunityTrackingViewModel(dashboardViewModel.raceCatalog)
    })
    val account by accountViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(activeSeason) { trackingViewModel.refreshYears() }
    val trackingState by trackingViewModel.state.collectAsStateWithLifecycle()
    var trackingSignIn by rememberSaveable { mutableStateOf(false) }
    val profileScope = rememberCoroutineScope()
    val profileMessages = remember { SnackbarHostState() }
    fun openProfile(kind: ProfileKind, value: String, canonicalId: String? = null) {
        profileScope.launch(Dispatchers.Main.immediate) {
            try {
                val identity = if (kind == ProfileKind.DRIVER) {
                    val name = if (canonicalId != null) value else driverRouteName(value,
                        dashboardViewModel.raceCatalog.activeSeason, dashboardViewModel.driverStandings.value,
                        dashboardViewModel.driverProfiles.value)
                    dashboardViewModel.careerProfiles.resolveDriver(name, canonicalId)
                } else dashboardViewModel.careerProfiles.resolveConstructor(value, canonicalId)
                navController.navigate(if (kind == ProfileKind.DRIVER) ProfileRoutes.driver(identity.id) else ProfileRoutes.constructor(identity.id))
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                profileMessages.showSnackbar("This profile could not be loaded. Try again.")
            }
        }
    }

    LaunchedEffect(pendingWidgetIntent) {
        if (pendingWidgetIntent == null) return@LaunchedEffect
        navController.currentBackStackEntryFlow.first()
        DeepLink.fromIntent(pendingWidgetIntent)?.let { target ->
            // Reset to Home first so Back after a link (including a second link) is always Home.
            selectedTab = BottomTab.HOME
            navController.popBackStack("home", inclusive = false)
            if (target is DeepLinkTarget.Season) {
                selectedTab = BottomTab.RACES
                catalogViewModel.select(target.year)
            } else DeepLink.route(target, dashboardViewModel.raceCatalog.activeSeason)?.let { navController.navigate(it) }
            onWidgetIntentConsumed()
            return@LaunchedEffect
        }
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
    val useLocalTime by dashboardViewModel.useLocalTime.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, dashboardViewModel) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) dashboardViewModel.refreshNotificationAvailability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        dashboardViewModel.refreshNotificationAvailability()
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: "home"
    var settingsSection by remember { mutableStateOf(BottomTab.HOME) }
    val highlightedTab = highlightedBottomTab(
        currentRoute, selectedTab, settingsSection,
        fromCommunity = navBackStackEntry?.arguments?.getBoolean(ARCHIVE_RESULTS_ORIGIN) == true
    )

    LaunchedEffect(storedHold, trackingState.snapshot) {
        if (storedHold != null && trackingState.uid == account.uid &&
            trackingState.snapshot?.viewings?.any { it.raceId == storedHold } == true) {
            dashboardViewModel.revealResults(storedHold)
        }
    }

    val trackingDestination = (currentRoute == "home" && selectedTab in setOf(BottomTab.COMMUNITY, BottomTab.HOME)) || currentRoute.startsWith("circuit/") ||
        currentRoute.startsWith("community_") || currentRoute.startsWith("race_detail/") ||
        currentRoute.startsWith("history_race/") || currentRoute.startsWith("catalog_race/") || currentRoute.startsWith("session_result/")
    val hasQueue = trackingState.uid == account.uid && trackingState.snapshot?.queue?.isNotEmpty() == true
    val activeTracking = trackingDestination || (hasQueue && currentRoute == "home" &&
        (selectedTab == BottomTab.HOME || selectedTab == BottomTab.RACES))
    key(account.uid, activeTracking) {
        if (activeTracking) CommunityLifecycle({ trackingViewModel.listen(account.uid) }, trackingViewModel::stop)
    }
    LaunchedEffect(account.uid) {
        trackingViewModel.readCache(account.uid)
    }
    LaunchedEffect(account.uid) {
        val uid = account.uid
        trackingViewModel.messages.collectLatest { message ->
            if (uid != null && message.uid == uid) {
                val outcome = profileMessages.showSnackbar(message.text, message.action,
                    withDismissAction = message.action != null, duration = SnackbarDuration.Long)
                if (outcome == SnackbarResult.ActionPerformed && trackingViewModel.state.value.uid == uid) message.run?.invoke()
            }
        }
    }
    CompositionLocalProvider(
        LocalTracking provides TrackingUi(account, trackingState, trackingViewModel,
            heldRaceId = storedHold?.takeIf { it == heldRaceId } ?: settings?.heldRace(),
            clearHold = dashboardViewModel::revealResults) { trackingSignIn = true },
        LocalRDSettings provides { settingsSection = highlightedTab; navController.navigate("settings") { launchSingleTop = true } },
        LocalRDLegal provides { document ->
            if (!currentRoute.startsWith("legal/") && currentRoute != "settings") settingsSection = highlightedTab
            navController.navigate("legal/$document") { launchSingleTop = true }
        }
    ) {
    if (trackingSignIn) AccountSheet(accountViewModel, signInOnly = true) { trackingSignIn = false }
    TrackingEditorHost(navController::openCommunityRating)
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    val selectTab: (BottomTab) -> Unit = { selectedTab = it; navController.popBackStack("home", false) }
    NavigationSuiteScaffold(
        layoutType = if (wide) NavigationSuiteType.NavigationRail else NavigationSuiteType.None,
        containerColor = MaterialTheme.colorScheme.background,
        navigationSuiteItems = {
            if (wide) bottomNavDestinations.forEach { (tab, image, label) ->
                item(selected = tab == highlightedTab, onClick = { selectTab(tab) },
                    icon = { Icon(image, contentDescription = null) }, label = { Text(label) })
            }
        }
    ) {
    Scaffold(bottomBar = { if (!wide && !currentRoute.startsWith(REPLAY_ROUTE)) BottomNavBar(highlightedTab, selectTab) }, snackbarHost = {
        SnackbarHost(profileMessages) { data ->
            Snackbar(data, shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = RD.ink, actionColor = MaterialTheme.colorScheme.primary, dismissActionContentColor = RD.secondary)
        }
    }, containerColor = Color.Transparent) { shellPadding ->
    NavHost(navController = navController, startDestination = "home", modifier = Modifier.background(RD.background).padding(shellPadding).consumeWindowInsets(shellPadding)) {

        /* ── HOME ── */
        composable("home") {
                // Registered first, so a tab's own back steps still run before this one.
                androidx.activity.compose.BackHandler(enabled = selectedTab != BottomTab.HOME) { selectedTab = BottomTab.HOME }
                val communityTabState = rememberSaveableStateHolder()
                Column(Modifier.fillMaxSize()) {

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (selectedTab) {
                            BottomTab.HOME    -> RaceDashHome(
                                viewModel = dashboardViewModel,
                                onRace = { navController.navigate("race_detail/$it") },
                                onDrivers = { selectedTab = BottomTab.DRIVERS }, onTeams = { selectedTab = BottomTab.TEAMS },
                                onDriver = { openProfile(ProfileKind.DRIVER, it) },
                                onTeam = { openProfile(ProfileKind.CONSTRUCTOR, it) },
                                onCompare = { navController.navigate("head_to_head") },
                                onAwards = { navController.navigate("season_awards") },
                                discovery = discoveryViewModel, onHistoricRace = ::openCatalogRace,
                                onRecap = { navController.navigate("community_season_recap") },
                                onArchive = { season ->
                                    catalogViewModel.select(season)
                                    selectedTab = BottomTab.RACES
                                },
                                onRate = navController::openCommunityRating, onFeature = ::openFeature
                            )
                            BottomTab.RACES   -> RacesScreen(
                                viewModel = catalogViewModel,
                                onRaceClick = { openCatalogRace(it.id) },
                                onShare = { year -> shareText(context, DeepLink.shareText(DeepLinkTarget.Season(year), "")) },
                                onDriverStanding = { openProfile(ProfileKind.DRIVER, it.name, it.id) },
                                onConstructorStanding = { openProfile(ProfileKind.CONSTRUCTOR, it.name, it.id) },
                                discovery = discoveryViewModel, onHistoricRace = ::openCatalogRace
                            )
                            BottomTab.DRIVERS -> DriversScreen(
                                onDriverClick = { driver -> openProfile(ProfileKind.DRIVER, "${driver.firstName} ${driver.lastName}".trim().ifBlank { driver.code }) },
                                onHeadToHeadClick = { navController.navigate("head_to_head") },
                                viewModel = dashboardViewModel, seasonCatalog = catalogViewModel
                            )
                            BottomTab.TEAMS   -> TeamsScreen(
                                onTeamClick = { team -> openProfile(ProfileKind.CONSTRUCTOR, team.id) },
                                viewModel = dashboardViewModel
                            )
                            BottomTab.COMMUNITY -> CommunityHome(
                                tab = communityTab, onTab = { communityTab = it }, tabState = communityTabState,
                                discover = discoverViewModel, catalog = dashboardViewModel.raceCatalog,
                                onRetryArchive = discoveryViewModel::load,
                                onArchiveRace = navController::openCommunityArchiveRace,
                                onRaceCommunity = { navController.navigate("community_race/$it") { launchSingleTop = true } },
                                onCollection = navController::openEditorialCollection,
                                onCircuits = { navController.navigate("circuits") },
                                onSeason = { navController.navigate("community_season/$it") { launchSingleTop = true } },
                                accountModel = accountViewModel, dashboard = dashboardViewModel,
                                onProfile = navController::openFanProfile,
                                onEditProfile = { navController.navigate("community_profile_edit") { launchSingleTop = true } },
                                onPrivateStats = { navController.navigate("community_private_stats") { launchSingleTop = true } },
                                onLists = navController::openFanLists, onList = navController::openFanList,
                                onBrowseLists = navController::openPublicFanLists,
                                onFollowing = { navController.navigate("community_following") { launchSingleTop = true } },
                                onRecap = { navController.navigate("community_season_recap") { launchSingleTop = true } },
                                onDiscussion = navController::openFanDiscussion
                            )
                        }
                    }
                }
        }

        composable("settings") {
            SettingsScreen(viewModel = dashboardViewModel, accountViewModel = accountViewModel,
                onBack = { navController.popBackStack() })
        }
        composable("legal/{document}", arguments = listOf(navArgument("document") { type = NavType.StringType })) { back ->
            LegalDocumentScreen(back.arguments?.getString("document").orEmpty(), accountViewModel) { navController.popBackStack() }
        }
        communityDestinations(navController, accountViewModel, discoverViewModel, discoveryViewModel::load, ::openCatalogRace,
            dashboardViewModel.raceCatalog.activeSeason, dashboardViewModel,
            onDiary = { communityTab = CommunityTab.DIARY }, onDiscover = { communityTab = CommunityTab.DISCOVER }) { identity ->
            races.firstOrNull { identity.season == dashboardViewModel.raceCatalog.activeSeason && it.round == identity.round }?.name.orEmpty()
        }

        listOf(REPLAY_ROUTE, DUEL_ROUTE).forEach { kind ->
            composable("$kind/{meetingKey}?title={title}", arguments = listOf(
                navArgument("meetingKey") { type = NavType.IntType }, navArgument("title") { type = NavType.StringType; defaultValue = "" })) { back ->
                val meetingKey = back.arguments?.getInt("meetingKey") ?: 0
                val title = back.arguments?.getString("title").orEmpty()
                val historical = dashboardViewModel.raceCatalog.historical
                if (kind == REPLAY_ROUTE) RaceReplayScreen(historical, meetingKey, title) { navController.popBackStack() }
                else LapDuelScreen(historical, meetingKey, title) { navController.popBackStack() }
            }
        }

        composable("circuits") {
            CircuitArchiveScreen(null, dashboardViewModel.raceCatalog, dashboardViewModel.raceCatalog.current(races, resultsByRound),
                { navController.popBackStack() }, ::openCircuit, ::openCatalogRace)
        }
        composable("circuit/{ref}", arguments = listOf(navArgument("ref") { type = NavType.StringType })) { back ->
            val ref = back.arguments?.getString("ref") ?: return@composable
            CircuitArchiveScreen(ref, dashboardViewModel.raceCatalog, dashboardViewModel.raceCatalog.current(races, resultsByRound),
                { navController.popBackStack() }, ::openCircuit, ::openCatalogRace)
        }

        /* ── SEASON AWARDS ── */
        composable("season_awards") {
            if (LocalTracking.current?.heldRaceId != null) {
                Column {
                    RDTopBar("Season awards", { navController.popBackStack() })
                    RDState("Results held", "Reveal race results to see season awards.")
                }
                return@composable
            }
            val awards = remember(resultsByRound, races) {
                com.sana.racedash.data.computeSeasonAwards(resultsByRound, races)
            }
            com.sana.racedash.ui.awards.SeasonAwardsScreen(
                season = dashboardViewModel.raceCatalog.activeSeason,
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
                val metadata = race.trackingRace(dashboardViewModel.raceCatalog.activeSeason)
                val rate = { navController.openCommunityRating(metadata.id) }
                val eligible = race.hasFinishedGrandPrix() && resultsByRound[race.round]?.raceResults?.isNotEmpty() == true
                TrackingRacePageGate(metadata.takeIf { eligible }, metadata.id,
                    onBack = { navController.popBackStack() }, onRate = rate) {
                    RaceDetailScreen(
                        race = race,
                        loadTelemetry = { round -> repository.telemetry(dashboardViewModel.raceCatalog.activeSeason, round) },
                        onCircuit = dashboardViewModel.raceCatalog.circuitRef(race)?.let { ref -> { openCircuit(ref) } },
                        roundResults = resultsByRound[race.round],
                        onCommunity = {
                            navController.navigate("community_race/${RaceIdentity(dashboardViewModel.raceCatalog.activeSeason, race.round).id}")
                        },
                        trackingActions = if (eligible) ({ RaceTrackingActions(metadata, rate, Modifier.padding(vertical = 12.dp)) }) else null,
                        onSessionClick = { sessionName ->
                            navController.navigate("session_result/${race.id}/$sessionName")
                        },
                        onShare = {
                            val identity = RaceIdentity(dashboardViewModel.raceCatalog.activeSeason, race.round)
                            shareText(context, DeepLink.shareText(DeepLinkTarget.Race(identity), race.name))
                        },
                        onAddToCalendar = { session ->
                            addToCalendar(context, RaceWeekend.sessionEvent(race, session, RaceIdentity(dashboardViewModel.raceCatalog.activeSeason, race.round)))
                        },
                        onShareSchedule = {
                            RaceWeekend.scheduleText(race, RaceIdentity(dashboardViewModel.raceCatalog.activeSeason, race.round), useLocalTime)?.let { shareText(context, it) }
                        },
                        onCopySchedule = {
                            RaceWeekend.scheduleText(race, RaceIdentity(dashboardViewModel.raceCatalog.activeSeason, race.round), useLocalTime)?.let { copyText(context, "Schedule", it) }
                        },
                        useLocalTime = useLocalTime,
                        onFeature = ::openFeature,
                        onBack = { navController.popBackStack() }
                    )
                }
            } else {
                RouteFallbackState(calendarResult = calendarResult, onBack = { navController.popBackStack() })
            }
        }

        composable("catalog_race/{canonicalId}?$ARCHIVE_RESULTS_ORIGIN={$ARCHIVE_RESULTS_ORIGIN}", arguments = listOf(
            navArgument("canonicalId") { type = NavType.StringType },
            navArgument(ARCHIVE_RESULTS_ORIGIN) { type = NavType.BoolType; defaultValue = false }
        )) { back ->
            val id = back.arguments?.getString("canonicalId") ?: return@composable
            val fromCommunity = back.arguments?.getBoolean(ARCHIVE_RESULTS_ORIGIN) == true
            val historical: HistoricalCatalogViewModel = viewModel(key = "race-$id", factory = communityFactory {
                HistoricalCatalogViewModel(id, dashboardViewModel.raceCatalog, checkCommunity = true)
            })
            HistoricalCatalogScreen(historical, onBack = { navController.popBackStack() },
                onCommunity = if (fromCommunity) null else { raceId -> navController.navigate("community_race/$raceId") },
                onRate = navController::openCommunityRating, onCircuit = ::openCircuit, onFeature = ::openFeature)
        }

        /* ── HISTORICAL RACE ── */
        composable(
            route = "history_race/{meetingKey}/{title}",
            arguments = listOf(navArgument("meetingKey") { type = NavType.IntType }, navArgument("title") { type = NavType.StringType })
        ) { back ->
            val meetingKey = back.arguments?.getInt("meetingKey") ?: 0
            val historicalCommunity: HistoricalCommunityViewModel = viewModel(key = "meeting-$meetingKey", factory = communityFactory { HistoricalCommunityViewModel(meetingKey) })
            val historicalRace by historicalCommunity.race.collectAsStateWithLifecycle()
            val known = historicalRace as? CommunityLoad.Ready
            val historicalId = known?.value?.id
            val metadata = known?.value?.race?.trackingRace()
            val rate = { historicalId?.let(navController::openCommunityRating); Unit }
            TrackingRacePageGate(metadata, historicalId, { navController.popBackStack() }, rate) {
                HistoricalRaceScreen(
                    repository = dashboardViewModel.raceCatalog.historical,
                    meetingKey = meetingKey,
                    onCommunity = historicalId?.let { id -> { navController.navigate("community_race/$id") } },
                    trackingActions = metadata?.let { race -> { RaceTrackingActions(race, rate) } },
                    title = back.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onFeature = ::openFeature
                )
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
                val metadata = race.trackingRace(dashboardViewModel.raceCatalog.activeSeason)
                TrackingRacePageGate(metadata, metadata.id,
                    onBack = { navController.popBackStack() },
                    onRate = { navController.openCommunityRating(metadata.id) }) {
                    SessionResultScreen(
                        race        = race,
                        sessionName = sessionName,
                        roundResults = resultsByRound[race.round],
                        telemetry = if (sessionName == "Qualifying") repository.telemetry(dashboardViewModel.raceCatalog.activeSeason, race.round) else null,
                        onBack      = { navController.popBackStack() }
                    )
                }
            } else {
                RouteFallbackState(calendarResult = calendarResult, onBack = { navController.popBackStack() })
            }
        }

        /* ── HEAD TO HEAD ── */
        composable("head_to_head") {
            if (LocalTracking.current?.heldRaceId != null) {
                Column {
                    RDTopBar("Head to head", { navController.popBackStack() })
                    RDState("Results held", "Reveal race results to compare current drivers.")
                }
                return@composable
            }
            HeadToHeadScreen(
                viewModel = dashboardViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable(ProfileRoutes.DRIVER, arguments = listOf(navArgument("id") { type = NavType.StringType })) { back ->
            CareerProfileRoute(ProfileKind.DRIVER, back.arguments?.getString("id").orEmpty(), dashboardViewModel,
                onBack = { navController.popBackStack() }, onCompare = { navController.navigate("head_to_head") },
                onDriver = { navController.navigate(ProfileRoutes.driver(it)) },
                onConstructor = { navController.navigate(ProfileRoutes.constructor(it)) },
                onCurrentDriver = { openProfile(ProfileKind.DRIVER, it) })
        }
        composable(ProfileRoutes.CONSTRUCTOR, arguments = listOf(navArgument("id") { type = NavType.StringType })) { back ->
            CareerProfileRoute(ProfileKind.CONSTRUCTOR, back.arguments?.getString("id").orEmpty(), dashboardViewModel,
                onBack = { navController.popBackStack() }, onCompare = { navController.navigate("head_to_head") },
                onDriver = { navController.navigate(ProfileRoutes.driver(it)) },
                onConstructor = { navController.navigate(ProfileRoutes.constructor(it)) },
                onCurrentDriver = { openProfile(ProfileKind.DRIVER, it) })
        }

        composable("driver_detail/{driverCode}", arguments = listOf(navArgument("driverCode") { type = NavType.StringType })) { back ->
            ResolveCareerProfileRoute(ProfileKind.DRIVER, back.arguments?.getString("driverCode").orEmpty(), dashboardViewModel,
                onBack = { navController.popBackStack() }, onResolved = { id ->
                    navController.navigate(ProfileRoutes.driver(id)) { popUpTo(back.destination.id) { inclusive = true } }
                })
        }
        composable("team_detail/{teamId}", arguments = listOf(navArgument("teamId") { type = NavType.StringType })) { back ->
            ResolveCareerProfileRoute(ProfileKind.CONSTRUCTOR, back.arguments?.getString("teamId").orEmpty(), dashboardViewModel,
                onBack = { navController.popBackStack() }, onResolved = { id ->
                    navController.navigate(ProfileRoutes.constructor(id)) { popUpTo(back.destination.id) { inclusive = true } }
                })
        }

    }
    }
    }
}
}

/* ─────────────────────────────────────────────
   BOTTOM NAV
───────────────────────────────────────────── */

private val bottomNavDestinations = listOf(
        Triple(BottomTab.HOME, Icons.Outlined.Home, "Home"),
        Triple(BottomTab.RACES, Icons.Outlined.Flag, "Races"),
        Triple(BottomTab.DRIVERS, Icons.Outlined.SportsMotorsports, "Drivers"),
        Triple(BottomTab.TEAMS, Icons.Outlined.Shield, "Teams"),
        Triple(BottomTab.COMMUNITY, Icons.Outlined.Forum, "Community")
    )

@Composable
fun BottomNavBar(selectedTab: BottomTab, onTabSelected: (BottomTab) -> Unit) {
    val ink = RD.ink
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fitLargeLabels = maxWidth < 520.dp && LocalDensity.current.fontScale >= 1.5f
        val compactLabels = maxWidth < 360.dp || fitLargeLabels
        val labelSize = if (compactLabels) 9.sp else 10.sp
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = .94f)).navigationBarsPadding()) {
            HorizontalDivider(color = RD.hair)
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                bottomNavDestinations.forEach { (tab, icon, label) ->
                    val active = selectedTab == tab
                    val select = rememberHapticSelect(active) { onTabSelected(tab) }
                    val width = if (fitLargeLabels) Modifier.widthIn(min = 48.dp) else Modifier.weight(1f)
                    Column(width.heightIn(min = 58.dp).semantics { selected = active }.clickable(role = Role.Tab, onClick = select), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.width(18.dp).height(2.dp).background(if (active) RD.Red else Color.Transparent))
                        Spacer(Modifier.height(10.dp))
                        Icon(icon, null, Modifier.size(21.dp), tint = if (active) ink else ink.copy(alpha = .44f))
                        Text(label, color = if (active) ink else ink.copy(alpha = .55f), fontSize = labelSize, letterSpacing = if (compactLabels) (-.5).sp else (-.1).sp, maxLines = 1, softWrap = false, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                    }
                }
            }
        }
    }
}
