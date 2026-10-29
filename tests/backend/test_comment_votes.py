"""Trusted comment voting and missing-field migration against local emulators."""
import concurrent.futures
import hashlib
import sys
from datetime import datetime, timezone

import pytest
from firebase_admin import auth, firestore

from conftest import call, comment, rating, CallableError, ROOT


def vote(user, review, desired='UP', comment_id='target', race_id='1998-01-gp', **extra):
    return call('writeRaceCommunity', user, action='voteComment', raceId=race_id,
                reviewId=review, commentId=comment_id, vote=desired, **extra)


def private_ref(store, uid, ref):
    key = hashlib.sha256(ref.path.encode()).hexdigest()
    return store.document(f'communityAccounts/{uid}/commentVotes/{key}')


def totals(ref, up, down):
    data = ref.get().to_dict()
    assert (data['upvoteCount'], data['downvoteCount'], data['voteScore']) == (up, down, up - down)
    assert all(type(data[key]) is int for key in ('upvoteCount', 'downvoteCount', 'voteScore'))


@pytest.fixture
def discussion(user, race):
    race_ref = race()
    owner, author, voter = user('Owner'), user('Author'), user('Voter')
    review = rating(owner, text='Review')['reviewId']
    comment(author, review, id='target')
    ref = race_ref.collection('reviews').document(review).collection('comments').document('target')
    return owner, author, voter, review, ref


def test_new_comment_initializes_integer_aggregates(discussion):
    totals(discussion[-1], 0, 0)
    assert discussion[-1].get().to_dict()['voteRevision'] == 0


def test_desired_votes_are_idempotent_switchable_and_private(discussion, store):
    _, _, voter, review, ref = discussion
    private = private_ref(store, voter['uid'], ref)
    content_updated = ref.get().to_dict()['updatedAt']
    for desired, up, down, revision in [('NONE', 0, 0, 0), ('UP', 1, 0, 1), ('UP', 1, 0, 1), ('DOWN', 0, 1, 2),
                              ('DOWN', 0, 1, 2), ('NONE', 0, 0, 3), ('NONE', 0, 0, 3), ('UP', 1, 0, 4)]:
        assert vote(voter, review, desired) == dict(ok=True, reviewId=review, commentId='target',
            vote=desired, upvoteCount=up, downvoteCount=down, voteScore=up-down, voteRevision=revision)
        totals(ref, up, down)
        assert ref.get().to_dict()['updatedAt'] == content_updated
        assert ref.get().to_dict()['voteRevision'] == revision
        record = private.get().to_dict()
        if desired == 'NONE':
            assert record is None
        else:
            assert set(record) == {'commentPath', 'raceId', 'reviewId', 'commentId', 'vote', 'updatedAt'}
            assert record == dict(commentPath=ref.path, raceId='1998-01-gp', reviewId=review,
                                 commentId='target', vote=desired, updatedAt=record['updatedAt'])
            assert record['updatedAt'] is not None
    assert not {'voterUid', 'uid', 'votes'} & ref.get().to_dict().keys()


def test_old_comment_without_fields_can_be_voted_on(discussion):
    _, _, voter, review, ref = discussion
    ref.update({key: firestore.DELETE_FIELD for key in ('upvoteCount', 'downvoteCount', 'voteScore')})
    vote(voter, review)
    totals(ref, 1, 0)


def test_concurrent_users_and_same_user_retries_match_private_records(discussion, user, store):
    _, _, voter, review, ref = discussion
    users = [voter] + [user(f'V{i}') for i in range(5)]
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda u: vote(u, review), users))
    totals(ref, 6, 0)
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda _: vote(voter, review, 'DOWN'), range(4)))
    totals(ref, 5, 1)
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda desired: vote(voter, review, desired), ['UP', 'DOWN', 'NONE', 'UP']))
    records = [private_ref(store, u['uid'], ref).get().to_dict() for u in users]
    totals(ref, sum(bool(r and r['vote'] == 'UP') for r in records),
           sum(bool(r and r['vote'] == 'DOWN') for r in records))


@pytest.mark.parametrize('desired', ['up', 'down', '', 'REMOVE', None, 1, True, [], {}])
def test_invalid_vote_rejected_without_writes(discussion, store, desired):
    _, _, voter, review, ref = discussion
    with pytest.raises(CallableError) as error:
        vote(voter, review, desired)
    assert error.value.code == 'INVALID_ARGUMENT'
    totals(ref, 0, 0)
    assert not private_ref(store, voter['uid'], ref).get().exists


