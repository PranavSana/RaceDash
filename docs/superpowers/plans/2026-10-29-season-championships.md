# Season Championships Implementation Plan

> **For agentic workers:** Use Superpowers TDD and scoped parallel tasks with final independent review. The user supplied a detailed implementation specification and authorized completion through push/APK delivery.

**Goal:** Make championship outcome and standings precede calendar/progress on the selected season page.
**Architecture:** Extend the existing archive and shared OpenF1 client into one normalized model. Independent standings state protects calendar availability.
**Tech Stack:** Existing Kotlin/Compose/JUnit/Compose runner and Python unittest; no new dependencies.
**Spec:** ../specs/2026-10-29-season-championships-design.md

## Global Constraints

Personal repository only; no main merge or force push. Historical 1950–2022 only, OpenF1 2023+. No Firebase/BFF mutations. Preserve navigation, filters, race details, three-season cache and existing themes. Notebook remains reference-only.

## Review Focus

- Missing final snapshots or invalid references must fail without fabricated champions.
- Replacement drivers absent from the final grid must retain identities in full standings.
- Active unfinished races must never become final champion snapshots.
- Network standings failure must leave the calendar reachable and retryable.
- 320dp/1.5 text and all themes must preserve competitor/points association and 48dp controls.

### Task 1: Archive standings
- [x] Add failing fixture tests for final-race snapshots, identity/champion derivation, 1957/1958 boundary, invalid references, 2023/2024 exclusion.
- [x] Extend tools/generate_historical_archive.py with additive championship schema; validate all required snapshots before writing.
- [x] Regenerate 74 existing historical JSON files from the attached archive; compare independent regeneration hashes.
- [x] Run tools/tests/test_historical_archive.py and add representative bundled assertions for 1950, 1957, 1958, 1993, 2013, 2022.

### Task 2: Normalized data and state
- [x] Add SeasonChampionship / ChampionshipStanding, parser and tests; keep CatalogSeason.championship optional for modern calendars.
- [x] Add shared-client OpenF1 championship loading with deterministic fetch fakes and tests for completed/current, identity resolution, invalid/partial rows, retry.
- [x] Wire repository and RaceCatalogViewModel independent standings flow; bound cache and refresh only selected modern season.

### Task 3: Editorial UI
- [x] Add failing Compose feature tests, then compact summary/table/tab/expansion and compact calendar progress in existing RacesScreen.
- [x] Use stable row keys, saveable tab/expansion state, semantic tabs/buttons, wrapping typography and existing theme tokens.
- [x] Verify champion versus leader, pre-1958 state, tab/expand/collapse, ordering and localized error/calendar preservation.
- [x] Run focused emulator layout checks and inspect screenshots using UI/UX Pro Max guidance.

### Task 4: Delivery
- [x] Document schema/source boundary and actual verification evidence.
- [x] Run testDebugUnitTest, assembleDebug, assembleRelease and lint; independently review scoped diff and fix real findings.
- [ ] Commit and push HEAD:feat/race-ratings-community normally after remote check; verify SHA equality.
- [ ] Rebuild debug APK at exact pushed HEAD; verify package, existing certificate, size/hash and replace Desktop test APK.
- [ ] Verify clean isolated tree and unchanged primary status/content hashes.

Implementation and pre-commit verification completed. External delivery steps (commit/push, pushed-HEAD APK rebuild and final clean-tree checks) are executed afterward and recorded in the final delivery report.
