"""Fan profile and cross-race feeds against the real local callables."""

from datetime import datetime, timedelta, timezone
import json
import os
import subprocess
import sys

import pytest
import requests

from conftest import ROOT, call, comment, rating
from test_community_emulator import rejected
from community_safety import change_content, continue_deletion, suspend_account


def save(user, **fields):
    if "revision" not in fields and user:
        settings = read(user, action="settings", uid=user["uid"])["profile"]
        fields["revision"] = (settings or {}).get("revision", 0)
    return call("saveFanProfile", user,
                **(dict(driver1=None, driver2=None, team=None, raceIds=[], showStats=False, revision=0) | fields))


def read(viewer=None, **fields):
    return call("readFanCommunity", viewer, **fields)


def profile(owner, viewer=None):
    return read(viewer, action="profile", uid=owner["uid"])


def account(store, owner):
    return store.collection("communityAccounts").document(owner["uid"])


def test_profile_is_opt_in_and_projects_only_safe_fields(store, race, user):
    owner = user("GridFan")
    ref = race()
    entry = {"raceId": ref.id, "watchedOn": "2001-03-08", "mode": "replay", "note": "private text"}
    for key in ("a", "b"):
        account(store, owner).collection("viewings").document(key).set(entry)
    account(store, owner).collection("watchLater").document(ref.id).set({"queued": True})
    initial = profile(owner)["profile"]
    assert initial == {"uid": owner["uid"], "username": "GridFan", "races": []}

    assert save(owner, driver2="HAM", team="ferrari", raceIds=[ref.id], showStats=True) == {"ok": True}
    value = profile(owner)["profile"]
    assert value == {**initial, "driver1": "HAM", "team": "ferrari",
                     "races": [{"raceId": ref.id, "raceName": "Australian Grand Prix", "circuitName": "Albert Park",
                                "season": 1998, "round": 1, "date": "1998-03-08"}],
                     "stats": {"viewings": 2, "races": 1}}
    identity_doc = store.collection("communityUsers").document(owner["uid"]).get().to_dict()
    assert not {"fanProfile", "stats", "driver1", "team"} & identity_doc.keys()
    assert "stats" not in read(owner, action="settings", uid=owner["uid"])["profile"]
    with rejected("INVALID_ARGUMENT"):
        read(None, action="settings", uid=owner["uid"])
    assert profile(owner, owner)["profile"]["showStats"] is True

    account(store, owner).collection("viewings").document("c").set({**entry, "raceId": race(round=2).id})
    assert profile(owner)["profile"]["stats"] == {"viewings": 2, "races": 1}
    account(store, owner).update({"fanViewingStats.computedAt": datetime.now(timezone.utc) - timedelta(days=2)})
    assert profile(owner)["profile"]["stats"] == {"viewings": 3, "races": 2}
    save(owner)
    assert profile(owner)["profile"] == initial
    assert "fanViewingStats" not in account(store, owner).get().to_dict()


@pytest.mark.parametrize("bad", [
    {"driver1": "free text"}, {"driver2": 10}, {"team": []}, {"raceIds": None},
    {"raceIds": ["1998-01-gp"] * 2}, {"raceIds": ["1998-01-gp"] * 4},
    {"raceIds": ["1998-01-sprint"]}, {"raceIds": [{}]}, {"raceIds": ["1998-08-gp"]},
    {"showStats": 1}, {"uid": "other-user"}, {"note": "private"}, {"revision": True},
])
def test_invalid_profile_requests_fail_without_partial_writes(store, race, user, bad):
    race()
    owner = user("Owner")
    save(owner, team="mclaren")
    before = account(store, owner).get().get("fanProfile")
    with rejected("INVALID_ARGUMENT"):
        save(owner, **bad)
    assert account(store, owner).get().get("fanProfile") == before


def test_owner_consent_revocation_suspension_and_deletion(store, race, user):
    owner = user("Owner", consent=False)
    incomplete = race(completed=False)
    with rejected("UNAUTHENTICATED"):
        save(None, team="ferrari")
    with rejected("FAILED_PRECONDITION"):
        save(user(), team="ferrari")
    with rejected("FAILED_PRECONDITION"):
        save(owner, team="ferrari")
    from community_safety import LEGAL_VERSIONS
    call("acceptCommunityTerms", owner, **LEGAL_VERSIONS)
    with rejected("INVALID_ARGUMENT"):
        save(owner, raceIds=[incomplete.id])
    save(owner, team="ferrari", showStats=True)
    suspend_account(store, owner["uid"], True, "test suspension", "test")
    assert set(profile(owner)["profile"]) == {"uid", "username", "races"}
    assert profile(owner, owner)["profile"]["showStats"]
    with rejected("FAILED_PRECONDITION"):
        save(owner, team="mercedes")
    account(store, owner).update({"termsVersion": "old"})
    save(owner)  # Revocation stays available through suspension and expired consent.
    assert "showStats" not in profile(owner, owner)["profile"]
    call("deleteRaceDashAccount", owner, confirm=True)
    assert profile(owner)["profile"] is None
    with rejected("FAILED_PRECONDITION"):
        save(owner)
    for _ in range(30):
        continue_deletion(store, owner["uid"])
        if not account(store, owner).get().exists:
            break
    assert not account(store, owner).get().exists
    assert profile(owner)["profile"] is None


