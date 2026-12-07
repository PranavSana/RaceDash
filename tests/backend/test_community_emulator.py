"""HTTP callable integration backed by Auth, Firestore and RTDB emulators."""
import concurrent.futures
import json
import subprocess
import sys
import time
from datetime import datetime, timedelta, timezone

import pytest
import requests
from firebase_admin import auth, firestore
from google.cloud.firestore_v1.base_query import FieldFilter

from conftest import call, rating, comment, CallableError, ROOT, PROJECT


def rejected(code):
    return pytest.raises(CallableError, match='.') if code is None else ErrorCode(code)


class ErrorCode:
    def __init__(self, code): self.code = code
    def __enter__(self):
        self.context = pytest.raises(CallableError)
        self.info = self.context.__enter__()
        return self.info
    def __exit__(self, *args):
        result = self.context.__exit__(*args)
        assert self.info.value.code == self.code
        return result


@pytest.mark.parametrize('name', ['a', 'abcdefghijkl', '_', '123', ' RaceFan '])
def test_valid_username(user, store, name):
    u = user(consent=False)
    assert call('claimCommunityUsername', u, username=name)['username'] == name.strip()
    profile = store.collection('communityUsers').document(u['uid']).get().to_dict()
    assert profile['username'] == name.strip()
    assert not ({'email', 'acceptedAt', 'termsVersion', 'guidelinesVersion'} & profile.keys())


@pytest.mark.parametrize('name', ['abcdefghijklm', 'a b', 'a!', '', 1, None])
def test_invalid_username(user, name):
    with rejected('INVALID_ARGUMENT'):
        call('claimCommunityUsername', user(consent=False), username=name)


def test_username_case_insensitive_immutable_and_atomic(user, store):
    a, b = user(consent=False), user(consent=False)
    with concurrent.futures.ThreadPoolExecutor(2) as pool:
        results = list(pool.map(lambda args: username_attempt(*args), [(a, 'RaceFan'), (b, 'racefan')]))
    assert sorted(results) == ['ALREADY_EXISTS', 'ok']
    winner = a if results[0] == 'ok' else b
    assert call('claimCommunityUsername', winner, username='RACEFAN')['username'].lower() == 'racefan'
    with rejected('FAILED_PRECONDITION'):
        call('claimCommunityUsername', winner, username='another')
    assert len(list(store.collection('communityUsernames').stream())) == 1


def username_attempt(u, name):
    try:
        call('claimCommunityUsername', u, username=name)
        return 'ok'
    except CallableError as error:
        return error.code


@pytest.mark.parametrize('value', [0, 11, 1.5, True, '5', None])
def test_rating_rejects_non_halfstep(user, race, value):
    race()
    with rejected('INVALID_ARGUMENT'):
        rating(user('A'), value=value)


@pytest.mark.parametrize('value', [1, 2, 5, 9, 10])
def test_valid_rating_halves(user, race, value):
    ref = race()
    rating(user('A'), value=value)
    data = ref.get().to_dict()
    assert data['averageRating'] == value / 2
    assert data['ratingCount'] == 1


@pytest.mark.parametrize('text,valid', [('a'*500, True), ('a'*501, False), ('😀'*250, True), ('😀'*250+'a', False), ('\ud800', False)])
def test_review_utf16_boundaries(user, race, text, valid):
    ref = race()
    u = user('A')
    if valid:
        result = rating(u, text=text)
        assert ref.collection('reviews').document(result['reviewId']).get().to_dict()['reviewText'] == text
    else:
        with rejected('INVALID_ARGUMENT'): rating(u, text=text)


def assert_totals(ref, total, count, average, written=0):
    value = ref.get().to_dict()
    assert (value['ratingSumHalfSteps'], value['ratingCount'], value['averageRating'], value['writtenReviewCount']) == (total, count, average, written)
    assert value['rated'] == (count > 0)


