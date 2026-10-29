# Unified Community race discussion verification — 29 October 2026

Base: `3fbbc0a33ad960a37bd3830454896a8c1106641c`, personal `PranavSana/RaceDash`, branch `feat/race-ratings-community`. The isolated feature worktree started clean; the old dirty primary checkout remains untouched. A separate skills-only commit (`b95c1a1`) adds project-local source pins/ignore/usage documentation; downloaded skill packs remain ignored. See [RaceDash skill usage](codex-skills.md).

## Implementation

- Normal Community race entry now opens one compact race/average header, compact own-rating editor summary, flat newest-first written-review roots and inline lazy comment branches. The persistent Join action uses the existing rating/review composer and account/consent gate. Back returns to Community rankings with Community selected; the Settings gear remains in the existing shell.
- The Android race model reads the **existing server `commentCount`** alongside `ratingCount` and `writtenReviewCount`. Counts include retained deep reply nodes/tombstones, independently of loaded pages; no client scan or backend aggregate change is needed.
- Both normal race entry and the retained standalone compatibility route share `rememberDiscussionThread`/`discussionThreadItems`, the existing comment row, sort menu, vote controls, overflow/safety menus, composer and iterative traversal. Review roots reuse the row with stars and neutral reply counts; they have no vote controls. Identity remains a local username monogram, never an email, real name or fetched avatar.
- Best/Newest/Oldest sort sibling child comments exactly as before. Best remains raw upvotes descending, score descending, creation ascending, ID ascending. Review roots retain newest-first order, explicitly explained above the thread. Review and comment pages remain 20; offscreen/collapsed roots pause listeners while retaining loaded pages. Private viewer votes observe only visible comment IDs plus an active vote-gate target. Lazy rows have namespaced keys and reusable content types; logical nesting remains iterative with visual indentation capped at three levels.
- A regression test reproduced a trusted vote completion while its root was paused: the old generation guard failed to reorder retained pages. Cached-page presence now guards reconciliation, retaining vote-revision checks and the active sibling sort. Sort/refresh still clear stale pages and cursors. Other test failures caught and fixed a stale lazy-content snapshot and 40dp own-rating controls; final controls are at least 48dp.

## Focused verification

- JVM: **84 passed**, zero failures/errors/skips, including namespaced keys across review roots and existing sorting/voting/deep traversal tests.
- Android API 35: **86 focused passes**. Light runs 32 cases (four unified real-query/lifecycle cases, five unified layout/safety/collapse cases, three existing comment data cases, eight existing comment layout cases, twelve existing presentation/composer/safety cases). The thirteen layout cases also pass in Grey, AMOLED, System/light and System/dark (52). Two actual MainActivity navigation runs pass in Light and AMOLED (2).
- Actual navigation verifies no secondary Discussion gateway, real separate counts (1 rating / 1 written review / 47 structural comments), default Best, inline replies, Join/account gate/dismiss, root collapse/expand and Back/Community selection. Component fixtures cover 320dp/1.5×, 360dp and 430dp; existing deep comment/control tests cover capped rails, selected-vote semantics, rollback, overflow ownership, blocked/deleted/moderated placeholders and pagination.
- Light/AMOLED actual race screenshots and narrow/large-text root/comment screenshots were inspected. No whole-app visual campaign, historical archive import or performance benchmark campaign was run. The new official Android performance skill and UI/UX Pro Max were used only for focused list reuse and Android touch-target review; no replacement design system/dependency was introduced.
- `testDebugUnitTest assembleDebug assembleDebugAndroidTest` passed. `assembleRelease lintDebug lintRelease -x uploadCrashlyticsMappingFileRelease` passed; both fresh SARIF reports contain zero errors and 74 existing warnings. Release optimization ran successfully; the unrelated Crashlytics mapping upload was excluded. No dependency or signing setup changed.
- Final read-only code review found no actionable lifecycle, pagination, ownership, safety or navigation regressions.
- Tests use only `demo-racedash-community` and the small existing fixture (45 root comments plus two replies; the existing blocked-author fixture also retained). Android's existing cleartext policy still limits Auth/Functions SDK HTTP transport; server vote concurrency and authorization remain covered by the prior rollout evidence below, not recertified by these UI checks. No production network-security exception was added.

