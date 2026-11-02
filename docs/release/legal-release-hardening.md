# RaceDash legal, privacy and release hardening

**2026-11-02 — NOT READY FOR PUBLIC RELEASE.** This engineering pass reduces concrete risks; it does not establish legal compliance or grant third-party rights. Launch remains blocked on identity/URLs, material licences, actual production configuration and Community operations.

Baseline fetched from origin/main: **1e0bf78752704b5b649cba6eee9e72ac022b1633**.
Worktree: /Users/pranavsana/.codex/worktrees/legal-release-hardening/RaceDash.
Branch: chore/legal-release-hardening. Protected primary checkout read only.

## Fixed now

| type | concrete problem | change / evidence |
|---|---|---|
| Technical / Community | Modified clients could add replies under hidden parent comments or reviews with existing replies | writeRaceCommunity rejects hidden review/parent before posting; own deletions still work. Regression reproduced on old source, passes fixed source |
| Operational | Existing trusted CLI could inspect/action reports but had no durable no-action/handled decision | Added preview-first resolve-report with allowed decision, explicit project/operator/reason, private timestamp and retry-preserved outcome; CLI emulator test |
| Privacy | RTDB SDK error messages and scheduler throwable chains were unnecessarily sent to diagnostics/logcat | Five breadcrumbs now contain error codes; scheduler logs exception class only. Removed unused arbitrary nonfatal/custom-key helper after searching all callers |
| Accessibility | Light Community rank normal text was 4.16:1 on white; fixed red slider thumb/track had weaker dark-surface contrast | Rank uses secondary (6.56:1 on white); slider uses theme primary. No Share Card design change |
| Accessibility / large text | Report privacy caption was capped; deletion explanatory text had no independent scroll | Uncapped privacy caption and scrollable deletion body; confirm/cancel remain separate |
| IP/size | Unreferenced australian_gp.png (9,160,249 bytes) had no provenance or source/resource references | Removed unused drawable only; no used media removed for uncertain permission |
| Notices | Google Sans used by sign-in was absent from accessible licence screen; circuit author prose said Vadim despite Tomislav notice | Added full supplied Google Sans OFL and corrected author; TTF metadata agrees with supplied font licences |
| Notices | Declared-only licence list missed resolved versions/transitive obligations | Reconciled 174 release runtime artifacts into 169 unique coordinates plus desugar (170 records); published POM metadata; added protobuf BSD, checker-qual MIT and packaged OkHttp Public Suffix List MPL notice; Google SDK terms distinct |
| Privacy copy | Default diagnostics, provider profile references, private SDK caches and provider backup erasure were underspecified | Corrected factual Privacy text; regenerated public HTML; no new promises of instant provider erasure |
| Android intents | Exported widget config activities accepted non-owned/unknown positive widget IDs | Verify AppWidgetManager provider matches the corresponding RaceDash receiver before opening config; focused instrumentation test |
| Release evidence | Rights, data and operations depended on scattered notes | Created the five requested release documents with explicit uncertainty and launch actions |

Scope reached Functions, shared safety/CLI callers, backend fixtures/tests, Android diagnostic/Community/widget call sites, shipped legal assets and generated HTML. Existing public Firebase schema, navigation, DashboardViewModel state model, BFF payload and DeepLink.SHARE_HTTPS remain unchanged.

## Verified / aligned

### Graphify and connected paths

Standalone RaceDash repository **4b97f1c5-6319-402b-806f-4f3ec493929b**, index commit 4487adfa46c13ff8493263c46ad105e07e9816ff. It lags baseline main. Queried legal/consent/account/deletion/safety and external data/media/diagnostic areas before edits, then checked implementation against current worktree.