def test_exact_aggregate_sequence_and_opaque_private_uniqueness(user, race, store):
    ref = race()
    a, b = user('A'), user('B')
    review = rating(a)['reviewId']
    assert review not in (a['uid'], b['uid'])
    assert_totals(ref, 8, 1, 4)
    rating(b, value=5)
    assert_totals(ref, 13, 2, 3.25)
    assert rating(a, value=10)['reviewId'] == review
    assert_totals(ref, 15, 2, 3.75)
    rating(b, action='deleteRating')
    assert_totals(ref, 10, 1, 5)
    rating(b, action='deleteRating')
    assert_totals(ref, 10, 1, 5)
    rating(b, value=7)
    assert_totals(ref, 17, 2, 4.25)
    assert len(list(ref.collection('reviews').stream())) == 2
    index = store.document(f'communityAccounts/{a["uid"]}/ratings/{ref.id}').get().to_dict()
    assert index == {'reviewId': review}


def test_written_review_counts_and_retry_idempotency(user, race):
    ref = race()
    a = user('A')
    for body, written in [('', 0), ('Review', 1), ('Edited', 1), ('', 0), ('Again', 1)]:
        for _ in range(2):
            rating(a, text=body)
            assert_totals(ref, 8, 1, 4, written)
    for _ in range(2):
        rating(a, action='deleteRating')
        assert_totals(ref, 0, 0, 0, 0)


def test_concurrent_rating_transactions(user, race):
    ref = race()
    users = [user(f'A{i}') for i in range(6)]
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda u: rating(u, value=7, text='Race'), users))
    assert_totals(ref, 42, 6, 3.5, 6)
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        list(pool.map(lambda _: rating(users[0], value=10), range(4)))
    assert_totals(ref, 45, 6, 3.75, 5)


def test_comments_nesting_ownership_immutable_parent_and_tombstones(user, race):
    ref = race()
    a, b = user('A'), user('B')
    review = rating(a, text='Review')['reviewId']
    for id, parent in [('root', ''), ('reply', 'root'), ('nested', 'reply'), ('deep', 'nested')]:
        comment(a, review, id=id, parent=parent)
    comments = ref.collection('reviews').document(review).collection('comments')
    comment(a, review, id='reply', parent='deep', text='Edited', action='editComment')
    assert comments.document('reply').get().to_dict()['parentId'] == 'root'
    assert comments.document('reply').get().to_dict()['text'] == 'Edited'
    for action in ('editComment', 'deleteComment'):
        with rejected('PERMISSION_DENIED'): comment(b, review, id='root', action=action)
    comment(b, review, id='survivor', parent='root')
    comment(a, review, id='root', action='deleteComment')
    comment(a, review, id='root', action='deleteComment')
    root = comments.document('root').get().to_dict()
    assert (root['text'], root['authorUid'], root['username'], root['deleted'], root['childCount']) == ('', '', '', True, 2)
    assert comments.document('survivor').get().to_dict()['authorUid'] == b['uid']
    assert ref.get().to_dict()['commentCount'] == 5
    assert ref.collection('reviews').document(review).get().to_dict()['commentCount'] == 5
    comment(a, review, id='reply')  # retry does not increment structural counts
    assert ref.get().to_dict()['commentCount'] == 5


@pytest.mark.parametrize('text,valid', [('', False), ('   ', False), ('a'*500, True), ('a'*501, False), ('😀'*250, True), ('😀'*250+'a', False)])
def test_comment_text_boundaries(user, race, text, valid):
    race()
    a = user('A')
    review = rating(a, text='Review')['reviewId']
    if valid: comment(a, review, text=text)
    else:
        with rejected('INVALID_ARGUMENT'): comment(a, review, text=text)


def test_cross_review_and_cross_race_parents_rejected(user, race):
    race()
    race(round=2)
    a, b = user('A'), user('B')
    first = rating(a, text='First')['reviewId']
    second = rating(b, text='Second')['reviewId']
    comment(a, first, id='parent')
    with rejected('INVALID_ARGUMENT'): comment(b, second, parent='parent')
    other = rating(a, race='1998-02-gp', text='Other race')['reviewId']
    with rejected('INVALID_ARGUMENT'): comment(a, other, race='1998-02-gp', parent='parent')


