# Race Ratings implementation and deployment handoff

Implementation source only. **All testing, builds, lint, emulator checks, visual QA, Firebase QA and regression verification are intentionally deferred to Claude Sonnet.** No production resources were deployed. Do not interpret static source inspection as a passing build or a security verification.

## Baseline and workspace

GitHub connector was attempted first for branches, main commits and recent PRs; all returned 404 for this repository. Authenticated local Git fetch succeeded. `gh` was unavailable. Fetched refs:

| Ref | SHA | Context |
| --- | --- | --- |
| `origin/main` | `8a767757a729c45b832ed812b40be3652d62787a` | RaceDash 2.0, themes, QA fixes, launcher icon |
| `origin/feat/racedash-2-redesign` | `8a767757a729c45b832ed812b40be3652d62787a` | Same as main |
| **Chosen: `origin/feat/racedash-visual-data-polish`** | **`0d7faee6ad08a8dc00d1212a7c7d9347b1fc1a32`** | Sole newer descendant of main; circuit/chart/constructor polish, final QA fixes, then Claude haptics |
| `origin/feature/ui-redesign` | `b68b13f3518a932f3f48e8aab867b51f739debe3` | Older divergent work, October 9 |
| `origin/worktree-ui-skill-pass` | `4665c22b3f2e419ff45382a5fa8245fcecca4d12` | Older divergent work, October 6 |

Feature branch: `feat/race-ratings-community`, isolated managed worktree. The original checkout's dirty files were not changed, stashed, reset or committed. No main merge or force push.

Tools: GitHub connector (access unavailable), local Git/shell, Context7 (Firebase Android Auth, Credential Manager, Firestore cursors and Python callables/transactions), official Android/Firebase documentation, Codex managed worktree tools. Superpowers: using-superpowers, using-git-worktrees, writing-plans, executing-plans. Android architecture, Compose, adaptive UI, accessibility, Firebase, Kotlin, navigation, Material 3 and design-token guidance applied using the existing app's patterns. Scratch plan/ledger live outside the repository; no planning artifacts are committed. No subagents or review workflow were invoked.

## Implemented in repository

### Existing infrastructure and trust boundary

The separate RaceDash-BFF Python updater uses Firebase Admin SDK and writes `/season_2026/live_data` in Realtime Database. Android `FirebaseRepository` parses that payload; `DashboardViewModel` owns the existing dashboard state. Historical results are fetched on demand from OpenF1. No existing Functions service, Firestore rules or authenticated HTTP server was found.

`functions/main.py` adds the smallest request-serving layer: Python Firebase callable functions and a scheduled catalog projection. The BFF checkout, updater and RTDB payload/parsing remain unchanged. Callables automatically receive Firebase-verified auth; ownership always comes from `req.auth.uid`. Android can read public community content but **cannot write Firestore directly**.

### Authentication and privacy

One App-scoped `AccountViewModel` observes Firebase Auth and the account's username document. It is reused by Profile and participation sheets; there is no second sign-in state.

- Google: Android Credential Manager + Google ID token + `GoogleAuthProvider` exchange. No deprecated GoogleSignIn client.
- Email: create account, sign in, sign out, and password-reset email through Firebase Auth.
- Missing OAuth configuration produces a friendly error and leaves email authentication available.
- Sign-out clears Firebase session and Credential Manager credential state.
- Username is the only public identity; auth emails, real names and photos are never copied into community documents. Passwords are transient input state and are not saved in Android saved state.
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

The Android contextual entry uses raw backend session status and published GP results, never `Session.statusAt()` or the device clock. Every current-season write rechecks the RTDB race identity and completion. Calendar removals/revocations hide the projected page on the next sync. A changed round-to-meeting assignment stops sync with an operator-visible error instead of moving ratings to another race.

`communityRaces` is a ranking projection of the existing catalog, not another manually maintained current-season source. Historical catalog documents can use the same schema from 1950 onward, with `catalogSource: historical`, `completed: true`, `sessionKind: gp` and a trusted provenance. No historical races or ratings were fabricated/imported. Existing historical detail screens only show a link if a completed trusted catalog entry matches their secondary meeting key.

### Firestore schema

| Path | Data / access |
| --- | --- |
| `communityUsers/{uid}` | Public `uid`, `username`, `normalizedUsername`, `createdAt`; no email |
| `communityUsernames/{normalized}` | Private reservation `{uid}`; no client read/write |
| `communityCatalog/{season}` | Public available-season/decade metadata |
| `communityRaces/{YYYY-RR-gp}` | Public completed GP metadata plus aggregate fields |
| `communityRaces/{id}/reviews/{uid}` | One active rating/review per account per GP; UID-keyed tombstone retained |
| `…/reviews/{uid}/comments/{commentId}` | Flat comments with immutable author UID and parent ID inside that review |

Race metadata: `raceId`, `season`, `decade`, `round`, `sessionKind`, `raceName`, `circuitName`, `raceDate` (Firestore timestamp), `completed`, `catalogSource`, and BFF source calendar/meeting keys where applicable. Aggregates: `rated`, `ratingSumHalfSteps`, `ratingCount`, `averageRating`, `writtenReviewCount`, `commentCount`.

Review: `uid`, public `username`, integer `ratingHalfSteps`, `reviewText`, `hasReview`, `feedVisible`, `deleted`, `createdAt`, `updatedAt`, `commentCount`, `rootCommentCount`. Active values are integers 1–10; tombstones use 0 and are excluded from aggregates.

