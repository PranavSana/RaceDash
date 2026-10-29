# Community (Race Ratings) implementation and deployment handoff

The original implementation passes were source only and deferred verification. The later final verification pass is recorded in [Community automated verification](community-verification.md), with visual/APK results in its task report. Earlier source-only statements below describe those original passes, not current test results. The separately authorized production Firebase setup is recorded in [Community production setup](community-production-setup.md); consult it for current backend, Auth and catalog state.

## Baseline and workspace

During the initial implementation, GitHub connector was attempted first for branches, main commits and recent PRs; all returned 404 for this repository. Authenticated local Git fetch succeeded. `gh` was unavailable. Fetched refs:

| Ref | SHA | Context |
| --- | --- | --- |
| `origin/main` | `8a767757a729c45b832ed812b40be3652d62787a` | RaceDash 2.0, themes, QA fixes, launcher icon |
| `origin/feat/racedash-2-redesign` | `8a767757a729c45b832ed812b40be3652d62787a` | Same as main |
| **Chosen: `origin/feat/racedash-visual-data-polish`** | **`0d7faee6ad08a8dc00d1212a7c7d9347b1fc1a32`** | Sole newer descendant of main; circuit/chart/constructor polish, final QA fixes, then Claude haptics |
| `origin/feature/ui-redesign` | `b68b13f3518a932f3f48e8aab867b51f739debe3` | Older divergent work, October 9 |
| `origin/worktree-ui-skill-pass` | `4665c22b3f2e419ff45382a5fa8245fcecca4d12` | Older divergent work, October 6 |

Feature branch: `feat/race-ratings-community`, isolated managed worktree. The original checkout's dirty files were not changed, stashed, reset or committed. No main merge or force push.

The navigation cleanup started from `76ecd39c7aed9e425c06ec729a44dc7f8ba1cc25`; GitHub connector access succeeded for that pass, and fetched local/remote feature refs matched before editing. Only source/Git inspection was performed; no tests were written or run, and no build, lint, emulator, screenshots, manual QA, Firebase deployment or catalog import was performed.

Tools: GitHub connector (initially unavailable; navigation follow-up access succeeded), local Git/shell, Context7 (Firebase Android Auth, Credential Manager, Firestore cursors and Python callables/transactions), official Android/Firebase documentation, Codex managed worktree tools. Superpowers: using-superpowers, using-git-worktrees, writing-plans, executing-plans. Android architecture, Compose, adaptive UI, accessibility, Firebase, Kotlin, navigation, Material 3 and design-token guidance applied using the existing app's patterns. Scratch plan/ledger live outside the repository; no planning artifacts are committed. The initial passes used no subagents. This legal/safety pass used isolated backend and documentation implementation tasks; no QA/review workflow was run.

## Implemented in repository

### Existing infrastructure and trust boundary

The separate RaceDash-BFF Python updater uses Firebase Admin SDK and writes `/season_2026/live_data` in Realtime Database. Android `FirebaseRepository` parses that payload; `DashboardViewModel` owns the existing dashboard state. Historical results are fetched on demand from OpenF1. The original baseline had no Functions service, Firestore rules or authenticated HTTP server; the feature branch now includes the Community service described below.

`functions/main.py` adds the smallest request-serving layer: Python Firebase callable functions and a scheduled catalog projection. The BFF checkout, updater and RTDB payload/parsing remain unchanged. Callables automatically receive Firebase-verified auth; ownership always comes from `req.auth.uid`. Android can read public community content but **cannot write Firestore directly**.

### Authentication and privacy

One App-scoped `AccountViewModel` observes Firebase Auth and the account's username document. It is reused by Settings and participation sheets; there is no second sign-in state.

- Google: Android Credential Manager + Google ID token + `GoogleAuthProvider` exchange. No deprecated GoogleSignIn client.
- Email: create account, sign in, sign out, and password-reset email through Firebase Auth.
- Missing OAuth configuration produces a friendly error and leaves email authentication available.
- Sign-out clears Firebase session and Credential Manager credential state.
- The displayed public identity is the username; active content also exposes its author UID for ownership/safety actions. Auth emails, real names and photos are never copied into public community documents. Passwords are transient input state and are not saved in Android saved state.
- Username: trim, ASCII letters/numbers/underscore, 1–12 characters, display casing preserved, lowercase normalized key. `RaceFan` collides with `racefan`.
- `claimCommunityUsername` reads both UID and normalized-name documents before atomically creating both. Concurrent claims conflict/retry in Firestore; the existing username cannot be changed.
- Anonymous browsing never opens authentication. Rate/reply/comment actions preserve the pending action through sign-in and username setup; dismissal returns to browsing.