def test_consent_enforced_by_callable_for_every_posting_action(user, race, store):
    ref = race()
    a, b = user('A'), user('B', consent=False)
    review = rating(a, text='Review')['reviewId']
    for action in [lambda: rating(b), lambda: rating(b, text='Review'), lambda: comment(b, review), lambda: comment(b, review, parent='parent')]:
        with rejected('FAILED_PRECONDITION') as error: action()
        assert error.value.details == {'reason': 'terms-required'}
    from community_safety import LEGAL_VERSIONS
    with rejected('FAILED_PRECONDITION'): call('acceptCommunityTerms', b, **{**LEGAL_VERSIONS, 'termsVersion':'old'})
    call('acceptCommunityTerms', b, **LEGAL_VERSIONS)
    rating(b)
    comment(b, review, id='parent')
    comment(b, review, id='reply', parent='parent')
    store.document(f'communityAccounts/{b["uid"]}').update({'guidelinesVersion': 'old'})
    with rejected('FAILED_PRECONDITION'): comment(b, review, id='parent', action='editComment')
    with rejected('FAILED_PRECONDITION'): rating(b)
    # Own deletion and private safety remain available without renewed posting consent.
    comment(b, review, id='parent', action='deleteComment')
    rating(b, action='deleteRating')
    assert not {'termsVersion', 'acceptedAt'} & store.document(f'communityUsers/{b["uid"]}').get().to_dict().keys()


@pytest.mark.parametrize('changes', [dict(completed=False), dict(sessionKind='sprint'), dict(sessionKind='qualifying'), dict(sessionKind='practice'), dict(catalogSource='historical'), dict(provenance={}), dict(sourceRaceId=0)])
def test_unavailable_or_fake_catalog_rejected(user, race, changes):
    race(**changes)
    with rejected('FAILED_PRECONDITION'): rating(user('A'))


@pytest.mark.parametrize('season', [1950, 2022, 2023, 2025])
def test_trusted_completed_source_boundaries(user, race, season):
    changes = {} if season <= 2022 else dict(catalogSource='openf1', sourceMeetingKey=10, sourceSessionKey=11,
        sourceSessionEnd=datetime(season,3,9,tzinfo=timezone.utc), provenance={'schemaVersion':1,'provider':'openf1'})
    race(season=season, **changes)
    rating(user('A'), race=f'{season}-01-gp')


def test_current_openf1_projection_and_fake_unknown_historical_rejected(user, race):
    race(season=2026, catalogSource='openf1', sourceMeetingKey=10, sourceSessionKey=11,
         sourceSessionEnd=datetime(2026,3,9,tzinfo=timezone.utc), provenance={'schemaVersion':1,'provider':'openf1'})
    a = user('A')
    with rejected('FAILED_PRECONDITION'): rating(a, race='2026-01-gp')
    with rejected('NOT_FOUND'): rating(a, race='1950-99-gp')


@pytest.mark.parametrize('status,session,results,allowed', [('UPCOMING','UPCOMING',[],False),('LIVE','LIVE',[{'position':1}],False),('COMPLETED','LIVE',[{'position':1}],False),('COMPLETED','COMPLETED',[],False),('COMPLETED','COMPLETED',[{'position':1}],True)])
def test_current_bff_authority_rechecks_rtdb(user, race, status, session, results, allowed):
    race(season=2026, catalogSource='bff', sourceCalendarKey='0', sourceMeetingKey=10, sourceSessionKey=11)
    payload = {'calendar': {'0': {'round':1,'meetingKey':10,'status':status,'sessions':[{'name':'Race','status':session}]}},
               'resultsByRound': {'1': {'raceResults':results}}}
    response = requests.put('http://127.0.0.1:9000/season_2026/live_data.json?ns=racedash99-default-rtdb', json=payload, headers={'Authorization':'Bearer owner'}, timeout=30)
    response.raise_for_status()
    a = user('A')
    if allowed: rating(a, race='2026-01-gp')
    else:
        with rejected('FAILED_PRECONDITION'): rating(a, race='2026-01-gp')


