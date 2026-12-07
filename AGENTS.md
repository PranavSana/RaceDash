# RaceDash Codex Setup

## Project Focus

RaceDash is a Kotlin/Jetpack Compose Android app backed by the separate
RaceDash-BFF Python updater. Prioritize Android UI, Material 3, accessibility,
testing, performance, architecture, Kotlin patterns, Gradle, notifications, and
CI checks when working in this repository.

## Tooling Preferences

- Use Context7 for current library/API documentation when the connector is
  available. Start with Jetpack Compose, Material 3, AndroidX Navigation,
  WorkManager, Glance widgets, Firebase Realtime Database, Coil, DataStore, and
  Gradle documentation as needed.
- Use Ponytail-style context discipline: keep context small, prefer targeted
  reads/searches, avoid re-reading large files, and summarize durable findings
  instead of carrying long transcripts.
- Use `rg`/`rg --files` for local discovery.
- Do not install or configure Play Store release tooling unless specifically
  requested.

## Android/UI Priorities

- Compose UI should follow the existing RaceDash visual language: premium,
  dense, race-focused, Material 3 based, and practical rather than marketing-like.
- Preserve the existing navigation model in `MainActivity.kt` and shared state
  through `DashboardViewModel`.
- Keep Firebase schema changes synchronized between the BFF payload and
  `FirebaseRepository.kt` parsing.
- Treat driver headshots, fallback states, loading states, and accessibility
  touch targets as first-class UI requirements.
- Community Phase 2 uses a per-race spoiler shield for races in Watch later
  that have no viewing log. On shielded surfaces show only race metadata and
  circuit art. Hide outcomes, scores, review excerpts, and editorial notes.
  Reveal ratings and discussion explicitly for that race during the session.
  Logging a viewing clears the shield. Keep queue removal undoable and avoid
  spoiler-bearing notifications for queued races. The global spoiler-free mode
  stays retired.
- When editing multiple Compose files, review for layout stability, text
  overflow, recomposition risk, accessibility labels/touch targets, and
  consistent Material 3 usage.

## Verification

- For normal Android changes, run `./gradlew testDebugUnitTest`.
- For compile-sensitive Android changes, run `./gradlew assembleDebug`.
- For backend changes in RaceDash-BFF, run `python3 -m py_compile bff_updater.py`
  and an appropriate dry run when data behavior changes.
- Avoid pushing or release preparation unless explicitly requested.
