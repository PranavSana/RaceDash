# Community production setup — 27 October 2026

Production project: `racedash99`. Implementation base: `c61b9f0` on
`feat/race-ratings-community`, preserving the newer remote setup commit after
the morning verification at `41e2971`.

## State and deployment

- Billing was already enabled on the user-specified personal account. An active
  Free Trial was verified; no full paid-account upgrade was performed.
- The existing `(default)` Firestore database is Standard/Native in
  `asia-southeast1`, with the free tier and deletion protection enabled.
- The committed rules and indexes were redeployed. All 21 composite indexes and
  the three deletion collection-group field indexes are READY. Review/comment
  body indexing exemptions remain in place.
- Seven Python 3.12 Functions are ACTIVE in `asia-southeast1`:
  `claimCommunityUsername`, `acceptCommunityTerms`, `writeRaceCommunity`,
  `communitySafety`, `deleteRaceDashAccount`, `processCommunityDeletions`, and
  `syncCommunityCatalog`. Minimum instances remain zero; maximum is one per
  function. These limits do not impose a spending cap.
- Exactly two Scheduler jobs are enabled: deletion recovery every five minutes
  and BFF catalog sync every thirty minutes, both UTC. Both returned HTTP 200.
  Scheduled endpoints require the runtime service account's OIDC identity.
- Newly enabled dependencies: Cloud Functions, Cloud Build, Artifact Registry,
  Cloud Run, Cloud Scheduler, and Eventarc. Existing services were preserved.
- Artifact Registry's `gcf-artifacts` repository in Singapore has an active
  one-day image cleanup policy to limit retained deployment storage.

## Identity and deployment fixes

The default Compute service account lacked build permissions. It now has
`roles/cloudbuild.builds.builder`, following the
[documented build-account fix](https://cloud.google.com/functions/docs/building).
Running Functions use `community-runtime@racedash99.iam.gserviceaccount.com`
with `roles/datastore.user`, `roles/firebaseauth.admin` (including account
deletion), and `roles/firebasedatabase.viewer` (BFF reads only). No service-account
key was created. Existing project IAM bindings were preserved.

After the failed initial creations, the five callable Cloud Run services lacked
invocation bindings. They now allow `allUsers` to reach the callable transport;
the handlers still authenticate Firebase ID tokens and enforce consent,
ownership, eligibility, restrictions, and transactions. Both scheduled services
remain restricted to the runtime identity. Firestore client writes remain denied.

Email/Password and Google providers were already enabled. The existing laptop's
debug SHA-1 and SHA-256 were registered, generating the Android OAuth client for
`com.sana.racedash`. The checked-in public SDK config includes Android and web
OAuth client IDs. The APK built from `41e2971` has no web-client-ID resource, so
Google Sign-In needs a later rebuild. Anonymous browsing and Email/Password do
not depend on that missing resource. No APK was rebuilt in this pass.

## Data and verification

The catalog was already populated: 1,079 legacy races (1950–2022), 70 OpenF1
races (22/24/24 for 2023/2024/2025), and 18 completed 2026 BFF GPs, across 77
season documents. No backfill was reapplied. The legacy dry-run prepared all
1,079 records without connecting to Firebase. Current-season calendar/session
states and published GP classification availability were checked against RTDB.
Upcoming rounds 19–23 are absent from Community; non-GP sessions are ineligible.
The scheduled sync uses the existing metadata-only upsert and preserves totals.

All 18 anonymous ranking query shapes succeeded against production, as did the
review and threaded-comment query shapes. Private collections and non-completed
race queries were denied. A small disposable-account smoke exercised email
signup, username claims, consent rejection/acceptance, upcoming-race rejection,
rating/review creation, rating edits/deletion and totals, comments/replies,
reporting, blocking/unblocking, denied forged direct writes, and recent-auth
deletion requests. The scheduled deletion worker advanced only the disposable
jobs; remaining phases were completed with the same worker code for those UIDs.
Disposable accounts, private records and discussion data were removed; the
race's original aggregates were retained. No real-user deletion test was run.

Python compilation, the SDK-config self-check, and `git diff --check` passed.
The earlier Android/emulator/build/visual campaign was not repeated. No Hosting,
legal-site, Play Console, BFF source, or main-branch deployment was performed.

The previous public-loading error was not reproducible at this audit's first
read: the database, rules, indexes, and catalog were already present and anonymous
queries worked before this pass changed production. The original SDK exception
is unavailable, so its historical cause cannot be asserted. The confirmed
remaining gaps were disabled Functions/runtime APIs, missing build/runtime
permissions, and missing callable invocation bindings, all addressed above.

Low development traffic should fit no-cost quotas; Functions, builds, image
storage, Firestore, RTDB, network transfer, and Scheduler can still consume trial
credit. Two jobs fit the three-job Scheduler allowance if it is otherwise unused;
outside that allowance they total US$0.20/month before credits. See
[scheduled-function pricing](https://firebase.google.com/docs/functions/schedule-functions)
and [Firebase pricing](https://firebase.google.com/pricing). No load test or
repeated historical import was performed. Real Google-provider sign-in remains
unverified until an APK containing the OAuth configuration is used.
