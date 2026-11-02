# RaceDash pre-launch checklist

2026-11-02. **NOT READY FOR PUBLIC RELEASE.** Status means DONE (evidence exists), VERIFY (must check), BLOCKED (external/owner prerequisite), DEFERRED (deliberately outside this pass), NOT_APPLICABLE (absent current feature). A passing emulator or source check does not certify production.

## Identity and legal configuration

| status | item | evidence / next action |
|---|---|---|
| BLOCKED | [DEVELOPER LEGAL NAME] | Owner supplies real operator; frozen config untouched |
| BLOCKED | [PRIVACY/SUPPORT EMAIL] | Owner configures monitored contact; do not infer from existing OAuth config |
| BLOCKED | [GOVERNING JURISDICTION] | Owner/legal decision for distribution |
| BLOCKED | [PUBLIC PRIVACY URL] | Must be real public HTTPS, unauthenticated, non-geofenced HTML |
| BLOCKED | [PUBLIC ACCOUNT-DELETION URL] | Real working request pathway/reference to RaceDash; verified operator handling |
| VERIFY | Play developer identity/contact/address | Required verification/display varies with personal/organization/region/monetization; no identity invented |
| DONE | Canonical legal source / generated parity | Markdown/config → HTML and callable versions; tools/tests/test_legal_export.py |
| DONE | Terms/Guidelines consent version alignment | 2026-10-26.1 for both, explicit unchecked acceptance + server gate; no new obligation introduced |
| VERIFY | Final legal review | Factual engineering consistency is not enforceability/privacy-law advice |

## Hosting and links

| status | item | evidence / next action |
|---|---|---|
| BLOCKED | Finalize legal pages/contact/deletion instructions | Resolve frozen identity/URL entries first |
| DEFERRED | Deploy legal Hosting | Explicitly not authorized in this pass; --release guard refuses placeholders |
| VERIFY | Public privacy/deletion URLs | Check signed-out browser, mobile accessibility, HTTPS, no login/install/geofence required |
| VERIFY | External request operations | Verify ownership safely, use trusted deletion worker, real support coverage |
| DEFERRED | App Links assetlinks/signing | Populate only after real Play App Signing SHA-256; never authorize debug key |
| DONE | Preserve current sharing scope | SHARE_HTTPS=false, assetlinks scaffolding unchanged; no activation |

## Google Play setup

| status | item | evidence / next action |
|---|---|---|
| BLOCKED | Privacy URL and account-deletion URL fields | Must reference working final pages |
| BLOCKED | Data Safety | data-and-play-safety.md draft; exact SDK versions, provider purposes/sharing exceptions, IDs/sessions/IP, retention and deletion answers |
| BLOCKED | Target Audience | Owner/legal selects true intended ages/regions; current public UGC not cleared for child targeting |
| VERIFY | Families/child safety applicability | No age gate added; assess social/UGC duties and any guardian controls before child audience |
| VERIFY | Child Safety Standards scope | Confirm actual category/core-function scope; if applicable, published standards, feedback/CSAM process and designated contact/self-certification before launch |
| VERIFY | Content Rating | Answer actual public UGC, reporting/blocking and content accurately; no guessed rating |
| VERIFY | Ads declaration | Proposed no ads based on source/resolved runtime graph; verify final binary/listing |
| BLOCKED | App Access/reviewer instructions | Supply functioning safe test access for posting/report/block/consent; credentials via Play private channel, never repo |
| VERIFY | Developer contact/identity | Verified live account details and region-specific requirements |
| BLOCKED | Store listing IP review | Third-party team/driver/F1 art and trademarks require evidence |
| BLOCKED | Screenshot/marketing rights | In-app artwork clearance does not automatically cover advertising/store screenshots |
| DEFERRED | Submit/publish production | No Play submission, production publication or release preparation in this pass |

## Security and Community operations

