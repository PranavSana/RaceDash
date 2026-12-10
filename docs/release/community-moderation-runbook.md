# RaceDash Community moderation operations

Reviewed 2026-11-02. **PRE-LAUNCH OPERATIONAL BLOCKER:** source tooling exists and emulator behavior is verified; real operator IAM, staffing, private evidence handling, retention schedule and a working support route are not provisioned or proven by this audit. No production reports/accounts were touched.

## Trusted operator path

Use tools/moderate_community.py with the Functions Python dependencies installed outside the APK/repo. It imports shared community_safety helpers without importing main.py or deploying Functions. Use externally supplied ADC for a least-privilege authorized Google Cloud principal and the explicit project ID. IAM authorizes Admin SDK access; an --operator string is audit metadata, **not authentication**. No app-supplied admin flag, password or claim authorizes this tool.

Do not commit service-account JSON, copy credentials into the APK, or grant public clients Admin SDK access. Firestore client rules deny private report/archive/event/job access and all public Community writes; it allows validated owner writes to private viewing and queue documents. Admin tooling deliberately bypasses client rules. Verify authorized access and unauthorized denial in a nonproduction project before launch. Restrict who may run this CLI and who may read its terminal output.

Examples below use the demo project and are illustrative. All mutations preview unless --apply is present; --apply requires --operator and --reason. Do not substitute a production project during testing.

~~~sh
python tools/moderate_community.py --project demo-racedash-community reports --limit 25
python tools/moderate_community.py --project demo-racedash-community reports --limit 25 --after REPORT_ID
python tools/moderate_community.py --project demo-racedash-community inspect-report REPORT_ID
python tools/moderate_community.py --project demo-racedash-community hide-review RACE_ID REVIEW_ID
python tools/moderate_community.py --project demo-racedash-community hide-comment RACE_ID REVIEW_ID COMMENT_ID
python tools/moderate_community.py --project demo-racedash-community suspend TARGET_UID
python tools/moderate_community.py --project demo-racedash-community resolve-report REPORT_ID --decision no-action
~~~

After reviewing a preview, the same command with global --apply --operator OPERATOR_ID --reason REASON executes the action. Never put passwords, tokens, email addresses, illegal imagery or a copy of the report's private text in the reason/operator argument.

## Triage and target resolution

1. List newest reports; nextCursor pages through the queue. The list includes resolved records too: inspect status and don't repeatedly action an already resolved case. No notification/alerting or automatic escalation worker exists.
2. Resolve report fields: reporterUid, targetUid, targetType (user/review/comment), targetPath, reason, details, createdAt, status. These identifiers come from validated server resolution, not an untrusted client assertion. Client-supplied targetUid must match the content author.
3. inspect-report reads the current target and, for content, the private moderation archive. A missing target can mean deletion/earlier action; do not recreate it. User reports point at communityUsers/{uid}. Account suspension/deletion state is visible in the preview of the user action. Existing moderation events are private communityModerationEvents records; inspect authorized records by targetUid/contentPath using trusted tooling/Console when prior context is needed.
4. Prioritize credible threats/imminent harm, child exploitation/endangerment, exposure of personal information, targeted harassment and illegal content. Avoid copying harmful material to personal devices; follow a legally reviewed emergency/evidence-preservation escalation process. Do not download or redistribute illegal material. The owner must arrange specialist escalation and applicable reporting duties before launch.
5. Evaluate the target and surrounding thread, prior action and whether restoration is safe. A report is an allegation, not proof. Disagreement about a race rating alone is not misconduct.

Available report categories exactly match the app/server: harassment, hate, violence, sexual, privacy, spam, impersonation, ip, illegal, other. Minors/threats/doxxing are handled within those categories. Spam/manipulation/report abuse or moderation evasion can use the relevant category/other; no automated detection is claimed.

## Actions and effects

| action | mechanism | effect / limits |
|---|---|---|
| No action | resolve-report --decision no-action | Records private reason/operator/time, changes report status to resolved; does not change content/account |
| Action taken | Apply hide/remove/suspend first, then resolve-report --decision action-taken | Records outcome only; report resolution does not perform the underlying action |
| Hide review/comment | hide-review / hide-comment | Blanks public text/name; archives original fields privately; hidden review rating removed from totals |
| Restore hidden content | restore-review / restore-comment | Restores archived fields/ratings; rejects erased content/deleting or absent Auth account; preserve any separate suspension |
| Permanently remove content | remove-review / remove-comment | Anonymous structural tombstone; archive deleted; rating removed; other users' replies remain; not reversible through restore |
| Restrict posting | suspend UID | suspended=true in owner-private account; trusted callable denies new ratings/comments/edits/votes and consent/username setup |
| Restore posting | unsuspend UID | Clears suspension; current consent and normal ownership/block/eligibility gates still apply |
| Verified external deletion | delete-verified-account UID --verified-request PRIVATE_CASE_REFERENCE | Requires independently verified ownership; same durable cleanup job; no merely email-matching guess |
| Inspect/retry deletion | deletion-status UID / deletion-retry UID | Read private phase/errors; retry only after examining failure; leases exclude overlapping workers |