@pytest.mark.parametrize('target', ['review', 'comment', 'user'])
def test_private_reporting_targets_and_validation(user, race, store, target):
    race()
    a, b = user('A'), user('B', consent=False)
    review = rating(a, text='Review')['reviewId']
    comment(a, review)
    data = dict(action='report', targetType=target, targetUid=a['uid'], raceId='1998-01-gp', reviewId=review, commentId='comment', reason='harassment', details='😀'*250)
    call('communitySafety', b, **data)
    reports = list(store.collection('communityReports').stream())
    assert len(reports) == 1
    assert reports[0].to_dict()['reporterUid'] == b['uid']
    for changes, code in [({'details':'a'*501},'INVALID_ARGUMENT'),({'reason':'bogus'},'INVALID_ARGUMENT'),({'targetUid':b['uid']},'INVALID_ARGUMENT')]:
        with rejected(code): call('communitySafety', b, **{**data,**changes})
    with rejected('UNAUTHENTICATED'): call('communitySafety', None, **data)
    with rejected('NOT_FOUND'): call('communitySafety', b, **{**data,'targetType':'user','targetUid':'missing'})


def test_block_unblock_both_directions_keep_comments(user, race, store):
    ref = race()
    a, b = user('A'), user('B')
    review = rating(a, text='Review')['reviewId']
    comment(b, review, id='existing')
    call('communitySafety', b, action='block', targetUid=a['uid'])
    assert store.document(f'communityAccounts/{b["uid"]}/blocks/{a["uid"]}').get().exists
    with rejected('PERMISSION_DENIED'): comment(b, review, id='blocked')
    with rejected('PERMISSION_DENIED'): comment(a, review, id='reverse', parent='existing')
    assert ref.collection('reviews').document(review).collection('comments').document('existing').get().to_dict()['text'] == 'A comment'
    call('communitySafety', b, action='unblock', targetUid=a['uid'])
    comment(b, review, id='allowed')


def test_trusted_moderation_aggregate_restore_audit_and_suspension(user, race, store):
    from community_safety import change_content, suspend_account, archive_ref
    ref = race()
    a = user('A')
    review = ref.collection('reviews').document(rating(a, text='Review')['reviewId'])
    comment(a, review.id)
    child = review.collection('comments').document('comment')
    for target in (review, child):
        change_content(store, target, 'hide', operator='Test moderator', reason='Safety')
        value = target.get().to_dict()
        assert value['hidden'] and value['username'] == ''
        assert archive_ref(store, target).get().exists
        assert_totals(ref, 0 if target == review else 8, 0 if target == review else 1, 0 if target == review else 4, 0 if target == review else 1)
        change_content(store, target, 'restore', operator='Test moderator', reason='Appeal')
    assert_totals(ref, 8, 1, 4, 1)
    suspend_account(store, a['uid'], True, 'Safety', 'Moderator')
    with rejected('FAILED_PRECONDITION'): rating(a)
    with rejected('FAILED_PRECONDITION'): comment(a, review.id, id='bypass')
    suspend_account(store, a['uid'], False, 'Appeal', 'Moderator')
    rating(a, text='Restored')
    change_content(store, review, 'remove', operator='Moderator', reason='Permanent')
    assert_totals(ref, 0, 0, 0)
    assert review.get().to_dict()['deleted']
    assert not archive_ref(store, review).get().exists
    events = [doc.to_dict() for doc in store.collection('communityModerationEvents').stream()]
    assert {e['action'] for e in events} == {'hide', 'restore', 'suspend', 'unsuspend', 'remove'}
    assert all(e['operator'] and e['reason'] and e['createdAt'] for e in events)


