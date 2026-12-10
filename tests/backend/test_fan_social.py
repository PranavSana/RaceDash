"""Race list and following contracts against real local callable endpoints."""
import concurrent.futures
from datetime import datetime, timedelta, timezone
import json

import pytest
from google.cloud.firestore_v1.base_query import FieldFilter

from conftest import ROOT, call, rating
from test_community_emulator import rejected
from community_safety import archive_ref, change_list, continue_deletion, purge_list, remove_list_like, suspend_account


LIST_ID = "a" * 32


def write(user, **data):
    return call("writeFanSocial", user, **data)


def read(user=None, **data):
    return call("readFanSocial", user, **data)


def save(user, rid=LIST_ID, **values):
    fields = dict(action="saveList", listId=rid, title="Race notebook", description="A selection from the archive",
                  raceIds=[], published=False, revision=0)
    return write(user, **(fields | values))


def detail(uid=None, rid=LIST_ID):
    return read(uid, action="list", listId=rid)["list"]


def connect(follower, subject, action="follow", enabled=True):
    return write(follower, action=action, uid=subject["uid"], enabled=enabled)


@pytest.mark.parametrize("fields", [
    {"title": ""}, {"title": "x" * 81}, {"description": "x" * 501}, {"raceIds": None},
    {"raceIds": ["1998-01-gp"] * 2}, {"raceIds": ["1998-01-gp"] * 51}, {"raceIds": ["bad"]},
    {"raceIds": ["1997-01-gp"]}, {"published": 1}, {"published": True}, {"revision": True},
    {"ownerUid": "spoofed"},
])
def test_invalid_list_fields_cannot_create_an_entry(store, race, user, fields):
    race()
    owner = user("Curator")
    with rejected("INVALID_ARGUMENT"):
        save(owner, **fields)
    assert not store.collection("communityFanLists").document(LIST_ID).get().exists


def test_private_draft_then_publish_and_revoke_with_stale_revision(store, race, user):
    one, two = race(), race(round=2)
    reader = user("Reader")
    owner = user(consent=False)
    assert save(owner, raceIds=[one.id, two.id])["revision"] == 1
    assert detail() is None and detail(reader) is None
    assert detail(owner)["id"] == LIST_ID
    assert read(None, action="lists", uid=owner["uid"])["lists"] == []
    assert len(read(owner, action="lists", uid=owner["uid"])["lists"]) == 1
    with rejected("NOT_FOUND"):
        save(reader, revision=1, raceIds=[one.id])
    with rejected("FAILED_PRECONDITION"):
        save(owner, raceIds=[one.id], published=True, revision=1)
    from community_safety import LEGAL_VERSIONS
    call("claimCommunityUsername", owner, username="Curator")
    call("acceptCommunityTerms", owner, **LEGAL_VERSIONS)
    assert save(owner, raceIds=[two.id, one.id], published=True, revision=1)["revision"] == 2
    public = detail(reader)
    assert [row["raceId"] for row in public["races"]] == [two.id, one.id]
    assert "revision" not in public and "likerUid" not in public
    assert read(action="shelf")["lists"][0]["title"] == "Race notebook"
    assert save(owner, raceIds=[two.id, one.id], published=True, revision=1)["revision"] == 2
    save(owner, raceIds=[two.id, one.id], revision=2)
    assert detail(reader) is None and not read(action="shelf")["lists"]
    with rejected("ABORTED"):
        save(owner, title="Stale editor", raceIds=[one.id], published=True, revision=2)


def test_follow_mute_blocks_and_visible_activity(store, race, user):
    owner, reader = user("Curator"), user("Reader")
    event = race()
    save(owner, raceIds=[event.id], published=True)
    review_id = rating(owner, text="A race to revisit")["reviewId"]
    assert read(reader, action="activity")["reviews"] == []
    assert connect(reader, owner)["following"]
    assert read(reader, action="lists", uid=owner["uid"])["following"]
    value = read(reader, action="activity")
    assert [x["id"] for x in value["lists"]] == [LIST_ID]
    assert [x["reviewId"] for x in value["reviews"]] == [review_id]
    with rejected("UNAUTHENTICATED"):
        read(action="activity")
    connect(reader, owner, "mute")
    assert read(reader, action="activity") == {
        "lists": [], "reviews": [], "following": [{"uid": owner["uid"], "username": "Curator", "muted": True}],
    }
    connect(reader, owner, "mute", False)
    call("communitySafety", owner, action="block", targetUid=reader["uid"])
    assert detail(reader) is None and read(reader, action="activity")["lists"] == []
    with rejected("PERMISSION_DENIED"):
        connect(reader, owner)
    assert connect(reader, owner, "mute") == {"following": True, "muted": True}
    with rejected("PERMISSION_DENIED"):
        connect(reader, owner, "mute", False)
    assert connect(reader, owner, enabled=False) == {"following": False, "muted": False}
    with rejected("INVALID_ARGUMENT"):
        connect(owner, owner)