## Backend and delivery scope

Functions, Firestore rules, indexes and the trusted voting/private-record/deletion model are unchanged. No backend/rules suite rerun, migration, Firebase deployment or production data/Auth/billing/Scheduler/Hosting change was needed or performed. Task emulators were shut down and the temporary ignored venv link removed after checks.

The delivery report records the final guarded personal feature push and exact pushed-HEAD debug rebuild, package/signature, size, SHA-256 and Desktop APK path. APK bytes and downloaded skills are not committed. The earlier production rollout evidence below remains historical verification of the unchanged voting backend.

---

# Comment voting verification — 29 October 2026

This section supersedes the older no-comment-voting decision. See [schema, security and rollout](comment-voting.md). Base: `e6615a84f95ea00f1153d86a47dd23ea2041a89e`, personal `PranavSana/RaceDash`, branch `feat/race-ratings-community`, isolated feature worktree. The dirty primary checkout is preserved.

## Local evidence

- Python backend/emulator and backfill checks: **160 passed**. Real Auth/Firestore/RTDB/Functions emulators exercise every vote transition, identical retries, concurrent same/different voters, transaction retry exhaustion, aggregate correctness, auth/current-consent/suspension, context membership, blocks, deleted/moderated comments, migration serialization and resumable deletion cleanup.
- Firestore rules/query suites: **110 passed** (78 existing + 32 voting). Owner-private reads, denial of all direct vote/aggregate/revision writes and foreign/anonymous/group enumeration, all sibling sorts, tie-breaks and 20/20/5 cursors pass. Emulator query success alone is not evidence of production index readiness.
- JVM: **83 passed**, zero failures/errors/skips. Includes deterministic Best/Newest/Oldest sibling merges, duplicate IDs, exact timestamp ties, optimistic toggle/rollback/receipt reconciliation, private path hashing and existing iterative depth-10,000 traversal.
- Android: **55 focused passes** on API 35: eight comment-layout cases in Light, Grey, AMOLED, System/light and System/dark (40), three real repository/ViewModel/auth-gate integration cases, and 12 existing presentation/safety/composer regressions. Includes 320dp with 1.5× font, 48dp controls, selection semantics, collapse/expand, ownership menus, blocked/tombstone privacy and existing theme action contrast.
- A real sort-reload integration test caught cached first-page rows surviving a sort change. The shared merge now retains displaced rows only after additional pages were loaded; the same regression passes with the final implementation.
- Android uses SDK server queries against the local Firestore emulator. The app's existing cleartext policy still prevents Auth/Functions SDK HTTP transport; callable vote concurrency and authorization are tested through the real Python HTTP integration suite. No production network-security exception was added.
- Focused Light and AMOLED narrow/large-text screenshots were inspected. The earlier whole-app visual campaign and historical archive generation were not rerun. No dependency changed.

- Debug APK, instrumentation APK and release APK assemble successfully. Debug/release lint: zero errors and 74 existing warnings each. Release Crashlytics mapping upload was excluded; no signing setup or dependency was changed.

## Production rollout

Deployed source commit: `d95c41169cf88584ebe65eabdd3e4ab909861004`. The final follow-up commit records verification only; it does not change Android or Functions source.