- Settings → LegalDocuments/config → LegalDocumentScreen → six bundled Markdown documents.
- ParticipationGate → AccountViewModel → CommunitySafetyRepository → acceptCommunityTerms → private communityAccounts versions/acceptedAt → writeRaceCommunity::require_account.
- CommunityAuthRepository → Firebase Auth/email/Google Credential Manager → claimCommunityUsername → public profile/private account/reservation.
- Reports/blocking → communitySafety/safety_action → private reports/blocks; trusted moderation/archive/events; suspension gate.
- DeleteAccountAction → recent-auth callable → durable job/lock → bounded review/comment/private cleanup → Auth-last → job/lock removal.
- Public queries, ratings, nested replies, vote state/counters, Firestore rules/indexes and hidden/deleted presentation.
- FirebaseRepository/RTDB persistence, CrashReporting, OpenF1/Jolpica disk/memory caches, DataStore/WorkManager/notifications/Glance.
- HeadshotUrls, TeamCarImage, ConstructorLogo/TeamLogo, CircuitMedia/CircuitRepository/normalized centerlines, fonts, fact/archive provenance and Share Cards.
- Merged debug and release manifests, exported components, FileProvider/share URI grants, DeepLink parsing and Settings notification permission.

**BFF reviewed: yes, read only.** Live RaceDash source explicitly reads the BFF RTDB season tree and Functions rechecks it for race eligibility. Queried standalone BFF Graphify **f03ca14b-9ed5-4f6c-bff5-cd078ff928db**, index/live BFF HEAD 98036e8b25cce1fbc85110e5c888fb48f8dff3ec. Read relevant current bff_updater.py provider/cache/persistence/logging code. It is a scheduled public-data updater, not a user request proxy: OpenF1 → normalization/cache/reused RTDB results → public RTDB. Its network requests expose updater infrastructure IP, not a custom forwarded end-user IP. It stores public sporting data/headshot URLs, with no Community account handling found. Upstream rights still apply to republished data. **BFF changes: none. BFF deployed: no.** No BFF run contacting/writing production.

### Consent, moderation and trust boundaries

Config/Functions versions remain **2026-10-26.1** for Terms and Guidelines; effectiveDate remains **October 26, 2026**. Explicit unchecked acceptance is required before posting. Server checks current versions, Auth existence/disabled state, deletion lock and suspension. Direct client writes to consent, content, aggregates, moderation and private safety collections are denied. UI bypass is insufficient.

Callables use server Auth UID; validate identifier syntax, 1–12-character handles, UTF-16 500-unit text, integer rating halfsteps 1–10, action/vote/reason allow-lists, canonical completed-race provenance, ownership, parent membership/self-parent, target consistency and block directions. Comment IDs/private rating/vote indexes support retries. No user-selected admin/moderator state exists. No broad anti-abuse architecture was added; rate limiting/App Check/abuse load monitoring remain production decisions.

Reports/archives/events/jobs are denied to ordinary clients. Blocks/consent/votes are owner-private. Hidden text/name are blanked in public documents; originals live only in private archives. Deleted nodes carry no author UID/username/original text. Blocking filters the viewer and prevents interactions both directions; public content remains public through other clients. Suspension restricts posting; it does not purge all prior content automatically.

### Account deletion evidence

