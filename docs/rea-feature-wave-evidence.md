# REA feature wave — implementation evidence

Branch `feat/rea-feature-wave`, based on `origin/main` 9dbc568 (fetched 2026-11-12). Competitor evidence is read-only:
Box Box = `~/Documents/REA/` (`BOXBOX.md`, `boxbox-evidence/`), P1T = `~/Documents/REA 2/` (`P1T.md`, `p1t-evidence/`).
Evidence classes: **VS** `VERIFIED_STATIC`, **OR** `OBSERVED_RUNTIME`, **INF** `INFERRED`, **UNV** `UNVERIFIED`. Nothing here is runtime-verified on a device.
All paths below are under `app/src/main/java/com/sana/racedash/` unless stated.

## Repository freshness

| Item | Finding |
|---|---|
| Local `main` checkout | 60 commits behind `origin/main` (23239b9 vs 9dbc568) and carries uncommitted user work; left untouched. Work was done in a new worktree from `origin/main`. |
| RaceDash-BFF | Local clones exist under `~/Documents/RaceDash-BFF*`; the Android-only design needed no BFF change (see below). `firebase-adminsdk.json` was never opened. |
| Graphify | Repositories are indexed and queryable, but the API does not expose the indexed commit, so staleness could not be compared. All conclusions come from reading current source directly. |

## A — Widget gallery, pinning, generated previews (BB-124/125/126/127)

| | |
|---|---|
| Evidence | `BOXBOX.md` §7.4 (pin via `requestPinAppWidget` + success receiver, VS), §7.5 (generated previews API 35+, rate-limited, only `previewImage` fallback — no `previewLayout`, VS), `boxbox-evidence/static/widget_provider_table.md` |
| Entry points | Home → Explore → **Widgets**; Settings → **Home Screen Widgets**. Both open route `widget_gallery` (one destination). Back pops to the caller. |
| Files | `WidgetGalleryScreen.kt`, `widget/WidgetGallery.kt` (pure rules), `widget/WidgetPinning.kt` (+ `WidgetPinnedReceiver`), `widget/WidgetPreviews.kt`, `widget/WidgetRefresh.kt` (worker hook), `widget/WidgetConfigActivity.kt` (favourite preselect), `AndroidManifest.xml` (receiver, not exported), `MainActivity.kt`, `RaceDashHome.kt`, `SettingsScreen.kt` |
| Data | Cached `WidgetSnapshot` only; gallery cards use the provider's static preview drawable. |
| Tests | `widget/WidgetGalleryTest.kt` (gallery coverage, component names ↔ kinds, pin outcomes, cancel detection, favourite default, seed-only-when-unset, preview selection, API/rate-limit/rotation of previews); `WidgetCatalogTest` (17 kinds, manifest/XML consistency, legacy provider names unchanged) |
| Deviations | Glance 1.1.1 has no `providePreview`/`setWidgetPreviews` (checked in the AAR). Rather than upgrade Glance, previews compose the real widget with `GlanceRemoteViews` and call platform `AppWidgetManager.setWidgetPreview` (API 35+). At most 2 kinds per refresh run, oldest first, 12 h per kind, 1 h back-off on a rate limit — the exact platform limit and whether it is per-package is documented as "≈2 calls/hour"; scope per package is **not verified**. |
| Limitations | Not runtime-verified: pin dialog on real launchers, preview rendering on API 35+, cancel detection (inferred from instance counts because launchers send no cancel callback). The debug-only `WidgetPinActivity` remains as a QA shortcut and is unused by release. The `News` widget stays a placeholder ("Feed unavailable"), as before. |

## B — Starting grid (BB-024)

| | |
|---|---|
| Evidence | `BOXBOX.md` BB-024 (`/results/grid`, penalty + reason — Box Box specific, UNV for RaceDash). RaceDash source: BFF `fetch_starting_grid()` → OpenF1 `starting_grid` of the *qualifying* session; `RaceResult.grid` (0 = missing). |
| Entry | Race detail → **Results**, labelled **Starting grid** block directly above **Classification** (front rows shown; "Show full grid" expands). |
| Files | `StartingGrid.kt`, `StartingGridSection.kt`, `RaceDetailScreen.kt` |
| Tests | `StartingGridTest` (sort by slot, missing slot last and never "P0", duplicates flagged, DNS, identity-less rows dropped, movement only for classified finishers, empty) |
| Deviations | **No penalties or reasons** — the BFF contract has no such fields, so none are shown. Pit-lane starts are not distinguishable in the feed; they appear as "no grid slot published". Racing numbers appear only where telemetry rows carry them. Historical (catalog) race screens were not changed. |