The Android dependencies follow [Firebase's Credential Manager integration](https://firebase.google.com/docs/auth/android/google-signin). Callable authentication follows [Firebase's callable protocol](https://firebase.google.com/docs/functions/callable).

### Identity, completion and catalog

Stable community IDs are `YYYY-RR-gp`, e.g. `2026-01-gp`. `gp` identifies the main race; no Sprint/qualifying/practice rating is implemented. OpenF1 meeting keys are secondary lookup metadata, never the primary document identity.

The trusted scheduled `syncCommunityCatalog` runs every 30 minutes in `asia-southeast1`. It projects metadata from the existing BFF calendar and only reads each completed GP's classification, not the full telemetry tree. A current race is eligible only when:

1. Canonical calendar status is `COMPLETED`.
2. Exactly one canonical `Race` session is `COMPLETED`.
3. That round has published `raceResults`.

The Android contextual entry uses raw backend session status and published GP results, never `Session.statusAt()` or the device clock. Every current-season content creation/edit rechecks the RTDB race identity and completion. Calendar removals/revocations hide the projected page on the next sync. A changed round-to-meeting assignment stops sync with an operator-visible error instead of moving ratings to another race.

`communityRaces` is a ranking projection of the existing catalog, not another manually maintained current-season source. The follow-up below adds the generated 1950–2022 archive and explicit `kaggle_legacy`/`openf1` import provenance. No production catalog import or fabricated rating was performed. Normal historical routes now use canonical IDs; the older meeting-key route remains a compatibility entry.

### Firestore schema

| Path | Data / access |
| --- | --- |
| `communityUsers/{uid}` | Public `uid`, `username`, `normalizedUsername`, `createdAt`; no email |
| `communityUsernames/{normalized}` | Private reservation `{uid}`; no client read/write |
| `communityCatalog/{season}` | Public available-season/decade metadata |
| `communityRaces/{YYYY-RR-gp}` | Public completed GP metadata plus aggregate fields |
| `communityRaces/{id}/reviews/{reviewId}` | Opaque random ID; public active author UID; anonymous structural tombstone after deletion |
| `communityAccounts/{uid}` | Owner-private accepted terms/guidelines versions, server acceptance time, suspension/deletion state |
| `communityAccounts/{uid}/ratings/{raceId}` | Owner-private `{reviewId}` uniqueness index; callable-only writes |
| `communityAccounts/{uid}/blocks/{targetUid}` | Owner-private blocked users; callable-only writes |
| `communityReports`, `communityModerationArchive`, `communityModerationEvents`, `communityDeletionJobs` | Trusted service/operator only; all client access denied |
| `…/reviews/{reviewId}/comments/{commentId}` | Opaque comment IDs, active author UID and immutable parent ID; deletion clears identity/body and preserves structure |

Race metadata: `raceId`, `season`, `decade`, `round`, `sessionKind`, `raceName`, `circuitName`, `raceDate` (Firestore timestamp), `completed`, `catalogSource`, and BFF source calendar/meeting keys where applicable. Aggregates: `rated`, `ratingSumHalfSteps`, `ratingCount`, `averageRating`, `writtenReviewCount`, `commentCount`.

Review: `authorUid`, public `username`, integer `ratingHalfSteps`, `reviewText`, `hasReview`, `feedVisible`, `deleted`, `hidden`, `createdAt`, `updatedAt`, `commentCount`, `rootCommentCount`. Active values are integers 1–10; tombstones use 0 and are excluded from aggregates.

Comment: `authorUid`, public `username`, `parentId` (empty string denotes root), `text`, `createdAt`, `updatedAt`, `deleted`, `hidden`, `childCount`, trusted `upvoteCount`, `downvoteCount`, `voteScore`, `voteRevision`. Review/race ownership is encoded by the path. Cross-thread parents are rejected. Parent IDs are immutable, so clients cannot move comments or construct cycles by updating them.

### Ratings, reviews, aggregates and queries

`writeRaceCommunity` supports `saveRating`, `deleteRating`, `addComment`, `editComment`, `deleteComment`, `voteComment`. Ratings are 0.5–5.0 stars in half-star increments, stored as integer 1–10. Optional reviews and comments are limited to 500 UTF-16 code units in both client and server, including emoji accounting. Blank comments are rejected. UI counters show used/maximum characters.

Rating creation/edit/deletion and race aggregate deltas commit in **one transaction**. Integer half-step sums avoid floating-point accumulation; displayed average is `sum / (2 * count)`. Rating-only entries affect counts/average but do not generate empty discussion roots. Written-review count tracks only active, nonempty reviews. No N-per-race review download or client-controlled global aggregate exists.

Deleting a rating removes its aggregate contribution, author UID, username and text, while retaining its opaque structural node and others' comments. Removing review text while keeping a rating also preserves an existing discussion. Deleted comments become anonymous textless tombstones; descendants survive. Re-rating uses the private per-race index to reuse the same opaque review node. The UID-keyed review schema has been replaced before production; no legacy migration is supplied. `commentCount`, `rootCommentCount` and `childCount` count retained conversation nodes (including deleted nodes), so discussion/expansion counts remain structurally meaningful. Comment creation IDs are retained across request retries to avoid duplicate posts; repeated deletes are idempotent.

Hub: all time, season and decade from 1950 onward. Only actual completed catalog documents produce rows. Empty/partial historical periods have deliberate empty states. Highest rated is default; Lowest rated, Most rated, Most reviewed, Newest race and Oldest race are implemented. No minimum count threshold. Ties: requested sort field → rating count descending (unless primary) → race date descending (unless primary) → document ID ascending. Highest/lowest put unrated races after rated races.

Bounded retrieval:

- Rankings: 25 per server read with cursor pagination; no hub-wide listener.
- Reviews: 20 per server read, newest creation first with opaque document-ID tie-break; refresh and cursor pagination.
- Comments: each new discussion defaults to Best (upvoteCount descending, voteScore descending, createdAt ascending, ID ascending). Newest and Oldest order siblings by creation time descending/ascending with ID ascending. First 20 in each expanded branch are live; further pages are 20 per server read. Sort changes cancel old pages/cursors and restart expanded branches. Children load only when expanded; indentation caps at three levels. Traversal is iterative, so storage depth does not recurse through Composables. Nodes/branches can collapse; deeper replies retain hierarchy and a depth label.
- Open race summary and own rating use document listeners. Inline review-root/branch listeners run only for viewport-visible, expanded discussions; offscreen roots retain their loaded pages while listeners pause. Screen lifecycle stops detail/branch listeners in the background; collapsed descendants stop listening. Cache-backed snapshots are labelled as saved data; errors use app copy, never raw Firebase exception text.

`firestore.rules` allows public reads only for completed GP community trees and public username/catalog documents. Private account/index/block reads require ownership. All direct writes are denied; moderation/deletion collections and unknown collections are denied. `firestore.indexes.json` contains only implemented query shapes: 18 ranking indexes (6 sorts × all/season/decade), review feed, parent/Best-Newest-Oldest comment sorts, and completed meeting lookup. Text bodies are exempted from indexing. Collection-group authorUid indexes for reviews/comments and targetUid for blocks support bounded erasure.

### UI and existing-app integration

Bottom navigation has exactly five items: **Home / Races / Drivers / Teams / Community** (`HOME`, `RACES`, `DRIVERS`, `TEAMS`, `COMMUNITY`). Community renders the existing `RaceRatingsScreen` in the same `home` tab shell as the other primary destinations, without a root Back arrow or a separate `community_ratings` landing route. Its ViewModel belongs to that shared root back-stack entry. Tab switching and Android Back follow the existing primary-tab conventions; `DashboardViewModel` remains unchanged.

Normal race entry opens the unified `community_race/{communityId}` discussion page directly. It integrates the compact race/average summary, separate rating/written-review/total-comment aggregates, compact own editor controls, flat newest-first review roots and inline lazy replies. Comment sorting remains Best/Newest/Oldest among siblings; reviews have no votes and keep their existing newest-first ordering, explained beside the sort control. The persistent Join action opens the existing rating/review participation flow, never an orphan comment. The `community_discussion/{communityId}/{reviewId}` compatibility route shares the same thread controller, composer, safety menus, iterative renderer and comment row. Both retain Back navigation and highlight Community, including entry from a race’s contextual action. Race/catalog/history/session routes highlight Races, driver/comparison routes Drivers, and team routes Teams. Existing Home/Drivers/Teams/race widget routing is retained.

The shared top-right outlined **Settings** gear directly pushes the standalone `settings` route. Back returns to the exact previous screen, and the bottom bar preserves that screen’s primary section. Settings retains account/sign-in/username/sign-out, theme, data, notifications and haptics controls; its own header has Back and no redundant gear.

`RDTopBar` no longer renders a top-level RD badge, Home shortcut or empty leading slot. Nested Back arrows remain. The title uses the freed space; the clickable Calendar title and chevron still open the season picker. Back and Settings retain the compact themed surfaces, haptic pattern and 48dp interaction areas. The hamburger, intermediate menu sheet, `LocalRDHome`, `LocalRDProfile` and `LocalRDRatings` are removed; `LocalRDSettings` supplies the global action.

The primary tab, landing header/heading and nested race-community header use **Community**; internal `RaceRatings` names remain. Contextual copy such as **Community rating**, **Your rating** and **Highest rated** stays. Completed GP detail retains its subtle **Community rating** action. Existing historical pages expose it only when a completed catalog match exists.

Screens reuse RDTopBar, RDCard, RD typography, thin borders, theme colors, red accent, existing haptics and sheet geometry. Content is constrained for wider screens, inputs respect IME/navigation insets, and labels can wrap. RatingStars draws fractional stars with 48dp star touch targets (tap a selected star to select its half step) and a discrete Material slider with half-star increments and explicit `x out of 5` semantics. No Unicode-only interactive star selector.

No News code, placeholders or routes were added. This legal pass leaves launcher/theme/chart/circuit and constructor-branding artwork unchanged.

### Dependencies

Existing Firebase BoM **33.9.0 is unchanged**. Added BoM-managed `firebase-auth`, `firebase-firestore`, `firebase-functions`; Credential Manager and Play Services Auth **1.3.0**, Google ID **1.1.1**, coroutine Tasks adapter **1.7.3**. Python Functions requirements: `firebase-functions>=0.4.2,<1`, `firebase-admin>=6.6.0,<8`. No unrelated upgrades, release tooling or new Android architecture framework.

## Manual/deployment steps still required

These actions have **not** been performed. Production deployment still needs separate explicit authorization.

1. Firebase Console, project **racedash99**, Authentication → Sign-in method: enable **Google** (choose support email) and **Email/Password**. No phone/name/avatar onboarding is needed.
2. Project settings → Android app `com.sana.racedash`: register SHA-1/SHA-256 fingerprints for the actual signing certificates used by development and distribution. Fingerprints were not generated in this pass.
3. Download the refreshed `google-services.json` and replace `app/google-services.json`. The tracked file currently has **empty OAuth client arrays**. Confirm the web OAuth client exists and the Google Services plugin generates `default_web_client_id`; Android dynamically looks it up so the current source can retain a clean unavailable state without a fake client ID. Keep any OAuth client secrets/service-account keys outside Git.
4. Create/confirm the default **Cloud Firestore Standard/native database**, selecting the intended location (prefer near the existing Singapore RTDB and callable region). Do not enable permissive test-mode rules. Inspect any pre-existing Firestore resources before deploying these rules, which intentionally deny unrelated document paths.
5. Enable billing/Blaze and the required Functions Gen 2/Cloud Run, Cloud Build, Artifact Registry and Cloud Scheduler APIs if needed. Ensure the deployed runtime service account can read the existing RTDB and read/write community Firestore documents. Source uses Application Default Credentials; no service-account key is required in this repository.
6. After Claude's verification and explicit production authorization, deploy from this repository with Firebase CLI targeting project `racedash99`. The configuration defines Python 3.12 codebase **community**. Example authorized deployment command: `firebase deploy --project racedash99 --only firestore:rules,firestore:indexes,functions:community`. This is documentation, not a command executed by Codex. Wait for required indexes to finish building.
7. The codebase contains `claimCommunityUsername`, `writeRaceCommunity` and `syncCommunityCatalog`, all in `asia-southeast1`. Run the deployed catalog Scheduler job once for initial population, or wait for its first scheduled invocation. This is a production data write and was not done here. No BFF deployment is necessary.
8. Future historical imports must use a trusted Admin SDK path, preserve stable season/round identity, supply all metadata and zero initial aggregates, and add the corresponding `communityCatalog/{season}` record. Do not infer historical completion from Android's clock or make the Android client an importer. The follow-up below supplies trusted import/backfill tooling; no production import has been executed.

## Known implementation limits for the verifier

- No build/API compatibility/security/UI correctness claim is made. All verification belongs to Claude Sonnet.
- Until provider configuration, Firestore/index deployment, callable deployment and initial catalog sync are complete, community features will show unavailable/error/empty states; Google authentication specifically needs the refreshed OAuth configuration.
- New completed races can appear up to 30 minutes after canonical BFF eligibility (in addition to the BFF's own publishing cadence). The existing BFF may publish classifications only after its embargo; this implementation deliberately waits for those results.
- Current automatic sync follows the existing BFF's fixed 2026 season. Update `CURRENT_SEASON` with the BFF during season rollover; older catalog documents persist. Bundled historical data is populated by the follow-up below; the Firestore community projection still awaits authorized import.
- Round reassignment is deliberately rejected for operator reconciliation instead of migrating community ownership automatically.
- Paging is cursor-based, not a frozen ranking snapshot. Live ranking changes between page reads can change positions; deduplication prevents duplicate rows, and refresh restarts the result. Reviews and older comment pages refresh by explicit read; only first pages of expanded branches are live. Refresh/reopen a discussion for edits to older pages made by other accounts.
- Aggregates serialize through one race document per write; this is the intentional v1 scale, not a sharded high-volume counter system. Reviews and race ratings have no likes/votes. Per-comment up/down voting supersedes the original no-voting decision; no karma, public voter list, vote notifications, uploaded avatars or social graph is added.
- Username character set is ASCII letters/numbers/underscore. Immutable usernames and deleted-content tombstones intentionally have no UI migration/rename path.
- GitHub connector/PR acceptance metadata was inaccessible; baseline selection used the fetched ancestry, recency and Claude-authored commit history instead.

## Changed files

- `.gitignore`, `app/build.gradle.kts`, `gradle/libs.versions.toml`
- `MainActivity.kt`, `RaceDetailScreen.kt`, `HistoricalScreens.kt`, `SettingsScreen.kt`, `ui/components/RaceDash20.kt`
- `community/CommunityModels.kt`, `AccountViewModel.kt`, `AccountSheet.kt`, `CommunityComponents.kt`, `RatingStars.kt`, `RatingsViewModel.kt`, `RaceRatingsScreen.kt`, `RaceCommunityViewModel.kt`, `RaceCommunityScreen.kt`, `DiscussionViewModel.kt`, `ReviewDiscussionScreen.kt`
- `data/CommunityAuthRepository.kt`, `data/CommunityRepository.kt`
- `functions/main.py`, `functions/requirements.txt`, `firebase.json`, `firestore.rules`, `firestore.indexes.json`
- `docs/race-ratings.md` (this deployment and implementation handoff)

No test files, build output or scratch/plan files are part of this change. Feature commit SHA and push result are reported in the chat/Git history rather than embedded self-referentially in this document.

# Unified race archive follow-up

The implementation-only archive follow-up starts at `335f43c57a904dccd52843dddb4195b3918b94a7` on the same feature branch. GitHub connector was attempted again (404); authenticated local fetch confirmed local/origin feature SHAs match. Existing clean managed worktree was reused; unrelated dirty checkouts were preserved. No existing feature commit was rewritten.

## Race archive sources

| Seasons / authority | Canonical source |
| --- | --- |
| **1950–2022 inclusive** | Generated, bundled Kaggle-derived basic archive |
| **2023 onward** | Existing OpenF1 client/HTTP cache and richer session/result detail |
| **Current/live season (2026)** | Existing RaceDash BFF calendar/status/published-results overlay |

Kaggle's 2023 and 2024 rows are **intentionally excluded**. This eliminates overlap, rather than mixing individual modern results from two providers. The active BFF season is still fixed by the existing backend; it is now named `FirebaseRepository.ACTIVE_SEASON` in Android and `functions/catalog.py::CURRENT_SEASON` on the trusted backend. No live/current architecture or BFF payload schema was replaced.

`RaceCatalogRepository` is the owner of catalog source selection. Its small generated manifest defines the legacy cutoff and modern start. No Composable chooses a data source by comparing a year to 2022. The existing `HistoricalRepository` remains the single Android OpenF1 networking implementation.

`RaceIdentity(season, round).id` is the shared **`YYYY-RR-gp`** primary identity. `CatalogRace`, `CatalogCircuit`, `CatalogSeason`, `CatalogRaceDetail`, and `CatalogClassification` are shared normalized types. Community ranking DTOs now contain the same `CatalogRace` metadata rather than another primary identity model. Kaggle race/circuit/result IDs and OpenF1 meeting/session keys are secondary provenance only. Races and Community route to `catalog_race/{canonicalId}` for past races and retain the existing BFF `race_detail/{round}` screen for the active season. The old meeting-key historical route remains compatible, but is no longer the normal Races catalog's entry point.

Firestore remains a **community ranking projection**, not the primary database for the normal Races screen. Bundled history and OpenF1 browsing remain usable without importing any Firestore catalog documents. Community participation links require a completed imported canonical document.

## Source inspection and exact retained counts

The supplied ZIP contains all of:

`circuits.csv`, `constructor_results.csv`, `constructor_standings.csv`, `constructors.csv`, `driver_standings.csv`, `drivers.csv`, `lap_times.csv`, `pit_stops.csv`, `qualifying.csv`, `races.csv`, `results.csv`, `seasons.csv`, `sprint_results.csv`, `status.csv`.

Only **races, circuits, results, drivers, constructors, status, seasons** are read by the generator. All lap times, pit stops, qualifying, Sprint results and standings CSVs are deliberately unused. The 46-cell notebook was inspected as reference without executing it. Its useful classification joins informed the model; no Plotly, CSS, Ergast requests, red-flag heuristics, color maps, analytics or notebook code were ported.

| Retained 1950–2022 data | Exact count |
| --- | ---: |
| Races | 1,079 |
| Seasons | 73 |
| Referenced circuits | 76 |
| Classification rows | 25,840 |
| Races with classification | 1,079 |
| Referenced drivers | 855 |
| Referenced constructors | 210 |
| Referenced status values | 137 |
| Duplicate season/round pairs | 0 |
| Missing references / invalid core or optional rows | 0 |

| Excluded Kaggle season | Races | Result rows |
| --- | ---: | ---: |
| 2023 | 22 | 440 |
| 2024 | 24 | 479 |

Source CSV row counts: races 1,125; circuits 77; results 26,759; drivers 861; constructors 212; statuses 139; seasons 75. These numbers were independently inspected before implementation and reported again by the actual asset generator. Dataset inspection/generation is not an application test, build or QA pass.

## Generator, output and size

Generator: `tools/generate_historical_archive.py`, Python standard library only. External source command used to create the requested assets:

```sh
python3 tools/generate_historical_archive.py /path/to/archive.zip
```

Optional `--output /path/to/historical` changes the output directory. Default output is `app/src/main/assets/historical/`:

- `seasons.json`: schema version, available legacy years, 2022/2023 cutoff, source/input SHA-256 provenance, retained/excluded counts and classification-column schema.
- `1950.json` through `2022.json`: one compact UTF-8 JSON file per season, with race metadata and basic classifications.
- **74 files; 3,587,474 bytes total (about 3.42 MiB of uncompressed asset JSON).** APK-compressed size was not measured because no build was run.

The generator sorts output seasons/races/classifications deterministically, uses compact JSON with no timestamp/host path, preserves Unicode, converts `\N`/empty optional values to JSON null, validates all core race/circuit/driver/constructor/status relationships and refuses to write on core integrity errors. Optional malformed fields are reported and normalized to null. A combined digest of the seven CSV contents records exact input provenance without committing the source ZIP. The generator was run once to produce the requested source assets; repeated-run determinism was not tested.

Classification rows use a manifest-declared column order to avoid repeating 20 field names for every driver. Fields include source result ID; position, position order/text; driver ID/ref/code/name; constructor ID/ref/name; grid; exact decimal points text; laps; status ID/text; race time; fastest-lap number/time/speed. Missing driver codes are null, not invented initials. Historical shared drives and unusual championship events, including Indianapolis rounds, are retained. Optional grid zero is not presented as a fabricated start position.

Android reads only the small season index initially and parses **one selected season** on `Dispatchers.IO`. At most **three** parsed historical/modern seasons are held in the catalog's access-ordered cache. Current 2026 rendering never loads all 73 files or the 25,840 classifications. Empty modern responses are not pinned in the season cache. No Room/SQLite/new database or serialization framework was introduced.

## Races screen and detail

The existing Races content geometry remains: clickable Calendar title and chevron, four recent shortcuts, season progress/blocks, All/Upcoming/Results and existing compact cards. The shared header omits the RD tile and opens Settings directly from its gear; the five bottom tabs are Home / Races / Drivers / Teams / Community.

- The Calendar title gains a subtle downward chevron and a 48dp clickable area using the existing haptic pattern.
- `SeasonPicker` uses the existing RD sheet shape, typography, thin-border card/button treatment, theme surfaces and red accent. Available years come from the canonical repository and are grouped into decade sections with compact adaptive year rows (up to four columns, two at larger font sizes).
- The shortcuts remain the four most recent canonical years (currently 2026, 2025, 2024, 2023); they are not expanded into a scrolling history strip.
- Choosing 1998 changes the title to **1998 Calendar**, leaves all four recent shortcuts unselected, and marks 1998 in the picker. Choosing 2026 returns to the BFF calendar.
- Completed historical seasons show **N / N rounds**, completed blocks, actual first/last locations, and no active red marker. Upcoming is deliberately empty; All and Results show completed rounds.
- Cards retain round/date/name/circuit and available flag information. A recorded winner code can appear in the existing completed badge; missing historic codes remain **Done**, with no fabricated acronym.
- Country text is preserved. Known country aliases produce the same ISO flags as RaceDash/BFF; unknown country names fall back to a neutral flag.
- Circuit identity is joined by source circuit ID/ref. Four conservative exact reference/era matches reuse existing outlines: Baku (2016+), COTA (2012+), Lusail (2021+), Yas Marina's revised layout (2021+). Other legacy circuits use a quiet flag/layout-unavailable fallback. There is no white image panel or substitution of another circuit's outline. Further historical layout coverage is intentionally deferred.

Legacy detail shows name, season/round, source date, circuit/location/country, available podium entries (including shared positions) and full classification. Rows blend with existing RD surfaces and identity treatment, preserve decimal points, show real status/grid/lap/time/fastest-lap fields when present, and omit null/sentinel/unknown fields. Dates remain `LocalDate`, never reinterpreted through the user's timezone; no unknown start time is manufactured. These old identities are local to historical results and are not inserted into current Drivers/Teams standings.

2023+ detail still uses the richer `HistoricalRaceScreen` with its existing sessions/results. The canonical wrapper adds season/round/date/circuit context without reducing that experience to legacy fields. No new telemetry, qualifying analysis, standings progression or pit-stop analysis was added. Existing modern session browsing remains available.

Community includes a **Race details** link resolving through that same canonical route. Historical race detail exposes **Community rating** only after an existing completed Firestore projection with the exact canonical ID is found. A normal archived race never causes Android to create a community document.

## Modern OpenF1 catalog and trusted backfill

Android extends `HistoricalRepository.meetings`, reusing its existing HTTP implementation/cache. Both Android and the admin backfill:

1. Fetch meetings for the selected year and sessions filtered to `session_name=Race`.
2. Join by meeting key, exclude cancelled entries, require exactly one main GP session; ambiguous duplicate GP-session mappings are rejected.
3. Sort by source meeting start timestamp, then meeting key, and assign season rounds deterministically.
4. Use that race's GP session date for canonical race-date metadata, preserving meeting/session keys as provenance.

The admin path additionally requires the GP session to have ended according to the trusted server/tool UTC clock and to have published `session_result` rows with a winner and matching meeting/session identifiers. It keeps the assigned round even if missing published results cause that individual race's community import to be skipped. OpenF1 endpoint usage follows [the official OpenF1 API documentation](https://openf1.org/docs).

`tools/import_community_catalog.py` supplies two trusted admin modes. **Neither was executed in this implementation pass, including preview mode.** Examples below are future operator steps:

```sh
# Local metadata preview; no Firebase connection/writes without --apply.
python3 tools/import_community_catalog.py legacy --project racedash99
python3 tools/import_community_catalog.py openf1 --from-season 2023 --through-season 2025 --project racedash99

# Only after Claude QA and separate production authorization:
python3 tools/import_community_catalog.py legacy --project racedash99 --apply
python3 tools/import_community_catalog.py openf1 --from-season 2023 --through-season 2025 --project racedash99 --apply
```

Optional legacy `--from-season`, `--through-season`, and `--assets` allow a bounded trusted import. `--project` is required; ADC and `functions/requirements.txt` supply Admin SDK dependencies only for actual writes. OpenF1 mode reads OpenF1 over HTTPS with bounded retries/backoff and does not read Kaggle 2023/2024 data. The active 2026 season is rejected by this OpenF1 backfill; existing `syncCommunityCatalog` remains its sole current/live path. Update the shared active-season constants with the existing BFF at season rollover.

## Community provenance, eligibility and idempotency

`functions/catalog.py` centralizes trusted source validation, canonical IDs, empty aggregate defaults and metadata-only transactional upserts. `functions/main.py` reuses it for current BFF sync and callable eligibility. Approved sources are:

- `kaggle_legacy`: 1950–2022, `completed=true`, `sessionKind=gp`, canonical ID, source race ID, nonempty classification count, normalized-archive schema version and 64-character source digest provenance.
- `openf1`: 2023 through the **previous** season only, matching source meeting/session IDs, nonempty published classification count, ended GP session and OpenF1 schema provenance.
- `bff`: current authoritative overlay with secondary calendar/meeting mapping; every write still rechecks actual RTDB status, Race session completion and published GP results.

The former generic `historical` source marker is no longer an approved eligibility shortcut. No production documents were created by the first implementation pass; any independently created generic historical records would need explicit metadata migration to approved provenance before participation.

The importer consumes **the exact same generated season assets** as Android for legacy metadata. There is one legacy normalizer, not two converters. Importing creates zero rating/count/sum/review/comment aggregates **only if the race document does not exist**. Existing documents receive whitelisted metadata merges only; aggregate fields are forbidden in importer metadata. Transactions read the existing race before writing, preserving concurrent user writes. Reviews/comments are never read or rewritten by the importer. A changed source race/meeting identity for an existing canonical ID is rejected for operator reconciliation. The transaction approach follows [Firebase's documented transaction semantics](https://firebase.google.com/docs/firestore/manage-data/transactions).

All-time/season/decade ranking queries remain server-side 25-row cursor pages. Highest/lowest still sort `rated` first, so unrated archive races are displayed as **Not rated yet**, not zero-star candidates for lowest-rated. No download-all-and-sort Android path was added.

**Firestore rules and composite indexes are unchanged by this follow-up.** Direct metadata/aggregate/catalog writes remain denied. New canonical detail lookups are single-document reads, and existing ranking query shapes are unchanged.

## Production steps still required

1. Complete the original Auth/OAuth/Firestore/Functions configuration steps above after Claude's QA. None were performed here.
2. Deploy the updated community Functions codebase (`functions/main.py` plus `functions/catalog.py`) only after explicit authorization. No new rules/index deployment is needed specifically for this follow-up; the original feature's undeployed rules/indexes are still prerequisites.
3. With authorized ADC credentials, run the legacy and past OpenF1 imports shown above. They populate community metadata only, not fictional ratings or Android's primary catalog.
4. Run/wait for the existing scheduled BFF sync for the active 2026 projection. Do not use the historical OpenF1 importer to bypass its completion checks.
5. Wait for any original feature indexes to finish building before community rankings are used. No backend/BFF production change, Firebase import or deploy occurred in this pass.

## Follow-up known limits and scope

- **No tests were written or run; no compilation/build, lint, emulator, screenshots, manual/visual QA, Firebase Emulator, production deployment or production import was performed.** Kotlin/API compatibility, UI layout, live OpenF1 behavior and Firebase security/idempotency still require Claude Sonnet verification.
- Archive generation/data-integrity inspection was performed because these artifacts and counts are explicitly part of implementation. It is not a passing application verification claim.
- The 3.42 MiB figure is generated JSON bytes, not measured APK growth. The richer OpenF1 experience still requires network; the legacy archive is bundled and loads offline.
- OpenF1 canonical ordering depends on its past meeting/session catalog. If upstream identities/order change, existing community mappings are not silently migrated; the importer refuses conflicting source identities. Missing or unpublished GP classifications can leave gaps in the community projection until a later backfill.
- Legacy track layout coverage is deliberately conservative; most historical circuits use the neutral fallback. Historical qualifying, Sprint import, lap/pit analytics, telemetry and championship progression are outside this pass.
- Existing account/username UX, community comment design, News, haptic implementation, charts, constructor logos, launcher and theme architecture were not changed.
- No raw `archive.zip`, notebook, irrelevant CSV, planning scratch file, credentials or test output is included in Git.

Follow-up files: `tools/generate_historical_archive.py`, `tools/import_community_catalog.py`, all 74 `app/src/main/assets/historical/` assets; `data/RaceCatalogModels.kt`, `data/RaceCatalogRepository.kt`, `RaceCatalogViewModel.kt`, `HistoricalCatalogScreen.kt`, `ui/components/SeasonPicker.kt`; shared integration changes in `DashboardViewModel.kt`, `MainActivity.kt`, `SettingsScreen.kt` (archive availability copy only), `RacesScreen.kt`, `HistoricalScreens.kt`, `data/HistoricalRepository.kt`, `data/FirebaseRepository.kt`, `data/CommunityRepository.kt`, `community/CommunityModels.kt`, `community/RatingsViewModel.kt`, `community/RaceRatingsScreen.kt`, `community/RaceCommunityScreen.kt`, `ui/components/RaceDash20.kt`; `functions/catalog.py`, `functions/main.py`; this guide. Existing Firebase BoM/Android dependencies are unchanged by the follow-up.

## Result visibility

Standings, results, names and photos render normally. The discontinued outcome-redaction setting, runtime state, setters and UI branches are removed. Its obsolete persisted DataStore entry is permanently ignored; no migration reads or rewrites it. No replacement toggle is provided.

## Legal, privacy and Community safety

The legal/privacy pass starts at `46296cec7c85fb63f5defaee561e2ed9deb0f0e9`. All testing, compilation/builds, lint, emulator/screenshots, manual QA and production actions remain deferred. Source generation of ordinary HTML and licence notices is preparation only, not an app/site verification pass.

Settings section order is Account, Theme, Data (Session times), Feedback, Notifications, Privacy & Legal, About. Privacy & Legal has Privacy Policy, Terms of Use, Community Guidelines, Legal & third-party notices, Open-source licences, Account & data. Native selectable document routes use one themed `LegalDocumentScreen`, Back, constrained paragraph width, and no redundant gear. Account controls prominently include Delete account with an explicit destructive confirmation and recent-sign-in error handling. Account & data also lists blocked users with Unblock.

Canonical sources are `app/src/main/assets/legal/`; `config.json` owns the five unresolved operator/contact/jurisdiction/public-URL values, effective date and version strings. The supplied legal draft is retained substantively. Corrections disclose active public UIDs, private safety/consent processing, actual Firebase/Crashlytics use, OpenF1/Jolpica/media requests, local caching and Android backups, no declared Analytics/ad SDK, and asynchronous deletion. Production source URLs are HTTPS and manifest cleartext traffic is disabled. See [privacy audit](privacy-audit.md), [rights inventory](ip-compliance.md) and [public hosting/release checklist](legal-hosting.md).

### Acceptance and reports/blocking

`acceptCommunityTerms` verifies current `termsVersion` and `guidelinesVersion` (`2026-10-26.1`) and writes a private server `acceptedAt`. Android presents both documents and an acceptance control before submitting/editing ratings, reviews, comments or replies. The pending action survives sign-in/username setup and the acceptance gate. `writeRaceCommunity` independently enforces current versions and suspension/deletion locks. New versions require reacceptance for future posting. Browsing is public; reporting/blocking and deleting own content do not require renewed posting consent.

The shared Community action menu reports review/comment/user targets privately through `communitySafety`. Ten enumerated reasons and optional details capped at 500 UTF-16 units are validated on the server; ownership is resolved from actual target content. Reporter identity is never public. Block/unblock uses owner-private per-account records. Android replaces blocked content with neutral placeholders, keeps thread structure, and avoids replying to blocked targets. Signed-in content waits for private safety settings rather than flashing blocked bodies. Trusted writes check block relationships in both directions against the review/direct-parent authors without disclosing which side blocked.

### Trusted moderation and operations

`tools/moderate_community.py` uses Admin SDK credentials, explicit `--project`, and read-only/dry-preview defaults. Mutations require `--apply --operator NAME --reason TEXT`, placed before the subcommand. No production operations were run. Commands list/inspect reports, hide/restore/remove review/comment content, suspend/unsuspend posting, inspect/retry deletion, and queue verified external deletion requests. Private archives keep hidden original fields for reversible moderation; public bodies/names/rating fields are blanked. Hide/restore adjusts race aggregates transactionally; permanent/own deletion clears archives so restoration cannot resurrect deleted account content. Moderator reason/operator/server time is recorded privately.

Example commands for a later authorized operator:

```sh
python3 tools/moderate_community.py --project PROJECT_ID reports --limit 25
python3 tools/moderate_community.py --project PROJECT_ID inspect-report REPORT_ID
python3 tools/moderate_community.py --project PROJECT_ID hide-review RACE_ID REVIEW_ID
python3 tools/moderate_community.py --project PROJECT_ID --apply --operator OPERATOR --reason REASON hide-comment RACE_ID REVIEW_ID COMMENT_ID
python3 tools/moderate_community.py --project PROJECT_ID --apply --operator OPERATOR --reason REASON restore-review RACE_ID REVIEW_ID
python3 tools/moderate_community.py --project PROJECT_ID --apply --operator OPERATOR --reason REASON suspend UID
python3 tools/moderate_community.py --project PROJECT_ID deletion-status UID
python3 tools/moderate_community.py --project PROJECT_ID --apply --operator OPERATOR --reason REASON deletion-retry UID
python3 tools/moderate_community.py --project PROJECT_ID --apply --operator OPERATOR --reason REASON delete-verified-account UID --verified-request CASE_ID
```

The operator must assign primary/backup moderation ownership, check reports regularly, respond to safety/IP requests, record resolutions, manage suspension/restoration, and monitor failures/backlogs. Source controls alone do not establish ongoing moderation or Play compliance. Keep Admin credentials out of the app and restrict IAM to authorized operators/services.

### Account deletion

`deleteRaceDashAccount({confirm:true})` requires an Auth `auth_time` within five minutes, transactionally locks account writes, queues `communityDeletionJobs/{uid}`, and returns `{pending:true}`. Android signs out and acknowledges queued cleanup, not complete erasure. The five-minute scheduled worker processes at most ten due users and one 25-record page/phase per user, with leases and failure retry. Even small requests can take an hour or longer; large accounts, backlogs or service failures take longer. Assign operational monitoring and handle valid external requests promptly under applicable law.

Phases: authored reviews (subtract active rating/review aggregate contribution transactionally), authored comments, reports by/about UID, moderation archives/audit metadata, incoming/own blocks, private rating index, username/profile/reservation/consent, then Firebase Auth last. The private lock/job retains the UID until Auth deletion succeeds; partial failures preserve progress and retry. Final cleanup removes the private ledger. Account deletion clears original text, username and auth identifiers from retained public nodes. Opaque review/comment IDs preserve other users' replies; structural thread counts remain meaningful. The implementation does not claim an unimplemented separate retention exemption. Provider diagnostics/backups, Android backups/local preferences and independent copies are addressed separately in policy.

### Deployment handoff

Deploy matching Functions (new consent/safety/deletion callables and deletion scheduler), rules and indexes only after Claude QA and explicit authorization; wait for collection-group indexes before enabling erasure. Configure Auth providers/OAuth signing identity, runtime Firestore/RTDB/Auth permissions, scheduler/billing, moderator access, mailbox and deletion monitoring. Public legal HTML source and Firebase Hosting config are prepared but unpublished; the release generator rejects unresolved placeholders. Publish the real privacy/deletion URLs and configure Play Console Data safety/deletion/UGC/content-rating/target-audience fields later. Resolve every IP/licensing blocker and reconcile packaged transitive software notices before distribution. The [release checklist](legal-hosting.md) is the authoritative handoff.

## Comment voting and discussion layout (29 October 2026)

See [comment voting schema and security](comment-voting.md). Public comments expose upvoteCount, downvoteCount, voteScore and voteRevision. Only the trusted writeRaceCommunity voteComment action may change these, based on the verified authenticated UID. Individual vote records are owner-private; comment rows use a locally generated monogram from the existing public username, never a profile photo.

The discussion uses flat rows, capped thread rails, compact metadata/actions, direct Reply, overflow ownership/safety actions and collapse/expand. Anonymous votes preserve an intent through the existing ParticipationGate. Selection/counts are optimistic with one in-flight mutation per comment, authoritative reconciliation and rollback. A new private server read follows each confirmed write; public vote revisions keep later users' counts live without changing the edited timestamp. Only visible comment vote records are observed.

Best means raw upvotes first, not net-score ranking or an opaque Reddit algorithm. Sorting is scoped to siblings and does not detach replies from parents. Both chronological alternatives retain deterministic ID ties and cursor pagination.

## Selected-season championship follow-up

The Races page now places outcome/standings before calendar/progress. See [season championships](season-championships.md) for the additive historical schema, final-race standings snapshots, strict 1950–2022 archive / 2023+ OpenF1 boundary, pre-1958 constructor handling and focused feature checks. The notebook remains reference-only; no Firebase projection/backend change is involved.
