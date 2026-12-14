# Community release gate

On 14 December 2026 a read-only Firebase inventory of `racedash99` showed that
the production Community backend predates Diary. The BFF rollover concerns
Realtime Database. Community private tracking depends on separate Firestore
rules and Cloud Functions.

- Both Android listeners use simple owner subcollection reads under
  `communityAccounts/{uid}`. Neither `viewings` nor `watchLater` was covered
  by production rules. The fallback denied both. Parent read permission does
  not grant access to subcollections. No composite index can fix this.
- The seven deployed Functions excluded `prepareRaceTracking`. New users need
  this callable to create their trusted account before saving their first
  viewing. The fan profile and social callables were also missing.
- The 23 READY composite indexes lacked the two collection-group review
  indexes and three fan list indexes in the 28-index checkout.

## Before approving a client release

With the Functions Python dependencies installed and read-only Application
Default Credentials available, run the metadata gate for the target project.

```sh
python3 tools/check_community_release.py --project racedash99
```

The gate reads the [active rules release](https://firebase.google.com/docs/reference/rules/rest/v1/projects.releases/get),
[regional Function names and states](https://cloud.google.com/functions/docs/reference/rest/v2/projects.locations.functions/list)
and [composite indexes](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.collectionGroups.indexes/list).
It never invokes a callable, reads user documents or changes Firebase. A
mismatch or incomplete fetch must stop release. Exact rule source comparison
intentionally flags comment changes for review. Function names cannot verify
the deployed code revision, IAM, App Check, or catalog metadata. Review those
and the single-field index exemptions and deletion queries separately.

## Rollout sequence after separate authorization

1. Freeze the reviewed Android repository SHA. Run the Auth, Firestore,
   Functions and Android emulator journeys for first-use setup, repeat
   viewings, offline edits, queue protection, cross-account denial and account
   deletion. Confirm the release Android signing identity has a working Play
   Integrity App Check provider before exposing fan features.
2. Confirm the Firebase project and default Firestore database. Preserve the
   current ruleset ID and source, indexes, Function revisions, service identity,
   IAM and Scheduler configuration. Check existing deletion jobs can resume
   safely. Review every planned deletion in a deployment diff and stop if
   unrelated services would change. Keep Hosting, RTDB, BFF and Auth untouched.
3. Apply only the reviewed Firestore index additions. Wait for 28 READY
   composite indexes and verify the single-field collection-group indexes
   including `fanFollowing.targetUid` and `fanListLikes.likerUid`. Preserve
   review and comment body exemptions.
4. Update the Community codebase in `asia-southeast1`. Prioritize the
   `processCommunityDeletions` worker, which must cover viewings, watchLater
   and social records before writes open. Confirm `prepareRaceTracking`
   is callable by signed-in clients. Check `syncCommunityCatalog` still has
   read-only BFF access and both schedules remain authenticated. Confirm all
   12 Functions are ACTIVE and pinned to the approved revision. Verify
   App Check on `saveFanProfile`, `readFanCommunity`, `writeFanSocial` and
   `readFanSocial`. Never disable enforcement to make a debug build work.
5. Activate the reviewed owner-only `firestore.rules` last. Re-run the
   metadata gate. Ensure no client release proceeds on a discrepancy.
   Preserve the deletion lock, race/date validation and owner-only access.
   Never widen access to work around a denied read.
6. If recovery is required, halt the client rollout, restore the saved
   Firestore rules before reverting callable access, and retain erasure
   support and indexes for records already written. Do not delete tracking
   data or restore a stale database snapshot.

An emulator pass alone cannot certify production compatibility.
