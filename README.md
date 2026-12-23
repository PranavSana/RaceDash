# RaceDash

A Formula 1 companion for Android: the calendar, results, telemetry, race replays, every season since 1950, and a fan community. One app, every feature included, no ads.

RaceDash is an unofficial fan app and is not associated with Formula 1, the FIA or any team.

## What's inside

- **Home**: next event countdown, the season calendar with circuit outlines, and the finished season in numbers.
- **Races**: every race weekend from 1950 onwards, with results, schedule, telemetry and timeline.
- **Race replay**: the running order of any race since 2023, lap by lap.
- **Lap duel**: two fastest laps compared corner by corner.
- **Drivers and Teams**: standings, championship progression, career records and head to head.
- **Circuits**: every Grand Prix track, with each edition and its winner.
- **Community**: ratings, reviews, a private race diary, watch later with spoiler protection, and race lists.
- **Widgets, reminders and share cards**.

## Build

Needs JDK 21 and the Android SDK (API 36).

```sh
./gradlew :app:assembleDebug        # debug build
./gradlew :app:testDebugUnitTest    # unit tests
./gradlew :app:lintDebug            # lint
```

### Release

Copy `keystore.properties.example` to `keystore.properties`, fill in your upload key, then:

```sh
./gradlew :app:bundleRelease
```

Without that file the release build still runs but is unsigned. The bundle lands in `app/build/outputs/bundle/release/`. Work through `docs/release/prelaunch-checklist.md` before uploading.

## Where things live

| Path | What |
|---|---|
| `app/` | The Android app (Kotlin, Jetpack Compose, Glance) |
| `functions/`, `firestore.rules` | Community backend |
| `tests/backend/` | Backend and security rule tests, run against local emulators |
| `tools/` | Archive, catalogue and legal page generators |
| `legal-site/` | Generated public legal pages |
| `docs/` | Decisions, release notes and checklists |

Current season data comes from the separate RaceDash-BFF updater. Seasons from 2023 are read from [OpenF1](https://openf1.org), and 1950 to 2022 ship inside the app.