| store_or_data | deleted | anonymized | retained | reason | implementation | test_or_evidence |
|---|---|---|---|---|---|---|
| Auth | Yes, last | No | Provider backups/logs per terms | Avoid lost cleanup identity | auth phase; UserNotFound retry success | Auth-failure/lock/retry tests |
| Username/profile/reservation | Yes | No | No custom copy after cleanup | Release handle/remove public identity | profile transaction verifies reservation owner | Multi-page deletion test; handle reused with new UID |
| Rating/private index | Rating/index removed | Review node only | No original rating contribution | Correct aggregate removal | adjust_rating; ratings phase | Exact count/sum/average/written assertions |
| Reviews | Original text/name/UID removed | Anonymous structural node | Counters/timestamps/opaque path | Keep other users' replies reachable | tombstone + erase | Hidden archive erased; no resurrection |
| Comments/replies | Original text/name/UID removed | Anonymous structural node | Parent links/counters/timestamps | Preserve others' conversations | comments phase; PAGE_SIZE=25 | 28 authored comments, surviving other-author reply |
| Comment votes | Private vote removed | Public count decremented | Other users' votes | Avoid dangling identity/incorrect totals | remove_comment_vote transaction | Private vote and deletion tests |
| Incoming/outgoing blocks | Yes | No | None for erased user | Remove safety relationships/username copies | incomingBlocks/blocks phases | Both-direction erasure assertions |
| Consent/suspension/account metadata | Yes | No | Temporary deletion lock only | Prevent stale-token recreation | profile replaces account with lock; final cleanup removes | No-consent/stale/suspended/deleting checks |
| Reports by/about account | Yes | No | No default legal-hold record | Minimize linked reporter/target data | reportsBy/reportsAbout | Emulator report cleanup |
| Moderation originals/events | Target-linked entries deleted | No | Other targets' records remain | Remove authored hidden text and target audit | archives/moderation phases | Archive/event removal assertions |
| Deletion job | Yes after Auth | No | During failures/retry only | Durable progress/lease | leaseToken; backoff; finish_page | Active lease; interrupted worker; safe retry |
| RTDB | No account data found | N/A | Public sporting feed | No custom account subtree | FirebaseRepository/BFF read review | Static proof only; production rules not inspected |
| Device caches/preferences/backups | Separate clear-storage action | No | May survive sign-out/server erasure | SDK/device-managed storage | DataStore/Firestore/Coil/RTDB; backup XML | Source review; no restore experiment |
| Provider diagnostics/infra logs | Not account-linked by app | No guarantee | Provider retention | No Community-to-installation mapping | No setUserId/content logging | Source/SDK docs; not a universal deletion claim |

The callable requires confirm=true and auth_time within 300 seconds. Job/lock creation is atomic; five-minute scheduler handles a bounded page/phase with lease exclusion and error backoff. Auth removal follows public/private cleanup. Retry can safely repeat pages or Auth deletion. External Markdown/HTML describe verified operator-assisted requests and the same cleanup, not an automated published endpoint. **Production destructive test: no.** No production account/report fixture was created.

### Android security and privacy

Merged release permissions: INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, WAKE_LOCK, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE, legacy com.google.android.c2dm.permission.RECEIVE, com.google.android.providers.gsf.permission.READ_GSERVICES, and app-scoped signature DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION.

Only POST_NOTIFICATIONS needs a runtime prompt. Networking/core checks, WorkManager scheduling/wake/boot/foreground support, Google Auth transport/legacy dependencies and signature-protected internal receivers explain the others. No contacts, coarse/precise location, camera, microphone, SMS, call-log, storage or calendar permission. No permission removed; no clearly unused dangerous permission found. The inherited Google transport permissions are not proof of an FCM reminder feature.

Release exported app-owned entry points: MainActivity and the two widget config activities. MainActivity onCreate/onNewIntent share strict validated external routing; action must be VIEW, exact custom scheme/HTTPS host and canonical bounded IDs only. Unknown target resolves safely. No nested incoming Intent forwarding or privileged external action found. The widget config fix rejects unknown/wrong-provider IDs.

SDK exported Glance RemoteViews service, JobService, diagnostics/profileinstaller receivers and revocation service carry their platform/signature permissions. Firebase Auth callback activities remain library-managed; no broader custom export was added. Debug tooling activities are absent from release manifest. Third-party callback internals were not independently penetration-tested.

FileProvider is nonexported, cache/shared_images/ only. Shares grant temporary read access via ClipData/FLAG_GRANT_READ_URI_PERMISSION; no root/external-storage path or private account caption. Internal file labels come from public race/profile identity; arbitrary incoming paths are not forwarded. PNG cache persists until cache eviction/clear storage; no fixed expiry promise. Share design unchanged.

usesCleartextTraffic=false; no release debug-CA/network-security exception. HTTP matches were licence texts/XML namespaces/test infrastructure, not a runtime endpoint downgrade. No tracked private key/service-account/secret-token/signing-password found by targeted pattern scan. The README's emulator-only dummy credential is not a real secret. Firebase Android API keys, project IDs/OAuth client IDs and google-services.json are public client configuration, not Admin credentials. No current-tree credential requiring rotation was found. History was not scanned and no credential rotation was performed.

