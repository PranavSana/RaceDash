"""Public fan projections. The callable is the only reader of cross-race review queries."""

import re
from datetime import datetime, timedelta, timezone

from firebase_admin import db, exceptions, firestore
from firebase_functions import https_fn
from google.cloud.firestore_v1.base_query import FieldFilter
from google.api_core.exceptions import FailedPrecondition, NotFound

from catalog import active_bff_season, approved_catalog_race
from community_safety import account_ref, commit_mutation, fail, identifier, invalid, require_account

# Bundled offline grid and earlier selections. Live driver choices also come from trusted RTDB standings.
DRIVERS = frozenset("NOR PIA ANT RUS VER HAD LEC HAM GAS COL OCO BEA TSU LAW LIN SAI ALB HUL BOR PER BOT ALO STR DOO".split())
TEAMS = frozenset("mclaren mercedes ferrari red_bull_racing aston_martin alpine williams haas rb audi cadillac kick_sauber alphatauri toro_rosso alfa renault racing_point force_india".split())
RACE_ID = re.compile(r"[0-9]{4}-(?:0[1-9]|[1-9][0-9]{1,2})-gp")
PROFILE_FIELDS = {"driver1", "driver2", "team", "raceIds", "showStats"}
PAGE_SIZE = 8
REVIEW_SCAN_LIMIT = 20
REVIEW_READ_LIMIT = 64
STATS_SCAN_LIMIT = 48
STATS_VIEWING_LIMIT = 100_000
STATS_TTL = timedelta(hours=24)
STATS_SCAN_TTL = timedelta(minutes=45)
DRIVER_CODE = re.compile(r"[A-Z]{3}")
READ_TIMEOUT_SECONDS = 5


class ProjectionReads:
    """Count missing documents and empty query minimums as reads."""

    def __init__(self, limit):
        self.remaining = limit

    def get(self, ref, transaction=None):
        if self.remaining < 1:
            raise RuntimeError("Community projection read budget exhausted")
        self.remaining -= 1
        return ref.get(transaction=transaction, timeout=READ_TIMEOUT_SECONDS, retry=None)

    def get_many(self, store, refs, transaction=None):
        if len(refs) > self.remaining:
            raise RuntimeError("Community projection read budget exhausted")
        self.remaining -= len(refs)
        if not refs:
            return {}
        return {doc.reference.path: doc for doc in store.get_all(
            refs, transaction=transaction, timeout=READ_TIMEOUT_SECONDS, retry=None)}

    def scan(self, query, limit):
        limit = min(limit, self.remaining)
        if not limit:
            raise RuntimeError("Community projection read budget exhausted")
        documents = list(query.limit(limit).stream(timeout=READ_TIMEOUT_SECONDS, retry=None))
        self.remaining -= max(1, len(documents))
        return documents


def live_driver_codes():
    source = db.reference(f"/season_{active_bff_season()}/live_data/driverStandings").get()
    rows = source.values() if isinstance(source, dict) else source if isinstance(source, list) else ()
    return {row["code"] for row in rows if isinstance(row, dict) and isinstance(row.get("code"), str)
            and DRIVER_CODE.fullmatch(row["code"])}


def driver_code(value):
    if value is not None and (not isinstance(value, str) or not DRIVER_CODE.fullmatch(value)):
        invalid("Choose a driver from the RaceDash grid.")
    return value


def valid_choice(value, choices):
    if value is not None and (not isinstance(value, str) or value not in choices):
        invalid("Choose a driver or team from the RaceDash grid.")
    return value


def save_profile(store, uid, data):
    if (set(data) != PROFILE_FIELDS | {"revision"} or type(data["revision"]) is not int
            or not 0 <= data["revision"] <= 2**53 - 1):
        invalid("Invalid profile fields.")
    first = driver_code(data["driver1"])
    second = driver_code(data["driver2"])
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
    live_choices = set()
    if ({first, second} - {None}) - DRIVERS:
        try:
            live_choices = live_driver_codes()
        except exceptions.FirebaseError:
            live_choices = None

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
        added_drivers = ({first, second} - {None}) - {previous.get("driver1"), previous.get("driver2")}
        new_grid_drivers = added_drivers - DRIVERS
        if new_grid_drivers:
            if live_choices is None:
                fail(https_fn.FunctionsErrorCode.UNAVAILABLE, "The current driver grid could not be checked. Try again.")
            if not new_grid_drivers <= live_choices:
                invalid("Choose a driver from the RaceDash grid.")
        adds_races = bool(set(races) - set(previous.get("raceIds", [])))
        if (added_drivers or adds_races or (team and team != previous.get("team"))
                or (settings["showStats"] and not previous.get("showStats"))):
            require_account(store, tx, uid, posting=True)
        for race_id in set(races) - set(previous.get("raceIds", [])):
            race = store.collection("communityRaces").document(race_id).get(transaction=tx).to_dict()
            if not approved_catalog_race(race) or race["raceId"] != race_id:
                invalid("Choose a completed Grand Prix.")
        update = {"fanProfile": settings, "fanProfileRevision": revision + 1}
        if settings["showStats"] != previous.get("showStats", False):
            update["fanViewingStats"] = firestore.DELETE_FIELD
        tx.update(account_ref(store, uid), update)
        return {"ok": True}

    return commit_mutation(store, write)