def test_moderation_cli_preview_apply_and_inspect_reports(user, race, store):
    ref = race()
    a, b = user('A'), user('B')
    review = rating(a, text='Review')['reviewId']
    call('communitySafety', b, action='report', targetType='review', targetUid=a['uid'], raceId=ref.id, reviewId=review, reason='spam')
    def cli(*args):
        result = subprocess.run([sys.executable,str(ROOT/'tools/moderate_community.py'),'--project',PROJECT,*args],capture_output=True,text=True)
        assert result.returncode == 0, result.stderr
        return result.stdout
    reports = json.loads(cli('reports','--limit','1'))
    assert len(reports['reports']) == 1
    report_id = reports['reports'][0]['id']
    assert json.loads(cli('inspect-report',report_id))['target']['reviewText'] == 'Review'
    cli('hide-review',ref.id,review)
    assert not ref.collection('reviews').document(review).get().to_dict()['hidden']
    cli('--apply','--operator','Test','--reason','Spam','hide-review',ref.id,review)
    assert ref.collection('reviews').document(review).get().to_dict()['hidden']
    report_ref = store.collection('communityReports').document(report_id)
    cli('resolve-report', report_id, '--decision', 'no-action')
    assert report_ref.get().to_dict()['status'] == 'open'
    cli('--apply', '--operator', 'Test', '--reason', 'Handled', 'resolve-report', report_id, '--decision', 'action-taken')
    resolved = report_ref.get().to_dict()
    assert resolved['status'] == 'resolved' and resolved['resolution'] == 'action-taken'
    assert resolved['resolvedBy'] == 'Test' and resolved['resolutionReason'] == 'Handled'
    cli('--apply', '--operator', 'Test', '--reason', 'Retry', 'resolve-report', report_id, '--decision', 'no-action')
    assert report_ref.get().to_dict() == resolved


def test_delete_account_actual_flow_survives_interruption_and_retries(user, race, store):
    from community_safety import continue_deletion, retry_deletion, change_content, archive_ref
    ref = race()
    a, b = user('A'), user('B')
    review = ref.collection('reviews').document(rating(a, text='Personal review')['reviewId'])
    rating(b, value=5, text='Other review')
    for i in range(28): comment(a, review.id, id=f'own{i}')
    comment(b, review.id, id='survivor', parent='own0')
    call('communitySafety', a, action='block', targetUid=b['uid'])
    call('communitySafety', b, action='block', targetUid=a['uid'])
    call('communitySafety', b, action='report', targetType='review',targetUid=a['uid'],raceId=ref.id,reviewId=review.id,reason='spam')
    change_content(store, review, 'hide', operator='Test', reason='Test')
    assert archive_ref(store, review).get().exists
    account = store.collection("communityAccounts").document(a["uid"])
    batch = store.batch()
    for i in range(27):
        batch.set(account.collection("viewings").document(str(i)), {"raceId": ref.id, "note": "Private viewing"})
    batch.set(account.collection("watchLater").document(ref.id), {"addedAt": firestore.SERVER_TIMESTAMP})
    batch.commit()
    assert call('deleteRaceDashAccount', a, confirm=True) == {'pending':True}
    assert call('deleteRaceDashAccount', a, confirm=True) == {'pending':True}
    with rejected('FAILED_PRECONDITION'): rating(a)
    job = store.document(f'communityDeletionJobs/{a["uid"]}')
    continue_deletion(store,a['uid'])  # durable review phase; stop and resume with a new call
    assert review.get().to_dict()['deleted']
    assert_totals(ref,5,1,2.5,1)
    assert auth.get_user(a['uid'])  # auth remains until public/private cleanup completes
    assert not archive_ref(store,review).get().exists
    from firebase_functions import https_fn
    with pytest.raises(https_fn.HttpsError) as error:
        change_content(store,review,'restore',operator='Test',reason='Cannot resurrect')
    assert error.value.code == https_fn.FunctionsErrorCode.FAILED_PRECONDITION
    phases = []
    for _ in range(50):
        value = job.get().to_dict()
        if not value: break
        phases.append(value['phase'])
        retry_deletion(store,a['uid'])
        continue_deletion(store,a['uid'])
    assert not job.get().exists, phases
    assert phases.count('viewings') >= 3
    assert phases.count('watchLater') >= 2
    assert phases.count('comments') >= 3  # 28 authored comments require two bounded pages plus phase advancement
    for _ in range(2): continue_deletion(store,a['uid'])
    with pytest.raises(auth.UserNotFoundError): auth.get_user(a['uid'])
    for path in (f'communityUsers/{a["uid"]}', 'communityUsernames/a', f'communityAccounts/{a["uid"]}',f'communityAccounts/{b["uid"]}/blocks/{a["uid"]}'):
        assert not store.document(path).get().exists, path
    for group in ('reviews','comments','blocks'):
        field = 'targetUid' if group == 'blocks' else 'authorUid'
        assert not list(store.collection_group(group).where(filter=FieldFilter(field,'==',a['uid'])).stream())
    assert not list(store.collection('communityReports').stream())
    assert not list(store.collection('communityModerationEvents').stream())
    comments = review.collection('comments')
    for own in comments.stream():
        if own.id != 'survivor':
            value = own.to_dict()
            assert (value['text'],value['username'],value['authorUid'],value['deleted']) == ('','','',True)
    erased = review.get().to_dict()
    assert (erased['reviewText'],erased['username'],erased['authorUid']) == ('','','')
    for group in ('ratings','blocks','viewings','watchLater'):
        assert not list(store.document(f'communityAccounts/{a["uid"]}').collection(group).stream())
    survivor = comments.document('survivor').get().to_dict()
    assert survivor['authorUid'] == b['uid'] and survivor['parentId'] == 'own0'
    assert review.get().to_dict()['commentCount'] == 29
    assert_totals(ref,5,1,2.5,1)
    with rejected('UNAUTHENTICATED'): call('claimCommunityUsername',a,username='Recreated')
    replacement = user('A')
    assert replacement['uid'] != a['uid']