def test_review_filters_hide_tombstones_rating_only_ineligible_and_blocks(store, race, user):
    reader = user("Reader")
    writer = user("Writer")
    first = race(round=1)
    second = race(round=2)
    third = race(round=3)
    visible = rating(writer, first.id, text="A visible review")["reviewId"]
    hidden = rating(writer, second.id, text="Hidden words")["reviewId"]
    removed = rating(writer, third.id, text="Deleted words")["reviewId"]
    open_thread_user = user("Reply")
    comment(open_thread_user, hidden, race=second.id)
    comment(open_thread_user, removed, race=third.id)
    change_content(store, second.collection("reviews").document(hidden), "hide", reason="test", operator="test")
    rating(writer, third.id, action="deleteRating")
    rating(writer, race(round=4).id)
    no_longer_completed = race(round=5)
    rating(writer, no_longer_completed.id, text="No longer eligible")
    no_longer_completed.update({"completed": False})
    # A collection-group lookalike cannot appear, even when written by Admin in a different parent.
    store.collection("internal").document("x").collection("reviews").document("bad").set(
        {"hasReview": True, "authorUid": writer["uid"], "createdAt": datetime.now(timezone.utc), "reviewText": "private"})
    for result in (read(action="recent"), profile(writer, reader)):
        assert [row["reviewId"] for row in result["reviews"]] == [visible]
        assert result["reviews"][0]["text"] == "A visible review"
        assert "hasReview" not in result["reviews"][0]
    call("communitySafety", reader, action="block", targetUid=writer["uid"])
    assert read(reader, action="recent")["reviews"] == []
    assert profile(writer, reader)["profile"] is None
    # Both signed-in perspectives respect a block.
    rating(reader, first.id, text="Reader's review")
    assert profile(reader, writer)["profile"] is None
    assert read(writer, action="recent")["reviews"][0]["authorUid"] == writer["uid"]
    call("communitySafety", reader, action="unblock", targetUid=writer["uid"])
    assert profile(writer, reader)["reviews"][0]["reviewId"] == visible
    change_content(store, second.collection("reviews").document(hidden), "restore", operator="test")
    assert {r["reviewId"] for r in profile(writer, reader)["reviews"]} == {visible, hidden}
    call("deleteRaceDashAccount", writer, confirm=True)
    assert all(row["authorUid"] != writer["uid"] for row in read(reader, action="recent")["reviews"])


def test_review_cursor_orders_ties_and_survives_removal(store, race, user):
    owner = user("Author")
    now = datetime.now(timezone.utc)
    for rnd in range(1, 12):
        ref = race(round=rnd)
        review_id = rating(owner, ref.id, text=f"Review {rnd}")["reviewId"]
        ref.collection("reviews").document(review_id).update({"createdAt": now})
    first = profile(owner)
    assert [r["round"] for r in first["reviews"]] == list(range(11, 3, -1))
    _, race_id, review_id = first["cursor"]
    store.collection("communityRaces").document(race_id).collection("reviews").document(review_id).delete()
    page = read(action="reviews", uid=owner["uid"], cursor=first["cursor"])
    assert [r["round"] for r in page["reviews"]] == [3, 2, 1]
    assert "cursor" not in page
    with rejected("INVALID_ARGUMENT"):
        read(action="reviews", uid=owner["uid"], cursor=["invalid", race_id, review_id])


def test_collection_group_indexes_cover_both_server_query_shapes():
    indexes = json.loads((ROOT / "firestore.indexes.json").read_text())["indexes"]
    group = {
        tuple((field["fieldPath"], field["order"]) for field in index["fields"])
        for index in indexes if index["collectionGroup"] == "reviews" and index["queryScope"] == "COLLECTION_GROUP"
    }
    base = (("hasReview", "ASCENDING"), ("createdAt", "DESCENDING"), ("__name__", "DESCENDING"))
    assert base in group
    assert (("authorUid", "ASCENDING"), *base) in group


