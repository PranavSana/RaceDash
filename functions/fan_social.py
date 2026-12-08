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
from fan_community import ProjectionReads, RACE_ID, active_author, data_at, followed_authors, race_metadata, review_page, visible_author

LISTS = "communityFanLists"
LIKES = "fanListLikes"
FOLLOWING = "fanFollowing"
LIST_LIMIT = 20
RACE_LIMIT = 50
FOLLOW_LIMIT = 25
PUBLIC_LIMIT = 12
PUBLIC_SCAN_LIMIT = 48
SHELF_READ_LIMIT = 84
LIST_ID = re.compile(r"[a-f0-9]{32}")


def where(query, field, value, op="=="):
    return query.where(filter=FieldFilter(field, op, value))


def list_ref(store, value):
    if not isinstance(value, str) or not LIST_ID.fullmatch(value):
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
        if (action == "follow" and enabled) or (action == "mute" and not enabled):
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
            if not active_author(visible_author(store, current["authorUid"], uid, tx)):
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


def list_detail(store, viewer, ref):
    @firestore.transactional
    def read(tx):
        # One list, at most four author/visibility reads, 50 races and one like edge.
        reads = ProjectionReads(56)
        snapshot = reads.get(ref, tx)
        data = snapshot.to_dict() or {}
        uid = data.get("authorUid")
        if not uid or data.get("deleted"):
            return None
        account = reads.get(account_ref(store, uid), tx).to_dict() if viewer == uid else None
        owner = bool(account and not account.get("deleting"))
        if owner:
            user = reads.get(store.collection("communityUsers").document(uid), tx).to_dict() or {}
            name = user.get("username", "")
        else:
            if not public_list(data):
                return None
            author = visible_author(store, uid, viewer, tx, reads=reads)
            if not active_author(author):
                return None
            name = author[0]
        race_refs = [store.collection("communityRaces").document(race_id) for race_id in data["raceIds"][:RACE_LIMIT]]
        race_docs = reads.get_many(store, race_refs, tx)
        races = []
        for race_ref in race_refs:
            race = race_docs[race_ref.path].to_dict()
            if approved_catalog_race(race) and race["raceId"] == race_ref.id:
                races.append(race_metadata(race))
        liked = viewer and not owner and reads.get(ref.collection(LIKES).document(viewer), tx).exists
        return {**summary(snapshot, name, owner), "description": data["description"], "races": races, "liked": bool(liked)}

    return read(store.transaction(read_only=True))


def list_shelf(store, viewer, author=None, audience=None, cursor=None, authors=None):
    reads = ProjectionReads(SHELF_READ_LIMIT)
    query = store.collection(LISTS)
    owner = author is not None and author == viewer
    if owner:
        account = reads.get(account_ref(store, viewer)).to_dict()
        if not account or account.get("deleting"):
            return {"lists": []}
        query = where(where(query, "authorUid", author), "deleted", False)
        return {"lists": [summary(doc, owner=True) for doc in reads.scan(
            query.order_by("updatedAt", direction="DESCENDING"), LIST_LIMIT)]}
    query = where(query, "published", True)
    if author:
        query = where(query, "authorUid", author)
    if audience is not None:
        query = where(query, "authorUid", audience, "in")
    query = query.order_by("publishedAt", direction="DESCENDING").order_by("__name__", direction="DESCENDING")
    if cursor is not None:
        if (not isinstance(cursor, list) or len(cursor) != 2 or not isinstance(cursor[0], str)
                or len(cursor[0]) > 40 or not isinstance(cursor[1], str) or not LIST_ID.fullmatch(cursor[1])):
            invalid("Invalid list cursor.")
        try:
            stamp = datetime.fromisoformat(cursor[0])
            if stamp.tzinfo is None:
                raise ValueError
        except ValueError:
            invalid("Invalid list cursor.")
        query = query.start_after({"publishedAt": stamp, "__name__": store.collection(LISTS).document(cursor[1])})
    rows = []
    authors = {} if authors is None else authors
    documents = reads.scan(query, PUBLIC_SCAN_LIMIT + 1)
    last = next_cursor = None
    for index, doc in enumerate(documents[:PUBLIC_SCAN_LIMIT]):
        data = doc.to_dict()
        uid = data["authorUid"]
        if public_list(data) and uid not in authors:
            if reads.remaining < 4:
                next_cursor = last
                break
            authors[uid] = visible_author(store, uid, viewer, reads=reads)
        last = [data["publishedAt"].isoformat(), doc.id]
        if public_list(data) and active_author(authors.get(uid)):
            rows.append(summary(doc, authors[uid][0]))
            if len(rows) == PUBLIC_LIMIT:
                next_cursor = last if index + 1 < len(documents) else None
                break
    else:
        if len(documents) > PUBLIC_SCAN_LIMIT:
            next_cursor = last
    return {"lists": rows, **({"listCursor": next_cursor} if next_cursor else {})}


def activity(store, viewer, data):
    reads = ProjectionReads(1 + FOLLOW_LIMIT * 5)
    if not viewer:
        fail(https_fn.FunctionsErrorCode.UNAUTHENTICATED, "Sign in to see Following.")
    if (reads.get(account_ref(store, viewer)).to_dict() or {}).get("deleting"):
        return {"following": [], "lists": [], "reviews": []}
    edges = reads.scan(account_ref(store, viewer).collection(FOLLOWING), FOLLOW_LIMIT)
    following, audience, authors = [], [], {}
    followed = followed_authors(store, viewer, [edge.id for edge in edges], reads)
    for edge in edges:
        author = followed.get(edge.id)
        if author:
            following.append({"uid": edge.id, "username": author[0], "muted": bool(edge.get("muted"))})
            if active_author(author) and not edge.get("muted"):
                audience.append(edge.id)
                authors[edge.id] = author
    initial = set(data) == {"action"}
    value = {"following": following} if initial else {}
    if initial or "listCursor" in data:
        value.update(list_shelf(store, viewer, audience=audience, cursor=data.get("listCursor"), authors=authors)
                     if audience else {"lists": []})
    if initial or "reviewCursor" in data:
        page = (review_page(store, viewer, None, data.get("reviewCursor"), audience=audience, authors=authors)
                if audience else {"reviews": []})
        value["reviews"] = page["reviews"]
        if page.get("cursor"):
            value["reviewCursor"] = page["cursor"]
    return value


def read_social(store, viewer, data):
    action = data.get("action")
    if action == "list" and set(data) == {"action", "listId"}:
        return {"list": list_detail(store, viewer, list_ref(store, data["listId"]))}
    if action == "shelf" and set(data) <= {"action", "listCursor"}:
        return list_shelf(store, viewer, cursor=data.get("listCursor"))
    if action == "lists" and set(data) <= {"action", "uid", "listCursor"}:
        uid = identifier(data.get("uid"))
        edge = data_at(account_ref(store, viewer).collection(FOLLOWING).document(uid)) if viewer and viewer != uid else {}
        page = list_shelf(store, viewer, author=uid, cursor=data.get("listCursor"))
        return {**page, "following": bool(edge), "muted": edge.get("muted", False)}
    if action == "activity" and set(data) <= {"action", "listCursor", "reviewCursor"}:
        return activity(store, viewer, data)
    invalid("Invalid Community request.")
