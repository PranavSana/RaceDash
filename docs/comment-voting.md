# Comment voting, schema and security

This supersedes the original Community v1 exclusion of voting. Only comments have votes; race ratings and reviews do not.

## Public comments

Path: `communityRaces/{raceId}/reviews/{reviewId}/comments/{commentId}`.

- `upvoteCount`, `downvoteCount`: nonnegative integers, zero for pre-vote comments.
- `voteScore`: upvotes minus downvotes.
- `voteRevision`: trusted nonnegative integer incremented on each real vote transition, including account-deletion cleanup. Missing legacy revision reads as zero.
- Content, username, parentId, createdAt, updatedAt, deletion/moderation fields and childCount retain their existing meaning. Votes never mark text edited.

## Private votes and trusted mutation

Path: `communityAccounts/{verifiedUid}/commentVotes/{sha256(commentPath)}`. The lowercase SHA-256 input is the exact public comment document path without a leading slash. Only UP/DOWN records exist; NONE deletes the record.

Private fields: commentPath, raceId, reviewId, commentId, vote, updatedAt. No voter list is public. Firestore permits authenticated owner get/list/ID queries only on that owner's subcollection; all direct client writes, aggregate writes, other-owner enumeration and collection-group voter queries are denied.

`writeRaceCommunity` accepts `action=voteComment`, raceId, reviewId, commentId and vote=UP/DOWN/NONE only. It rejects client UID/aggregate fields. Firebase Auth supplies ownership. Auth validity, current legal acceptance, suspension/deletion locks, completed canonical race, exact target context, comment tombstone/moderation and review moderation eligibility and both-way blocks on review/comment authors are checked in trusted code. A deleted review remains a structural root; other users’ live comments beneath it remain votable. Vote document and aggregates commit in one retried transaction. Repeating a desired state is a no-op; switching updates both counters exactly once. Invalid/negative stored aggregates fail safely.

The SDK retries a contended transaction up to ten times. If its retry ID starves and exhausts due to ABORTED contention, the shared rating/comment mutation runner restarts once with a fresh transaction ID and bounded jitter. Validation and unrelated failures are never retried by that runner.

## Viewer state and optimistic updates

Android queries only the signed-in owner's vote document IDs for viewport-visible comments, in chunks of at most 30. Server-backed results distinguish a known NONE vote from an unloaded state; authenticated controls wait for that read. Anonymous controls use the existing participation gate.

One write per comment may be in flight. The selected arrow/upvote count update immediately; failure restores prior selection/counts. A trusted receipt bridges public-listener lag using voteRevision. After commit, old viewer-listener generations are cancelled and a fresh server read reconciles state, including another device's changes. Successful counts reorder only the affected sibling branch. Public first-page boundary changes rewind stale tail cursors while retaining/deduplicating previously seen siblings.

## Queries and hierarchy

Each parent branch has a live first page of 20 and cursor-based further pages of 20:

- Best (default): parentId equality; upvoteCount DESC, voteScore DESC, createdAt ASC, document ID ASC.
- Newest: parentId equality; createdAt DESC, document ID ASC.
- Oldest: parentId equality; createdAt ASC, document ID ASC.

Best's primary key is raw upvotes. Replies remain below their parent; every loaded sibling branch uses the active sort. Sort changes cancel prior generations/pages/cursors, preserve collapse choices and reload expanded branches. Iterative traversal avoids recursion and visual indentation stops at three levels. Collapse cancels descendant branch listeners; viewport changes cancel prior viewer-vote listeners.

Cursor pages are not an immutable ranking snapshot. Other users' changes in non-live older pages become fresh on paging/refresh; no entire discussion is downloaded to rank it.

## Account deletion

The existing leased, bounded deletion worker processes a commentVotes phase before profile/Auth deletion. Each private vote is removed transactionally with its aggregate contribution; already removed records are harmless on retries. Missing public comments require only private-record removal. Tombstone aggregates may change during cleanup; descendants and content moderation state are preserved. Legacy jobs already at profile/Auth are routed back through vote cleanup if necessary. No new Scheduler job is created.

## Missing-field backfill and rollout

`tools/backfill_comment_votes.py --project racedash99` is dry-run by default. It reports scanned/missing/partial/invalid/updated counts, filters exact public comment paths, and applies only absent fields with transaction re-reads when `--apply` is explicitly supplied. Fully legacy comments receive three zeros. Partial documents preserve existing fields and derive a missing score; malformed aggregates stop apply. Text, usernames, timestamps, parent links, moderation/tombstones and child counts are never overwritten.

Rollout: pass emulator/backend/rules and Android checks; verify personal project racedash99 and source revision; report dry-run counts; deploy only necessary Community Functions plus Firestore rules/indexes; apply backfill if needed and verify a second dry-run; wait for Best/Newest indexes to be READY; smoke-test trusted voting and public/private reads with disposable data and clean it up. Hosting, billing, catalog generation and unrelated Firebase settings are outside this rollout.

See [verification evidence](community-verification.md) for actual run/deployment results rather than treating this procedure as evidence of completion.
