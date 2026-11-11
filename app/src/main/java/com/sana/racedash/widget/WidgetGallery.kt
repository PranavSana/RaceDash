package com.sana.racedash.widget

import androidx.datastore.preferences.core.Preferences
import com.sana.racedash.Favorites
import com.sana.racedash.mapConstructorId

/**
 * Pure decisions behind the in-app widget gallery, pinning and generated previews. Everything Android-specific
 * (AppWidgetManager, RemoteViews, PendingIntents) lives in WidgetPinning.kt / WidgetPreviews.kt and is driven by these rules.
 */
enum class WidgetGroup(val title: String) {
    WEEKEND("Race weekend"), RESULTS("Results"), CHAMPIONSHIP("Championship"), PERSONAL("Your picks"), MORE("More")
}

data class WidgetGalleryItem(val kind: WidgetKind, val group: WidgetGroup, val sizeLabel: String, val setupHint: String?)

private val GROUPS = mapOf(
    WidgetKind.NEXT_RACE to WidgetGroup.WEEKEND, WidgetKind.COUNTDOWN to WidgetGroup.WEEKEND, WidgetKind.WEEKEND_SCHEDULE to WidgetGroup.WEEKEND,
    WidgetKind.LAST_SESSION to WidgetGroup.RESULTS, WidgetKind.LAST_RACE_PODIUM to WidgetGroup.RESULTS, WidgetKind.LAST_RACE_TOP_RESULTS to WidgetGroup.RESULTS,
    WidgetKind.WDC_COMPACT to WidgetGroup.CHAMPIONSHIP, WidgetKind.WCC_COMPACT to WidgetGroup.CHAMPIONSHIP,
    WidgetKind.DRIVERS_STANDINGS to WidgetGroup.CHAMPIONSHIP, WidgetKind.TEAMS_STANDINGS to WidgetGroup.CHAMPIONSHIP, WidgetKind.SEASON_PROGRESS to WidgetGroup.CHAMPIONSHIP,
    WidgetKind.FAVOURITE_DRIVER to WidgetGroup.PERSONAL, WidgetKind.FAVOURITE_TEAM to WidgetGroup.PERSONAL, WidgetKind.TEAM_MINI to WidgetGroup.PERSONAL,
    WidgetKind.DRIVER_TIMELINE to WidgetGroup.PERSONAL, WidgetKind.CHAMPION to WidgetGroup.PERSONAL,
    WidgetKind.NEWS to WidgetGroup.MORE
)

private fun setupHint(kind: WidgetKind): String? = when (kind.selection) {
    WidgetSelection.DRIVER -> "Choose a driver when you add it"
    WidgetSelection.TEAM -> "Choose a team when you add it"
    WidgetSelection.RACE -> "Optionally pick a race; otherwise it follows the next one"
    WidgetSelection.CHAMPION -> "Choose a World Champion when you add it"
    null -> null
}

/** Every catalogue kind exactly once, in stable gallery order (group order, then declaration order). */
fun widgetGalleryItems(): List<WidgetGalleryItem> =
    WidgetKind.entries.map { WidgetGalleryItem(it, GROUPS.getValue(it), "${it.spanX} × ${it.spanY}", setupHint(it)) }
        .sortedBy { it.group.ordinal }

fun widgetGalleryGroups(): List<Pair<WidgetGroup, List<WidgetGalleryItem>>> =
    widgetGalleryItems().groupBy { it.group }.toList().sortedBy { it.first.ordinal }

/** Installed provider class name for a kind; matches the manifest receiver and existing placed widgets. */
fun widgetComponentClass(packageName: String, kind: WidgetKind): String = "$packageName.widget.${kind.providerName}"

fun kindForProvider(packageName: String, className: String): WidgetKind? =
    WidgetKind.entries.firstOrNull { widgetComponentClass(packageName, it) == className }

// ── pinning ─────────────────────────────────────────────────────────────

