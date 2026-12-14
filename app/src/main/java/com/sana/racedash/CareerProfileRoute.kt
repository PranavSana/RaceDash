package com.sana.racedash

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.share.shareText
import com.sana.racedash.data.*
import com.sana.racedash.ui.components.RDState
import com.sana.racedash.ui.components.RDTopBar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

internal object ProfileRoutes {
    const val DRIVER = "profile_driver/{id}"
    const val CONSTRUCTOR = "profile_constructor/{id}"
    fun driver(id: String) = "profile_driver/${Uri.encode(id)}"
    fun constructor(id: String) = "profile_constructor/${Uri.encode(id)}"
}

private data class CareerRouteData(val profile: CareerProfile, val currentTeam: Team?)

/** Collect only while this destination is visible; BFF updates enrich the same career identity. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
internal fun CareerProfileRoute(
    kind: ProfileKind,
    id: String,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onCompare: () -> Unit,
    onDriver: (String) -> Unit,
    onConstructor: (String) -> Unit,
    onCurrentDriver: (String) -> Unit
) {
    if (com.sana.racedash.community.LocalTracking.current?.heldRaceId != null) {
        ProfileRouteStatus(kind, onBack, "Results held", "Reveal race results to open championship and career statistics.")
        return
    }
    val repository = viewModel.careerProfiles
    val activeYear = viewModel.raceCatalog.seasonUpdates?.collectAsStateWithLifecycle()?.value
        ?: viewModel.raceCatalog.activeSeason
    var retry by remember(id, kind) { mutableIntStateOf(0) }
    val profiles = remember(repository, id, kind, retry, activeYear) {
        val grid = viewModel.driverProfiles
        val records = combine(viewModel.driverStandings, viewModel.constructorStandings, grid,
            viewModel.resultsByRound) { drivers, teams, images, results ->
            repository.identityResolver().liveProfile(kind, id, drivers, teams.map { it.teamName },
                images.values, results.values)
        }.distinctUntilChanged().flatMapLatest { liveIdentity ->
            // Keep listening for late roster/standings data even after a cold deep link misses.
            repository.profile(kind, id, retry > 0, liveIdentity)
                .map<CareerProfile, Result<CareerProfile>> { Result.Success(it) }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(Result.Error("Career history is unavailable. Try again."))
                }
        }
        combine(records, viewModel.driverStandings,
            viewModel.constructorStandings, viewModel.enrichedRaces, viewModel.resultsByRound
        ) { profile, drivers, constructors, races, results ->
            if (profile !is Result.Success) return@combine Result.Error("Career history is unavailable. Try again.")
            val current = repository.withCurrent(profile.data, drivers, constructors, races, results)
            val team = if (kind == ProfileKind.CONSTRUCTOR && current.active) {
                val name = current.identity.name
                val brand = ConstructorBrand.resolve(name)
                val roster = grid.value.values.filter { ConstructorBrand.resolve(it.teamName).id == brand.id }.map { it.fullName }
                val fallback = get2026Teams().firstOrNull { activeYear == 2026 && ConstructorBrand.resolve(it.id).id == brand.id }
                fallback?.copy(drivers = roster.ifEmpty { fallback.drivers })
                    ?: Team(brand.id, name, name, "", "", brand.color, brand.color, "", "", roster, "")
            } else null
            Result.Success(CareerRouteData(current, team)) as Result<CareerRouteData>
        }.catch { error ->
            if (error is CancellationException) throw error
            emit(Result.Error("Career history is unavailable. Try again."))
        }.flowOn(Dispatchers.Default)
    }
    val state by profiles.collectAsStateWithLifecycle(initialValue = Result.Loading)
    val retryProfile = { retry++; Unit }
    when (val current = state) {
        Result.Loading -> ProfileRouteStatus(kind, onBack, "Loading career", "Loading this profile's recorded history.")
        is Result.Error -> ProfileRouteStatus(kind, onBack, "Profile unavailable", current.message, retryProfile)
        is Result.Success -> {
            val career = current.data.profile
            val context = LocalContext.current
            val share = {
                val target = if (kind == ProfileKind.DRIVER) DeepLinkTarget.Driver(career.identity.id) else DeepLinkTarget.Team(career.identity.id)
                shareText(context, DeepLink.shareText(target, career.identity.name))
            }
            val code = career.identity.code
            when {
                kind == ProfileKind.DRIVER && career.active && code != null -> DriverProfileScreen(
                    driverCode = code, viewModel = viewModel, onBack = onBack, onCompareClick = onCompare,
                    career = career, onRetry = retryProfile, onCareerDriver = onDriver, onCareerConstructor = onConstructor, onShare = share)
                kind == ProfileKind.CONSTRUCTOR && current.data.currentTeam != null -> {
                    val races by viewModel.enrichedRaces.collectAsStateWithLifecycle()
                    val results by viewModel.resultsByRound.collectAsStateWithLifecycle()
                    val constructors by viewModel.constructorStandings.collectAsStateWithLifecycle()
                    val drivers by viewModel.driverStandings.collectAsStateWithLifecycle()
                    val images by viewModel.driverProfiles.collectAsStateWithLifecycle()
                    TeamDetailScreen(team = current.data.currentTeam, activeYear = activeYear, races = races, constructorStandings = constructors,
                        driverStandings = drivers, resultsByRound = results, profiles = images,
                        onDriverClick = onCurrentDriver, onBack = onBack, career = career, onRetry = retryProfile,
                        onCareerDriver = onDriver, onCareerConstructor = onConstructor, onShare = share)
                }
                else -> CareerProfileScreen(career, onBack, retryProfile, onDriver, onConstructor, onShare = share)
            }
        }
    }
}

/** Replace old display-code/team routes after resolving them in the data layer. */
@Composable
internal fun ResolveCareerProfileRoute(
    kind: ProfileKind,
    value: String,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onResolved: (String) -> Unit
) {
    var retry by remember(kind, value) { mutableIntStateOf(0) }
    var error by remember(kind, value) { mutableStateOf<String?>(null) }
    val repository = viewModel.careerProfiles
    val standings by viewModel.driverStandings.collectAsStateWithLifecycle()
    val profiles by viewModel.driverProfiles.collectAsStateWithLifecycle()
    val name = if (kind == ProfileKind.DRIVER) driverRouteName(value, viewModel.raceCatalog.activeSeason, standings, profiles) else value
    LaunchedEffect(kind, name, retry) {
        error = null
        try {
            val identity = if (kind == ProfileKind.DRIVER) {
                require(name != value || value.length != 3)
                repository.resolveDriver(name)
            } else repository.resolveConstructor(value)
            onResolved(identity.id)
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            error = "This profile could not be loaded. Try again."
        }
    }
    ProfileRouteStatus(kind, onBack, if (error == null) "Loading career" else "Profile unavailable",
        error ?: "Finding this profile's recorded history.", if (error == null) null else { { retry++ } })
}

@Composable
private fun ProfileRouteStatus(kind: ProfileKind, onBack: () -> Unit, title: String, detail: String, retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize()) {
        RDTopBar(if (kind == ProfileKind.DRIVER) "Driver profile" else "Constructor profile", onBack)
        RDState(title, detail, retry)
    }
}
