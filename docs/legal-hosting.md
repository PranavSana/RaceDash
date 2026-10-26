# Legal source, public hosting and release handoff

Source implementation only, 26 October 2026. Pages have **not** been published, URLs have not been configured in Play Console, and no production deployment or request processing was performed. All tests, builds, lint, emulator/manual/visual/Firebase verification remain deferred to Claude Sonnet at the user's request. This checklist is not compliance certification.

## Canonical documents and release blockers

`app/src/main/assets/legal/` contains `privacy.md`, `terms.md`, `community-guidelines.md`, `legal-notices.md`, `account-deletion.md`, `open-source-licences.md` and `config.json`. Native document routes are `legal/privacy`, `legal/terms`, `legal/community`, `legal/notices`, `legal/licenses`, and `legal/account-data`. Settings places Privacy & Legal after Notifications and before About. Account & data also contains blocked-user controls; the signed-in Settings Account section has the prominent confirmed Delete account action.

Fill the five centralized `config.json` values before release; these are deliberately unresolved:

| Value | Required operator decision |
| --- | --- |
| `[DEVELOPER LEGAL NAME]` | Actual operator/legal identity matching the published policy and store information |
| `[PRIVACY/SUPPORT EMAIL]` | Monitored public support/privacy/deletion mailbox; never infer a private Git email |
| `[GOVERNING JURISDICTION]` | Jurisdiction reviewed for the operator and intended distribution |
| `[PUBLIC PRIVACY URL]` | Actual public HTTPS privacy page |
| `[PUBLIC ACCOUNT-DELETION URL]` | Actual public HTTPS deletion instructions/request resource |

Config also owns the effective date and current Terms/Guidelines versions (`2026-10-26.1`). `tools/generate_legal_site.py` renders the canonical Markdown/config to `legal-site/public/` and synchronizes `functions/legal_versions.json`. Changing Terms/Guidelines versions requires coordinated app/backend publication; trusted posting rejects stale acceptance. Browsing requires no acceptance.

## Static site source

The generated pages are `index.html`, `privacy.html`, `terms.html`, `community-guidelines.html`, `legal-notices.html`, `account-deletion.html`, and `open-source-licences.html`, with local CSS. They use ordinary mobile-readable HTML with no login, geofencing, tracker, analytics or third-party asset dependency. Draft source pages expose the unresolved values so missing configuration is visible.

Generator commands below are future local preparation steps, **not commands executed by this documentation audit**:

```sh
# Draft output may contain explicit placeholders.
python3 tools/generate_legal_site.py
# Release preparation refuses unresolved values, invalid email or non-HTTPS policy URLs.
python3 tools/generate_legal_site.py --release
```

`firebase.json` sets Hosting public content to `legal-site/public` and a predeploy release-generator guard. No `.firebaserc` or Hosting project/site binding is inferred. Once the owner has filled configuration, completed Claude QA, confirmed the intended Firebase project/site and explicitly authorized publication, a future deployment can target it explicitly:

```sh
firebase deploy --project PROJECT_ID --only hosting
```

