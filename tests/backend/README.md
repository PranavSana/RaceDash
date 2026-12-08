# Community emulator verification

These tests invoke the real Python callable HTTP endpoints and use Auth, Firestore and RTDB emulators. They erase the demo project's Auth/Firestore data between cases. Never run concurrently with Android/manual fixtures.

Requirements: Python 3.12, Node 20+, Java 21+, and Firebase CLI. Keep Python/Node packages outside the checkout:

```sh
python3.12 -m venv /tmp/racedash-community-tests/venv
/tmp/racedash-community-tests/venv/bin/pip install -r tests/backend/requirements.txt
npm install --prefix /tmp/racedash-community-tests/node --package-lock=false firebase-tools @firebase/rules-unit-testing firebase
ln -s /tmp/racedash-community-tests/venv functions/venv
```

The CLI's Python discovery expects `functions/venv`; remove this temporary symlink after testing. No real ADC/service-account credentials are needed or appropriate. For SDK initialization in the standalone tests, create `/tmp/racedash-community-tests/emulator-adc.json` containing only dummy credentials:

```json
{"type":"authorized_user","client_id":"emulator-only","client_secret":"emulator-only","refresh_token":"emulator-only"}
```

In a terminal with Java on PATH, start the demo project (the proxy variables avoid macOS SystemConfiguration calls after gunicorn forks):

```sh
export GOOGLE_APPLICATION_CREDENTIALS=/tmp/racedash-community-tests/emulator-adc.json
export no_proxy='*' NO_PROXY='*' OBJC_DISABLE_INITIALIZE_FORK_SAFETY=YES
/tmp/racedash-community-tests/node/node_modules/.bin/firebase emulators:start --project demo-racedash-community --config firebase.emulators.json --only auth,firestore,functions,database
```

Wait for every callable to load and **All emulators ready**, then run these sequentially in another terminal:

```sh
export GCLOUD_PROJECT=demo-racedash-community
export FIRESTORE_EMULATOR_HOST=127.0.0.1:8080
export FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099
export FIREBASE_DATABASE_EMULATOR_HOST=127.0.0.1:9000
export GOOGLE_APPLICATION_CREDENTIALS=/tmp/racedash-community-tests/emulator-adc.json
export no_proxy='*'
/tmp/racedash-community-tests/venv/bin/python -m pytest tests/backend -q
NODE_PATH=/tmp/racedash-community-tests/node/node_modules node --test tests/backend/firestore_rules.test.cjs
NODE_PATH=/tmp/racedash-community-tests/node/node_modules node --test tests/backend/comment_votes_rules.test.cjs
/tmp/racedash-community-tests/venv/bin/python -m compileall -q -x "/venv/" functions tools
```

The BFF eligibility fixture uses the existing `racedash99-default-rtdb` namespace **on localhost only**, matching the callable's configured database URL. The local RTDB rules deny client access; the trusted Admin request seeds its test data. No production read, write, deployment or scheduled task runs. Deletion scheduler stages run directly through the same trusted worker function; tests cover bounded pages, restarts, lease exclusion, injected Auth failure, backoff and retry rather than waiting for scheduled production execution.

Firestore's emulator does not enforce production composite indexes. The actual public ranking/review/comment queries run with rules and cursors; each of the 18 ranking query shapes also checks its declared composite index. Production index build/deployment status remains unverified.

For Android navigation and visual fixtures, first finish the destructive backend/rules suites, then run `python tests/backend/seed_android.py` with the same demo-only environment. This resets only demo Auth/Firestore, imports the committed historical metadata, and seeds reviews, deep/tombstone/paged comments and the public BFF snapshot in `tests/fixtures/android-bff.json` (26 October 2026, telemetry/practice omitted). It runs the trusted catalog-sync function against loopback RTDB to prepare current-season tracking fixtures. Both local RTDB namespaces are readable; writes remain denied to clients. Do not run destructive suites concurrently with device QA.

Run `./gradlew connectedDebugAndroidTest` with the Android emulator booted. `CommunityTestRunner` redirects Firebase before provider/Activity creation and disables RTDB disk persistence only in its test setup. Auth/Functions SDK HTTP emulator transport is blocked by the app's cleartext policy; account/consent/delete UI uses controlled `AccountState` fixtures, while real trusted behavior is exercised by the HTTP integration suite above. No production network-security exception is added. Optional instrumentation arguments `visual=true`, `theme=LIGHT|GREY|AMOLED|SYSTEM`, `config=<label>` save review screenshots under the target app's external `verification` directory; use only after generating the final Desktop APK.