| status | item | evidence / next action |
|---|---|---|
| DONE | Tracked-tree secret pattern audit | No real private key/Admin credential/signing secret found; dummy emulator config distinguished |
| VERIFY | Secret history / account key restrictions | History not scanned; audit Cloud console API restrictions/IAM before release |
| BLOCKED | Release signing/Play App Signing | No release signing identity configured or fingerprint invented |
| VERIFY | Firebase production config | Confirm actual project, OAuth providers/client IDs, runtime service account and quotas |
| VERIFY | Firestore rules/Functions/index versions | Source tests pass; deployment/build status unverified; no deploy performed |
| BLOCKED | Production RTDB rules provenance | Only test RTDB rules here; obtain/review production read/write rules |
| VERIFY | reCAPTCHA 18.6 SDK lifecycle | Official table: deprecated, shutdown Q1 2028; plan compatible tested update and verify Play acceptance |
| VERIFY | Dependency/security review | Runtime POM inventory reconciled; full advisory scan/final signed binary review still needed |
| VERIFY | Google SDK terms and desugar/source obligations | Acceptance and release artifact obligations are owner checks |
| BLOCKED | Trusted moderator/operator IAM | ADC external; prove least-privilege authorized access and denied unauthorized access in test environment |
| BLOCKED | Report staffing/escalation | Queue review, backup operator, threat/child safety/doxxing/illegal content process; no response-time promise |
| BLOCKED | Support route and privacy requests | Resolve monitored contact and verification process |
| BLOCKED | Safety/report/archive retention | No automatic expiry/legal-hold feature; define lawful justified schedules and disclosed exceptions |
| DONE | Hide/remove/restore/suspend source path | Shared Admin helpers; preview-first CLI; emulator assertions |
| DONE | Report no-action/handled record | resolve-report preserves private decision across retries |
| VERIFY | Stuck deletion monitoring | Durable jobs/backoff tested; production scheduler/alerting/ownership not proven |
| DONE | No fake production Community seed path | Fixture scripts explicitly demo-only; no production fixture writes |

## Final technical checks

| status | item | evidence / next action |
|---|---|---|
| DONE | Focused source tests/debug build/APK/device checks | Master Verification: 43 JVM, 47 backend, 68 rules, 5 legal tests; 34 selected Android executions; forced debug build/install/Desktop cmp and digest |
| VERIFY | Signed release / R8 / install | New production signed release not built or installed in this pass |
| VERIFY | Real Google/email sign-in | Emulator functions and UI fixture coverage do not prove real OAuth/app-signing configuration |
| DONE | Consent/suspension/deletion/backend safety tests | Focused demo subset: 47 passed; production destructive test: no |
| DONE | Private rules enforcement | Focused rules: 50 + 18 checks passed |
| VERIFY | Full deletion acceptance in isolated release environment | Multi-page/Auth failure/votes verified in demo; test actual release-config workflow before launch |
| DONE | Report/block/consent/account confirmation UI fixtures | 34 selected Android executions across normal/320dp at 2x/three themes; real-account configuration smoke remains separate |
| VERIFY | Notifications | Planner tests/source review; test delivery + denied/revoked permission on distribution build |
| VERIFY | Deep links/widget intents | Focused parser/intent checks; recheck distribution host/signing only after App Links authorization |
| VERIFY | Share Cards | Source path/grants reviewed; final device recipient smoke and asset rights approval |
| VERIFY | History/current season | Focused history tests/navigation only; no broad data regression pass |
| VERIFY | TalkBack/Switch Access/large text | Record tested configurations; human assistive-technology pass still required |
| VERIFY | Backup/restore and offline cache erasure | Preferences/cache disclosure/source review; no restore experiment |
| DONE | No Firebase/BFF deployment | Source-only changes; production unchanged |

## Current non-applicable items

| status | item | evidence |
|---|---|---|
| NOT_APPLICABLE | Refund policy / hidden fees | No billing/payment/subscription/donation path; reassess before monetization |
| NOT_APPLICABLE | Cookie banner/policy | Static site; no nonessential tracking; reassess if analytics/ads/tracking added |
| NOT_APPLICABLE | Marketing unsubscribe | No marketing list; Auth emails transactional |
| NOT_APPLICABLE | Ads/attribution SDK configuration | No such runtime SDK; diagnostics remain disclosed |

## Every unresolved material

