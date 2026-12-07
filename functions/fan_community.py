"""Public fan projections. The callable is the only reader of cross-race review queries."""

import re
from datetime import datetime

from firebase_admin import firestore
from firebase_functions import https_fn
from google.cloud.firestore_v1.base_query import FieldFilter

from catalog import approved_catalog_race
from community_safety import account_ref, commit_mutation, fail, identifier, invalid, require_account

# Codes and constructor IDs shared with the bundled RaceDash grid. Keep retired choices readable.
DRIVERS = frozenset("NOR PIA ANT RUS VER HAD LEC HAM GAS COL OCO BEA TSU LAW LIN SAI ALB HUL BOR PER BOT ALO STR DOO".split())
TEAMS = frozenset("mclaren mercedes ferrari red_bull_racing aston_martin alpine williams haas rb audi cadillac kick_sauber alphatauri toro_rosso alfa renault racing_point force_india".split())
RACE_ID = re.compile(r"[0-9]{4}-(?:0[1-9]|[1-9][0-9]{1,2})-gp")
PROFILE_FIELDS = {"driver1", "driver2", "team", "raceIds", "showStats"}
PAGE_SIZE = 8
SCAN_LIMIT = 24


def valid_choice(value, choices):
    if value is not None and (not isinstance(value, str) or value not in choices):
        invalid("Choose a driver or team from the RaceDash grid.")
    return value


def save_profile(store, uid, data):
    if (set(data) != PROFILE_FIELDS | {"revision"} or type(data["revision"]) is not int
            or not 0 <= data["revision"] <= 2**53 - 1):
        invalid("Invalid profile fields.")
    first = valid_choice(data["driver1"], DRIVERS)
    second = valid_choice(data["driver2"], DRIVERS)
    team = valid_choice(data["team"], TEAMS)
    races = data["raceIds"]
    if (not isinstance(races, list) or len(races) > 3
            or any(not isinstance(race, str) or not RACE_ID.fullmatch(race) for race in races)
            or len(set(races)) != len(races) or type(data["showStats"]) is not bool):
        invalid("Choose up to three different Grands Prix and a statistics preference.")
    if not first:
        first, second = second, None
    if first == second:
        second = None
    settings = dict(driver1=first, driver2=second, team=team, raceIds=races, showStats=data["showStats"])
    user_ref = store.collection("communityUsers").document(uid)

    @firestore.transactional
    def write(tx):
        account = require_account(store, tx, uid)
        if not user_ref.get(transaction=tx).exists:
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Choose a RaceDash username first.")
        previous = account.get("fanProfile") or {}
        revision = account.get("fanProfileRevision", 0)
        if settings == previous:
            return {"ok": True}
        if data["revision"] != revision:
            fail(https_fn.FunctionsErrorCode.ABORTED, "Your profile changed on another device.", "profile-changed")
        adds_choices = bool(({first, second} - {None}) - {previous.get("driver1"), previous.get("driver2")})
        adds_races = bool(set(races) - set(previous.get("raceIds", [])))
        if (adds_choices or adds_races or (team and team != previous.get("team"))
                or (settings["showStats"] and not previous.get("showStats"))):
            require_account(store, tx, uid, posting=True)
        for race_id in set(races) - set(previous.get("raceIds", [])):
            race = store.collection("communityRaces").document(race_id).get(transaction=tx).to_dict()
            if not approved_catalog_race(race) or race["raceId"] != race_id:
                invalid("Choose a completed Grand Prix.")
        tx.update(account_ref(store, uid), {"fanProfile": settings, "fanProfileRevision": revision + 1})
        return {"ok": True}

    return commit_mutation(store, write)


def data_at(ref, transaction=None):
    return ref.get(transaction=transaction).to_dict() or {}


def visible_author(store, uid, viewer, transaction=None):
    ref = account_ref(store, uid)
    account = data_at(ref, transaction)
    if not account or account.get("deleting"):
        return None
    if viewer and viewer != uid:
        if (ref.collection("blocks").document(viewer).get(transaction=transaction).exists
                or account_ref(store, viewer).collection("blocks").document(uid).get(transaction=transaction).exists):
            return None
    user = data_at(store.collection("communityUsers").document(uid), transaction)
    if not user.get("username"):
        return None
    return user["username"], account


def race_metadata(race):
    return {"raceId": race["raceId"], "raceName": race.get("raceName", ""),
            "circuitName": race.get("circuitName", ""), "season": race["season"],
            "round": race["round"], "date": race.get("raceDateOnly", "")}