Do not treat generated HTML or a configured HTTPS string as evidence of a live URL. A later authorized release check must confirm the actual privacy/deletion URLs are publicly reachable, readable without sign-in and reflect the shipped app/operator. Google Play requires an in-app/store privacy policy and, for account-creating apps, both an in-app deletion path and an external request resource. See [User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311) and [account-deletion requirements](https://support.google.com/googleplay/android-developer/answer/13327111).

## External requests and asynchronous deletion

The external deletion page provides instructions and, after real configuration, a `mailto:` link to the monitored support address. There is no server-hosted deletion web form. Publish an operational mailbox and assign a person to receive requests, independently verify account ownership, record a private minimal case reference, and enqueue verified requests through the trusted Admin tool. Do not solicit passwords, ID tokens or raw credentials. A UID or email supplied by a requester is not proof of ownership.

In-app `deleteRaceDashAccount({confirm:true})` requires recent authentication (five minutes) and returns `{pending:true}` once a durable job is accepted. Android then signs out. Deletion is not complete at that point: the scheduler advances bounded phases every five minutes, so even a small account can take an hour or longer; large accounts, failures and backlogs take longer. Communicate accepted/queued status honestly and handle requests reasonably promptly. The operator must establish response expectations, escalation and monitoring rather than promise an unmeasured fixed SLA.

Cleanup removes authored ratings/review/comment text and identities, aggregate contributions, username/profile/reservation, private ratings/blocks/consent, associated reports/moderation records, and Firebase Auth last. Anonymous structural discussion nodes and others' replies can remain. The workflow does not erase independently saved third-party copies, provider backups/diagnostics or Android backups. See [schema and operator workflow](race-ratings.md) and [privacy source audit](privacy-audit.md).

## Required release checklist

Every item below remains an owner/release task; a source implementation is not evidence the service is configured or operating.

- [ ] Fill all five legal/contact placeholders, confirm jurisdiction/identity, and assign a monitored public mailbox. Review policy, terms, guidelines, deletion explanations and age eligibility for intended markets.
- [ ] Publish the static legal site only after explicit authorization. Use actual public HTTPS privacy/deletion URLs in config and manually set the Play Console Privacy Policy and Data deletion fields. Confirm the external email request method works operationally and identifies RaceDash clearly.
- [ ] Complete Play Console [Data safety](https://support.google.com/googleplay/android-developer/answer/10787469), including third-party SDK processing, email/user IDs, public UGC, diagnostics and identifiers where applicable. Reconcile optional/required collection, purposes, sharing definitions/exceptions, encryption and deletion answers with the shipped artifact and service-provider guidance. This audit does not supply pre-approved form answers.
- [ ] Complete account-deletion questions using the real in-app and external workflows and truthful handling/retention disclosures; assign mailbox ownership, verification, queued-job monitoring and failed-job escalation.
- [ ] Review [UGC policy](https://support.google.com/googleplay/android-developer/answer/9876937): current acceptance before posting, objectionable-content rules, in-app review/comment/user reports, blocking and ongoing moderator action. Assign a primary moderator and backup, response cadence, escalation/appeals/contact and trusted credential access. Merely shipping report buttons is insufficient.
- [ ] Complete/update the [content-rating questionnaire](https://support.google.com/googleplay/android-developer/answer/9859655) for public UGC/interactions and review the [target audience](https://support.google.com/googleplay/android-developer/answer/9867159). Do not infer suitability for children from a generic age sentence; assess any additional policies for the actual audience/features.
- [ ] Enable Google and Email/Password Firebase Auth in the intended project, choose public support identity, register actual signing SHA-1/SHA-256 fingerprints, refresh `google-services.json`, and confirm generated web OAuth client configuration. No keys/secrets in Git.
- [ ] Confirm Firestore native database location, billing/APIs, callable `asia-southeast1` region and runtime service permissions. Deploy updated Functions (including consent/safety/deletion), rules and indexes together with the matching Android schema after QA/authorization. Wait for collection-group `reviews.authorUid`, `comments.authorUid`, `blocks.targetUid` indexes and other required indexes to be ready.
- [ ] Configure/authorize Cloud Scheduler and billing for `processCommunityDeletions` (five minutes) and `syncCommunityCatalog` (thirty minutes). Runtime needs Firestore read/write, existing RTDB read and Firebase Auth user read/delete privileges. Assign deletion-job backlog/error/lease monitoring and recovery ownership. Source schedules do not create an operating service until deployed.
- [ ] Reconcile canonical legal versions, generated backend versions and Android copy before publishing. Deliberately handle any legacy development UID-keyed records; no legacy-review migration is supplied or assumed.
- [ ] Authorize any initial catalog sync/import separately; preserve current BFF eligibility and metadata-only aggregate-safe imports. No fabricated ratings or production import in this pass.
- [ ] Resolve every open [IP/licensing blocker](ip-compliance.md), including all team marks/media, data rights/commercial restrictions and the exact historical Kaggle dataset licence. Reconcile the final packaged runtime and full required software/asset notices; the source POM inventory is not a complete transitive resolution.
- [ ] Have Claude Sonnet perform the intentionally deferred tests/builds, source/security/rules/index checks, account/auth/consent/report/block/moderation/deletion failure/retry checks, legal-route/site/accessibility/theme/regression checks and actual packaged-notice reconciliation. No passing status is claimed here.

Production examples and operator commands in linked documents are instructions for a later authorized operator, not permission to run them now. No Play Store release tooling was installed or configured.