## C — Race Story (P1T F-028)

| | |
|---|---|
| Evidence | `p1t-evidence/phase2-analytics-and-archive.md` "Race Story": `racingLaps` (pit laps + the lap after each + an extra story-level set; lap 1 skipped, VS), `pace` (arithmetic stint mean, VS), `rollingPace` (trailing window ≤ 5 observations, mean, VS). |
| Entry | Race detail → **Telemetry**, "RACE STORY" under Lap pace. |
| Files | `RaceStory.kt`, `RaceStorySection.kt`, `RaceCharts.kt` (shared chip helpers made internal, `median` shared), `RaceDetailScreen.kt` |
| Tests | `RaceStoryTest` (all exclusions, pit boundary, window spanning gaps, stint means, boundaries without pit rows, sorting, incomplete stints, 0.0 laps, identical laps, insufficient data) |
| Deviations | Provenance of P1T's "additional exclusion set" is unresolved upstream (UNV). RaceDash uses non-final stint boundary laps plus laps slower than 107 % of the field median (the same cutoff the existing lap-pace chart uses). The upstream "pit-related check inside the window" is unrecoverable; pit laps are never observations, so a window cannot contain one. Minimum sample (5 clean laps) and stint-change minimum (3) are RaceDash defaults. No events/overtakes are inferred. P1T's 1996 eligibility is not used; the gate is real lap-time availability. |

## D — Strategy & Tyres model (P1T F-029)

| | |
|---|---|
| Evidence | Same file, "Strategy and tyre pace": predicted time = car + compound + fuel × (race lap − centre) + wear[compound] × (tyre age − centre); residual filter cutoff `max(1.0, 2.5·fitScale)` (VS); HARD/MEDIUM/SOFT/UNKNOWN tokens. |
| Entry | Race detail → Timeline → **Strategy** → "TYRE PACE & WEAR MODEL" (existing card extended; raw trend kept and labelled "RAW PACE TREND (includes fuel burn-off)"; new "FUEL-ADJUSTED TYRE WEAR (ESTIMATE)"). |
| Files | `TyreFit.kt`, `RaceCharts.kt` (`TyreDegradationCard`), `RaceDetailScreen.kt` |
| Tests | `TyreFitTest` (recovers fuel/wear from noiseless synthetic data, compound offsets at centred age, outlier dropped and refit, collinear → null, too few samples/missing stints → null, compound normalisation, wet excluded) |
| Deviations | `fitScale` definition, single filter-then-refit pass, OLS by normal equations, minimum sample sizes (30 laps, 10 per compound, 5 per driver) and the standard-error formula are RaceDash choices (UNV upstream). Compound offsets are reported at the mean tyre age because inputs are centred. UI states "Low confidence" when |wear| < 2 × error. P1T's `compared/wet/oneSetEach/inseparable` outcomes and undercut presentation are not reproduced (conditions partial upstream). |

## E — Season Form (P1T F-030)

| | |
|---|---|
| Evidence | Same file, "Season Form": race + sprint rows feed points progression, no scoring engine (VS); qualifying gap = driver best usable time − round best usable time, null parses skipped, season value = mean of gaps (VS). |
| Entry | Drivers tab → **Season Form** (below Championship progression); Home → Explore → **Season Form** (route `season_form`, back returns Home). |
| Files | `SeasonForm.kt`, `SeasonFormSection.kt`, `DriversScreen.kt`, `MainActivity.kt`, `RaceDashHome.kt` |
| Tests | `SeasonFormTest` (time parsing incl. non-numeric, gaps over usable times, no times → no gaps, supplied/historic points, sprint present/missing, omitted rounds and unknown points, ties, average/trend, empty) |
| Coverage | **Active season only.** Points use published `officialPoints`. Qualifying gaps need `q1..q3` lap strings (BFF). Bundled 1950–2022 seasons have classification rows but **no qualifying times**; OpenF1 2023–2025 does publish per-session qualifying durations (`session_result.duration`, checked live) but the Races/historical progression is not wired to Season Form, so those seasons show nothing rather than guessed values. Existing official-snapshot progression is untouched. |
| Deviations | Main Qualifying only (no sprint qualifying); trend needs ≥ 4 samples; unknown points are excluded from totals and counted, never zero. |

