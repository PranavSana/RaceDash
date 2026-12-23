package com.sana.racedash.community

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sana.racedash.ui.components.RDTopBar
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.sana.racedash.DeepLink
import com.sana.racedash.DashboardViewModel
import android.net.Uri
import com.sana.racedash.DeepLinkTarget
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.ui.share.shareText

private const val ARCHIVE_TICKET_ORIGIN = "archiveTicket"
private const val OPEN_RATING_REQUEST = "openRatingRequest"
internal const val ARCHIVE_RESULTS_ORIGIN = "fromCommunity"
internal const val FAN_LIST_DETAIL_ROUTE = "community_fan_list_detail"
private const val FAN_LIST_EDITOR_ROUTE = "community_fan_list_editor"
private const val FAN_LISTS_BY_AUTHOR_ROUTE = "community_fan_lists_by_author"
private const val PUBLIC_FAN_LISTS_ROUTE = "community_public_fan_lists"
private const val EDITORIAL_COLLECTION_ROUTE = "community_editorial_collection"

internal fun NavController.openCommunityArchiveRace(id: String) {
    navigate("community_race/$id?$ARCHIVE_TICKET_ORIGIN=true") { launchSingleTop = true }
}

internal fun NavController.openCommunityRating(id: String) {
    val current = currentBackStackEntry
    if (current?.destination?.route?.startsWith("community_race/") == true &&
        current.arguments?.getString("communityId") == id) {
        current.savedStateHandle[OPEN_RATING_REQUEST] = true
        return
    }
    navigate("community_race/$id?rate=true") { launchSingleTop = true }
}

internal fun NavController.openFanProfile(uid: String) {
    if (uid.isNotBlank()) navigate("community_profile/${Uri.encode(uid)}") { launchSingleTop = true }
}

internal fun NavController.openFanDiscussion(raceId: String, reviewId: String) {
    navigate("community_discussion/${Uri.encode(raceId)}/${Uri.encode(reviewId)}") { launchSingleTop = true }
}

internal fun NavController.openPublicFanLists() {
    navigate(PUBLIC_FAN_LISTS_ROUTE) { launchSingleTop = true }
}

internal fun NavController.openEditorialCollection(id: String) {
    navigate("$EDITORIAL_COLLECTION_ROUTE/${Uri.encode(id)}") { launchSingleTop = true }
}

internal fun NavController.openFanLists(uid: String) {
    navigate("$FAN_LISTS_BY_AUTHOR_ROUTE/${Uri.encode(uid)}") { launchSingleTop = true }
}

internal fun NavController.openFanList(id: String) {
    navigate("$FAN_LIST_DETAIL_ROUTE/${Uri.encode(id)}") { launchSingleTop = true }
}