DataStore stores theme/time/haptics/reminder preferences, not custom Auth secrets/account IDs. OpenF1 disk cache is excluded from pre-31 and 31+ backup/transfer XML. Managed auth persistence is untouched; private SDK caches and OS backup behavior are disclosed and require final device restore review.

Notifications are local WorkManager reminders with public session/race copy and immutable explicit PendingIntents. Race navigation uses DeepLink validation. Only an intentional Settings action requests permission; no startup prompt. No FCM token handling/push feature found.

### Claims, safety UX and accessibility

No production fake reviews/ratings/users/comments were found. Tests/seed_android.py and fixtures are demo-only. Public sporting fallback standings are not fake Community activity.

Settings/legal clearly identify an independent unofficial app; no F1/FIA/team/driver endorsement claim found. “Official points/snapshots” references imported sporting standings and were preserved. On This Day filters exact month/day; fallback says “From the archive.” Classic descriptors are concrete facts; title deciders refer to supplied final/round standings, not reconstructed cumulative results. Profile-fact research uses per-fact primary citations; no raw Reddit scraped accounts/markup shipped. Facts were not all re-researched in this pass.

Browsing is anonymous. Account forms have “Continue browsing,” legal links and explicit actions; consent is unselected; reports/block/deletion have separate explicit controls and cancel paths. Deletion copy distinguishes accepted request from completed erasure. No age gate or 18+ rewrite.

Critical controls use labels/48dp frames, checkbox role/toggle state, heading semantics, rating Slider progress/state semantics, named overflow/Back/share/close and standard focusable buttons. Legal/gate/account content is scrollable; selected rating has numeric feedback. Decorative images may have null descriptions. Phone/TalkBack/Switch Access remain final human checks, not a claim of certified accessibility.

Objective sRGB contrast on actual card surfaces (alpha composited before luminance calculation):

| theme / surface | primary text | secondary text | theme action | corrected rank |
|---|---:|---:|---:|---:|
| AMOLED #0A0A0A | 19.80:1 | 9.19:1 | 9.69:1 | 9.19:1 |
| Grey #27282C | 14.72:1 | 7.61:1 | 7.21:1 | 7.61:1 |
| Light #FFFFFF | 18.86:1 | 6.56:1 | 6.13:1 | 6.56:1 |

These prove listed combinations only, not every gradient/image/text state. Enabled legal/body/action pairs pass the chosen 4.5:1 text threshold. Existing disabled styling is not asserted to pass normal-text thresholds.

### Legal parity and source of truth

