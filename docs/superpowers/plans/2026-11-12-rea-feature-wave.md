# RaceDash REA Feature Wave Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: superpowers:executing-plans (native, single session — the user pre-approved the direction and asked for one continuous run). Steps use checkbox syntax.

**Goal:** Ship features A–G (widget gallery/pinning/previews, starting grid, Race Story, Strategy & Tyres model, Season Form, favorites, last-race widgets) on top of `origin/main` 9dbc568, reusing existing RaceDash infrastructure.

**Architecture:** Android-only. Algorithms are small pure Kotlin files with unit tests; Composables stay thin and are mounted in existing destinations. No BFF change: every needed field (`grid`, lap times, stints, pit stops, quali times, points) already exists. New widgets are two more `WidgetKind` values rendered by the existing `CollectionWidget` from `WidgetSnapshot`, refreshed by the existing single WorkManager queue.

**Tech Stack:** Kotlin 2.2.10, Compose BoM 2024.12.01, Glance 1.1.1 (no upgrade), WorkManager 2.9.0, DataStore 1.0.0, JUnit4 (JVM only).

**Evidence:** `~/Documents/REA/BOXBOX.md` §7.4/§7.5, BB-001/002/024/124-127; `~/Documents/REA 2/p1t-evidence/phase2-analytics-and-archive.md`, `widgets-and-network.md` (F-028/029/030/043/044). Read-only.

## Global Constraints

- Reimplement behaviour only; no decompiled code, art or branding.
- Evidence classes: tyre-fit residual cutoff `max(1.0, 2.5·fitScale)`, rolling window ≤5 observations, quali gap `driverBest − roundBest` are VERIFIED_STATIC (P1T). Anything else is an explicit RaceDash default, documented in `docs/rea-feature-wave-evidence.md`.
- Glance 1.1.1 has no `providePreview`/`setWidgetPreviews` (verified in the AAR). Generated previews use `GlanceRemoteViews` + platform `AppWidgetManager.setWidgetPreview` (API 35+), guarded by `SDK_INT >= 35`, try/catch, rate-limit result, and a `previewImage` fallback.
- No new tab, no new dependency, no screenshot/emulator QA. Debug-only `WidgetPinActivity` stays debug-only; release gets its own pin code path.
- Missing data is never zero-filled; gates use actual data availability, not P1T year thresholds.

## Review Focus

1. `grid == 0` (BFF "missing") must not render as "P0" or sort first.
2. A widget re-pin / restore must never overwrite a deliberate per-widget selection with a favorite default.
3. Lap time `0.0` (OpenF1 gap) must not enter any mean/regression.
4. Stint with <N valid laps / zero variance in tyre age must yield "insufficient data", not NaN.
5. Cancelled/provisional/qualifying-only rounds must never be chosen as "last race" for the podium widget.

## File map

| Feature | Create | Modify |
|---|---|---|
| B Grid | `StartingGrid.kt`, `StartingGridSection.kt` (UI), test `StartingGridTest.kt` | `RaceDetailScreen.kt` (Results tab) |
| C Race Story | `RaceStory.kt`, `RaceStorySection.kt`, test `RaceStoryTest.kt` | `RaceDetailScreen.kt` (Telemetry tab) |
| D Tyre model | `TyreFit.kt`, test `TyreFitTest.kt` | `RaceCharts.kt` (`TyreDegradationCard` extended), existing `RaceChartsTest.kt` untouched |
| E Season Form | `SeasonForm.kt`, `SeasonFormSection.kt`, test `SeasonFormTest.kt` | `DriversScreen.kt`, `MainActivity.kt` (route `season_form`), `RaceDashHome.kt` (Explore tile) |
| F Favorites | `Favorites.kt` (logic + DataStore), `FavoritesUi.kt`, test `FavoritesTest.kt` | `SettingsPreferences.kt` (additive keys), `DashboardViewModel.kt`, `RaceDashHome.kt`, `SettingsScreen.kt`, `MainActivity.kt`, `widget/WidgetConfigActivity.kt` |
| A Gallery | `widget/WidgetGallery.kt` (logic), `widget/WidgetPinning.kt`, `widget/WidgetPreviews.kt`, `WidgetGalleryScreen.kt`, test `WidgetGalleryTest.kt` | `WidgetCatalog.kt`, `MainActivity.kt` (route `widget_gallery`), `RaceDashHome.kt`, `SettingsScreen.kt`, `WidgetRefresh.kt` (preview refresh hook) |
| G Widgets | `widget/LastRaceRows.kt`, test `LastRaceWidgetTest.kt`, 2 XML providers, 2 previews, strings | `WidgetCatalog.kt`, `WidgetData.kt` (`lastRace` in snapshot), `CollectionWidget.kt`, `WidgetReceivers.kt`, `AndroidManifest.xml`, `WidgetCatalogTest.kt` (15→17) |

Order: B → C → D → E → G → A → F (A depends on G's kinds; F touches A's config defaults) → integration/docs.