Native runtime/keyboard sessions run separately using the same runner with `-e native true`; add `-e manual true` to keep the real Activity open for interactive QA until its external `finish-manual` marker appears. These sessions do not use Compose test-clock hooks. Notification permission is pregranted only by instrumentation.

For focused comment-voting Android integration, skip the large catalog/BFF fixture and run `python tests/backend/seed_comment_voting_android.py` with the demo/localhost environment above, then the `CommentDiscussionDataTest` and `CommentDiscussionLayoutTest` instrumentation classes. The small fixture seeds 45 root comments and two replies, plus the existing blocked-author test’s compact discussion (six roots and 27 replies). Run `CommunityPresentationTest` for the existing safety/composer/theme regressions. SDK HTTP emulator transport remains unchanged; real callable votes are exercised by Python HTTP tests, while Android verifies public queries, sort reloads, auth-gate routing and optimistic state/UI contracts.

`firebase.emulators.json` lives at the project root because current Firebase CLI versions reject rules paths outside the config directory. The earlier nested config has been replaced.

## Phase 2 private tracking

Run the dedicated ownership, schema, date and deletion-lock suite against the same demo emulator.

```sh
NODE_PATH=/tmp/racedash-community-tests/node/node_modules node --test tests/backend/tracking_rules.test.cjs
```

The Python suite also exercises the setup callable, verifies the account has no public profile, and runs the trusted account-deletion worker through viewing and queue cleanup. It includes a resumed job that reached Auth before the tracking phases were added. A stale identity without a trusted private account document cannot write tracking records.

For the authenticated Android journey, build the opt-in debug manifest and install both APKs using the API 35 emulator serial.

```sh
./gradlew -PcommunityEmulatorAuth=true assembleDebug assembleDebugAndroidTest
adb -s <api35-serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <api35-serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <api35-serial> shell am instrument -w -r \
  -e class com.sana.racedash.community.CommunityTrackingJourneyTest \
  com.sana.racedash.test/com.sana.racedash.CommunityTestRunner
```

The opt-in manifest permits cleartext for the emulator host at `10.0.2.2` for this debug build. The runner directs Auth, Functions, Firestore and RTDB to the demo project. The journey verifies real local-first Firestore writes, reconnects, waits for pending writes and reads acknowledged records from the server. It also checks signed-in offline archive results, draft recovery after a conflicting edit, and first-action account creation. Use the ordinary `assembleDebug` task without the property for the exportable APK.

## Phase 3 fan profiles

The Python fan suite uses real demo Auth and callable requests. It verifies profile replacement, concurrent privacy edits, revocation, blocking, review moderation, pagination and account deletion. The rules suite verifies that direct client collection-group reads and profile writes are denied. The cloud-mode App Check test supplies emulated Auth and expects rejection when the attestation token is missing or malformed.

After the destructive rules and callable tests, run the existing `seed_android.py` and build with `-PcommunityEmulatorAuth=true`. Run `com.sana.racedash.community.FanProfileJourneyTest` on the API 35 AVD. The journey uses the seeded demo accounts and verifies editing and revocation against the callable, Discover spoiler shielding, visitor navigation, and blocking. Set `-e visual true -e theme GREY -e config phase3` to save representative captures.

## Phase 4 fan lists, following and sharing

`test_fan_social.py` exercises private drafts, ordered race selection, stale writes, publication and withdrawal, list likes, follow/mute/block behaviour, reporting, moderation and account erasure with the real demo callables. The rules suite denies direct access to raw lists and private social edges. The cloud-mode App Check test covers both new social writes and the earlier profile mutation.

After the destructive backend suites, run the existing `seed_android.py` and build with `-PcommunityEmulatorAuth=true`. Run `com.sana.racedash.community.FanSocialJourneyTest` on an API 35 AVD. Its test accounts are fixture-only. Adding `-e visual true -e theme GREY -e config phase4` captures participant, moderation and sharing surfaces. Run the test journey before applying the specific discussion fixture, which rewrites a seeded race projection.
