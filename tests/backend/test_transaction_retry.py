"""Bounded retry of aborted SDK transactions, never of validation failures."""
import pytest
from google.api_core.exceptions import Aborted
import community_safety


class Store:
    def __init__(self): self.transactions = []
    def transaction(self, max_attempts):
        assert max_attempts == 10
        tx = object()
        self.transactions.append(tx)
        return tx


def test_aborted_retry_exhaustion_restarts_with_fresh_transaction(monkeypatch):
    store = Store()
    waits = []
    monkeypatch.setattr(community_safety.time, 'sleep', waits.append)
    def write(tx):
        if len(store.transactions) == 1:
            raise ValueError('Failed to commit transaction in 10 attempts') from Aborted('lock contention')
        return {'ok': True}
    assert community_safety.commit_mutation(store, write) == {'ok': True}
    assert len(store.transactions) == 2 and store.transactions[0] is not store.transactions[1]
    assert len(waits) == 1 and 0 < waits[0] <= .5


def test_validation_failure_is_not_retried():
    store = Store()
    def write(tx): raise ValueError('Invalid input')
    with pytest.raises(ValueError, match='Invalid input'):
        community_safety.commit_mutation(store, write)
    assert len(store.transactions) == 1


def test_retry_is_bounded_even_if_contention_continues(monkeypatch):
    store = Store()
    monkeypatch.setattr(community_safety.time, 'sleep', lambda _: None)
    def write(tx): raise ValueError('retry exhausted') from Aborted('lock contention')
    with pytest.raises(ValueError, match='retry exhausted'):
        community_safety.commit_mutation(store, write)
    assert len(store.transactions) == 2


def test_unchanged_rating_retry_does_not_rewrite_hot_aggregate(user, race):
    from conftest import rating
    ref = race()
    owner = user('RetryOwner')
    result = rating(owner, value=7, text='Same review')
    review = ref.collection('reviews').document(result['reviewId'])
    before_race, before_review = ref.get(), review.get()
    assert rating(owner, value=7, text='Same review')['reviewId'] == review.id
    assert ref.get().update_time == before_race.update_time
    assert review.get().update_time == before_review.update_time