def data_at(ref, transaction=None):
    return ref.get(transaction=transaction).to_dict() or {}


def visible_author(store, uid, viewer, transaction=None, *, reads=None):
    ref = account_ref(store, uid)

    def get(document):
        if reads is not None:
            return reads.get(document, transaction)
        return document.get(transaction=transaction)

    account_snapshot = get(ref)
    account = account_snapshot.to_dict()
    if not account or account.get("deleting"):
        return None
    if viewer and viewer != uid:
        if (get(ref.collection("blocks").document(viewer)).exists
                or get(account_ref(store, viewer).collection("blocks").document(uid)).exists):
            return None
    user = get(store.collection("communityUsers").document(uid)).to_dict() or {}
    if not user.get("username"):
        return None
    return user["username"], account, account_snapshot


def followed_authors(store, viewer, uids, reads):
    """Batch the Following audience and its private block checks."""
    viewer_blocks = account_ref(store, viewer).collection("blocks")
    accounts = {uid: account_ref(store, uid) for uid in uids}
    refs = [ref for uid, account in accounts.items()
            for ref in (account, account.collection("blocks").document(viewer), viewer_blocks.document(uid))]
    snapshots = reads.get_many(store, refs)
    allowed = {}
    for uid, ref in accounts.items():
        snapshot = snapshots[ref.path]
        account = snapshot.to_dict()
        if (account and not account.get("deleting")
                and not snapshots[ref.collection("blocks").document(viewer).path].exists
                and not snapshots[viewer_blocks.document(uid).path].exists):
            allowed[uid] = account, snapshot
    users = store.collection("communityUsers")
    names = reads.get_many(store, [users.document(uid) for uid in allowed])
    return {snapshot.id: (snapshot.get("username"), *allowed[snapshot.id])
            for snapshot in names.values() if snapshot.exists and (snapshot.to_dict() or {}).get("username")}


def active_author(author):
    return author is not None and not author[1].get("suspended")


def race_metadata(race):
    return {"raceId": race["raceId"], "raceName": race.get("raceName", ""),
            "circuitName": race.get("circuitName", ""), "season": race["season"],
            "round": race["round"], "date": race.get("raceDateOnly", "")}


def public_stats(ref, account_snapshot, tx):
    """Return only counts. A private stable cursor skips groups of repeat viewings."""
    now = account_snapshot.read_time
    state = account_snapshot.to_dict().get("fanViewingStats") or {}
    counts = state.get("counts")
    computed_at = state.get("computedAt")
    if computed_at and now - computed_at < STATS_TTL:
        return counts, None

    scan = state.get("scan") or {}
    if scan and now - scan["at"] >= STATS_SCAN_TTL:
        scan = {}
    scan_time = scan.get("at", now)
    viewings = ref.collection("viewings")
    query = viewings.order_by("raceId").select(["raceId"])
    if scan:
        query = query.start_after([scan["after"]])
    # A pinned read time keeps the distinct count correct if the diary changes between pages.
    read_options = {"read_time": scan_time} if scan else {"transaction": tx}
    rows = list(query.limit(STATS_SCAN_LIMIT + 1).stream(**read_options, timeout=READ_TIMEOUT_SECONDS, retry=None))
    distinct = scan.get("races", 0) + len({row.get("raceId") for row in rows[:STATS_SCAN_LIMIT]})
    if len(rows) > STATS_SCAN_LIMIT:
        return counts, {**state, "scan": {"after": rows[STATS_SCAN_LIMIT - 1].get("raceId"),
                                        "at": scan_time, "races": distinct}}

    result = viewings.limit(STATS_VIEWING_LIMIT + 1).count(alias="total").get(
        **read_options, timeout=READ_TIMEOUT_SECONDS, retry=None
    )
    total = result[0][0].value
    counts = {"viewings": min(total, STATS_VIEWING_LIMIT), "races": distinct}
    if total > STATS_VIEWING_LIMIT:
        counts["viewingsCapped"] = True
    return counts, {"counts": counts, "computedAt": scan_time}