def test_shelf_budget_continues_past_suspended_publishers(store, race, user):
    from fan_social import PUBLIC_SCAN_LIMIT

    hidden, visible, reader = user("Suspended"), user("Curator"), user("ShelfReader")
    event = race()
    save(visible, raceIds=[event.id], published=True)
    connect(reader, hidden)
    connect(reader, visible)
    rating(hidden, event.id, text="Hide from Following")
    suspend_account(store, hidden["uid"], True, "test suspension", "test")
    collection = store.collection("communityFanLists")
    now = datetime.now(timezone.utc) + timedelta(seconds=5)
    batch = store.batch()
    for index in range(PUBLIC_SCAN_LIMIT + 1):
        batch.set(collection.document(f"{index:032x}"),
                  {"published": True, "authorUid": hidden["uid"], "publishedAt": now})
    batch.commit()
    shelf = read(reader, action="shelf")
    assert shelf["lists"] == [] and shelf["listCursor"]
    next_page = read(reader, action="shelf", listCursor=shelf["listCursor"])
    assert [row["id"] for row in next_page["lists"]] == [LIST_ID]
    assert "listCursor" not in next_page
    assert [row["id"] for row in read(reader, action="activity")["lists"]] == [LIST_ID]
    assert read(reader, action="activity")["reviews"] == []


def test_reactions_are_idempotent_and_erasure_updates_counts(store, race, user):
    owner, a, b = user("Curator"), user("One"), user("Two")
    save(owner, raceIds=[race().id], published=True)
    def like(user, enabled=True):
        return write(user, action="like", listId=LIST_ID, enabled=enabled)
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(like, [a, b, a, b]))
    assert detail(a)["liked"] and detail(b)["likeCount"] == 2
    assert not detail()["liked"]
    with rejected("NOT_FOUND"):
        like(owner)
    like(a, False)
    like(a, False)
    assert detail()["likeCount"] == 1
    ref = store.collection("communityFanLists").document(LIST_ID)
    remove_list_like(store, b["uid"], ref.collection("fanListLikes").document(b["uid"]))
    assert detail()["likeCount"] == 0
    like(b)
    write(owner, action="deleteList", listId=LIST_ID)
    assert detail(b) is None and not read(action="shelf")["lists"]
    purge_list(store, ref)
    purge_list(store, ref)
    assert not list(ref.collection("fanListLikes").stream())
    assert set(ref.get().to_dict()) == {"authorUid", "published", "deleted", "updatedAt"}
    with rejected("NOT_FOUND"):
        save(owner)


def test_report_archive_restore_and_remove(store, race, user):
    owner, reader = user("Curator"), user("Reader")
    rid = race().id
    save(owner, raceIds=[rid], published=True)
    ref = store.collection("communityFanLists").document(LIST_ID)
    report_data = dict(action="report", targetType="list", listId=LIST_ID,
                       targetUid=owner["uid"], reason="spam", details="test report")
    with rejected("INVALID_ARGUMENT"):
        call("communitySafety", reader, **report_data)
    write(reader, **report_data)
    report = next(store.collection("communityReports").stream()).to_dict()
    assert report["targetPath"] == ref.path
    change_list(store, ref, "hide", reason="review", operator="test")
    assert detail(reader) is None
    assert detail(owner)["hidden"] and detail(owner)["description"] == ""
    assert archive_ref(store, ref).get().get("fields")["raceIds"] == [rid]
    with rejected("NOT_FOUND"):
        save(owner, revision=2, title="Repost", published=True, raceIds=[rid])
    change_list(store, ref, "restore", reason="appeal", operator="test")
    assert detail(owner)["title"] == "Race notebook" and not detail(owner)["published"]
    assert detail(reader) is None
    change_list(store, ref, "remove", reason="review", operator="test")
    assert not archive_ref(store, ref).get().exists and detail(owner) is None


def test_deletion_erases_lists_likes_and_both_follow_directions(store, race, user):
    owner, reader = user("Curator"), user("Reader")
    event = race()
    save(owner, raceIds=[event.id], published=True)
    other_id = "b" * 32
    save(reader, other_id, raceIds=[event.id], published=True)
    connect(owner, reader)
    connect(reader, owner)
    write(owner, action="like", listId=other_id, enabled=True)
    write(reader, action="like", listId=LIST_ID, enabled=True)
    call("deleteRaceDashAccount", owner, confirm=True)
    assert detail(reader) is None and read(reader, action="activity")["following"] == []
    with rejected("FAILED_PRECONDITION"):
        save(owner, "c" * 32)
    # Resume an old job that had already advanced to Auth.
    store.collection("communityDeletionJobs").document(owner["uid"]).update({"phase": "auth"})
    for _ in range(50):
        continue_deletion(store, owner["uid"])
        if not store.collection("communityDeletionJobs").document(owner["uid"]).get().exists:
            break
    assert not store.collection("communityAccounts").document(owner["uid"]).get().exists
    assert not store.collection("communityFanLists").document(LIST_ID).get().exists
    assert detail(reader, other_id)["likeCount"] == 0
    assert not list(store.collection_group("fanFollowing").where(filter=FieldFilter("targetUid", "==", owner["uid"])).stream())
    with rejected("UNAUTHENTICATED"):
        save(owner, "c" * 32)


def test_social_indexes_exist_for_production_query_shapes():
    config = json.loads((ROOT / "firestore.indexes.json").read_text())
    fields = {tuple((f["fieldPath"], f["order"]) for f in idx["fields"])
              for idx in config["indexes"] if idx["collectionGroup"] == "communityFanLists"}
    assert (("published", "ASCENDING"), ("publishedAt", "DESCENDING")) in fields
    assert (("authorUid", "ASCENDING"), ("published", "ASCENDING"), ("publishedAt", "DESCENDING")) in fields
    assert (("authorUid", "ASCENDING"), ("deleted", "ASCENDING"), ("updatedAt", "DESCENDING")) in fields