def public_profile(store, uid, viewer, *, settings_only=False):
    # Read consent, block edges and stats at a single consistent snapshot.
    @firestore.transactional
    def read(tx):
        author = visible_author(store, uid, viewer, tx)
        if author is None:
            return None
        username, account = author
        owner = viewer == uid
        settings = account.get("fanProfile") or {}
        profile = {"uid": uid, "username": username, "races": []}
        if settings_only:
            profile["revision"] = account.get("fanProfileRevision", 0)
        # Suspension hides the profile additions from visitors while allowing the owner to withdraw them.
        if account.get("suspended") and not owner:
            return profile
        for field in ("driver1", "driver2", "team"):
            if settings.get(field):
                profile[field] = settings[field]
        for race_id in settings.get("raceIds", []):
            race = data_at(store.collection("communityRaces").document(race_id), tx)
            if approved_catalog_race(race) and race["raceId"] == race_id:
                profile["races"].append(race_metadata(race))
        if settings.get("showStats") is True:
            if owner:
                profile["showStats"] = True
            if settings_only:
                return profile
            # Project only race IDs. Dates, viewing modes and notes never enter this response.
            viewings = account_ref(store, uid).collection("viewings").select(["raceId"]).stream(transaction=tx)
            races = [entry.get("raceId") for entry in viewings]
            profile["stats"] = {"viewings": len(races), "races": len(set(races))}
        return profile

    return read(store.transaction(read_only=True))


def review_page(store, viewer, author, cursor, *, audience=None):
    if author and visible_author(store, author, viewer) is None:
        return {"reviews": []}
    query = store.collection_group("reviews").where(filter=FieldFilter("hasReview", "==", True))
    if author:
        query = query.where(filter=FieldFilter("authorUid", "==", author))
    if audience is not None:
        query = query.where(filter=FieldFilter("authorUid", "in", audience))
    query = query.order_by("createdAt", direction=firestore.Query.DESCENDING).order_by(
        "__name__", direction=firestore.Query.DESCENDING)
    if cursor is not None:
        if (not isinstance(cursor, list) or len(cursor) != 3
                or not isinstance(cursor[0], str) or len(cursor[0]) > 40
                or not isinstance(cursor[1], str) or not RACE_ID.fullmatch(cursor[1])):
            invalid("Invalid review cursor.")
        review_id = identifier(cursor[2])
        try:
            stamp = datetime.fromisoformat(cursor[0])
            if stamp.tzinfo is None:
                raise ValueError
        except ValueError:
            invalid("Invalid review cursor.")
        ref = store.collection("communityRaces").document(cursor[1]).collection("reviews").document(review_id)
        query = query.start_after({"createdAt": stamp, "__name__": ref})
    documents = list(query.limit(SCAN_LIMIT + 1).stream())
    results, authors, races = [], {}, {}
    next_cursor = None
    last = None
    for index, document in enumerate(documents[:SCAN_LIMIT]):
        parts = document.reference.path.split("/")
        data = document.to_dict()
        if len(parts) != 4 or parts[0] != "communityRaces" or not RACE_ID.fullmatch(parts[1]):
            continue
        race_id = parts[1]
        last = [data["createdAt"].isoformat(), race_id, document.id]
        uid = data.get("authorUid")
        text = data.get("reviewText")
        rating = data.get("ratingHalfSteps")
        if (data.get("hidden") or data.get("deleted") or not uid or not text
                or type(rating) is not int or not 1 <= rating <= 10):
            continue
        if uid not in authors:
            authors[uid] = visible_author(store, uid, viewer)
        if not authors[uid]:
            continue
        if race_id not in races:
            race = data_at(document.reference.parent.parent)
            races[race_id] = race_metadata(race) if approved_catalog_race(race) and race["raceId"] == race_id else None
        if races[race_id] is None:
            continue
        results.append({**races[race_id], "reviewId": document.id, "authorUid": uid,
                        "username": authors[uid][0], "text": text, "rating": rating,
                        "createdAt": int(data["createdAt"].timestamp() * 1000)})
        if len(results) == PAGE_SIZE:
            next_cursor = last if index + 1 < len(documents) else None
            break
    else:
        if len(documents) > SCAN_LIMIT:
            next_cursor = last
    return {"reviews": results, **({"cursor": next_cursor} if next_cursor else {})}


def read_community(store, viewer, data):
    action = data.get("action")
    if action == "recent" and set(data) == {"action"}:
        return review_page(store, viewer, None, None)
    if action == "settings" and set(data) == {"action", "uid"} and viewer == data["uid"]:
        return {"profile": public_profile(store, identifier(viewer), viewer, settings_only=True)}
    if action == "profile" and set(data) == {"action", "uid"}:
        uid = identifier(data["uid"])
        profile = public_profile(store, uid, viewer)
        return {"profile": profile, **(review_page(store, viewer, uid, None) if profile else {"reviews": []})}
    if action == "reviews" and set(data) <= {"action", "uid", "cursor"}:
        return review_page(store, viewer, identifier(data.get("uid")), data.get("cursor"))
    invalid("Invalid fan profile request.")