@pytest.mark.parametrize('extra', [{'uid': 'forged'}, {'upvoteCount': 999}, {'voteScore': 999}, {'parentId': ''}])
def test_extra_vote_fields_rejected(discussion, extra):
    _, _, voter, review, ref = discussion
    with pytest.raises(CallableError) as error:
        vote(voter, review, **extra)
    assert error.value.code == 'INVALID_ARGUMENT'
    totals(ref, 0, 0)


@pytest.mark.parametrize('restriction', ['unauthenticated', 'stale', 'suspended', 'deleting', 'job', 'noProfile', 'noAccount', 'disabled'])
def test_voter_must_have_eligible_account(discussion, store, restriction):
    _, _, voter, review, ref = discussion
    account = store.document(f'communityAccounts/{voter["uid"]}')
    if restriction == 'unauthenticated': voter = None
    elif restriction == 'stale': account.update({'termsVersion': 'old'})
    elif restriction == 'suspended': account.update({'suspended': True})
    elif restriction == 'deleting': account.update({'deleting': True})
    elif restriction == 'job': store.document(f'communityDeletionJobs/{voter["uid"]}').set({'phase': 'reviews'})
    elif restriction == 'noProfile': store.document(f'communityUsers/{voter["uid"]}').delete()
    elif restriction == 'noAccount': account.delete()
    elif restriction == 'disabled': auth.update_user(voter['uid'], disabled=True)
    with pytest.raises(CallableError): vote(voter, review)
    totals(ref, 0, 0)


@pytest.mark.parametrize('target,flag', [('comment', 'deleted'), ('comment', 'hidden'), ('review', 'hidden')])
def test_deleted_and_moderated_targets_rejected(discussion, target, flag):
    _, _, voter, review, ref = discussion
    (ref if target == 'comment' else ref.parent.parent).update({flag: True})
    with pytest.raises(CallableError) as error: vote(voter, review)
    assert error.value.code == 'FAILED_PRECONDITION'
    totals(ref, 0, 0)


@pytest.mark.parametrize('target', ['comment', 'review'])
@pytest.mark.parametrize('direction', ['forward', 'reverse'])
def test_both_way_blocks_cover_comment_and_review_authors(discussion, store, target, direction):
    owner, author, voter, review, ref = discussion
    target_uid = (owner if target == 'review' else author)['uid']
    first, second = (voter['uid'], target_uid) if direction == 'forward' else (target_uid, voter['uid'])
    store.document(f'communityAccounts/{first}/blocks/{second}').set({'targetUid': second})
    with pytest.raises(CallableError) as error: vote(voter, review)
    assert error.value.code == 'PERMISSION_DENIED'
    totals(ref, 0, 0)


@pytest.mark.parametrize('target', ['comment', 'review'])
def test_deleting_target_authors_rejected(discussion, store, target):
    owner, author, voter, review, ref = discussion
    target_uid = (owner if target == 'review' else author)['uid']
    store.document(f'communityAccounts/{target_uid}').update({'deleting': True})
    with pytest.raises(CallableError): vote(voter, review)
    totals(ref, 0, 0)


def test_membership_and_catalog_rejected(discussion, race, user):
    _, _, voter, review, ref = discussion
    race(round=2)
    other_review = rating(user('Other'), text='Other')['reviewId']
    for args in [dict(review='missing'), dict(review=other_review), dict(review=review, race_id='1998-02-gp'),
                 dict(review=review, comment_id='missing')]:
        with pytest.raises(CallableError): vote(voter, **args)
    ref.parent.parent.parent.parent.update({'completed': False})
    with pytest.raises(CallableError): vote(voter, review)
    totals(ref, 0, 0)


