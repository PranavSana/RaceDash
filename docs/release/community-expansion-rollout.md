# Community expansion rollout

Use the order below for the Community phases 0–4 release. Complete the backend and Android gates in staging before merging the PR. Repeat the backend sequence in production after approval. All deployment commands must name the approved target explicitly.

## A. Local fixes and regression evidence

1. Verify R1–R3 and M1, M3 and M4 with the backend, Firestore rules, Android JVM and affected API 35 instrumented suites. Include cache and signed-out shield coverage, offline archive results, rank positions, UTC date boundaries, rejected draft recovery, missing and invalid App Check tokens, and read ceilings with pagination. The test commands and demo seed sequence are in [Community emulator verification](../../tests/backend/README.md).
2. Verify the recommended and optional follow-ups in the same review. Record the local debug APK, focused native screenshots, results and any outstanding release checks in the final fixes report.

## B. Integration

3. Check the current GitHub `main` SHA against `9dbc568`. Integrate any new commits in the isolated feature worktree and rerun the suites before publishing it.
4. Use the isolated, clean integration checkout. Preserve the untracked `AGENTS.md` and other owner changes in the original checkout.
5. After authorization to publish the feature branch, open a draft PR. Keep the merge gated on the staging steps below and approved Android release checks.

## C. Staging backend, then production in the same order

6. Deploy indexes with `firebase deploy --project <target-project> --only firestore:indexes`. Wait for every new composite and collection-group index to be **READY**. Verify the actual query shapes in the target database.
7. Deploy callable and scheduler code with `firebase deploy --project <target-project> --only functions:community`. Verify the target project's `community-runtime` service account can access that project's Firestore, Auth and RTDB, and that the scheduler identity can invoke its private services. Confirm the separate instance and concurrency limits on the two public reads. Deploy functions before Firestore rules and Android so `prepareRaceTracking` is available when the user first tracks a race.
8. Register `com.sana.racedash` with Play Integrity using its **Play app-signing** SHA-256. Link the correct project in Play Console and verify the candidate's Firebase SDK configuration, including the target RTDB URL. Register generated debug tokens in the approved staging project using the App Check console. Store no debug secrets in the APK, repository, deployment output or test evidence. Revoke temporary tokens after verification. [Play Integrity setup](https://firebase.google.com/docs/app-check/android/play-integrity-provider) · [Android debug provider](https://firebase.google.com/docs/app-check/android/debug-provider)

   Observe token verification with enforcement off on the remaining write callables. If unattested compatibility needs a baseline for the newly protected read callables, collect it only in the isolated staging environment with synthetic records and an explicitly reviewed observation build. Promote the enforced code before testing staging exit and before exposing public projections in production. `readFanCommunity`, `readFanSocial`, `saveFanProfile` and `writeFanSocial` require attestation in the release configuration. The loopback demo bypass belongs to the local emulator only. Repeat with a Play-distributed internal build and confirm missing or invalid tokens are rejected in the enforced target. [Callable enforcement](https://firebase.google.com/docs/app-check/cloud-functions)

9. Deploy rules with `firebase deploy --project <target-project> --only firestore:rules`. Use the supported old app to exercise existing ratings, reviews, comments, safety and account-deletion entry points against staging. Test the list-report action through the new social callable. Confirm private diary and queue records remain owner-only.
10. Publish the updated privacy policy through approved Hosting before distributing the app. Generate the site using the approved legal configuration and verify public URLs in a signed-out browser. Complete the Play Data safety form for the shipped app and SDKs. [Legal release checks](prelaunch-checklist.md) · [Data safety draft](data-and-play-safety.md)
11. Complete the staging exit checks with disposable accounts and document the target, revision, candidate version and results.

    - Log completed races using devices or emulators set to UTC−8 and UTC+10. Prove a valid previous-day viewing works, a too-early date is rejected, and the editor retains the draft on a rejected sync.
    - Launch signed in while offline. Open archive results with no cached queue, then verify a cached Watch later entry still shields the queued race.
    - Publish a profile and a list from an Internal testing install carrying a real Play Integrity token. Check public profile/list viewing signed out and verify Following requires sign-in.
    - Report a list, hide it, then restore it as an owner-only draft. Confirm moderation and both block directions for public projections. [Moderation runbook](community-moderation-runbook.md)
    - Complete account deletion and confirm viewings, Watch later, lists, likes and follows are erased before Auth disappears.
    - Measure the Firestore read delta for one disposable profile, full-size list and Following page. Include cold and warm stats projections and a page with filtered publishers. Use a quiet staging interval, record request counts and compare per-call results with the code budgets. Check configured instance limits and scheduler latency separately. Local emulator read counters verify logic and are not production billing measurements.

## D. Android release and App Check expansion

12. Build the signed release candidate with R8 and resource shrinking. Confirm the release runtime contains Play Integrity and excludes the debug provider and loopback instrumentation. Upload to Internal testing, then install from Play to complete the attestation gate in C11.
13. Complete API 36 release cold start, manual TalkBack, the full size and font-scale matrix, and baseline widget lint in final release preparation.
14. Proceed through closed testing and the approved production rollout, for example 5%, 20% and 100%. Track Crashlytics, callable request errors and latency, scheduler recovery, Firestore reads per day, and App Check verification statuses. Keep daily counts and rates for valid, missing and invalid tokens per callable. Compare the supported Play build cohort against the baseline and investigate unexplained rejections before increasing exposure.

    In Cloud Logging, select the Community Gen 2 Cloud Run services and locate `Callable request verification` entries. The Python SDK includes the `callable-request-verification` log label and `app` status. Verify the actual log schema and INFO collection on the target revision before building a log-based metric. If the runtime records these as text, filter the message and status from the text payload. Keep report fields to service, revision, status and timestamp. Use the Firebase App Check metrics screen for the supported Firebase products and callable logs for these Python endpoints. [App Check metrics](https://firebase.google.com/docs/app-check/monitor-metrics)

15. After the release candidate has at least seven consecutive stable days of real App Check metrics and the approved rollout is stable, enable enforcement on the remaining write callables in a separate approved change. Cover `writeRaceCommunity`, `communitySafety`, `prepareRaceTracking`, `claimCommunityUsername`, `acceptCommunityTerms` and `deleteRaceDashAccount`. Verify supported older installs, first-action tracking, reporting and both app and established web-assisted account deletion. Deploy in staging first and compare the same metrics before production. If an approved client cohort regresses, pause the rollout and restore the preceding callable revision as needed. Keep the R2 read budgets and read enforcement in place.

## Release-note limitations

- Watch later spoiler protection covers Community and supported in-app results surfaces. Widgets, standings and Drivers/Teams pages can show results.
- Shared race list links use the RaceDash app link scheme. HTTPS `/list/` verification depends on the approved Hosting and Play App Signing `assetlinks.json` rollout.

The backend deployment, Auth and App Check console setup, legal publication, branch publication and merge, and release distribution are separate owner-approved operations.