- Personal project/account: **racedash99 / sanapranav@gmail.com**, verified before writes. Only `community:writeRaceCommunity`, `community:processCommunityDeletions` and Firestore rules were deployed through the personal Firebase CLI. The initial MCP deploy returned an empty success without changing production; direct runtime/rules verification caught this before rollout continued.
- Both Python 3.12 Functions are **ACTIVE** with 29 October update timestamps (06:52 UTC), retaining `community-runtime@racedash99.iam.gserviceaccount.com`. The other five Functions retain their prior deployment timestamps.
- Deployed Firestore rules source matches the committed file exactly: ruleset `bb68c856-d9fa-4c93-a8ad-9c7e513abfe8`.
- Exactly two composite indexes were added; existing indexes were preserved. Best `CICAgNiroIEK`, Newest `CICAgLiIkYMK`, and existing Oldest `CICAgJj7z4EL` are **READY**. Real anonymous production queries for all three sorts passed.
- Migration dry-run: scanned **1**, missing **1**, partial **0**, invalid **0**, updated **0**. Apply updated **1** comment with missing-only zero aggregates. Subsequent dry-run: scanned **1**, missing/partial/invalid/updated **0**. SHA-256 hashes of every original non-vote field match before/after; no text, identity, timestamp, parent, child-count, tombstone or moderation field changed.
- **18 disposable production smoke assertions passed:** zero initialization; repeated desired UP no-op; UP→DOWN; NONE removal; two accounts contributing once each; owner-private viewer state; foreign/anonymous private-read denial; direct aggregate-write denial; unauthenticated callable denial; public Best/Newest/Oldest queries; deleted-comment rejection; both accounts' private-vote cleanup; correct decrements on another author's comment and final zero totals; neutral tree tombstones. Both temporary Auth accounts, usernames, profiles, private votes and deletion jobs were erased through the existing deletion flow/worker. The isolated temporary review/comments were then removed and their structural race comment count subtracted transactionally.
- Existing Scheduler jobs remain exactly two, with unchanged schedules (catalog every 30 minutes; deletion every five minutes). No new job, Hosting deployment, billing change, catalog generation or production signing key was involved.
- CLI Python source discovery used the existing personal OAuth login in a temporary mode-0600 ADC file, removed when deployment finished. No service-account key was created and no credentials were added to the checkout.

## Delivery

The personal feature branch receives the source commit and this verification follow-up, using a guarded fast-forward through the personal GitHub connection because shell Git authentication is unavailable. Required checks are rerun from the final pushed HEAD before exporting the existing-key signed debug APK to `~/Desktop/RaceDash-Community-test.apk`. The delivery report records its exact final SHA, signature, package, size and SHA-256; artifact bytes are not committed.

---

# Community automated verification — 26–27 October 2026

Production Firebase setup was subsequently completed separately; see
[Community production setup](community-production-setup.md) for the current
backend, Auth, catalog, IAM and deployment state. The results below describe the
earlier Android/emulator campaign and its state at that time.

Baseline: `803f63842af0643d7a2c90bb725428217eab423e`, branch `feat/race-ratings-community`, isolated worktree. GitHub connector branches/recent commits and local fetch agreed; worktree initially clean. The original AndroidStudioProjects checkout’s nine dirty entries and content hashes were recorded and preserved. An emulator restart accidentally wrote three new log files there; only those generated logs were moved to the verification folder, restoring the exact initial status. No existing user file was edited, staged, reset or stashed.

## Coverage and commands

Android commands use `JAVA_HOME=/Applications/Android Studio.app/Contents/jbr/Contents/Home` and `ANDROID_HOME=/Users/pranavsana/Library/Android/sdk`.

```sh
./gradlew testDebugUnitTest lintDebug lintRelease lintVitalRelease assembleDebug assembleRelease -x uploadCrashlyticsMappingFileRelease
./gradlew assembleDebugAndroidTest
adb shell am instrument -w -r com.sana.racedash.test/com.sana.racedash.CommunityTestRunner
```