def test_deletion_removes_votes_in_bounded_retryable_pages(discussion, store, monkeypatch):
    from community_safety import continue_deletion, retry_deletion, PAGE_SIZE
    _, author, voter, review, ref = discussion
    # Different comments preserve discussion structure while exercising the bounded vote page.
    for i in range(PAGE_SIZE + 2):
        comment(author, review, id=f'v{i}')
        vote(voter, review, 'DOWN' if i % 2 else 'UP', comment_id=f'v{i}')
    vote(voter, review)
    call('deleteRaceDashAccount', voter, confirm=True)
    with pytest.raises(CallableError): vote(voter, review, 'NONE')
    job = store.document(f'communityDeletionJobs/{voter["uid"]}')
    job.update({'phase': 'commentVotes'})
    import community_safety
    original = community_safety.remove_comment_vote
    def interrupted(*args):
        original(*args)
        raise RuntimeError('injected worker interruption')
    monkeypatch.setattr(community_safety, 'remove_comment_vote', interrupted)
    with pytest.raises(RuntimeError): continue_deletion(store, voter['uid'])
    assert job.get().to_dict()['lastError'] == 'RuntimeError'
    monkeypatch.setattr(community_safety, 'remove_comment_vote', original)
    remaining = len(list(store.document(f'communityAccounts/{voter["uid"]}').collection('commentVotes').stream()))
    assert remaining == PAGE_SIZE + 2
    retry_deletion(store, voter['uid'])
    continue_deletion(store, voter['uid'])
    assert len(list(store.document(f'communityAccounts/{voter["uid"]}').collection('commentVotes').stream())) == 2
    assert auth.get_user(voter['uid'])
    for _ in range(12):
        if not job.get().exists: break
        continue_deletion(store, voter['uid'])
    assert not job.get().exists
    for item in ref.parent.stream():
        totals(item.reference, 0, 0)
        assert not item.to_dict()['deleted']
    with pytest.raises(auth.UserNotFoundError): auth.get_user(voter['uid'])


@pytest.mark.parametrize('phase', ['profile', 'auth'])
def test_legacy_deletion_job_does_not_skip_vote_cleanup(discussion, store, phase):
    from community_safety import continue_deletion
    _, _, voter, review, ref = discussion
    vote(voter, review)
    call('deleteRaceDashAccount', voter, confirm=True)
    job = store.document(f'communityDeletionJobs/{voter["uid"]}')
    job.update({'phase': phase})
    for _ in range(8):
        if not job.get().exists: break
        continue_deletion(store, voter['uid'])
    assert not job.get().exists
    totals(ref, 0, 0)
    assert not private_ref(store, voter['uid'], ref).get().exists


def test_missing_field_migration_dry_run_preserves_existing_values_and_reruns(discussion, store):
    sys.path.insert(0, str(ROOT / 'tools'))
    from backfill_comment_votes import backfill
    _, _, voter, review, ref = discussion
    ref.update({'upvoteCount': firestore.DELETE_FIELD, 'downvoteCount': firestore.DELETE_FIELD,
                'voteScore': firestore.DELETE_FIELD, 'custom': {'preserve': True}})
    partial = ref.parent.document('partial')
    partial.set({'text': 'Keep me', 'upvoteCount': 4, 'downvoteCount': 1, 'updatedAt': datetime(2020, 1, 1, tzinfo=timezone.utc)})
    before, partial_before = ref.get().to_dict(), partial.get().to_dict()
    assert backfill(store) == dict(scanned=2, missing=2, partial=1, invalid=0, updated=0)
    assert ref.get().to_dict() == before
    assert partial.get().to_dict() == partial_before
    assert backfill(store, apply=True) == dict(scanned=2, missing=2, partial=1, invalid=0, updated=2)
    assert ref.get().to_dict() == {**before, 'upvoteCount': 0, 'downvoteCount': 0, 'voteScore': 0}
    assert partial.get().to_dict() == {**partial_before, 'voteScore': 3}
    assert backfill(store, apply=True) == dict(scanned=2, missing=0, partial=0, invalid=0, updated=0)
    vote(voter, review)
    assert backfill(store, apply=True)['updated'] == 0
    totals(ref, 1, 0)


@pytest.mark.parametrize('invalid', [{'upvoteCount': -1}, {'upvoteCount': True}, {'downvoteCount': 1.5},
                                    {'voteScore': '0'}, {'upvoteCount': 1, 'downvoteCount': 0, 'voteScore': 4}])
def test_migration_reports_bad_aggregates_without_rewriting(discussion, store, invalid):
    sys.path.insert(0, str(ROOT / 'tools'))
    from backfill_comment_votes import backfill
    ref = discussion[-1]
    ref.update(invalid)
    before = ref.get().to_dict()
    assert backfill(store) == dict(scanned=1, missing=0, partial=0, invalid=1, updated=0)
    with pytest.raises(ValueError, match='invalid'): backfill(store, apply=True)
    assert ref.get().to_dict() == before