def test_cloud_app_check_rejects_missing_and_malformed_tokens_with_or_without_auth(user):
    owner = user("Attested")
    # Load the cloud-mode decorator in a fresh process. All SDK hosts still point to the demo emulators.
    script = """
import sys
from flask import Flask, request
from main import readFanCommunity, readFanSocial, saveFanProfile, writeFanSocial
app = Flask(__name__)
app.add_url_rule("/profile", endpoint="profile", view_func=lambda: saveFanProfile(request), methods=["POST"])
app.add_url_rule("/social", endpoint="social", view_func=lambda: writeFanSocial(request), methods=["POST"])
app.add_url_rule("/read-community", endpoint="read-community", view_func=lambda: readFanCommunity(request), methods=["POST"])
app.add_url_rule("/read-social", endpoint="read-social", view_func=lambda: readFanSocial(request), methods=["POST"])
client = app.test_client()
headers = {"Authorization": "Bearer " + sys.stdin.read().strip()}
for supplied_headers in ({}, headers):
  for token in (None, "malformed"):
    request_headers = {**supplied_headers, **({"X-Firebase-AppCheck": token} if token else {})}
    for path, data in (
        ("/read-community", {"action": "recent"}),
        ("/read-social", {"action": "shelf"}),
        ("/profile", {"driver1": "HAM", "driver2": None, "team": None, "raceIds": [], "showStats": False, "revision": 0}),
        ("/social", {"action": "saveList", "listId": "d" * 32, "title": "Race notebook",
                     "description": "", "raceIds": [], "published": False, "revision": 0}),
    ):
        response = client.post(path, headers=request_headers, json={"data": data})
        assert response.status_code == 401, response.get_data(as_text=True)
        assert response.json["error"]["status"] == "UNAUTHENTICATED"
"""
    env = {key: value for key, value in os.environ.items()
           if key not in {"FUNCTIONS_EMULATOR", "FIREBASE_DEBUG_MODE", "FIREBASE_DEBUG_FEATURES"}}
    result = subprocess.run([sys.executable, "-c", script], input=owner["token"],
                            cwd=ROOT / "functions", env=env, text=True, capture_output=True, timeout=40)
    assert result.returncode == 0, result.stderr


def test_staging_runtime_uses_its_project_and_database(store):
    script = """
from main import PROJECT, DATABASE_URL, readFanCommunity, readFanSocial, writeRaceCommunity, processCommunityDeletions
assert PROJECT == "staging-racedash"
assert DATABASE_URL == "https://staging-racedash-data.asia-southeast1.firebasedatabase.app"
for function in (readFanCommunity, readFanSocial):
    manifest = function.__firebase_endpoint__
    assert manifest.maxInstances == 4
    assert manifest.concurrency == 8
for function in (writeRaceCommunity, processCommunityDeletions):
    assert function.__firebase_endpoint__.maxInstances == 1
assert writeRaceCommunity.__firebase_endpoint__.serviceAccountEmail == "community-runtime@staging-racedash.iam.gserviceaccount.com"
"""
    config = {"projectId": "staging-racedash", "databaseURL": "https://staging-racedash-data.asia-southeast1.firebasedatabase.app"}
    result = subprocess.run([sys.executable, "-c", script], cwd=ROOT / "functions",
                            env={**os.environ, "FIREBASE_CONFIG": json.dumps(config)},
                            text=True, capture_output=True, timeout=40)
    assert result.returncode == 0, result.stderr


def test_grid_picker_codes_and_substitutes_can_be_saved_without_loosening_validation(store, user):
    import re

    owners = user("GridPicker")
    sample_codes = {"NEW", "MID"}
    reference = "http://127.0.0.1:9000/season_2026/live_data/driverStandings.json?ns=racedash99-default-rtdb"
    headers = {"Authorization": "Bearer owner"}
    rows = {str(index): {"code": code, "firstName": "Fixture"} for index, code in enumerate(sorted(sample_codes))}
    response = requests.put(reference, json=rows, headers=headers, timeout=10)
    response.raise_for_status()
    try:
        kotlin = (ROOT / "app/src/main/java/com/sana/racedash/DriversScreen.kt").read_text()
        fallback = set(re.findall(r'Driver\("([A-Z]{3})",', kotlin.split("fun get2026Drivers()", 1)[1].split("\n)", 1)[0]))
        from fan_community import DRIVERS
        assert fallback and fallback <= DRIVERS
        for code in sample_codes:
            assert save(owners, driver1=code) == {"ok": True}
        last = profile(owners)["profile"]["driver1"]
        with rejected("INVALID_ARGUMENT"):
            save(owners, driver1="ZZZ")
        requests.delete(reference, headers=headers, timeout=10).raise_for_status()
        assert save(owners, driver1=last, showStats=True) == {"ok": True}
    finally:
        requests.delete(reference, headers=headers, timeout=10).raise_for_status()


