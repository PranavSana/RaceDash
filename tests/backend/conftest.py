"""Real Firebase emulator fixtures; this suite cannot target a production project."""
import os
import sys
from pathlib import Path

import pytest
import requests

PROJECT = 'demo-racedash-community'
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'functions'))


@pytest.fixture(scope='session')
def store():
    assert os.environ.get('GCLOUD_PROJECT') == PROJECT, 'Use only the demo project via Emulator Suite'
    for key in ('FIRESTORE_EMULATOR_HOST', 'FIREBASE_AUTH_EMULATOR_HOST', 'FIREBASE_DATABASE_EMULATOR_HOST'):
        assert os.environ.get(key, '').startswith(('127.0.0.1:', 'localhost:')), f'Local emulator required: {key}'
    from firebase_admin import initialize_app, firestore
    initialize_app(options={'projectId': PROJECT, 'databaseURL': f'https://{PROJECT}-default-rtdb.firebaseio.com'})
    return firestore.client()


@pytest.fixture(autouse=True)
def clean_emulators(store):
    for url in (
        f'http://127.0.0.1:8080/emulator/v1/projects/{PROJECT}/databases/(default)/documents',
        f'http://127.0.0.1:9099/emulator/v1/projects/{PROJECT}/accounts',
    ):
        response = requests.delete(url, timeout=30)
        response.raise_for_status()


@pytest.fixture
def user():
    def create(username=None, consent=True):
        response = requests.post('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo-key',
                                 json={'email': f'{os.urandom(8).hex()}@example.test', 'password': 'test-password', 'returnSecureToken': True}, timeout=30)
        response.raise_for_status()
        value = response.json()
        result = {'uid': value['localId'], 'token': value['idToken']}
        if username:
            call('claimCommunityUsername', result, username=username)
        if consent:
            from community_safety import LEGAL_VERSIONS
            call('acceptCommunityTerms', result, **LEGAL_VERSIONS)
        return result
    return create


class CallableError(Exception):
    def __init__(self, error):
        self.code = error['status']
        self.details = error.get('details')
        super().__init__(error['message'])


def call(name, user=None, **data):
    response = requests.post(f'http://127.0.0.1:5001/{PROJECT}/asia-southeast1/{name}',
                             json={'data': data}, headers={'Authorization': f'Bearer {user["token"]}'} if user else {}, timeout=90)
    result = response.json()
    if 'error' in result:
        raise CallableError(result['error'])
    response.raise_for_status()
    return result['result']


def rating(user, race='1998-01-gp', value=8, text='', action='saveRating'):
    return call('writeRaceCommunity', user, action=action, raceId=race, ratingHalfSteps=value, reviewText=text)


def comment(user, review, id='comment', race='1998-01-gp', parent='', text='A comment', action='addComment'):
    return call('writeRaceCommunity', user, action=action, raceId=race, reviewId=review, commentId=id, parentId=parent, text=text)


@pytest.fixture
def race(store):
    from catalog import AGGREGATES
    from datetime import datetime, timezone
    def create(season=1998, round=1, **changes):
        race_id = f'{season}-{round:02d}-gp'
        data = dict(raceId=race_id, season=season, decade=season // 10 * 10, round=round, sessionKind='gp',
                    raceName='Australian Grand Prix', circuitName='Albert Park', raceDate=datetime(season, 3, 8, tzinfo=timezone.utc),
                    raceDateOnly=f'{season}-03-08', completed=True, catalogSource='kaggle_legacy', sourceRaceId=1,
                    classificationCount=22, provenance={'schemaVersion': 1, 'provider': 'normalized_racedash_archive', 'sourceSha256': 'a' * 64},
                    **AGGREGATES)
        data.update(changes)
        ref = store.collection('communityRaces').document(race_id)
        ref.set(data)
        return ref
    return create