def test_migration_and_voting_serialize_without_overwriting_votes(discussion, store):
    sys.path.insert(0, str(ROOT / 'tools'))
    from backfill_comment_votes import backfill
    _, _, voter, review, ref = discussion
    ref.update({key: firestore.DELETE_FIELD for key in ('upvoteCount', 'downvoteCount', 'voteScore')})
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        future = pool.submit(backfill, store, apply=True)
        vote(voter, review)
        future.result()
    totals(ref, 1, 0)


def test_author_can_vote_on_own_comment_once(discussion):
    _, author, _, review, ref = discussion
    vote(author, review)
    vote(author, review)
    totals(ref, 1, 0)


@pytest.mark.parametrize('field', ['action', 'raceId', 'reviewId', 'commentId', 'vote'])
def test_vote_requires_complete_payload(discussion, field):
    _, _, voter, review, ref = discussion
    payload = dict(action='voteComment', raceId='1998-01-gp', reviewId=review, commentId='target', vote='UP')
    payload.pop(field)
    with pytest.raises(CallableError) as error: call('writeRaceCommunity', voter, **payload)
    assert error.value.code == 'INVALID_ARGUMENT'
    totals(ref, 0, 0)


@pytest.mark.parametrize('fields', [{'upvoteCount': -1}, {'upvoteCount': True}, {'downvoteCount': 1.5}, {'voteScore': 999}])
def test_corrupt_aggregates_fail_without_private_write(discussion, store, fields):
    _, _, voter, review, ref = discussion
    ref.update(fields)
    with pytest.raises(CallableError) as error: vote(voter, review)
    assert error.value.code == 'INTERNAL'
    assert not private_ref(store, voter['uid'], ref).get().exists


def test_vote_and_account_deletion_contend_on_account_lock(discussion, store):
    from community_safety import continue_deletion
    _, _, voter, review, ref = discussion
    def attempt_vote():
        try: return vote(voter, review)
        except CallableError as error:
            assert error.code == 'FAILED_PRECONDITION'
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        attempt = pool.submit(attempt_vote)
        call('deleteRaceDashAccount', voter, confirm=True)
        attempt.result()
    job = store.document(f'communityDeletionJobs/{voter["uid"]}')
    for _ in range(30):
        if not job.get().exists: break
        continue_deletion(store, voter['uid'])
    assert not job.get().exists
    totals(ref, 0, 0)
    assert not private_ref(store, voter['uid'], ref).get().exists


def test_deletion_cleans_votes_on_tombstone_and_missing_comment(discussion, store):
    from community_safety import continue_deletion
    _, author, voter, review, ref = discussion
    comment(author, review, id='other')
    vote(voter, review)
    vote(voter, review, 'DOWN', comment_id='other')
    ref.parent.document('other').delete()
    comment(author, review, id='target', action='deleteComment')
    call('deleteRaceDashAccount', voter, confirm=True)
    job = store.document(f'communityDeletionJobs/{voter["uid"]}')
    job.update({'phase': 'commentVotes'})
    for _ in range(10):
        if not job.get().exists: break
        continue_deletion(store, voter['uid'])
    assert not job.get().exists
    totals(ref, 0, 0)
    assert ref.get().to_dict()['deleted']
    assert not ref.parent.document('other').get().exists


@pytest.mark.parametrize('before,after', [(a,b) for a in ('NONE','UP','DOWN') for b in ('NONE','UP','DOWN')])
def test_every_desired_vote_transition(discussion, before, after):
    _, _, voter, review, ref = discussion
    if before != 'NONE': vote(voter, review, before)
    result = vote(voter, review, after)
    totals(ref, int(after == 'UP'), int(after == 'DOWN'))
    assert result['vote'] == after
    assert result['voteRevision'] == int(before != 'NONE') + int(before != after)


def test_deleted_review_root_keeps_other_users_live_comments_votable(discussion):
    _, _, voter, review, ref = discussion
    ref.parent.parent.update({'deleted': True, 'authorUid': '', 'username': '', 'reviewText': '', 'hasReview': False})
    vote(voter, review, 'UP')
    totals(ref, 1, 0)