Comment: `authorUid`, public `username`, `parentId` (empty string denotes root), `text`, `createdAt`, `updatedAt`, `deleted`, `childCount`. Review/race ownership is encoded by the path. Cross-thread parents are rejected. Parent IDs are immutable, so clients cannot move comments or construct cycles by updating them.

### Ratings, reviews, aggregates and queries

`writeRaceCommunity` supports `saveRating`, `deleteRating`, `addComment`, `editComment`, `deleteComment`. Ratings are 0.5–5.0 stars in half-star increments, stored as integer 1–10. Optional reviews and comments are limited to 500 UTF-16 code units in both client and server, including emoji accounting. Blank comments are rejected. UI counters show used/maximum characters.

Rating creation/edit/deletion and race aggregate deltas commit in **one transaction**. Integer half-step sums avoid floating-point accumulation; displayed average is `sum / (2 * count)`. Rating-only entries affect counts/average but do not generate blank review cards. Written-review count tracks only active, nonempty reviews. No N-per-race review download or client-controlled global aggregate exists.

Deleting a rating removes its aggregate contribution and text, but keeps the UID node and others' comments. Removing review text while keeping a rating also preserves an existing discussion. Deleted comments become textless tombstones; descendants survive. Re-rating uses the same race/UID node. `commentCount`, `rootCommentCount` and `childCount` count retained conversation nodes (including deleted nodes), so discussion/expansion counts remain structurally meaningful. Comment creation IDs are retained across request retries to avoid duplicate posts; repeated deletes are idempotent.

Hub: all time, season and decade from 1950 onward. Only actual completed catalog documents produce rows. Empty/partial historical periods have deliberate empty states. Highest rated is default; Lowest rated, Most rated, Most reviewed, Newest race and Oldest race are implemented. No minimum count threshold. Ties: requested sort field → rating count descending (unless primary) → race date descending (unless primary) → document ID ascending. Highest/lowest put unrated races after rated races.

Bounded retrieval:

- Rankings: 25 per server read with cursor pagination; no hub-wide listener.
- Reviews: 20 per server read, newest creation first with UID tie-break; refresh and cursor pagination.
- Comments: oldest first within each parent, then ID ascending; first 20 in each expanded branch are live, further pages are 20 per server read. Children load only when expanded; indentation caps at three levels. Traversal is iterative, so storage depth does not recurse through Composables. Nodes/branches can collapse; deeper replies retain hierarchy and a depth label.
- Open race summary, own rating and open discussion review use document listeners. Screen lifecycle stops detail/branch listeners in the background; collapsed descendants stop listening. Cache-backed snapshots are labelled as saved data; errors use app copy, never raw Firebase exception text.

`firestore.rules` allows public reads only for completed GP community trees and public username/catalog documents. All direct writes are denied; unknown collections are denied. `firestore.indexes.json` contains only implemented query shapes: 18 ranking indexes (6 sorts × all/season/decade), review feed, parent/timestamp comments, and completed meeting lookup. Text bodies are exempted from indexing.

### UI and existing-app integration

New routes in the existing NavHost: `community_ratings`, `community_race/{communityId}`, `community_discussion/{communityId}/{reviewUid}`. Main navigation and `DashboardViewModel` remain intact; no sixth bottom item.

The existing top-right RaceDash menu gains **Race ratings** with a restrained star icon. Completed GP detail gains a subtle **Community rating** action. Profile gains only sign-in/username/sign-out controls. Existing historical pages gain a link only when a completed catalog match exists.

Screens reuse RDTopBar, RDCard, RD typography, thin borders, theme colors, red accent, existing haptics and sheet geometry. Content is constrained for wider screens, inputs respect IME/navigation insets, and labels can wrap. RatingStars draws fractional stars with 48dp star touch targets (tap a selected star to select its half step) and a discrete Material slider with half-star increments and explicit `x out of 5` semantics. No Unicode-only interactive star selector.

No News code, placeholders or routes were added. Spoiler mode and its behavior were left untouched; community is not integrated with it. No launcher/theme/chart/circuit/constructor-branding assets were modified.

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
8. Future historical imports must use a trusted Admin SDK path, preserve stable season/round identity, supply all metadata and zero initial aggregates, and add the corresponding `communityCatalog/{season}` record. Do not infer historical completion from Android's clock or make the Android client an importer. No historical importer was requested or added.

## Known implementation limits for the verifier

- No build/API compatibility/security/UI correctness claim is made. All verification belongs to Claude Sonnet.
- Until provider configuration, Firestore/index deployment, callable deployment and initial catalog sync are complete, community features will show unavailable/error/empty states; Google authentication specifically needs the refreshed OAuth configuration.
- New completed races can appear up to 30 minutes after canonical BFF eligibility (in addition to the BFF's own publishing cadence). The existing BFF may publish classifications only after its embargo; this implementation deliberately waits for those results.
- Current automatic sync follows the existing BFF's fixed 2026 season. Update `CURRENT_SEASON` with the BFF during season rollover; older catalog documents persist. Historical support is schema/filter support, not a populated historical catalog.
- Round reassignment is deliberately rejected for operator reconciliation instead of migrating community ownership automatically.
- Paging is cursor-based, not a frozen ranking snapshot. Live ranking changes between page reads can change positions; deduplication prevents duplicate rows, and refresh restarts the result. Reviews and older comment pages refresh by explicit read; only first pages of expanded branches are live. Refresh/reopen a discussion for edits to older pages made by other accounts.
- Aggregates serialize through one race document per write; this is the intentional v1 scale, not a sharded high-volume counter system. No likes, votes, moderation UI, notifications, profiles or social graph was added.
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
