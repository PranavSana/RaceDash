"""Fan profile and cross-race feeds against the real local callables."""

from datetime import datetime, timezone
import json
import os
import subprocess
import sys

import pytest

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
    assert profile(owner)["profile"]["stats"] == {"viewings": 3, "races": 2}
    save(owner)
    assert profile(owner)["profile"] == initial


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


def test_cloud_app_check_rejects_missing_and_malformed_tokens_even_with_auth(user):
    owner = user("Attested")
    # Load the cloud-mode decorator in a fresh process. All SDK hosts still point to the demo emulators.
    script = """
import sys
from flask import Flask, request
from main import saveFanProfile, writeFanSocial
app = Flask(__name__)
app.add_url_rule("/profile", endpoint="profile", view_func=lambda: saveFanProfile(request), methods=["POST"])
app.add_url_rule("/social", endpoint="social", view_func=lambda: writeFanSocial(request), methods=["POST"])
client = app.test_client()
headers = {"Authorization": "Bearer " + sys.stdin.read().strip()}
for token in (None, "malformed"):
    request_headers = {**headers, **({"X-Firebase-AppCheck": token} if token else {})}
    for path, data in (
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


def test_stale_edit_cannot_reverse_a_newer_revocation(user):
    owner = user("Concurrent")
    assert save(owner, showStats=True, revision=0) == {"ok": True}
    assert save(owner, showStats=True, revision=0) == {"ok": True}  # Lost-response retry.
    save(owner, revision=1)
    with rejected("ABORTED"):
        save(owner, driver1="HAM", showStats=True, revision=1)
    assert "stats" not in profile(owner)["profile"]
    assert read(owner, action="settings", uid=owner["uid"])["profile"]["revision"] == 2