def test_deletion_requires_confirmation_and_recent_login(user):
    a = user('A')
    with rejected('INVALID_ARGUMENT'): call('deleteRaceDashAccount',a,confirm=False)
    # The trusted recent-login gate is exercised with a real emulator Auth user and request token metadata.
    from types import SimpleNamespace
    from community_safety import delete_account_request
    from firebase_functions import https_fn
    from firebase_admin import firestore
    request = SimpleNamespace(auth=SimpleNamespace(uid=a['uid'],token={'auth_time':time.time()-301}),data={'confirm':True})
    with pytest.raises(https_fn.HttpsError) as error: delete_account_request(firestore.client(),request)
    assert error.value.details == {'reason':'recent-login-required'}


def test_functions_discovery_imports_every_callable_and_scheduler():
    result = subprocess.run([sys.executable, '-c',
        'import main; assert all(hasattr(main, name) for name in '
        "('claimCommunityUsername','acceptCommunityTerms','communitySafety','deleteRaceDashAccount','writeRaceCommunity','processCommunityDeletions','syncCommunityCatalog'))"],
        cwd=ROOT/'functions',capture_output=True,text=True)
    assert result.returncode == 0, result.stderr


@pytest.mark.parametrize('reason', ['harassment','hate','violence','sexual','privacy','spam','impersonation','ip','illegal','other'])
def test_all_report_reasons(user, store, reason):
    a,b = user('A'),user('B')
    call('communitySafety',b,action='report',targetType='user',targetUid=a['uid'],reason=reason)
    assert next(store.collection('communityReports').stream()).to_dict()['reason'] == reason


def test_deletion_auth_failure_preserves_lock_and_safe_retry(user, store, monkeypatch):
    from community_safety import continue_deletion, retry_deletion
    a = user('A')
    call('deleteRaceDashAccount',a,confirm=True)
    job = store.document(f'communityDeletionJobs/{a["uid"]}')
    for _ in range(20):
        if job.get().to_dict()['phase']=='auth': break
        continue_deletion(store,a['uid'])
    assert job.get().to_dict()['phase']=='auth'
    original = auth.delete_user
    def interrupted(uid): raise RuntimeError('private secret must not enter job metadata')
    monkeypatch.setattr(auth,'delete_user',interrupted)
    with pytest.raises(RuntimeError): continue_deletion(store,a['uid'])
    value=job.get().to_dict()
    assert value['lastError']=='RuntimeError'
    assert value['nextAttemptAt']>datetime.now(timezone.utc)
    assert store.document(f'communityAccounts/{a["uid"]}').get().to_dict()=={'deleting':True}
    assert auth.get_user(a['uid'])
    with rejected('FAILED_PRECONDITION'): call('claimCommunityUsername',a,username='Recreate')
    monkeypatch.setattr(auth,'delete_user',original)
    retry_deletion(store,a['uid'])
    continue_deletion(store,a['uid'])
    assert not job.get().exists
    with pytest.raises(auth.UserNotFoundError): auth.get_user(a['uid'])


