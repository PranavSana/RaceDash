package com.sana.racedash.community

import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.sana.racedash.DeepLink
import com.sana.racedash.DeepLinkTarget
import com.sana.racedash.data.RaceIdentity
import com.sana.racedash.ui.share.shareText

internal fun NavGraphBuilder.communityDestinations(
    navController: NavController,
    accountViewModel: AccountViewModel,
    discover: CommunityDiscoverViewModel,
    openRaceResults: (String) -> Unit,
    raceName: (RaceIdentity) -> String
) {
    composable("community_race/{communityId}", arguments = listOf(navArgument("communityId") { type = NavType.StringType })) { back ->
        val raceId = back.arguments?.getString("communityId") ?: return@composable
        val communityViewModel: RaceCommunityViewModel = viewModel(factory = communityFactory { RaceCommunityViewModel(raceId) })
        val context = LocalContext.current
        RaceCommunityScreen(communityViewModel, accountViewModel,
            onRaceDetails = { openRaceResults(raceId) },
            onShare = RaceIdentity.parse(raceId)?.let { identity ->
                { shareText(context, DeepLink.shareText(DeepLinkTarget.Community(identity), raceName(identity))) }
            },
            onBack = { navController.popBackStack() })
    }
    composable("community_discussion/{communityId}/{reviewId}", arguments = listOf(
        navArgument("communityId") { type = NavType.StringType }, navArgument("reviewId") { type = NavType.StringType }
    )) { back ->
        val raceId = back.arguments?.getString("communityId") ?: return@composable
        val reviewId = back.arguments?.getString("reviewId") ?: return@composable
        val discussionViewModel: DiscussionViewModel = viewModel(factory = communityFactory { DiscussionViewModel(raceId, reviewId) })
        ReviewDiscussionScreen(discussionViewModel, accountViewModel) { navController.popBackStack() }
    }
    composable("community_list/{listId}", arguments = listOf(navArgument("listId") { type = NavType.StringType })) { back ->
        val id = back.arguments?.getString("listId")
        val archive by discover.archive.collectAsStateWithLifecycle()
        CommunityCollectionScreen(
            CommunityEditorial.entries.firstOrNull { it.id == id }, archive, discover::retryArchive,
            onBack = { navController.popBackStack() }, onRace = openRaceResults
        )
    }
}
