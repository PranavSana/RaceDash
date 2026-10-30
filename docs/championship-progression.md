# Championship Progression

Races keeps its existing hierarchy: championship outcome → standings → compact progression → calendar. Drivers and Constructors have independent progression selection; this does not change the standings tab, filters, historical profile navigation or other screens.

## Point definition and bundled schema

A point is the official championship points and position recorded after a particular completed Grand Prix. Points are decimal strings in generated JSON and Kotlin models; Float conversion is confined to drawing coordinates. Positions are never inferred from point totals. Missing competitor rows remain missing, with gaps between plotted segments, rather than zero or carried-forward synthetic values.

For 1950–2022 the existing generator reads `driver_standings.csv` and `constructor_standings.csv` keyed by raceId. It never sums classification/race-result points to create progression. Archive rows after 2022 remain excluded. Each existing season asset gains:

```text
progression: {
  schemaVersion: 1, constructorsContested: boolean,
  drivers: [{id, name, code?}], constructors: [{id, name}],
  rounds: [{round, sourceRaceId,
            drivers: [[canonicalId, officialPosition, "decimalPoints"]],
            constructors: [[canonicalId, officialPosition, "decimalPoints"]]}]
}
```

The identity catalog is the union of that season's official snapshots, ordered by final official classification then other canonical IDs. Intermediate ties retain their recorded positions. Every retained round must have a valid snapshot, identity references and P1 classification; tied intermediate leaders are permitted. From 1950–1957 constructor catalogs/rows are empty by design and the UI says **Not contested · introduced in 1958**. Drivers work normally.

Regeneration produces 73 seasons / 1,079 rounds / 33,882 driver rows / 12,931 constructor rows. The 76 historical JSON files grow from 4,983,066 to 6,126,302 bytes: **+1,143,236 bytes uncompressed (22.94%)**. Manifest and both career indexes remain byte-identical; removing the additive `progression` object makes every yearly object equal to the previous version. Regeneration is deterministic.

The dropped-score regression uses 1988: Senna's official final points are **90**, versus **94** from race-result sums; Prost's are **87**, versus **105** from sums. Kotlin also checks the bundled 1984 Prost final **71.5** through parsing and chart-coordinate conversion. Representative intermediate and final fixtures cover 1950, 1958, 1993, 2013 and 2022; 1993 finals are Prost 99 / Williams 168, 2013 Vettel 397 / Red Bull 596, and 2022 Verstappen 454 / Red Bull 759.

## OpenF1 and current-season data

Completed 2023+ seasons reuse `HistoricalRepository` and its shared RAM → disk → network client. The supplied OpenF1 documentation defines championship endpoints for Race sessions and `points_current` / `position_current` as during/after-race values. Only catalog-completed Race sessions enter progression; the device clock is not consulted. A Driver load uses at most three batch requests: year Race sessions, championship_drivers filtered by repeated completed session_key values, and the same batched driver-profile path already used by standings. Constructors use two: sessions and championship_teams. Cached paths suppress duplicate network requests. Identity joins use session/number only temporarily, then canonical profile names/aliases; former entrants use prior known profiles, never future profiles. Constructors remain official identities without factory-lineage merging.

Completed-year responses persist through the existing bounded private disk cache after successful normalization. Failed/malformed refreshes do not replace validated copies. Active-season constructor reads are narrowly scoped OpenF1 reads, use trusted completion flags, refresh active session metadata, and bypass durable disk reads/writes. They do not replace the BFF calendar or current standings. An unavailable endpoint produces an inline progression error while standings/calendar remain usable.

Current Driver progression uses existing BFF `RoundResults.championshipSwing.drivers[].pointsCurrent` directly. Inspection of the existing BFF `fetch_championship_swing` confirms it copies OpenF1 `points_current` after the race embargo; `pointsGained` is a delta and is never added again. Current BFF driver standings supply the default official competitor order. The BFF swing does **not** supply historical per-round positions: those stay null and display **Position unavailable** with an explanatory caption. No points-based ranking is invented. If current ordering is absent, the section reports that limitation instead of claiming an arbitrary top five.

The Android swing parser adds only a local `hasSnapshot` presence/finite-value flag, distinguishing an absent value from a genuine zero. That flag is never written to Firebase. No Firebase backend, schema, rules/indexes, production data or deployment changes are involved. Community and Facts remain unchanged.

## Interaction, loading and limits

Default selection is the leading five in final/current official order. Up to five can be chosen in place. ID-based readable colors plus resolved marker/dash styles, names and a textual round classification distinguish competitors without color alone. Style collisions within the visible set are resolved consistently in the plot and legends. Tap/drag anywhere across the plot selects the nearest round; previous/next controls and accessibility actions provide a non-gesture alternative. Exact point text and recorded positions appear below the crosshair. Selection and round survive category changes, scrolling and profile Back navigation.

Progression loads only for the selected season/category while Races is observed. Bundled parsing is off the main thread and shares the existing three-season catalog cache; there is no all-season prefetch, background job or parallel HTTP client. Each section has independent loading/error/retry. Unfetched modern history requires connectivity, and OpenF1 beta completeness/availability remains an external limit. No whole-app audit or Astra certification is included.

## Targeted verification — 30 October 2026

- Python tools suite: 62 tests and 196 subtests passed. Two full generations matched all 76 files byte-for-byte; all prior season fields, career indexes and manifest are preserved.
- JVM suite: 187 tests passed, including 17 OpenF1 normalization/cache cases, real bundled final/intermediate/fractional/dropped-score fixtures, BFF snapshot semantics, stale-season/error/refresh states and style-collision regressions.
- Compose: 59 focused cases passed (26 Light including season hierarchy and profile navigation/back-state; 11 each AMOLED, Grey and System). Coverage includes 411/320dp, 1.0/1.5 font, exact points/readability, selected-round tap/drag, missing ranks/rows, bounded competitor selection, restored state, inline errors/retry and pre-1958 constructors. Real 1993 and focused responsive screenshots were visually inspected with UI/UX Pro Max guidance.
- Debug, release/R8 and `lintDebug` passed. Lint has zero errors and 74 existing warnings, none in changed feature files. Every release build excluded `uploadCrashlyticsMappingFileRelease`; no upload task ran.
- Independent review found full-style hash collisions for some historical competitors; deterministic visible-set resolution fixed them. Focused re-review found no remaining actionable issue. Initial layout-test failures were traced to fixture minimum-width propagation/pixel rounding and an ambiguous tab selector; corrected fixtures verify the actual requested width and independent controls.

Live production BFF/Firestore checks and whole-app security/performance/shipping certification were deliberately excluded. Modern endpoint completeness and first-fetch connectivity remain limitations, not fabricated data.