app/src/main/assets/legal/*.md and config.json are canonical. tools/generate_legal_site.py generates six legal HTML documents, index/styles and functions/legal_versions.json. Existing parity test regenerates into a temp directory and compares bytes; added notice-completeness assertions. --release intentionally rejects unresolved config before writing. Hosting predeploy already uses that guard. open.html/App Links scaffolding is separate, unchanged; no deployment.

Terms user obligations unchanged; Guidelines now explicitly cross-reference the already-applicable Terms ban on report/block abuse and moderation evasion. No new obligation introduced. No consent-version/effective-date bump: changes are factual privacy clarification, attribution, implementation hardening and internal release evidence. Privacy/Terms/Guidelines/account-deletion notices remain drafts with frozen identity/contact/URL values.

## Pending before launch

### Target Audience / Age Decision Before Launch

**Owner/legal decision required. Recommendation: do not target children with the current public-UGC product.** Select only age groups and countries supported by intended users, content and actual safeguards; do not choose a category merely to avoid review. Existing Terms say at least 13 or a higher applicable local minimum with guardian consent where required. That text is not a universal worldwide rule or an implemented child-consent system.

Including children in a target group invokes [Families requirements](https://support.google.com/googleplay/android-developer/answer/9893335), including social-feature safeguards and adult controls before child information exchange. Accounts, public usernames, comments and reports make this a meaningful product/privacy decision. Current RaceDash has no child-screening/guardian-consent workflow; those capabilities must be assessed before any child-targeted distribution. No age gate was added in this pass. [Target audience settings](https://support.google.com/googleplay/android-developer/answer/9867159) must describe actual design/marketing; content rating is a separate questionnaire.

If the final Play classification places RaceDash within [Child Safety Standards](https://support.google.com/googleplay/android-developer/answer/14747720) scope (Social/Dating or anonymous/random-chat core functionality), assess published CSAE standards, in-app feedback, CSAM response, applicable legal reporting duties and a designated child-safety contact even if children are excluded. The category/classification has not been selected or inferred in this audit; this is an owner review item, not a claim that every sports app is in scope.

### Owner/operational decisions

- Fill the five frozen values only in a later authorized launch pass: legal name, privacy/support email, jurisdiction, public privacy URL, public deletion URL.
- Select [Play account identity/contact requirements](https://support.google.com/googleplay/android-developer/answer/13628312) for individual/organization and distribution regions. Google may require a legal address even for a free app; public display varies with account/region/monetization. No identity/address/business registration invented. Existing auth supportEmail is legacy config, not authority to replace a legal placeholder.
- Provision least-privilege trusted operator ADC/IAM, staffed report review, private evidence/retention process, support route, safety escalation and stuck-deletion monitoring. CLI source is not a staffed operation.
- Set retention periods for reports/hidden archives/events and define any justified legal/security exception. There is no automatic TTL/legal hold.
- Verify production Functions/runtime principal/schedulers, Firestore rules/index build status and RTDB public-read/client-write restrictions. Repo has only test RTDB rules; cannot certify production RTDB configuration.
- Complete signed release/R8/install/sign-in/provider OAuth and reviewer-access checks on actual distribution configuration. No release signing identity created or debug key authorized.

## External release blockers

- **Legal uncertainty:** see every UNKNOWN, NONCOMMERCIAL_ONLY and PERMISSION_REQUIRED row in third-party-materials.csv. OpenF1 project/API/data scope, Jolpica NC/SA and commercial terms, unidentified Kaggle archive redistribution, F1-hosted driver/car/circuit media, all team/constructor art, Share Card redistribution and RaceDash branding provenance need evidence/owner decisions. **UNVERIFIED — release decision required. Obtain permission OR replace with licensed/original material OR remove before public release.**
- [F1 rights-holder guidance](https://www.formula1.com/en/information/guidelines.4EOKE9RRqevL4niTK9kWyt) does not grant blanket reuse of photographs/logos/data. A URL, attribution, fan disclaimer or free app is not permission. No used major feature was deleted on a legal assumption.
- [Play IP policy](https://support.google.com/googleplay/android-developer/answer/9888072) applies to app and store listing; retain evidence for screenshots/marketing assets too.
- **Launch-only placeholders:** no deployable public privacy/deletion URLs or real legal contact. [User Data](https://support.google.com/googleplay/android-developer/answer/10144311) and [account deletion guidance](https://support.google.com/googleplay/android-developer/answer/13327111) require real accessible resources and matching deletion behavior.
- **Operational gap:** [UGC policy](https://support.google.com/googleplay/android-developer/answer/9876937) needs ongoing moderation, not just report buttons. Source enforcement/CLI tested; real access and coverage unproven.
- **Play setup:** evidence-based Data Safety is a draft with provider sharing/exact-version/retention ambiguity, especially Auth-dependent reCAPTCHA anti-abuse signals and installed-app/device-ID applicability; target audience, [content rating](https://support.google.com/googleplay/android-developer/answer/9859655), ads declaration and [reviewer app access](https://support.google.com/googleplay/android-developer/answer/9859455) must be completed by owner.
- **Software terms/final binary:** runtime metadata reconciled and clear missing notices added; verify Google SDK agreement acceptance, actual signed/R8 output notices, desugaring/source obligations and dependency security/advisory review before launch. No SDK upgrade or new dependency introduced.

## Not currently applicable

- Refund policy: **NOT_APPLICABLE**. Hidden fees: **NOT_APPLICABLE**. No Play Billing, subscription, paid tier, checkout or donation infrastructure found. Reassess before monetization.
- Cookie banner/policy: **Not currently applicable — reassess if website analytics/ads/tracking are added.** Legal site is static, with no analytics, ads, scripts, nonessential cookies, fingerprinting or embedded third-party content; Hosting security headers already restrictive.
- Marketing unsubscribe: **NOT_APPLICABLE**. No marketing mailing-list infrastructure; Firebase authentication/reset email is transactional.
- Ads/attribution SDKs and advertising-ID feature: absent from runtime graph/source; no ads declared by this pass.
- Production deployment/submission: intentionally not performed. Firebase deployed: no. BFF deployed: no. HTTPS sharing flag and empty assetlinks scaffolding untouched; no signing fingerprint invented.


## Verification performed in this pass

Only focused checks were selected; earlier verification reports are not treated as fresh proof.

- Python/Auth/Functions/Firestore/RTDB demo integration: 47 passed, 106 deselected. Selected consent, suspension, hidden threads, moderation/CLI decision, reporting, blocks, deletion and vote cleanup.
- Firestore rules subsets: 50 private/read/write/deletion-index checks plus 18 vote-privacy checks passed. No production rules deployment proof is implied.
- Legal export: 5 tests passed, including committed HTML/backend-version parity, frozen-placeholder release rejection and font/circuit notice completeness. Python compilation and git diff whitespace checks passed.
- JVM: 43 passed across DeepLinkTest (28), HistoricalDiscoveryTest (6) and NotificationReminderPlannerTest (9). No full JVM suite.
- Android build: final :app:assembleDebug --rerun-tasks succeeded; test APK compiled. Existing Locale/Gradle deprecation/native-symbol warnings remain. No signed release/R8 build in this pass.
- Android API 35, 1080×2400 at density 420 (~411dp), font 1.0, Light: 22 selected instrumentation tests passed. Six legal routes, five-tab anonymous navigation, sign-in/account controls, unchecked consent, report/block/cancel, half-star semantics, hidden/deleted placeholders and invalid exported widget IDs included. Normal privacy/deletion screenshots inspected.
- Final API 35 narrow run: 840×1800 at density 420 (320dp), font 2.0, Light: 7 tests passed covering all legal routes, consent/account actions, report/block and deletion cancellation. An additional strengthened deletion test passed at the same size, explicitly scrolling the final recent-sign-in/irreversibility warning into view; screenshot inspected. Both confirmation/cancel actions remain reachable.
- Grey and AMOLED: 2 tests each passed for all six legal routes plus consent/deletion confirmation. Total selected Android executions: 34 (22 normal + 8 narrow including the added scroll assertion + 2 Grey + 2 AMOLED). Size/font scale restored to original after testing.
- Final Desktop delivery: /Users/pranavsana/Desktop/RaceDash-Community-test.apk; cmp identical to app/build/outputs/apk/debug/app-debug.apk. SHA-256: e338524c577aa7b5ba8bbd597be047bb253dd9283d0068f7245b850119afbd74. Final APK legal assets/config compared byte-for-byte against source; unused drawable absent. App installed successfully on emulator; no APK committed.

Initial failures were visible and resolved: the pre-fix hidden-parent regression failed as expected; an early fixed-source run still used the emulator's cached old module until restart. Two rules commands stopped at demo-only missing-environment guards; reruns with explicit demo project/localhost settings passed. No production fallback was used. The final results above are the corrected runs, not a claim that every attempted command passed.

No real production account deletion, fake production report, production fixture, deployment, App Links activation or Play submission occurred. Instrumentation uses a demo Firebase application; its notification permission is pregranted, so no-startup-permission behavior is established by source review rather than that test setup. Real OAuth, production IAM/rules/scheduler, signed release, backup restore and hands-on TalkBack/Switch Access remain unverified.
