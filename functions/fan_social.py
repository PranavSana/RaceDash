"""Trusted fan lists and private social edges. Public content is exposed by projection."""
import re
from datetime import datetime, timezone

from firebase_admin import firestore
from firebase_functions import https_fn
from google.cloud.firestore_v1.base_query import FieldFilter

from catalog import approved_catalog_race
from community_safety import (
    account_ref, commit_mutation, fail, identifier, invalid, require_account, require_interaction, safety_action, text_value,
)
from fan_community import RACE_ID, data_at, race_metadata, review_page, visible_author

LISTS = "communityFanLists"
LIKES = "fanListLikes"
FOLLOWING = "fanFollowing"
LIST_LIMIT = 20
RACE_LIMIT = 50
FOLLOW_LIMIT = 25
PUBLIC_LIMIT = 12


def where(query, field, value, op="=="):
    return query.where(filter=FieldFilter(field, op, value))


def list_ref(store, value):
    if not isinstance(value, str) or not re.fullmatch(r"[a-f0-9]{32}", value):
        invalid("Invalid race list.")
    return store.collection(LISTS).document(value)


def public_list(data):
    return bool(data and data.get("published") and not data.get("hidden") and not data.get("deleted"))


def unavailable():
    fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This race list or fan is unavailable.")


def list_fields(data):
    title = text_value(data.get("title"), required=True)
    description = text_value(data.get("description"))
    races = data.get("raceIds")
    published = data.get("published")
    if (len(title.encode("utf-16-le")) // 2 > 80 or not isinstance(races, list) or len(races) > RACE_LIMIT
            or any(not isinstance(race, str) or not RACE_ID.fullmatch(race) for race in races)
            or len(set(races)) != len(races) or type(published) is not bool or published and not races):
        invalid("Use a title up to 80 characters and up to 50 different Grands Prix. Public lists need at least one race.")
    revision = data.get("revision")
    if type(revision) is not int or not 0 <= revision <= 2**31 - 1:
        invalid("Invalid list revision.")
    return dict(title=title, description=description, raceIds=races, published=published), revision


