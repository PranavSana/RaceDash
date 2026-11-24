package com.sana.racedash.widget

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.sana.racedash.Favorites
import org.junit.Assert.*
import org.junit.Test

class WidgetGalleryTest {
    private val hour = 3_600_000L

    @Test fun everyWidgetKindIsInTheGalleryExactlyOnceWithSizeAndDescription() {
        val items = widgetGalleryItems()
        assertEquals(WidgetKind.entries.toSet(), items.map { it.kind }.toSet())
        assertEquals(WidgetKind.entries.size, items.size)
        assertTrue(items.all { it.kind.description.isNotBlank() && it.kind.title.isNotBlank() })
        assertEquals("4 × 2", items.single { it.kind == WidgetKind.LAST_RACE_PODIUM }.sizeLabel)
        assertEquals("2 × 1", items.single { it.kind == WidgetKind.TEAM_MINI }.sizeLabel)
        assertTrue(widgetGalleryGroups().all { (_, rows) -> rows.isNotEmpty() })
    }

    @Test fun newLastRaceWidgetsAreDiscoverableAndSessionWidgetStaysSeparate() {
        val results = widgetGalleryGroups().single { it.first == WidgetGroup.RESULTS }.second.map { it.kind }
        assertTrue(results.containsAll(listOf(WidgetKind.LAST_SESSION, WidgetKind.LAST_RACE_PODIUM, WidgetKind.LAST_RACE_TOP_RESULTS)))
    }

    @Test fun componentNamesAreStableAndReversible() {
        assertEquals("com.sana.racedash.widget.CountdownWidgetReceiver", widgetComponentClass("com.sana.racedash", WidgetKind.COUNTDOWN))
        WidgetKind.entries.forEach { assertEquals(it, kindForProvider("com.sana.racedash", widgetComponentClass("com.sana.racedash", it))) }
        assertNull(kindForProvider("com.sana.racedash", "com.other.widget.CountdownWidgetReceiver"))
        assertNull(kindForProvider("com.sana.racedash", "com.sana.racedash.widget.Nope"))
    }

    @Test fun setupHintOnlyForKindsThatNeedASelection() {
        val byKind = widgetGalleryItems().associateBy { it.kind }
        assertNotNull(byKind.getValue(WidgetKind.FAVOURITE_DRIVER).setupHint)
        assertNotNull(byKind.getValue(WidgetKind.COUNTDOWN).setupHint)
        assertNull(byKind.getValue(WidgetKind.LAST_RACE_PODIUM).setupHint)
    }

    @Test fun pinningDecisionsCoverUnsupportedLaunchersAndRejections() {
        assertEquals(PinOutcome.UNSUPPORTED, pinOutcome(supported = false, accepted = true))
        assertEquals(PinOutcome.REQUESTED, pinOutcome(supported = true, accepted = true))
        assertEquals(PinOutcome.REJECTED, pinOutcome(supported = true, accepted = false))
    }

    @Test fun cancelledPinIsDetectedByAnUnchangedInstanceCount() {
        assertEquals(PinStatus.ADDED, pinStatusAfterResume(requested = true, before = 1, after = 2))
        assertEquals(PinStatus.NOT_ADDED, pinStatusAfterResume(requested = true, before = 2, after = 2))
        assertEquals(PinStatus.IDLE, pinStatusAfterResume(requested = false, before = 0, after = 3))
    }

    private val snapshot = WidgetSnapshot(
        updatedAt = 1,
        drivers = listOf(
            WidgetStanding("lando_norris", "Lando Norris", "NOR", "McLaren", 1, "100", "2"),
            WidgetStanding("lewis_hamilton", "Lewis Hamilton", "HAM", "Ferrari", 2, "90", "1")
        ),
        teams = listOf(
            WidgetStanding("mclaren", "McLaren", "mclaren", "McLaren", 1, "200", "3"),
            WidgetStanding("red_bull", "Red Bull Racing", "red_bull_racing", "Red Bull Racing", 2, "150", "2")
        ),
        champions = listOf(WidgetChampion("ayrton_senna", "Ayrton Senna", 3, 41, 80, 65, "Records through 2022"))
    )