No separate warning system, automated content classifier, per-feature restrictions, appeal portal or moderation dashboard exists. Do not promise these. Public Community is readable without sign-in; suspension preserves browsing/reporting/account-management paths. Blocking is a personal filter and bidirectional interaction restriction, **not a confidentiality boundary** for public content.

## Audit and privacy discipline

- Give each mutation a minimal meaningful reason and operator identity. Hide/remove/suspend/restore actions write private moderation events; resolve-report stores its decision on the report. Retrying an already resolved report preserves the first decision. Correct a mistaken decision through an authorized, reviewed operational correction; don't silently overwrite history.
- The CLI report/inspection/content preview prints private content to the operator's terminal as necessary for review. Use a protected workstation; disable terminal recording and avoid CI/public logs. Do not export broad collections. App/Functions logs must not contain reporter identity, tokens or report details.
- Reports are not readable by the target or ordinary clients; block lists are owner-private. A user can report without renewed posting consent. Do not expose the reporter when communicating a moderation outcome.
- Content restoration requires a saved archive; permanent erasure is not restorable. Hiding preserves a private copy; it is not deletion. New posting into hidden reviews/hidden parents is rejected server-side.
- Account deletion removes reports by/about the user and target-linked moderation copies/events, along with incoming/outgoing blocks. No legal-hold mechanism exists. Decide applicable evidence retention and any disclosed exception with the owner/legal adviser before using the service publicly.
- Set an operator review cadence, backup operator, retention/disposal schedule and access reviews. There is no public response-time promise; monitor the actual queue and act according to severity.

## Deletion failure handling

The app requires recent Auth (within 300 seconds) and explicit confirmation. Once accepted it signs out and locks new writes; the five-minute scheduler processes bounded pages, with ten-minute leases and thirty-minute error backoff. Cleanup may take an hour or longer; a busy queue/service failure can extend this. There is no hard completion SLA.

Inspect deletion-status and lastError (exception class only). Retry after correcting the actual issue; do not remove the lock or delete Auth first. The worker erases private viewings and the Watch later queue before removing Auth. Auth deletion is last, treats UserNotFound as success, and retries safely after a failed final Firestore commit. On completion both account lock and job are removed. For externally verified requests use the same worker; do not manually bulk-delete collections.

Emulator evidence: consent/suspension, hidden-content scrubbing/restoration, report privacy, block directions, CLI previews/decisions, 28-comment multi-page deletion, interrupted Auth failure, lease exclusion and vote aggregate cleanup are exercised by focused tests. Production IAM/scheduler/index deployment, staffing, support and monitoring remain launch checks.

## Fan profiles and cross-race reviews

Profiles accept driver codes, constructor IDs and up to three approved completed Grands Prix. Use **Report user** for profile concerns. The existing suspend action hides profile additions and blocks new publication while permitting the owner to remove published fields or revoke statistics. Existing review moderation still uses hide, restore and remove. Recent reviews and author pages query written reviews only and also check hidden, deleted and account-deletion state. The two feeds exclude content across a signed-in block in either direction. Anonymous users can browse public content.

Deploy the two `reviews` collection-group indexes and wait for both to finish building before making the new read callable available. Keep the client rules scoped to each completed race. Verify the runtime service account can query collection groups and read profile, block and viewing projections. The new mutation enforces Firebase App Check in the cloud. Register the intended Android signing certificates with Play Integrity, verify the configured install channels in staging and check attestation metrics before exposing profile editing. Keep debug tokens in approved non-production environments. Inspect the race eligibility and moderation checks with known public, hidden, removed and blocked accounts in staging. These are release steps and require an approved rollout. [Firebase Play Integrity setup](https://firebase.google.com/docs/app-check/android/play-integrity-provider) · [Callable enforcement](https://firebase.google.com/docs/app-check/cloud-functions)

## Race lists and following

The list detail menu exposes **Report list** and **Report user**. List reports use the App Check protected social callable, and the existing private reports inbox records the list path and author. Operators can run `hide-list`, `restore-list` or `remove-list` in the moderation CLI with the same explicit project, reason, operator and preview/apply controls. Inspect-report exposes a private archive when present. Hide removes the title, description and race IDs from the stored projection and removes the list from all public surfaces. Restore returns the original content as a private draft. The author must choose to publish again. Remove drops the text immediately and queues bounded like cleanup. Minimal tombstones prevent stale create retries until account erasure.

Suspension withdraws an author’s lists from visitor reads and prevents publication. The owner can withdraw or delete previously published lists. Signed-in blocks suppress profile and feed content in both directions. Muting affects the follower’s feed only. The feed queries current public sources, so it has no replicated content to purge. List likes and following identities stay private. Account deletion purges inbound/outbound follow edges, the author’s lists and their likes, the user’s likes on other lists and list moderation records.

Before release, build the list shelf and collection-group indexes, register the distribution signing and install channel for App Check, and verify moderation actions and the scheduled cleanup job in staging. Live Play Integrity and IAM should be verified in the approved target environment. [App Check callable enforcement](https://firebase.google.com/docs/app-check/cloud-functions)

### Consolidated rollout

Follow the [Community expansion rollout](community-expansion-rollout.md) for staging gates, App Check verification and the one-week observation period before enforcing the remaining write callables.