- JVM: 61 tests, 14 suites, zero failures. New `RaceCatalogTest` (6) and `CommunityLogicTest` (7) test canonical/invalid IDs and source boundaries; the real 1950/1998/2022 parser, Unicode/nulls/winners/dates/schema; rating half steps; sorted/deduplicated comment pages, iterative depth 10,000, depth cap, tombstones/collapse/cycle defense; current/missing/old consent and account restrictions. Small production test seams expose the actual repository/UI logic.
- Instrumentation: 28 tests, zero failures/skips on API 35, 411dp, font 1.0. Existing haptic/layout/chart tests retained. New navigation (6) and presentation (12) tests cover five tabs, gear/Back, six local legal routes, historical selection/classification/recent shortcut, all 11 constructor detail routes, driver detail, anonymous Community participation, nested Community selection, six reply levels and pagination, star controls, blocked/deleted placeholders, explicit consent, delete confirmation account forms/errors, report/block menus, 500-unit review/comment editors, and blocked-author thread expansion. Notification permission is granted in the test runner before any Activity to keep the OS permission sheet out of navigation tests.
- `CommunityTestRunner` initializes a demo Firebase app before the normal provider; it disables diagnostics collection and RTDB disk caching only for instrumentation. It avoids deleting/replacing a running app and the resulting cache/background SDK races. No test runner/configuration class is shipped in the main APK. Native mode (`-e native true`) separately checks Activity survival and can hold a real frame-clock/input session open; it does not by itself certify keyboard or navigation behavior.
- Android Auth/Functions HTTP emulator transport is correctly blocked by the app's cleartext policy. Account UI uses controlled state fixtures; server enforcement is separately tested against real callable HTTP endpoints. Production provider sign-in is not certified by those UI fixtures.

Python/Firestore commands use the demo-only environment in `tests/backend/README.md`, isolated `/tmp` Python/Node dependencies and dummy emulator ADC:

```sh
python -m pytest -q --tb=short
node --test tests/backend/firestore_rules.test.cjs
python -m compileall -q -x '/venv/' functions tools tests/backend
python3 -m unittest discover -s tools/tests -v
python3 tools/generate_historical_archive.py /Users/pranavsana/Downloads/archive.zip --output <temporary-a>
python3 tools/generate_historical_archive.py /Users/pranavsana/Downloads/archive.zip --output <temporary-b>
```

- Python: 97 cases plus 23 subtests (82 backend + 15 tools). Real Auth/Firestore/Functions/RTDB emulator tests cover username boundaries and concurrent reservation, ratings/text UTF-16 boundaries, exact aggregate/edit/delete/rerate sequence and retries/concurrency, opaque IDs/private indexes, comment ownership/immutable parents/tombstones, all eligibility sources/session rejection, consent, all report reasons/private data, bidirectional blocks, trusted moderation/archive/audits/suspension, and resumable account deletion including 28-comment pages, preserved other-user replies, private metadata erasure, Auth last, lease/retry/injected failure.
- Firestore rules/query suite: 78 passing checks. Public/owner reads and denied direct writes/private graphs/consent/reports/moderation/catalog forgery/unknown collections; all six ranking orders × all/season/decade, actual 25/20/20-row cursor progression, matching source index declarations and deletion collection-group indexes. The emulator does not enforce production composite indexes; actual deployment/build status remains a release setup check.
- Tools: 11 archive/importer and four legal-export tests. Both generated outputs match each other and all 74 committed files byte-for-byte. Exactly 73 seasons, 1,079 races, 25,840 classifications; UTF-8/schema/IDs/circuits/source associations/null normalization validated; no 2023/2024 archive rows. Source ZIP SHA-256 `f9b2dd15a935e26d34f6ef46986c5b37a276eaec50e26f49a10282149fd02961`.
- Legal export reproduces all committed static pages/backend versions in temporary directories and rejects unresolved/invalid release configuration. No site was published.

`tests/backend/seed_android.py` asserts demo/localhost endpoints, imports only into the emulator and prepares reusable current-data, deep/tombstone/paged discussion fixtures. Its 297KB public BFF snapshot omits telemetry/practice payloads and is test data, not an app asset. Destructive backend suites and device fixtures must run sequentially.

## Defects fixed, with failing regression evidence

