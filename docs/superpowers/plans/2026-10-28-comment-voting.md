# Community comment voting and flat threads implementation plan

> **For agentic workers:** Use the subagent-driven-development workflow for the independent backend, Android state, and rules tasks; integrate and verify the discussion UI in this worktree.

**Goal:** Reddit-like comment structure in RaceDash, private trusted voting, and deterministic paginated sibling sorting with Best as default.
**Architecture:** Extend writeRaceCommunity. Store public comment aggregates and owner-private vote documents under communityAccounts/{uid}/commentVotes/{sha256(commentPath)}. Observe only votes for currently visible comments. Keep iterative thread traversal and capped visual depth. Preserve the existing safety/account-deletion architecture.
**Tech stack:** Kotlin/Compose, Firestore, Python 3.12 Firebase Functions, existing emulator suite.
**Spec:** The user's detailed request in this chat and attached Reddit screenshots (structure only).

## Global constraints
- Personal PranavSana/RaceDash feature worktree; base e6615a84f95ea00f1153d86a47dd23ea2041a89e. Preserve the dirty primary checkout.
- No new public identity, avatars, review voting, karma, awards, Hosting/billing changes, new Scheduler jobs, or unrelated UI changes.
- Best: upvoteCount DESC, voteScore DESC, createdAt ASC, ID ASC. Newest: createdAt DESC, ID ASC. Oldest: createdAt ASC, ID ASC. Apply to siblings, pages of 20.
- Logical nesting unlimited; visual indentation capped at three. All controls minimum 48dp and accessible.
- Firebase production project exactly racedash99; deploy only necessary Functions/rules/indexes after emulator tests. Migration dry-run and exact counts before apply.

## Interface contract
- CommentSort: BEST/NEWEST/OLDEST with labels Best/Newest/Oldest; new discussion defaults BEST.
- CommentVote: UP/DOWN/NONE. Callable voteComment receives only action, raceId, reviewId, commentId, vote (uppercase enum string). No client UID/counts accepted.
- Callable result: ok, reviewId, commentId, vote, upvoteCount, downvoteCount, voteScore, voteRevision.
- Public comment fields: upvoteCount/downvoteCount/voteScore (integer zero defaults), plus trusted voteRevision for optimistic reconciliation; voting never changes the content edit timestamp.
- Private vote doc ID: lowercase hex SHA-256 of the exact comment document path without leading slash. Fields: commentPath, raceId, reviewId, commentId, vote (UP/DOWN), updatedAt. NONE removes doc.
- Android DiscussionState adds sort, viewerVotes, pending vote state; expose votingState(comment) with vote/counts/busy, observeViewer(uid, visibleCommentIds), vote(comment, desired), sort(CommentSort). Per-comment writes bounded and optimistic, authoritative response reconciled; failures roll back.

## Review focus
- Rapid desired-state vote retries must be idempotent; concurrent opposing votes must serialize.
- Account deletion and voting must contend on the account lock and decrement private votes exactly once.
- Blocked/tombstone/moderated content must not leak text via semantics/copy/menu or permit voting.
- Sort changes must cancel stale pages/listeners and retain the sibling hierarchy.
- Live first-page movement must not skip/duplicate older pages or leave stale counts/voter subscriptions.

## Tasks
- [x] Backend: add transactional voteComment, initialize new comment counts; integrate bounded/idempotent vote cleanup into deletion worker; add local-emulator concurrency/auth/consent/block/membership/tombstone tests; create targeted missing-field backfill with dry-run/apply verification and tests.
- [x] Android state: typed aggregates/sort/vote result; paginated queries with deterministic ordering; sort-aware merge tests; owner-only visible-vote observers; optimistic bounded writes with rollback tests; preserve cancellation and collapse behavior.
- [x] Rules/indexes: preserve deny-all client writes, allow only owner reads of private votes; add Best/Newest sibling indexes and rules/query/privacy tests using real emulators.
- [x] UI: flat comments, local monogram, compact metadata/time, full-height subtle rails, Reply/overflow/votes, compact collapse, sort menu; preserve composer/safety flows and iterative traversal. Add focused Compose tests and theme/narrow/large-font checks.
- [x] Integrate: run backend/rules emulator suites sequentially, targeted JVM and Compose checks; debug/release/lint. Review scoped diff and update race-ratings/schema/security/verification docs.
- [x] Production: re-verify personal project/commit; dry-run and report migration counts; deploy required code/rules/indexes, apply missing-only backfill and verify; wait for READY indexes; perform controlled smoke with disposable data and cleanup, no unrelated production edits.
- Delivery (evidence recorded in the final report): personal feature commit/push without force; rebuild exact pushed debug HEAD; verify package/signature/hash and replace Desktop/RaceDash-Community-test.apk; report evidence and limitations.