def write_list(store, uid, data):
    action = data["action"]
    ref = list_ref(store, data.get("listId"))
    if action == "saveList":
        if set(data) != {"action", "listId", "title", "description", "raceIds", "published", "revision"}:
            invalid("Invalid list fields.")
        values, revision = list_fields(data)
    elif action == "deleteList" and set(data) != {"action", "listId"}:
        invalid("Invalid list fields.")

    @firestore.transactional
    def write(tx):
        account = require_account(store, tx, uid, allow_new=True)
        previous = data_at(ref, tx)
        if previous and previous["authorUid"] != uid:
            unavailable()
        if action == "deleteList":
            if previous and not previous.get("deleted"):
                from community_safety import archive_ref, list_tombstone
                tx.set(ref, list_tombstone(previous))
                tx.delete(archive_ref(store, ref))
            return {"ok": True}
        if previous.get("hidden") or previous.get("deleted"):
            unavailable()
        current = previous.get("revision", 0)
        if previous and all(previous.get(k) == v for k, v in values.items()):
            return {"ok": True, "revision": current}
        if revision != current:
            fail(https_fn.FunctionsErrorCode.ABORTED, "This list changed. Reopen it to edit the current version.", "list-changed")
        if values["published"]:
            require_account(store, tx, uid, posting=True)
            if not data_at(store.collection("communityUsers").document(uid), tx).get("username"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Choose a RaceDash username first.", "username-required")
        for race_id in set(values["raceIds"]) - set(previous.get("raceIds", [])):
            race = data_at(store.collection("communityRaces").document(race_id), tx)
            if not approved_catalog_race(race) or race["raceId"] != race_id:
                invalid("Choose completed Grands Prix from the RaceDash catalog.")
        stamp = firestore.SERVER_TIMESTAMP
        if not previous:
            owned = where(store.collection(LISTS), "authorUid", uid)
            if len(list(where(owned, "deleted", False).limit(LIST_LIMIT).stream(transaction=tx))) >= LIST_LIMIT:
                fail(https_fn.FunctionsErrorCode.RESOURCE_EXHAUSTED, "You can keep up to 20 race lists.")
            today = datetime.now(timezone.utc).date().isoformat()
            created_today = account.get("fanListsCreated", 0) if account.get("fanListCreateDay") == today else 0
            if created_today >= LIST_LIMIT:
                fail(https_fn.FunctionsErrorCode.RESOURCE_EXHAUSTED, "You can create up to 20 race lists per day.")
            # Serialize concurrent creates, including writes from separate devices.
            tx.set(account_ref(store, uid), {"fanListCreateDay": today, "fanListsCreated": created_today + 1}, merge=True)
        tx.set(ref, {
            **values, "authorUid": uid, "revision": current + 1, "createdAt": previous.get("createdAt", stamp),
            "updatedAt": stamp, "deleted": False, "hidden": False, "likeCount": previous.get("likeCount", 0),
            "publishedAt": (previous.get("publishedAt") if previous.get("published") else stamp)
            if values["published"] else None,
        })
        return {"ok": True, "revision": current + 1}

    return commit_mutation(store, write)


def become_follower(store, uid, data):
    target = identifier(data.get("uid"))
    action = data["action"]
    if set(data) != {"action", "uid", "enabled"} or type(data["enabled"]) is not bool or target == uid:
        invalid("Choose a different fan and a follow preference.")
    enabled = data["enabled"]
    edges = account_ref(store, uid).collection(FOLLOWING)
    edge = edges.document(target)

    @firestore.transactional
    def write(tx):
        require_account(store, tx, uid, allow_new=True)
        previous = data_at(edge, tx)
        if action == "follow" and not enabled:
            if previous:
                tx.delete(edge)
            return {"following": False, "muted": False}
        if action == "mute" and not previous:
            unavailable()
        if enabled:
            require_interaction(store, tx, uid, target)
            if not data_at(store.collection("communityUsers").document(target), tx).get("username"):
                unavailable()
        if action == "mute":
            tx.update(edge, {"muted": enabled})
            return {"following": True, "muted": enabled}
        if not previous:
            if len(list(edges.limit(FOLLOW_LIMIT).stream(transaction=tx))) >= FOLLOW_LIMIT:
                fail(https_fn.FunctionsErrorCode.RESOURCE_EXHAUSTED, "You can follow up to 25 fans.")
            tx.set(account_ref(store, uid), {"fanFollowWriteAt": firestore.SERVER_TIMESTAMP}, merge=True)
            tx.create(edge, {"targetUid": target, "muted": False, "createdAt": firestore.SERVER_TIMESTAMP})
        return {"following": True, "muted": previous.get("muted", False)}

    return commit_mutation(store, write)


def like_list(store, uid, data):
    ref = list_ref(store, data.get("listId"))
    liked = data.get("enabled")
    if set(data) != {"action", "listId", "enabled"} or type(liked) is not bool:
        invalid("Choose a list and a like preference.")

    @firestore.transactional
    def write(tx):
        require_account(store, tx, uid, allow_new=True, posting=liked)
        current = data_at(ref, tx)
        edge = ref.collection(LIKES).document(uid)
        existed = edge.get(transaction=tx).exists
        if not public_list(current) or current["authorUid"] == uid:
            unavailable()
        if liked:
            require_interaction(store, tx, uid, current["authorUid"])
            if not visible_author(store, current["authorUid"], uid, tx) or data_at(
                    account_ref(store, current["authorUid"]), tx).get("suspended"):
                unavailable()
            if not data_at(store.collection("communityUsers").document(uid), tx).get("username"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Choose a RaceDash username first.", "username-required")
        count = current["likeCount"]
        if liked != existed:
            count = count + 1 if liked else max(0, count - 1)
            if liked:
                tx.create(edge, {"likerUid": uid})
            else:
                tx.delete(edge)
            tx.update(ref, {"likeCount": count})
        return {"liked": liked, "likeCount": count}

    return commit_mutation(store, write)


def write_social(store, uid, data):
    action = data.get("action")
    if action in ("saveList", "deleteList"):
        return write_list(store, uid, data)
    if action in ("follow", "mute"):
        return become_follower(store, uid, data)
    if action == "like":
        return like_list(store, uid, data)
    if action == "report" and data.get("targetType") == "list":
        return safety_action(store, uid, data)
    invalid("Unknown Community action.")


def summary(snapshot, author="", owner=False):
    data = snapshot.to_dict()
    stamp = data.get("publishedAt") or data["updatedAt"]
    return {"id": snapshot.id, "title": data["title"], "raceIds": data["raceIds"],
            "authorUid": data["authorUid"], "username": author, "published": data["published"],
            "hidden": bool(data.get("hidden")), "likeCount": data["likeCount"],
            "createdAt": int(stamp.timestamp() * 1000),
            **({"revision": data["revision"]} if owner else {})}


def visible_list_author(store, data, viewer, tx=None):
    if not public_list(data):
        return None
    author = visible_author(store, data["authorUid"], viewer, tx)
    return author[0] if author and not author[1].get("suspended") else None


def list_detail(store, viewer, ref):
    @firestore.transactional
    def read(tx):
        snapshot = ref.get(transaction=tx)
        data = snapshot.to_dict() or {}
        uid = data.get("authorUid")
        if not uid or data.get("deleted"):
            return None
        account = data_at(account_ref(store, uid), tx) if viewer == uid else {}
        owner = bool(account and not account.get("deleting"))
        if owner:
            name = data_at(store.collection("communityUsers").document(uid), tx).get("username", "")
        else:
            name = visible_list_author(store, data, viewer, tx)
            if name is None:
                return None
        races = []
        for race_id in data["raceIds"]:
            race = data_at(store.collection("communityRaces").document(race_id), tx)
            if approved_catalog_race(race) and race["raceId"] == race_id:
                races.append(race_metadata(race))
        liked = viewer and not owner and ref.collection(LIKES).document(viewer).get(transaction=tx).exists
        return {**summary(snapshot, name, owner), "description": data["description"], "races": races, "liked": bool(liked)}
    return read(store.transaction(read_only=True))


def list_shelf(store, viewer, author=None, audience=None):
    query = store.collection(LISTS)
    owner = author is not None and author == viewer
    if owner:
        account = data_at(account_ref(store, viewer))
        if not account or account.get("deleting"):
            return []
        query = where(where(query, "authorUid", author), "deleted", False)
        return [summary(doc, owner=True) for doc in query.order_by("updatedAt", direction="DESCENDING").limit(LIST_LIMIT).stream()]
    query = where(query, "published", True)
    if author:
        query = where(query, "authorUid", author)
    if audience is not None:
        query = where(query, "authorUid", audience, "in")
    rows, names = [], {}
    for doc in query.order_by("publishedAt", direction="DESCENDING").limit(PUBLIC_LIMIT * 3).stream():
        data = doc.to_dict()
        uid = data["authorUid"]
        if uid not in names and public_list(data):
            names[uid] = visible_list_author(store, data, viewer)
        if public_list(data) and names.get(uid):
            rows.append(summary(doc, names[uid]))
            if len(rows) == PUBLIC_LIMIT:
                break
    return rows


def activity(store, viewer):
    if not viewer or data_at(account_ref(store, viewer)).get("deleting"):
        return {"following": [], "lists": [], "reviews": []}
    edges = account_ref(store, viewer).collection(FOLLOWING).limit(FOLLOW_LIMIT).stream()
    following = []
    for edge in edges:
        author = visible_author(store, edge.id, viewer)
        if author:
            following.append({"uid": edge.id, "username": author[0], "muted": bool(edge.get("muted"))})
    audience = [row["uid"] for row in following if not row["muted"]]
    return {"following": following, "lists": list_shelf(store, viewer, audience=audience) if audience else [],
            "reviews": review_page(store, viewer, None, None, audience=audience)["reviews"] if audience else []}


def read_social(store, viewer, data):
    action = data.get("action")
    if action == "list" and set(data) == {"action", "listId"}:
        return {"list": list_detail(store, viewer, list_ref(store, data["listId"]))}
    if action == "shelf" and set(data) == {"action"}:
        return {"lists": list_shelf(store, viewer)}
    if action == "lists" and set(data) == {"action", "uid"}:
        uid = identifier(data["uid"])
        edge = data_at(account_ref(store, viewer).collection(FOLLOWING).document(uid)) if viewer and viewer != uid else {}
        return {"lists": list_shelf(store, viewer, author=uid), "following": bool(edge), "muted": edge.get("muted", False)}
    if action == "activity" and set(data) == {"action"}:
        return activity(store, viewer)
    invalid("Invalid Community request.")