### Task 1 (B): Starting grid
- Produces `internal fun buildStartingGrid(results: List<RaceResult>): StartingGrid` → rows sorted by grid slot asc (ties by finishing position), then rows without a slot; `StartingGrid.anomalies` lists duplicated slots.
- Tests: normal sort; `grid=0` goes last with `slot=null`; duplicates flagged; DNS with slot kept; empty list → `isEmpty`.
- UI: `StartingGridSection` card at top of Results tab (labelled "Starting grid", expandable, shows P, driver, team colour, number from `DriverProfile`, finish delta via existing `gridSummary`). No penalty UI (no data).

### Task 2 (C): Race Story
- Produces `buildRaceStory(lapTimes, stints, pitStops, results): RaceStory?`. Clean laps per P1T: exclude lap 1, each pit lap and the lap following it, and laps of non-positive time; RaceDash extra exclusion = laps slower than 1.07×field median (existing `cleanLaps` cutoff). Stint pace = arithmetic mean of clean laps in a stint; rolling pace = mean of trailing ≤5 *observations* (not laps).
- Tests: exclusions, pit boundary, window spanning gaps, empty stint → null average, 0.0 laps, sorting by finish, insufficient data.
- UI: `RaceStorySection` under lap pace in Telemetry; driver chips reuse `rememberDriverSelection`; shows stint table + biggest pace change; no invented events.

### Task 3 (D): Tyre model
- Produces `fitTyreModel(stints, lapTimes): TyreFit?` with model `t = car[d] + compound[c] + fuel·(lap−lapCenter) + wear[c]·(age−ageCenter)`; OLS by normal equations with ridge 1e-9; residual pass: drop |r| > `max(1.0, 2.5·scale)` (scale = RMS residual) then refit once. Clean samples = Task 2 filter. Needs ≥ 30 samples, ≥2 drivers or ≥1 driver with ≥2 compounds, and non-degenerate regressors; else null.
- Tests: synthetic noiseless recovery of fuel/wear slopes; outlier dropped; degenerate → null; compound normalisation (`Soft`/`SOFT`/unknown/INTERMEDIATE/WET excluded).
- UI: existing "TYRE PACE TREND" card relabelled "Raw pace trend" plus new "Fuel-adjusted tyre wear" block with sample count, ± error, explanation.

### Task 4 (E): Season Form
- Produces `buildSeasonForm(rounds: List<FormRound>): SeasonForm` (points per driver per round from supplied race+sprint points, cumulative; qualifying gap = min usable of q1/q2/q3 − round min, seconds; `QualiPace.average`). Unparseable ("—", blank, "DNS") skipped; rounds with no usable quali → no gaps; ties keep input order.
- Tests: missing rounds, null times, ties, sprint points, partial season, nonnumeric points.
- UI: `SeasonFormSection` below progression in Drivers + full-screen route `season_form` reachable from Home → Explore. Coverage text states active-season only (bundled 1950–2022 data has no quali times).

### Task 5 (G): Last race widgets
- Produces `lastRaceRows(races, results, now)` → `WidgetLastRace(raceId, name, round, rows)` choosing the latest Grand Prix with *Race session completed* and non-empty numeric classification; podium = numeric positions 1..3 sorted; top results = numeric sorted, null rank last (P1T fallback 99), 5 rows.
- Tests: latest-vs-qualifying, cancelled, provisional(empty rows), non-numeric, incomplete podium, click target `Race`.

### Task 6 (A): Gallery
- Produces `WidgetGalleryItem`, `widgetGalleryItems()`, `PinOutcome` + `pinWidget(context, kind, defaultSelection)`; `WidgetPinnedReceiver`-free design: pin callback `PendingIntent` → `WidgetPinnedReceiver` (not exported) that seeds *only an unset* selection via `shouldSeedFavorite(existingSelection, favorite)`.
- Preview: `publishWidgetPreviews(context)` (API 35+, once per data change, `WidgetPreviewPrefs` throttle 1h, runs inside `WidgetRefreshWorker`, never in composition).
- Tests: kind→component names, 17 entries, pin support/unsupported/cancel mapping, seed-only-when-unset, preview eligibility (<35 false, throttle).

### Task 7 (F): Favorites
- Produces `Favorites(driver1, driver2, team)` in DataStore keys `fav_driver_1/2`, `fav_team`, `fav_onboarded`; `favoriteRow(favorites, drivers, teams)` resolves live standings, stale identities → null.
- Tests: first run, skip, done, persistence round-trip through `Preferences`, stale identity, team transfer, widget default only when unset.
- UI: Home "My Grid" card (between Championship and Last race), first-run sheet (when standings loaded and never onboarded), Settings "Favorites" section.

### Task 8: Verification and docs
- `./gradlew testDebugUnitTest assembleDebug assembleRelease` (release compile proves no debug dependency), write `docs/rea-feature-wave-evidence.md`, local commits per feature.