def test_deletion_active_lease_prevents_overlapping_worker(user, store):
    from community_safety import continue_deletion
    a=user('A')
    call('deleteRaceDashAccount',a,confirm=True)
    job=store.document(f'communityDeletionJobs/{a["uid"]}')
    job.update({'leaseToken':'other-worker','leaseUntil':datetime.now(timezone.utc)+timedelta(minutes=5)})
    continue_deletion(store,a['uid'])
    assert job.get().to_dict()['leaseToken']=='other-worker'
    assert job.get().to_dict()['attempts']==0
    job.update({'leaseUntil':datetime.now(timezone.utc)-timedelta(minutes=1)})
    continue_deletion(store,a['uid'])
    assert job.get().to_dict()['phase']=='comments'
    assert job.get().to_dict()['attempts']==1


@pytest.mark.parametrize('name,data', [
    ('claimCommunityUsername',{'username':'Guest'}),
    ('acceptCommunityTerms',{}),
    ('writeRaceCommunity',{'action':'saveRating','raceId':'1998-01-gp','ratingHalfSteps':8}),
    ('deleteRaceDashAccount',{'confirm':True}),
])
def test_callable_participation_requires_auth(name,data):
    with rejected('UNAUTHENTICATED'): call(name,None,**data)


def test_hidden_threads_reject_posting_but_allow_own_cleanup(user, race, store):
    from community_safety import change_content
    ref = race()
    a, b = user('A'), user('B')
    review = ref.collection('reviews').document(rating(a, text='Review')['reviewId'])
    comment(b, review.id, id='existing')
    parent = review.collection('comments').document('existing')
    change_content(store, parent, 'hide', operator='Test', reason='Safety')
    with rejected('FAILED_PRECONDITION'):
        comment(a, review.id, id='hidden-parent', parent='existing')
    change_content(store, review, 'hide', operator='Test', reason='Safety')
    with rejected('FAILED_PRECONDITION'):
        comment(b, review.id, id='hidden-review')
    comment(b, review.id, id='existing', action='deleteComment')
    assert parent.get().to_dict()['deleted']
    assert parent.get().to_dict()['text'] == ''


@pytest.mark.parametrize('state', [{'termsVersion': 'old'}, {'guidelinesVersion': 'old'}, {'suspended': True}])
def test_stored_consent_and_suspension_reject_modified_client(user, race, store, state):
    race()
    a = user('A')
    store.document(f'communityAccounts/{a["uid"]}').update(state)
    with rejected('FAILED_PRECONDITION'):
        rating(a, text='Bypassed UI')


def test_private_tracking_setup_requires_only_live_auth_and_respects_erasure(user, store, race):
    from community_safety import continue_deletion
    viewer = user(consent=False)
    race_ref = race()
    uid = viewer["uid"]
    account = store.document(f"communityAccounts/{uid}")
    assert not account.get().exists
    with rejected("UNAUTHENTICATED"):
        call("prepareRaceTracking")
    assert call("prepareRaceTracking", viewer) == {"ready": True}
    assert call("prepareRaceTracking", viewer) == {"ready": True}
    assert set(account.get().to_dict()) == {"createdAt"}
    assert not store.document(f"communityUsers/{uid}").get().exists
    account.collection("viewings").document("legacy-log").set({"private": True})
    account.collection("watchLater").document(race_ref.id).set({"private": True})
    call("deleteRaceDashAccount", viewer, confirm=True)
    with rejected("FAILED_PRECONDITION"):
        call("prepareRaceTracking", viewer)
    # A job that had reached Auth under older code still drains the new subcollections.
    job = store.document(f"communityDeletionJobs/{uid}")
    job.update({"phase": "auth"})
    for _ in range(10):
        if not job.get().exists:
            break
        continue_deletion(store, uid)
    assert not job.get().exists
    assert not list(account.collection("viewings").stream())
    assert not list(account.collection("watchLater").stream())
    assert not account.get().exists
    with rejected("UNAUTHENTICATED"):
        call("prepareRaceTracking", viewer)
