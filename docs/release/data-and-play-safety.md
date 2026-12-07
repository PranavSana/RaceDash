# RaceDash data flows and draft Play disclosures

Checked **2026-11-02**, baseline 1e0bf78752704b5b649cba6eee9e72ac022b1633, isolated branch chore/legal-release-hardening.
**Engineering draft; VERIFY IN PLAY CONSOLE BEFORE SUBMISSION.** Not a certification or legal advice.

## Evidence and conventions

Java paths below are relative to app/src/main/java/com/sana/racedash/.

- **A**: data/CommunityAuthRepository.kt, community/AccountViewModel.kt, functions/main.py::claimCommunityUsername.
- **C**: data/CommunityRepository.kt, functions/main.py::writeRaceCommunity, firestore.rules.
- **S**: data/CommunitySafetyRepository.kt, functions/community_safety.py::require_account, accept_terms, safety_action.
- **D**: functions/community_safety.py::DELETION_PHASES, request_deletion, continue_deletion, remove_comment_vote, tombstone.
- **L**: SettingsPreferences.kt, NotificationPreferences.kt, NotificationScheduler.kt, NotificationWorker.kt, data/OpenF1DiskCache.kt.
- **F**: data/FirebaseRepository.kt, data/CrashReporting.kt, merged release manifest, resolved releaseRuntimeClasspath; assets/legal/dependency-licences.json.
- **P**: [Firebase privacy/retention](https://firebase.google.com/support/privacy).
- **G**: [Firebase Android disclosure guidance](https://firebase.google.com/docs/android/play-data-disclosure); latest SDK guidance, not proof of every behavior in pinned older versions.
- **T**: [Play definitions](https://support.google.com/googleplay/android-developer/answer/10787469).
- **E**: focused demo tests in tests/backend/test_community_emulator.py, test_comment_votes.py and rules tests; results in master report.

Backend means developer-controlled Auth/Firestore. Processor data includes infrastructure/SDK handling even without a custom RaceDash field. Public UGC is intentionally visible. Local-only means no RaceDash preference upload; OS backup/transfer is a separate platform path. HTTPS is enforced for production traffic; emulator HTTP is test-only.

Retention: **account** = until deletion; **content** = until author removal, account erasure or moderation; **operator** = no automatic expiry configured, owner must set a justified schedule; **provider** = processor rules, not instant account-linked erasure; **local** = eviction/clear storage/uninstall, backup separately.

## Data map

| data | source | generated_where | stored_where | public_or_private | retention | deletion_path | processor | purpose | required_or_optional | encrypted_in_transit | Play_Data_Safety_category | proposed_Play_answer | confidence | evidence |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Email/password credential | Sign-in form | Device/Auth | Firebase Auth; SDK session | Private | account/provider | D Auth-last; reset emails transactional | Google/Firebase | Account/security | Optional account; email needed for email method | Yes | Personal info / Email address; credentials | Collected yes; processor exception candidate | High code | A,D,P |
| Firebase UID | Firebase Auth | Auth | Auth; public profile/content ownership; private account/index/report/job | Public on active profile/posts, private elsewhere | account/content | D blanks public authorUid; removes private paths/job | Firebase | Ownership/uniqueness/safety | Optional account; required to post | Yes | Personal info / User IDs | Collected yes; public sharing unless exception validated | High | A,C,S,D,E |
| Google provider ID/auth metadata | Google ID token | Google/Auth | Auth; SDK session | Private | account/provider | Auth deletion; credential-state sign-out; Google account unaffected | Google/Firebase | Sign-in/security | Optional Google method | Yes | Personal info / User IDs | Collected yes | High; exact returned fields VERIFY | A,P,G |
| Provider name/photo reference | Google sign-in claims | Google/Auth | May be returned/stored by Auth; no custom Firestore copy | Private Auth | account/provider | D Auth; original Google profile unaffected | Google/Firebase | Account management | Optional Google method | Yes | Name; Photos applicability VERIFY for URL-only metadata | VERIFY exact fields; no RaceDash avatar use | Medium | A,G |
| Auth timestamps/IP/SDK/device/user-agent metadata | SDK/network | Infrastructure | Auth/provider logs | Private processor | provider | Provider retention; not custom deletion query | Google/Firebase | Security/abuse prevention | Optional Auth use | Yes | User IDs; Device or other IDs; diagnostics/location applicability VERIFY | Collected; no ephemeral assumption | Medium | A,P,G |
| Username/profile/createdAt | Chosen handle | Callable | communityUsers/{uid}; communityUsernames/{normalized} | Profile public; reservation deny-all | account | D deletes profile/reservation | Firebase | Public identity | Optional account; required to post | Yes | Name and User IDs | Collected yes; public sharing scope VERIFY | High | A,D,E |
| Half-star rating | User | Callable transaction | Public review; private ratings index; race aggregates | Public author-linked | content | D/own delete adjusts sums/counts/average | Firebase | Community | Optional | Yes | App activity / Other user-generated content | Collected yes | High | C,D,E |
| Review text | User | Device/callable | Public review, opaque ID | Public | content; structural marker remains | Text/name/UID blanked, rating removed | Firebase | Discussion | Optional | Yes | Other UGC | Collected yes | High | C,D,E |
| Comment/reply/parent/timestamps | User | Device/callable | Public review/comments | Public | content | D blanks text/name/UID; others' replies remain | Firebase | Discussion structure | Optional | Yes | Other UGC | Collected yes | High | C,D,E |
| Comment votes | UP/DOWN/NONE | Callable | Private account/commentVotes/{hash}; public totals | Voter identity private | account or vote reset | D adjusts target counts and removes vote | Firebase | Voting | Optional | Yes | App activity / App interactions or Other UGC | Collected yes | High | C,D; test_comment_votes.py |
| Block UID/username/createdAt | User | Callable | Private account/blocks | Owner-only | account or unblock | S unblock; D outgoing/incoming blocks | Firebase | Safety | Optional | Yes | User IDs; App interactions | Collected yes | High | S,D,E,rules |
| Report/path/target/reporter/reason/details/time | Reporter | Callable | communityReports | Trusted operators only | operator; deleted by/about account | D reportsBy/reportsAbout; expiry schedule needed | Firebase | Safety/security | Optional | Yes | Other UGC; User IDs; volunteered Other personal info | Collected yes; private | High code; retention gap | S,D,E,rules |
| Consent versions/time/createdAt | Unchecked participation gate | Callable timestamp | communityAccounts | Owner-private | account | D replaces with lock then deletes | Firebase | Consent control | Required to post; browsing exempt | Yes | User IDs; App interactions / Other personal info | Collected yes | High | S; legal/config.json; legal_versions.json; E |
| Suspension/deletion flags/job | Operator/job | Trusted backend | Private account/job | Owner-private/account; job deny-all | Until restored/deleted; failed jobs persist | D; suspend/unsuspend CLI | Firebase | Safety/erasure | Conditional | Yes | User IDs; Other personal info | Collected yes | High | S,D,CLI |
| Hidden original content/moderation audit | Operator | Admin helper | communityModerationArchive/Events | Operators only | operator; deletion by target UID | Restore/remove erases archive; D phases | Firebase | Investigation/appeal | Conditional | Yes | Other UGC; User IDs; Other personal info | Collected yes | High code; expiry unresolved | S,D,E |
| Report decision/reason/operator/time | Operator | CLI transaction | Private report | Private | Same as report | D report phases | Firebase | Accountable moderation incl. no-action | Conditional | Yes | Other personal info; User IDs | Collected yes | High | resolve-report; E |
| Crash stack/state/version/device/OS/time | Automatic SDK | Device | Local spool/Firebase diagnostics | Processor-private | provider | No Community mapping for per-account removal | Google/Firebase | Stability | Required current default; no opt-out toggle | Yes | App info/performance / Crash logs, Diagnostics | Collected yes; retained | High presence; exact-version review pending | F,G,P |
| Crash UUID/installation ID/session IDs | Installations/Sessions | SDK | Device/Firebase | Processor-private pseudonymous | provider | Clear local state; no custom account-linked erasure | Google/Firebase | Diagnostics/session reliability | Required default path | Yes | Device or other IDs; Diagnostics; interactions scope VERIFY | Collected yes | High presence; medium exact behavior | F,G,P |
| IP/request URL/user agent for RTDB/Functions/data/media | Network | Infrastructure | Firebase/Google, OpenF1, Jolpica, F1 CDN infrastructure | Private provider/processor | provider; not proven ephemeral | Provider policies; outside Firestore erasure | Google/Firebase; independent providers | Content delivery/security | Networking/core; some feature-optional | HTTPS | Device or other IDs; App interactions/Approximate location applicability VERIFY | VERIFY category/retention/independent-provider sharing | Medium; no full network capture | F; HistoricalRepository; ErgastRepository; HeadshotUrls |
| Theme/time/haptics | Settings | Device | user_settings DataStore | Local | local/OS backup | Change/clear storage; separate from account | Android | Personalization | Optional | No app upload | Local-only | No for app collection | High | L |
| Reminder choices/lead time/permission state | Settings action | Device | notification_preferences; WorkManager | Local/public schedule | local | Cancel/clear storage | Android/WorkManager | Local reminders | Optional; no startup prompt | No app upload | Local-only | No custom preference collection | High | L |
| Public data/image cache; account-read cache | Responses | Device | Files/cache/SDK DB; possible OS backup | Public + authorized private cache | local | Clear storage/SDK eviction; remote erasure not all offline copies | Android/Firebase/Coil | Offline/reliability | Automatic when used | HTTPS download | Underlying types already disclosed | No separate local upload | High code; restore VERIFY | F,L; backup XML |
| Share PNG/caption | Intentional Share | Device | cache/shared_images; chosen app | Public race/profile content | local; recipients independent | Clear storage; cannot erase recipients | Android/chosen recipient | User-directed sharing | Optional | Recipient controls onward transport | Public data; no private UID/email | User-initiated sharing exception candidate | High code; asset rights blocked | CaptureShare.kt; DeepLink.kt |

## SDK/service inventory

| SDK/service | Why present / actual initialization | Data and storage | Optionality / policy coverage |
|---|---|---|---|
| Firebase Auth 23.2.0 | Firebase provider initializes SDK; CommunityAuthRepository uses email/password or Google credential | Credentials, UID, provider/auth metadata in Auth; no custom Firestore email/name/photo copy | Account optional; privacy sections 1,4,7; Google profile reference clarified |
| Firestore 25.1.2 | Community repositories, public queries + owner-private listeners | UGC, ownership, safety, consent, private votes; SDK cache | Browsing public; writes account/consent-required; privacy 1,3,4,6,7 |
| Realtime Database 21.0.0 | FirebaseRepository explicit HTTPS instance; persistence enabled | Public BFF data, SDK request metadata, possible authenticated request context; no custom account subtree found | Core data; privacy 4,6; production RTDB rules not source-controlled here |
| Functions 21.1.0 | asia-southeast1 callable client; Python trusted runtime | Auth context and validated payloads; Firestore writes; server access logs | Optional Community actions; privacy 1,4,6,7 |
| Crashlytics 19.4.0 | Default automatic initialization/collection; no production disable flag or toggle | Crash metadata; fixed code-only RTDB breadcrumbs; no setUserId or content-bearing custom keys/nonfatal API left | Default required diagnostics; privacy 1,4,6 now explicit |
| Installations 18.0.0 / Sessions 2.0.8 / DataTransport | Transitive Crashlytics infrastructure, visible in resolved runtime graph | Pseudonymous installation/session/reliability information; not anonymous merely because no account attached | Included diagnostics; privacy technical identifiers expanded |
| Measurement connector 20.0.1 | Transitive Crashlytics hook | Presence does not establish Analytics event collection; no Analytics/measurement implementation SDK | Do not declare connector absent, or call diagnostics “no tracking” |
| Credential Manager 1.3.0 / Google ID 1.1.1 / Play Services | Only on Google sign-in action; no automatic account selection | Google credential token passed to Auth; clearCredentialState on sign-out; no custom token persistence/logging | Optional sign-in; privacy 1,4 |
| Play Integrity 1.3.0 / core-common 2.0.3 | Firebase Auth transitive abuse-protection dependencies | Auth attestation/security context; exact Google handling requires version review | Not advertising or a new RaceDash attestation feature |
| reCAPTCHA 18.6.1 | Transitive Firebase Auth dependency; provider configuration determines activation | Anti-abuse signals may include IP/device/integrity/interactions; exact older SDK and enabled provider behavior unverified | Privacy provider disclosure added; release blocker for exact data/sharing review |
| Coil 2.6.0 / OkHttp 4.12.0 | Compose image requests; no body logger configured | Public media URLs/network metadata and image cache | Media optional by surface; privacy providers/cache wording |
| DataStore / WorkManager / Glance | Local settings, scheduled reminders, widgets | Preferences, public schedule work inputs, chosen team/driver | No custom cloud upload; backups separate |

Absent in direct declarations **and resolved release runtime graph**: Firebase Analytics, Google Mobile Ads/AdMob, Meta/Facebook, AppsFlyer, Adjust, Mixpanel, Amplitude, Sentry, Firebase Performance Monitoring, Firebase Messaging. The inherited C2DM/GSF permissions do not demonstrate FCM push reminders. Current Firebase SDK documentation mentions callable FCM-token handling; no Messaging SDK/token retrieval/storage exists in RaceDash. **VERIFY pinned SDK behavior**, not a claim of zero Google infrastructure data.

## Draft Play Console Data Safety

T's definitions cover off-device transmission, not only custom databases. Processor-only transfers can qualify for a sharing exception if the provider acts on developer instructions. Intentional public UGC and user-directed shares have separate exceptions. **No blanket shared=no**: validate contracts, linked Firebase integrations, recipient purposes and the reasonable public-posting expectation. Independent media/data services have not been proven processor-only.

In this table, **Y** = proposed yes; **V** = verify; **P** = processor exception candidate, not a final no. UGC sharing is conservatively Y until the public/user-initiated exception is validated. All proposed categories need final Console review.

| category | collected | shared | required_or_optional | purpose | ephemeral_or_retained | encrypted_in_transit | user_deletion_available | evidence | confidence |
|---|---|---|---|---|---|---|---|---|---|
| Personal info / Email address | Y | P | Optional account | Account management/security | Retained | Y | Auth deletion; provider lag | A,D,P | High |
| Personal info / Name | Y (username; Google profile fields V) | Y for public handle; P for private provider profile | Optional account | Account management/functionality | Retained | Y | D; public anonymous marker | A,C,D | High handle; medium Google |
| Personal info / User IDs | Y | Y public ownership; P private processing | Optional account | Account management/functionality/fraud/security | Retained | Y | D public/private erasure | A,C,S,D | High |
| App activity / Other user-generated content | Y | Y public posts pending exception; P reports/archive/private viewing notes | Optional posts/reports/viewing notes | Functionality/safety | Retained | Y | Own removal/account cleanup | C,S,D | High |
| App activity / App interactions | Y for votes, consent, blocks, race identifiers, watch dates/modes and queue timestamps; diagnostic session scope V | P; external request inference V | Optional account actions and private race tracking; default sessions | Functionality/security; diagnostics analytics-purpose classification V | Retained | Y | D for account actions; SDK session deletion separate | C,S,F | Medium |
| Personal info / Other info | Y if report text/moderation metadata applicable | P | Optional/conditional | Safety/security/account management | Retained; operator schedule needed | Y | D; any independent legal hold must be explained | S,D | Medium category mapping |
| App info/performance / Crash logs | Y | P | Required current default | App stability; Console “Analytics” purpose may apply even with no Analytics SDK | Retained | Y | No account mapping; provider retention | F,G,P | High presence |
| App info/performance / Diagnostics | Y | P | Required default | Stability/security; purpose V in Console | Retained | Y | Provider retention; not account-linked | F,G,P | Medium exact version |
| Device or other IDs | Y | P; independent provider IP sharing V | Required diagnostics/network; Auth optional | Stability/functionality/security | Retained/provider | Y | Account IDs D; installation IDs not mapped | F,A,P | Medium |
| Photos and videos / Photos | V Google photo-reference metadata only; no user upload feature | P if applicable | Optional Google method | Account management | Provider retained | Y | Auth deletion, not Google profile | A,G | VERIFY |
| Approximate location | V; no location permission, no RaceDash IP geolocation code | V provider inference | No location feature | Only if actual provider processing makes category applicable | V | Y | Provider handling V | Merged manifest; network paths | VERIFY |

No evidence of contacts, precise location, microphone/audio recordings, SMS, call logs, health, financial/payment information or advertising-ID collection by RaceDash. Driver/car/circuit images and historic sporting records are public third-party content, not a user-photo-upload feature. Do not declare location/financial categories solely because a generic SDK can support them.

Account-deletion answer: **in-app path exists; external path BLOCKED until the public deletion resource and real contact are configured/deployed/verified**. Do not submit a placeholder URL or claim the deletion badge is ready.

### Authentication anti-abuse signals: unresolved release check

[Google's reCAPTCHA Android disclosure](https://docs.cloud.google.com/recaptcha/docs/disclosure-requirements-android) lists device/application/security and interaction signals, including installed-app information and device identifiers. This is latest general SDK guidance; **it is not proof that pinned 18.6.1 in RaceDash receives every listed signal**. [Identity Platform integration](https://docs.cloud.google.com/identity-platform/docs/recaptcha-enterprise) describes provider-controlled activation. Production protection configuration and a safe test-environment Auth network review are required; no speculative removal of Auth protection or SDK upgrade was made.

| data | source | generated_where | stored_where | public_or_private | retention | deletion_path | processor | purpose | required_or_optional | encrypted_in_transit | Play_Data_Safety_category | proposed_Play_answer | confidence | evidence |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Auth abuse-protection device/app/integrity/interaction signals | Auth-dependent reCAPTCHA/Play Integrity | SDK/provider | Provider service, exact fields/config unverified | Private provider | VERIFY; not proven ephemeral | Provider handling, not Community cleanup query | Google | Fraud prevention/security | Conditional on enabled Auth protection | HTTPS | Device or other IDs; App activity/App interactions; Installed apps applicability VERIFY | Collected/shared exact answers BLOCKED pending config/version review | Medium presence; unverified payload | Runtime graph; official reCAPTCHA/Identity Platform docs above |

Draft Play addition: **App activity / Installed apps: VERIFY** collected/shared/retention and exact enabled version behavior; optional account/conditional anti-abuse, security purpose, HTTPS, provider deletion path unverified. Do not answer no from manifest permissions alone. Existing no-Analytics/no-ads statements do not imply absence of security telemetry.

## Retention and operational follow-up

Auth/diagnostic infrastructure retention differs from Firestore cleanup. P currently documents Auth IP retention of weeks and authentication-data live/backup deletion delay, Crashlytics retention of 90 days and RTDB infrastructure metadata for a few days unless saved longer. These are provider statements, not independently measured project guarantees. Confirm exact product configuration and current terms before submission.

No automatic TTL for reports, hidden archives, moderation events or stuck deletion jobs exists. Specify purpose, access, retention review and exception handling before launch. Normal deletion removes reports by/about the account and target-linked moderation archives/events; no legal-hold feature exists. Do not silently promise indefinite evidence preservation or immediate erasure of all provider backups.

Private Firestore caches may remain on devices that previously had access. Account deletion is server erasure; clear app storage/OS backups separately. OpenF1 cache and local database files, including the Firestore tracking cache, are excluded in both backup configurations. Custom DataStore has no email/token/UID. Managed Firebase/Google auth persistence was not changed.

The official [mobile SDK lifecycle table](https://docs.cloud.google.com/recaptcha/docs/deprecation-policy-mobile), checked 2026-11-02, marks the 18.6 family deprecated (scheduled shutdown Q1 2028). It is not yet listed as shut down. Plan a tested Firebase/Auth-compatible SDK update and verify Play acceptance before release; no untested override was added in this pass.
