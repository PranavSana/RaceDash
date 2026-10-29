"""Small local-only discussion fixture; run after destructive backend/rules suites."""
import os
from datetime import datetime, timedelta, timezone
from google.cloud import firestore
from google.auth.credentials import AnonymousCredentials

assert os.environ.get('GCLOUD_PROJECT') == 'demo-racedash-community'
assert os.environ.get('FIRESTORE_EMULATOR_HOST') == '127.0.0.1:8080'
store = firestore.Client(project='demo-racedash-community', credentials=AnonymousCredentials())
stamp = datetime(2020, 1, 1, tzinfo=timezone.utc)
race = store.document('communityRaces/1998-01-gp')
race.set(dict(raceId=race.id, season=1998, decade=1990, round=1, sessionKind='gp', raceName='Australian Grand Prix',
    circuitName='Albert Park', circuitRef='albert_park', location='Melbourne', country='Australia', raceDate=stamp,
    raceDateOnly='1998-03-08', completed=True, catalogSource='kaggle_legacy', sourceRaceId=1,
    averageRating=4.0, ratingCount=1, writtenReviewCount=1, rated=True, commentCount=47))
review = race.collection('reviews').document('vote-ui-review')
review.set(dict(authorUid='fixture-author', username='RaceFan', ratingHalfSteps=8, reviewText='Discuss the race strategy and the final laps.',
    createdAt=stamp, updatedAt=stamp, deleted=False, hidden=False, commentCount=47, rootCommentCount=45, hasReview=True, feedVisible=True))
batch = store.batch()
for i in range(45):
    deleted = i == 10
    batch.set(review.collection('comments').document(f'root-{i:02}'), dict(authorUid='' if deleted else 'fixture-author',
        username='' if deleted else 'RaceFan', parentId='', text='' if deleted else f'Fixture comment {i:02}: the race pace was decisive.',
        createdAt=stamp + timedelta(seconds=45-i), updatedAt=stamp, deleted=deleted, hidden=False, childCount=2 if i==44 else 0,
        upvoteCount=i, downvoteCount=0, voteScore=i, voteRevision=0))
for id, up, seconds in [('reply-a',1,10),('reply-b',7,9)]:
    batch.set(review.collection('comments').document(id), dict(authorUid='fixture-other', username='ApexReader', parentId='root-44',
        text=f'{id}: a different strategy perspective.', createdAt=stamp+timedelta(seconds=seconds), updatedAt=stamp,
        deleted=False, hidden=False, childCount=0, upvoteCount=up, downvoteCount=0, voteScore=up, voteRevision=0))
batch.commit()
print('Demo-only fixture ready: 45 root comments and two replies; no catalog/BFF import.')

# The existing blocked-author integration test needs only this small discussion, not the archive/BFF fixture.
blocked_race = store.document('communityRaces/2022-01-gp')
blocked_race.set({**race.get().to_dict(), 'raceId': blocked_race.id, 'season': 2022, 'decade': 2020})
blocked_review = blocked_race.collection('reviews').document('blocked-ui-review')
blocked_review.set({**review.get().to_dict(), 'commentCount': 33, 'rootCommentCount': 6})
batch = store.batch()
for i in range(33):
    id = 'root-comment' if i == 0 else f'blocked-fixture-{i:02}'
    batch.set(blocked_review.collection('comments').document(id), dict(authorUid='blocked-fixture-author' if i == 0 else 'fixture-other',
        username='BlockedFan' if i == 0 else 'ApexReader', parentId='root-comment' if i > 5 else '', text='Blocked-author reply fixture.',
        createdAt=stamp + timedelta(seconds=i), updatedAt=stamp + timedelta(seconds=i), deleted=False, hidden=False,
        childCount=27 if i == 0 else 0, upvoteCount=0, downvoteCount=0, voteScore=0, voteRevision=0))
batch.commit()
print('Existing blocked-author integration fixture ready: six roots and 27 replies.')