def public_profile(store, uid, viewer, *, settings_only=False):
    # Read consent, block edges and stats at a single consistent snapshot.
    ref = account_ref(store, uid)

    @firestore.transactional
    def read(tx):
        reads = ProjectionReads(7)
        author = visible_author(store, uid, viewer, tx, reads=reads)
        if author is None:
            return None, None, None
        username, account, snapshot = author
        owner = viewer == uid
        settings = account.get("fanProfile") or {}
        profile = {"uid": uid, "username": username, "races": []}
        if settings_only:
            profile["revision"] = account.get("fanProfileRevision", 0)
        # Suspension hides the profile additions from visitors while allowing the owner to withdraw them.
        if not active_author(author) and not owner:
            return profile, None, None
        for field in ("driver1", "driver2", "team"):
            if settings.get(field):
                profile[field] = settings[field]
        for race_id in settings.get("raceIds", [])[:3]:
            race = reads.get(store.collection("communityRaces").document(race_id), tx).to_dict()
            if approved_catalog_race(race) and race["raceId"] == race_id:
                profile["races"].append(race_metadata(race))
        if settings.get("showStats") is not True:
            return profile, None, None
        if owner:
            profile["showStats"] = True
        if settings_only:
            return profile, None, None
        stats, cache = public_stats(ref, snapshot, tx)
        if stats is not None:
            profile["stats"] = stats
        return profile, cache, snapshot.update_time

    profile, cache, version = read(store.transaction(read_only=True))
    if cache is not None:
        # No write lock on the diary. A concurrent consent change or newer cache wins.
        try:
            ref.update({"fanViewingStats": cache}, option=store.write_option(last_update_time=version),
                       timeout=READ_TIMEOUT_SECONDS, retry=None)
        except (FailedPrecondition, NotFound):
            pass
    return profile


def review_page(store, viewer, author, cursor, *, audience=None, authors=None):
    reads = ProjectionReads(REVIEW_READ_LIMIT)
    authors = {} if authors is None else authors
    if author:
        authors[author] = visible_author(store, author, viewer, reads=reads)
        if not active_author(authors[author]):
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
    documents = reads.scan(query, REVIEW_SCAN_LIMIT + 1)
    results, races = [], {}
    next_cursor = None
    last = None
    for index, document in enumerate(documents[:REVIEW_SCAN_LIMIT]):
        parts = document.reference.path.split("/")
        data = document.to_dict()
        if len(parts) != 4 or parts[0] != "communityRaces" or not RACE_ID.fullmatch(parts[1]):
            continue
        race_id = parts[1]
        position = [data["createdAt"].isoformat(), race_id, document.id]
        uid = data.get("authorUid")
        text = data.get("reviewText")
        rating = data.get("ratingHalfSteps")
        if (data.get("hidden") or data.get("deleted") or not uid or not text
                or type(rating) is not int or not 1 <= rating <= 10):
            last = position
            continue
        # Leave this row for the next page if all possible reads for it will not fit.
        if reads.remaining < (4 if uid not in authors else 0) + (1 if race_id not in races else 0):
            next_cursor = last
            break
        last = position
        if uid not in authors:
            authors[uid] = visible_author(store, uid, viewer, reads=reads)
        if not active_author(authors[uid]):
            continue
        if race_id not in races:
            race = reads.get(document.reference.parent.parent).to_dict()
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
        if len(documents) > REVIEW_SCAN_LIMIT:
            next_cursor = last
    return {"reviews": results, **({"cursor": next_cursor} if next_cursor else {})}


def read_community(store, viewer, data):
    action = data.get("action")
    if action == "recent" and set(data) <= {"action", "cursor"}:
        return review_page(store, viewer, None, data.get("cursor"))
    if action == "settings" and set(data) == {"action", "uid"} and viewer is not None and viewer == data["uid"]:
        return {"profile": public_profile(store, identifier(viewer), viewer, settings_only=True)}
    if action == "profile" and set(data) == {"action", "uid"}:
        uid = identifier(data["uid"])
        profile = public_profile(store, uid, viewer)
        return {"profile": profile, **(review_page(store, viewer, uid, None) if profile else {"reviews": []})}
    if action == "reviews" and set(data) <= {"action", "uid", "cursor"}:
        return review_page(store, viewer, identifier(data.get("uid")), data.get("cursor"))
    invalid("Invalid fan profile request.")