    @Test fun favoriteBecomesTheDefaultOnlyForDriverAndTeamKinds() {
        val favorites = Favorites("HAM", "NOR", "red_bull_racing")
        assertEquals("lewis_hamilton", defaultSelectionFor(WidgetKind.FAVOURITE_DRIVER, favorites, snapshot))
        assertEquals("lewis_hamilton", defaultSelectionFor(WidgetKind.DRIVER_TIMELINE, favorites, snapshot))
        assertEquals("red_bull", defaultSelectionFor(WidgetKind.FAVOURITE_TEAM, favorites, snapshot))
        assertEquals("red_bull", defaultSelectionFor(WidgetKind.TEAM_MINI, favorites, snapshot))
        assertNull(defaultSelectionFor(WidgetKind.COUNTDOWN, favorites, snapshot))
        assertNull(defaultSelectionFor(WidgetKind.CHAMPION, favorites, snapshot))
        assertNull("stale favourite", defaultSelectionFor(WidgetKind.FAVOURITE_DRIVER, Favorites("ZZZ"), snapshot))
        assertNull("no favourites", defaultSelectionFor(WidgetKind.FAVOURITE_DRIVER, Favorites(), snapshot))
    }

    @Test fun aDeliberateSelectionIsNeverOverwrittenByAFavorite() {
        val unset = mutablePreferencesOf()
        assertTrue(shouldSeedSelection(unset, WidgetKind.FAVOURITE_DRIVER, "lewis_hamilton"))
        val chosen = mutablePreferencesOf(SELECTED_ENTITY_KEY to "lando_norris")
        assertFalse(shouldSeedSelection(chosen, WidgetKind.FAVOURITE_DRIVER, "lewis_hamilton"))
        val legacy = mutablePreferencesOf(SELECTED_DRIVER_CODE_KEY to "VER")
        assertFalse("existing widgets keep their legacy selection", shouldSeedSelection(legacy, WidgetKind.FAVOURITE_DRIVER, "lewis_hamilton"))
        assertFalse(shouldSeedSelection(unset, WidgetKind.FAVOURITE_DRIVER, null))
    }

    @Test fun galleryPinSelectsAnyConfigurableKindWithoutOverwritingExistingState() {
        val unset = mutablePreferencesOf()
        assertTrue(shouldSeedSelection(unset, WidgetKind.CHAMPION, "ayrton_senna"))
        assertTrue(shouldSeedSelection(unset, WidgetKind.COUNTDOWN, "24"))
        assertFalse(shouldSeedSelection(unset, WidgetKind.COUNTDOWN, ""))
        assertFalse(shouldSeedSelection(unset, WidgetKind.NEXT_RACE, "24"))
        assertFalse(shouldSeedSelection(mutablePreferencesOf(SELECTED_ENTITY_KEY to "23"), WidgetKind.COUNTDOWN, "24"))
    }

    @Test fun previewSelectionUsesFavoriteThenLeaderAndNeverInventsOne() {
        assertEquals("lewis_hamilton", previewSelection(WidgetKind.FAVOURITE_DRIVER, snapshot, Favorites("HAM")))
        assertEquals("lando_norris", previewSelection(WidgetKind.FAVOURITE_DRIVER, snapshot, Favorites()))
        assertEquals("mclaren", previewSelection(WidgetKind.FAVOURITE_TEAM, snapshot, Favorites()))
        assertEquals("ayrton_senna", previewSelection(WidgetKind.CHAMPION, snapshot, Favorites()))
        assertNull(previewSelection(WidgetKind.COUNTDOWN, snapshot, Favorites()))
        assertNull(previewSelection(WidgetKind.FAVOURITE_DRIVER, WidgetSnapshot(), Favorites()))
    }

    @Test fun firstGalleryVisitCanPublishAllProvidersFromOneRealSnapshotOnApi35AndUp() {
        assertTrue(previewsToPublish(34, 1, emptyMap(), 10 * hour, emptyMap()).isEmpty())
        assertTrue(previewsToPublish(35, 0, emptyMap(), 10 * hour, emptyMap()).isEmpty())
        for (sdk in listOf(35, 36)) {
            assertEquals(WidgetKind.entries.toSet(), previewsToPublish(sdk, 1, emptyMap(), 10 * hour, emptyMap()).toSet())
        }
    }

    @Test fun rateLimitBackOffDoesNotBlockOtherProviders() {
        val now = 100 * hour
        val limited = WidgetKind.LAST_RACE_PODIUM
        val published = WidgetKind.entries.filter { it != limited }.associate { it.key to now }
        val retry = mapOf(limited.key to now + hour)
        assertEquals(16, previewsToPublish(35, 1, emptyMap(), now, retry).size)
        assertTrue(previewsToPublish(35, 1, published, now + 30, retry).isEmpty())
        assertEquals(listOf(limited), previewsToPublish(35, 1, published, now + hour, retry))
        assertEquals(17, previewsToPublish(35, 1, published, now + 13 * hour, retry).size)
    }
}