1. Both scheduler decorators used unsupported `time_zone`. Import/discovery failed before any callable could load. Changed to `timezone`; import and actual HTTP callable tests pass.
2. Six simultaneous rating transactions intermittently exhausted the default five attempts and returned INTERNAL while preserving atomic totals. Increased the existing transaction retry limit to ten; concurrent aggregate/private-index tests pass. Finite retry budgets still permit retryable failures under greater contention.
3. Archive generator accepted an ISO date from a different season. A failing fixture now rejects the mismatch before writing output. Existing generated assets are unchanged.
4. Visual QA found that the Light Mercedes asset was a negative white/teal lockup, disappearing on the pale hero. Replaced it with the published positive black/teal 2026 SVG and refreshed the matching negative artwork for dark surfaces. A bitmap regression failed on the former asset and now checks both dark ink and native Petronas teal. Frame sizing and team accents are unchanged.
5. Grey visual QA exposed low-contrast red text actions: the fixed painted brand red had only 2.02:1 contrast on the shell (and 3.95:1 on Light background). Semantic action colors now use a darker red in Light and a lighter red with dark on-primary labels in Grey/AMOLED. Painted brand red, glows, team colors and filled accent buttons stay unchanged. A regression checks actual theme action/background, card, elevated-card, gradient and filled-label pairs at >=4.5:1.
6. At 320dp and 1.5x font, the Community navigation label broke mid-word and the AMOLED theme option clipped. Compact navigation uses a slightly smaller, tighter single-line label while retaining font scaling, equal tab columns and touch targets; a real text-layout regression checks all five labels. The existing theme selector wraps options onto a second row when needed instead of squeezing labels.
7. Live touch QA found the first rating selection moved the star controls by 66dp at large text: removing a conditional duplicate instruction changed the bottom sheet height. The stars already provide the instruction, so the duplicate was removed. A failing position regression now verifies stationary controls and a second physical tap selecting 0.5.
8. Material 3 1.3.1 dialog system bars followed the OS night flag even for an explicit Grey/AMOLED app theme, producing dark icons on dark sheets. The theme now supplies a copied configuration with its resolved night flag to Compose descendants, preserving all other configuration fields; SYSTEM still resolves the original OS configuration before that override. A real dialog-window regression checks status/navigation icon flags across all four theme choices.

Other device-run failures were test setup/selectors: replacing Firebase apps raced background SDK tasks; disk-cache connections collided; uppercase labels and offscreen lazy children needed proper matching/scrolling; editing a username intentionally clears an earlier error. These were corrected in test code, without weakening application networking or changing product behavior.

## Build, lint and static findings

Debug and unsigned release builds succeed. Release R8 and resource shrinking execute; both APKs retain 74 historical and 12 legal asset files, with team artwork referenced by normal resource IDs. No missing-class, duplicate-class, resource or compile error was reported. Production signing is not configured; no production keystore was created.

Debug/release lint each report 74 warnings and zero errors. Existing Gradle/AGP/Kotlin deprecations, dependency update/style notices and old unused resources remain. Community source warnings include Credential Manager's missing explicit NoCredentialException branch (the general account error handler still catches failures) and intentional dynamic lookup of an optional OAuth resource. The test JSON dependency also has an update notice. These are not suppressed as false successes; lintVital has no fatal report and is skipped by Gradle accordingly.

Resolved runtime dependencies contain Firebase diagnostics/session/measurement-connector components, but no Firebase Analytics or advertising SDK. Merged permissions add ordinary WorkManager/Google transport permissions to the three source permissions; no contacts/location/camera/microphone/advertising-ID permission is introduced. Global cleartext remains false and production repository URLs use HTTPS. Privacy disclosures match these source/dependency/backup behaviors. No active outcome-redaction implementation remains; keyword matches are only the Guidelines and their generated page.

The initial release build invoked the existing Crashlytics mapping-upload task; its output alone does not establish remote ingestion. Subsequent verification builds explicitly exclude that task. No Firebase deployment, production catalog import, moderation or Auth administration command was executed.

## Expected launch blockers

Five legal identity/contact/jurisdiction/public URL placeholders remain unresolved. OAuth client configuration/certificate registration, Auth provider enablement, production Firestore rules/indexes, Functions/Scheduler/catalog setup and actual provider sign-in remain separately required. No production state was changed to address them. Unknown third-party logo/media/dataset rights remain unknown; complete shipped transitive licence reconciliation and legal/privacy operational review remain release gates. The debug verification APK is not a production release clearance.

Visual configurations, inspected screens and the final Desktop APK digest are reported in the final task report after APK generation; the automated evidence above does not itself certify aesthetics.