internal fun NavGraphBuilder.communityDestinations(
    navController: NavController,
    accountViewModel: AccountViewModel,
    discover: CommunityDiscoverViewModel,
    retryArchive: () -> Unit,
    openRaceResults: (String) -> Unit,
    activeSeason: Int,
    dashboard: DashboardViewModel,
    onDiary: () -> Unit,
    onDiscover: () -> Unit,
    raceName: (RaceIdentity) -> String
) {
    composable("community_race/{communityId}?$ARCHIVE_TICKET_ORIGIN={$ARCHIVE_TICKET_ORIGIN}&rate={rate}", arguments = listOf(
        navArgument("communityId") { type = NavType.StringType },
        navArgument(ARCHIVE_TICKET_ORIGIN) { type = NavType.BoolType; defaultValue = false },
        navArgument("rate") { type = NavType.BoolType; defaultValue = false }
    )) { back ->
        val raceId = back.arguments?.getString("communityId") ?: return@composable
        val communityViewModel: RaceCommunityViewModel = viewModel(key = "race-$raceId", factory = communityFactory { RaceCommunityViewModel(raceId) })
        val ratingRequested by back.savedStateHandle.getStateFlow(OPEN_RATING_REQUEST, false).collectAsStateWithLifecycle()
        val context = LocalContext.current
        val fromArchive = back.arguments?.getBoolean(ARCHIVE_TICKET_ORIGIN) == true
        val isHistorical = RaceIdentity.parse(raceId)?.season?.let { it < activeSeason } == true
        val archivedResults: (() -> Unit)? = if (isHistorical) ({
            navController.navigate("catalog_race/$raceId?$ARCHIVE_RESULTS_ORIGIN=true") { launchSingleTop = true }
        }) else null
        RaceCommunityScreen(communityViewModel, accountViewModel,
            onRaceDetails = archivedResults ?: { openRaceResults(raceId) },
            onArchivedResultsFallback = archivedResults.takeIf { fromArchive },
            onShare = RaceIdentity.parse(raceId)?.let { identity ->
                { shareText(context, DeepLink.shareText(DeepLinkTarget.Community(identity), raceName(identity))) }
            },
            onAuthor = navController::openFanProfile,
            initialRate = back.arguments?.getBoolean("rate") == true,
            ratingRequested = ratingRequested,
            onRatingRequestHandled = { back.savedStateHandle[OPEN_RATING_REQUEST] = false },
            onBack = { navController.popBackStack() })
    }
    composable("community_discussion/{communityId}/{reviewId}", arguments = listOf(
        navArgument("communityId") { type = NavType.StringType }, navArgument("reviewId") { type = NavType.StringType }
    )) { back ->
        val raceId = back.arguments?.getString("communityId") ?: return@composable
        val reviewId = back.arguments?.getString("reviewId") ?: return@composable
        val discussionViewModel: DiscussionViewModel = viewModel(key = "review-$raceId-$reviewId", factory = communityFactory { DiscussionViewModel(raceId, reviewId) })
        val tracking = LocalTracking.current
        if (tracking?.obscured(raceId, allowReveal = true) == true) {
            val known = tracking.snapshot?.shielded(raceId) == true
            val held = tracking.heldRaceId == raceId
            Column {
                RDTopBar("Discussion", onBack = { navController.popBackStack() })
                Box(Modifier.padding(16.dp)) {
                    SpoilerNotice(if (known || held) "Reveal ratings & discussion" else "Show anyway", {
                        if (held) tracking.clearHold(raceId)
                        if (known) tracking.model.reveal(raceId)
                        if (!known && !held) tracking.model.showUnconfirmed()
                    }, waiting = !known && !held, deviceHold = held)
                }
            }
        } else ReviewDiscussionScreen(discussionViewModel, accountViewModel, navController::openFanProfile) { navController.popBackStack() }
    }
    composable("community_profile/{uid}", arguments = listOf(navArgument("uid") { type = NavType.StringType })) { back ->
        val uid = back.arguments?.getString("uid") ?: return@composable
        VisitorFanProfile(uid, accountViewModel, dashboard, { navController.popBackStack() },
            navController::openCommunityArchiveRace, navController::openFanDiscussion,
            onEditOwnProfile = { navController.navigate("community_profile_edit") { launchSingleTop = true } },
            onLists = { navController.openFanLists(uid) })
    }
    composable("community_profile_edit") {
        FanProfileEditor(accountViewModel, dashboard) { navController.popBackStack() }
    }
    composable("$FAN_LISTS_BY_AUTHOR_ROUTE/{author}", arguments = listOf(navArgument("author") { type = NavType.StringType })) { back ->
        val author = back.arguments?.getString("author") ?: return@composable
        FanListsScreen(author, accountViewModel, { navController.popBackStack() }, navController::openFanList) {
            navController.navigate("$FAN_LIST_EDITOR_ROUTE/new")
        }
    }
    composable(PUBLIC_FAN_LISTS_ROUTE) {
        FanListsScreen(null, accountViewModel, { navController.popBackStack() }, navController::openFanList, {})
    }
    composable("$FAN_LIST_DETAIL_ROUTE/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { back ->
        val id = back.arguments?.getString("id") ?: return@composable
        FanListScreen(id, accountViewModel, { navController.popBackStack() },
            { navController.navigate("$FAN_LIST_EDITOR_ROUTE/${Uri.encode(id)}") },
            navController::openCommunityArchiveRace, navController::openFanProfile)
    }
    composable("$FAN_LIST_EDITOR_ROUTE/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { back ->
        FanListEditor(back.arguments?.getString("id")?.takeUnless { it == "new" }, activeSeason, accountViewModel) {
            navController.popBackStack()
        }
    }
    composable("community_following") {
        FollowingScreen(accountViewModel, { navController.popBackStack() }, { onDiscover(); navController.popBackStack() },
            navController::openFanList, navController::openFanProfile, navController::openCommunityArchiveRace,
            navController::openFanDiscussion)
    }
    composable("community_season_recap") {
        FanSeasonRecapScreen({ navController.popBackStack() }, { onDiary(); navController.popBackStack() })
    }
    composable("community_private_stats") {
        Column(Modifier.fillMaxSize()) {
            RDTopBar("Viewing statistics", onBack = { navController.popBackStack() })
            CommunityYou { onDiary(); navController.popBackStack() }
        }
    }
    composable("community_season/{year}", arguments = listOf(navArgument("year") { type = NavType.IntType })) { back ->
        val year = back.arguments?.getInt("year") ?: return@composable
        CommunitySeasonScreen(year, onBack = { navController.popBackStack() }, dashboard = dashboard) { id ->
            navController.navigate("community_race/$id") { launchSingleTop = true }
        }
    }
    composable("$EDITORIAL_COLLECTION_ROUTE/{listId}", arguments = listOf(navArgument("listId") { type = NavType.StringType })) { back ->
        val id = back.arguments?.getString("listId")
        val archive by discover.archive.collectAsStateWithLifecycle()
        CommunityCollectionScreen(
            CommunityEditorial.entries.firstOrNull { it.id == id }, archive, retryArchive,
            onBack = { navController.popBackStack() }, onRace = navController::openCommunityArchiveRace
        )
    }
}
