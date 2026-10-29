# Unified Community race discussion implementation plan

> **For agentic workers:** Use superpowers:executing-plans to implement this scoped Android change in the existing clean feature worktree.

**Goal:** A Community race opens directly as one flat discussion page, preserving trusted comment voting and the existing review-root data model.
**Architecture:** Keep newest-first paginated review roots. Extract the existing discussion controller/dialogs and lazy thread items for reuse by both routes. Activate first-page reply listeners for viewport-visible roots; retain loaded pages while paused and cancel offscreen/collapsed listeners. Read the existing race commentCount aggregate. No backend/schema/index/rules deployment is needed.
**Tech stack:** Existing Kotlin/Compose, ViewModels and Firebase Android reads/callables; no dependencies added.
**Spec:** The user's complete 29 October pasted request and the two attached structure/density reference screenshots.

## Constraints and review focus
- Base remote 3fbbc0a33ad960a37bd3830454896a8c1106641c, personal PranavSana/RaceDash feature branch; preserve dirty primary.
- Comment Best/Newest/Oldest, transactions, private votes, consent/safety, 500-unit composer, iterative traversal and capped indentation remain shared.
- No review voting. Review roots stay newest first; make the scope of the comment sort clear.
- Offscreen/paused roots must not retain live branch/private-vote listeners or lose loaded pages on return.
- Deleted/blocked/moderated roots preserve descendants and never leak hidden text through menus or semantics.
- Header counts come from separate server aggregates, including comments deeper than the loaded pages.
- Compact own controls, header, sort and persistent Join action fit 320dp / 1.5× without clipping.

## Tasks
- [x] Add a failing real-screen test proving counts/sort/inline replies exist without a second Discussion tap; add root layout, safety and lifecycle coverage.
- [x] Add Android commentCount parsing. Extract shared controller/dialogs/lazy thread renderer; support pausing/resuming loaded discussion pages. Reuse the same row for review roots with stars and no vote controls.
- [x] Consolidate RaceCommunityScreen header, own editor controls, newest-first roots and inline lazy replies. Scope listeners to visible roots. Join routes through the existing rating/review composer. Remove normal secondary-discussion navigation.
- [x] Run relevant JVM, focused real-query/Compose/navigation/theme/narrow checks; assemble debug/release and lint. Review diff for privacy/lifecycle/count/pagination regressions. Update verification docs. No backend/rules tests or Firebase deployment unless those sources actually change.
- Delivery: guarded personal feature commit/push, rebuild exact pushed debug HEAD, verify package/signature/SHA-256 and replace Desktop/RaceDash-Community-test.apk. Record exact evidence and any limits in final report.