def test_stats_resume_past_many_repeat_entries_and_cache_exact_counts(store, race, user):
    owner = user("RepeatViewer")
    first, second = race(round=1), race(round=2)
    entries = account(store, owner).collection("viewings")
    batch = store.batch()
    for index in range(105):
        entry_id = f"logged{index:014d}"  # Log entries need no deterministic Watched row.
        batch.set(entries.document(entry_id), {"raceId": first.id if index < 104 else second.id,
                                               "note": "Never projected"})
    batch.commit()
    save(owner, showStats=True)
    assert "stats" not in profile(owner)["profile"]
    assert profile(owner)["profile"]["stats"] == {"viewings": 105, "races": 2}
    assert account(store, owner).get().get("fanViewingStats.counts") == {"viewings": 105, "races": 2}


def test_recent_budget_preserves_cursor_and_discards_suspended_authors(store, race, user):
    from fan_community import REVIEW_SCAN_LIMIT

    reader, writer = user("Reader"), user("Writer")
    first = race(round=1)
    review_id = rating(writer, first.id, text="Visible until suspension")["reviewId"]
    assert read(reader, action="recent")["reviews"][0]["reviewId"] == review_id
    suspend_account(store, writer["uid"], True, "test suspension", "test")
    assert not profile(writer, reader)["reviews"]
    assert not read(reader, action="recent")["reviews"]
    older = user("Older")
    second = race(round=2)
    old_id = rating(older, second.id, text="Available on the next page")["reviewId"]
    batch = store.batch()
    stamp = datetime.now(timezone.utc) + timedelta(seconds=10)
    for index in range(REVIEW_SCAN_LIMIT + 2):
        ref = first.collection("reviews").document(f"budget-{index}")
        batch.set(ref, {"hasReview": True, "createdAt": stamp, "authorUid": writer["uid"],
                        "hidden": True, "reviewText": "Hidden text"})
    batch.commit()
    page = read(reader, action="recent")
    assert page["reviews"] == [] and page["cursor"]
    following = read(reader, action="recent", cursor=page["cursor"])
    assert [row["reviewId"] for row in following["reviews"]] == [old_id]
    assert "cursor" not in following


def test_review_enrichment_budget_leaves_unread_candidates_for_next_page(store, race, user, monkeypatch):
    from google.cloud.firestore_v1.document import DocumentReference
    from fan_community import REVIEW_READ_LIMIT, REVIEW_SCAN_LIMIT, review_page

    reader, writer = user("BudgetReader"), user("OlderWriter")
    real_race = race(round=30)
    valid = rating(writer, real_race.id, text="Found after unapproved races")["reviewId"]
    stamp = datetime.now(timezone.utc) + timedelta(seconds=10)
    batch = store.batch()
    # Each author requires both block checks and an identity read. These other races are absent.
    for index in range(REVIEW_SCAN_LIMIT - 1):
        uid = f"fan-{index}"
        batch.set(store.collection("communityAccounts").document(uid), {"deleting": False})
        batch.set(store.collection("communityUsers").document(uid), {"username": uid})
        ref = store.collection("communityRaces").document(f"1998-{index + 1:02d}-gp")
        batch.set(ref.collection("reviews").document(uid), {
            "hasReview": True, "createdAt": stamp, "authorUid": uid, "ratingHalfSteps": 8,
            "reviewText": "No approved race",
        })
    batch.commit()

    actual_gets = []
    original_get = DocumentReference.get
    def counted_get(ref, *args, **kwargs):
        actual_gets.append(ref.path)
        return original_get(ref, *args, **kwargs)

    monkeypatch.setattr(DocumentReference, "get", counted_get)
    first = review_page(store, reader["uid"], None, None)
    assert first["reviews"] == [] and first["cursor"]
    initial_query_rows = REVIEW_SCAN_LIMIT
    assert REVIEW_READ_LIMIT - 5 < len(actual_gets) + initial_query_rows <= REVIEW_READ_LIMIT
    current = first
    for _ in range(3):
        current = review_page(store, reader["uid"], None, current.get("cursor"))
        if not current.get("cursor"):
            break
    assert [row["reviewId"] for row in current["reviews"]] == [valid]


def test_stale_edit_cannot_reverse_a_newer_revocation(user):
    owner = user("Concurrent")
    assert save(owner, showStats=True, revision=0) == {"ok": True}
    assert save(owner, showStats=True, revision=0) == {"ok": True}  # Lost-response retry.
    save(owner, revision=1)
    with rejected("ABORTED"):
        save(owner, driver1="HAM", showStats=True, revision=1)
    assert "stats" not in profile(owner)["profile"]
    assert read(owner, action="settings", uid=owner["uid"])["profile"]["revision"] == 2