## F — Personalization and My Grid (BB-001/002; P1T F-002/F-036/F-037)

| | |
|---|---|
| Evidence | `BOXBOX.md` BB-001/BB-002: Preferences picker 1st driver → 2nd driver → team, Skip/Done, favourite hero with Pos/Wins/PTS and a switch control (VS + partial OR). The login gate, cloud sync and Pro banner were deliberately not reproduced. |
| Entry | Home: **My Grid** between Championship and Last race (setup entry when empty); first-run sheet; Settings → **Favourites**. |
| Files | `Favorites.kt`, `FavoritesUi.kt`, `SettingsPreferences.kt` (additive DataStore keys), `DashboardViewModel.kt`, `RaceDashHome.kt`, `SettingsScreen.kt`, `widget/WidgetConfigActivity.kt` |
| Tests | `FavoritesTest` (first run, only-with-standings, Skip/Done never re-prompt, cold-start restore, existing settings untouched, normalisation, live resolution, stale identities, team transfer) |
| Deviations | Identity = driver code + constructor id, always resolved against current standings. The first-run sheet appears once standings are on screen; any answer (Finish, Skip, swipe) is remembered. Widgets: favourites pre-select the config list and seed only an *empty* pinned widget; a chosen or legacy selection is never overwritten. Spoiler-free mode: **none exists in this codebase**, so nothing to respect. |

## G — Last Race Podium / Top Results (P1T F-043/F-044)

| | |
|---|---|
| Evidence | `widgets-and-network.md`: podium = numeric positions 1–3 ascending; top results sorted by numeric position with 99 fallback (VS). Both are 4×2; P1T's Top Results XML interval is 0. |
| Entry | Gallery → Results group (also Android launcher picker); tap opens the race via `racedash://race/<id>`. |
| Files | `widget/LastRaceRows.kt`, `widget/WidgetData.kt` (`lastRace`, backward-compatible JSON), `widget/CollectionWidget.kt`, `widget/WidgetCatalog.kt`, `widget/WidgetReceivers.kt`, `AndroidManifest.xml`, `res/xml/last_race_*_widget_info.xml`, `res/drawable/widget_preview_last_race_*.xml`, `res/values/widget_strings.xml` |
| Tests | `widget/LastRaceWidgetTest` (latest vs older, fallback when results unpublished, quali-only never a race, cancelled/postponed/future excluded, winner-less = provisional, podium filtering/sorting, incomplete podium, top-N with unranked last, Last Session unchanged, snapshot round trip + legacy decode, click target) |
| Deviations | "Trustworthy" = Race session completed and a published classification naming a P1. If the newest race lacks that, the previous trustworthy race is shown (the widget names the race). A failed fetch never erases the last good result. Static preview images are illustrative vector drawables, not screenshots. Refresh uses the existing single WorkManager queue (no new worker). |

## Backend

No BFF or Firebase schema change. Every field used (`grid`, lap times, stints, pit stops, qualifying strings, published points) already existed in the payload and `FirebaseRepository` parsing.

## Verification run (this machine, 2026-11-12)

- `./gradlew testDebugUnitTest` — 378 tests, 0 failures, 0 skipped (baseline `origin/main` was green before any change). Seven new suites: `StartingGridTest`, `RaceStoryTest`, `TyreFitTest`, `SeasonFormTest`, `FavoritesTest`, `widget/LastRaceWidgetTest`, `widget/WidgetGalleryTest`; `WidgetCatalogTest` was updated for 17 kinds without weakening any assertion.
- `./gradlew assembleDebug`, `./gradlew assembleRelease` (R8 + release lint-vital), `compileDebugAndroidTestKotlin` — successful. Release compile proves no dependency on the debug source set.
- Not run: instrumented/UI tests, emulator or device checks, visual QA (out of scope by instruction).
- Side effect to be aware of: `assembleRelease` runs the project's own `uploadCrashlyticsMappingFileRelease` task.