enum class PinOutcome { REQUESTED, UNSUPPORTED, REJECTED }
enum class PinStatus { IDLE, ADDED, NOT_ADDED }

internal fun pinOutcome(supported: Boolean, accepted: Boolean): PinOutcome = when {
    !supported -> PinOutcome.UNSUPPORTED
    accepted -> PinOutcome.REQUESTED
    else -> PinOutcome.REJECTED
}

/** The launcher gives no cancel callback: after returning to the app a pin counts as added only if the instance count grew. */
internal fun pinStatusAfterResume(requested: Boolean, before: Int, after: Int): PinStatus = when {
    !requested -> PinStatus.IDLE
    after > before -> PinStatus.ADDED
    else -> PinStatus.NOT_ADDED
}

// ── favourites as defaults ──────────────────────────────────────────────

/** Widget-state selection id for the user's favourite, or null (stale / not applicable). Never invents a selection. */
internal fun defaultSelectionFor(kind: WidgetKind, favorites: Favorites, snapshot: WidgetSnapshot): String? = when (kind.selection) {
    WidgetSelection.DRIVER -> favorites.driver1?.let { code -> snapshot.drivers.firstOrNull { it.code == code }?.id }
    WidgetSelection.TEAM -> favorites.team?.let { id -> snapshot.teams.firstOrNull { it.id == id || mapConstructorId(it.name) == id }?.id }
    else -> null
}

/** A favourite only fills an *empty* driver/team widget; a chosen or legacy selection is always kept. */
internal fun shouldSeedSelection(existing: Preferences, kind: WidgetKind, favoriteDefault: String?): Boolean =
    favoriteDefault != null && (kind.selection == WidgetSelection.DRIVER || kind.selection == WidgetSelection.TEAM) &&
        selectionForWidget(existing, kind) == null

// ── generated previews ──────────────────────────────────────────────────

internal const val PREVIEW_MIN_SDK = 35
internal const val PREVIEW_MAX_PER_RUN = 2
internal const val PREVIEW_REFRESH_MS = 12L * 3_600_000
internal const val PREVIEW_BACKOFF_MS = 60L * 60_000

/** Which selection a generated preview should render (favourite, else the leader); null means "render the unconfigured widget". */
internal fun previewSelection(kind: WidgetKind, snapshot: WidgetSnapshot, favorites: Favorites): String? =
    defaultSelectionFor(kind, favorites, snapshot) ?: when (kind.selection) {
        WidgetSelection.DRIVER -> snapshot.drivers.minByOrNull { it.rank ?: Int.MAX_VALUE }?.id
        WidgetSelection.TEAM -> snapshot.teams.minByOrNull { it.rank ?: Int.MAX_VALUE }?.id
        WidgetSelection.CHAMPION -> snapshot.champions.firstOrNull()?.id
        else -> null
    }

/**
 * Kinds to (re)generate now. `AppWidgetManager.setWidgetPreview` is rate-limited by the platform (documented ≈2 calls/hour),
 * so at most [max] kinds go out per run, never-published and oldest first, none again within [PREVIEW_REFRESH_MS], and nothing
 * during a back-off after the platform reported a rate limit. API < 35 and an empty cache keep the static previewImage.
 */
internal fun previewsToPublish(
    sdk: Int, dataUpdatedAt: Long, publishedAt: Map<String, Long>, now: Long, rateLimitedUntil: Long, max: Int = PREVIEW_MAX_PER_RUN
): List<WidgetKind> {
    if (sdk < PREVIEW_MIN_SDK || dataUpdatedAt <= 0 || now < rateLimitedUntil) return emptyList()
    val order = widgetGalleryItems().map { it.kind }
    return order.filter { now - (publishedAt[it.key] ?: Long.MIN_VALUE / 2) >= PREVIEW_REFRESH_MS }
        .sortedBy { publishedAt[it.key] ?: 0L }
        .take(max)
}