Mirrors every unresolved CSV row. For uncertain material: obtain permission OR replace with licensed/original material OR remove before public release. NONCOMMERCIAL_ONLY still needs NC/share-alike and distribution decisions.

| status | CSV status | material | required release action |
|---|---|---|---|
| BLOCKED | UNKNOWN | OpenF1 API sporting data | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | NONCOMMERCIAL_ONLY | Jolpica API | Resolve NC/SA applicability and underlying rights; obtain commercial permission OR replace OR remove |
| BLOCKED | UNKNOWN | Historical 1950–2022 archive | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | Current calendar/results and official standings snapshots | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | Profile facts | Owner review factual extracts/database rights; do not reuse source images/text without permission |
| BLOCKED | PERMISSION_REQUIRED | Driver photos | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Car photos | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Sakhir | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Jeddah | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Austin | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Baku | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Catalunya | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Hungaroring | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Interlagos | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Kuala Lumpur | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Las Vegas | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Lusail | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Madring | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Melbourne | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Mexico City | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Miami | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Monte Carlo | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Montreal | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Monza | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Shanghai | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Silverstone | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Singapore | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Spa-Francorchamps | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Spielberg | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Suzuka | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Yas Marina Circuit | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2026:Zandvoort | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Yas Marina Circuit, 2024:Yas Marina Circuit, 2025:Yas Marina Circuit | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Melbourne, 2024:Melbourne, 2025:Melbourne | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Spielberg, 2024:Spielberg, 2025:Spielberg | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Sakhir, 2024:Sakhir, 2025:Sakhir | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Baku, 2024:Baku, 2025:Baku | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Spa-Francorchamps, 2024:Spa-Francorchamps, 2025:Spa-Francorchamps | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Interlagos, 2024:Interlagos, 2025:Interlagos | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Montreal, 2024:Montreal, 2025:Montreal | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2024:Shanghai, 2025:Shanghai | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Imola, 2024:Imola, 2025:Imola | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Silverstone, 2024:Silverstone, 2025:Silverstone | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Hungaroring, 2024:Hungaroring, 2025:Hungaroring | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Monza, 2024:Monza, 2025:Monza | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Suzuka, 2024:Suzuka, 2025:Suzuka | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Las Vegas, 2024:Las Vegas, 2025:Las Vegas | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Mexico City, 2024:Mexico City, 2025:Mexico City | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Miami, 2024:Miami, 2025:Miami | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Monte Carlo, 2024:Monte Carlo, 2025:Monte Carlo | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Zandvoort, 2024:Zandvoort, 2025:Zandvoort | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Lusail, 2024:Lusail, 2025:Lusail | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Jeddah, 2024:Jeddah, 2025:Jeddah | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Singapore, 2024:Singapore, 2025:Singapore | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Catalunya, 2024:Catalunya, 2025:Catalunya | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit image: 2023:Austin, 2024:Austin, 2025:Austin | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Circuit outline fallback URLs | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_alpine_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_aston_martin_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_aston_martin_dark.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_audi_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_audi_dark.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_cadillac_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_cadillac_dark.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_ferrari_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_haas_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_mclaren_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_rb_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_red_bull_racing_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_williams_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_mercedes_color.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | team_logo_mercedes_dark.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_alpine_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_alpine_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_aston_martin_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_aston_martin_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_audi_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_audi_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_cadillac_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_cadillac_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_ferrari_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_ferrari_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_haas_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_haas_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_mclaren_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_mclaren_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_mercedes_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_mercedes_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_rb_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_rb_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_red_bull_racing_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_red_bull_racing_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_williams_black.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | constructor_williams_white.webp | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | PERMISSION_REQUIRED | Share Card renderings | Obtain permission OR replace with licensed/original material OR remove before public release |
| BLOCKED | UNKNOWN | Google G sign-in mark | Confirm supplied asset provenance and final button against current pre-approved Google sign-in assets before release |
| BLOCKED | UNKNOWN | RaceDash launcher and wordmark assets | Owner confirm original authorship and trademark clearance OR replace |
| BLOCKED | UNKNOWN | Resolved runtime dependency inventory | Verify Google SDK agreement acceptance and final binary notices; preserve supplied notices before public release |
