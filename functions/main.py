"""Race Ratings: public Firestore reads, authenticated and transactional callable writes.

The existing BFF remains the canonical current-season calendar/results source.
No authentication email/name/photo is copied into public community documents.
"""
import re
from datetime import datetime, timezone

from firebase_admin import initialize_app, db, firestore
from firebase_functions import https_fn, scheduler_fn, options
from google.cloud.firestore_v1.base_query import FieldFilter

initialize_app(options={
    "databaseURL": "https://racedash99-default-rtdb.asia-southeast1.firebasedatabase.app"
})
options.set_global_options(region="asia-southeast1", max_instances=10)
STORE = firestore.client()
RACES = STORE.collection("communityRaces")
USERS = STORE.collection("communityUsers")
NAMES = STORE.collection("communityUsernames")
CURRENT_SEASON = 2026  # Matches the existing BFF's season_2026/live_data root.
MAX_TEXT = 500


def fail(code, message):
    raise https_fn.HttpsError(code=code, message=message)


def invalid(message):
    fail(https_fn.FunctionsErrorCode.INVALID_ARGUMENT, message)


def identifier(value):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,128}", value):
        invalid("Invalid identifier.")
    return value


def text_value(value, required=False):
    # Android String.length counts UTF-16 units, including two for supplementary characters.
    if not isinstance(value, str) or len(value.encode("utf-16-le")) // 2 > MAX_TEXT:
        invalid("Text must be 500 characters or fewer.")
    value = value.strip()
    if required and not value:
        invalid("Write a comment first.")
    return value


def authenticated(req):
    if req.auth is None:
        fail(https_fn.FunctionsErrorCode.UNAUTHENTICATED, "Sign in to participate.")
    if not isinstance(req.data, dict):
        invalid("Invalid request.")
    return req.auth.uid


@https_fn.on_call()
def claimCommunityUsername(req: https_fn.CallableRequest):
    uid = authenticated(req)
    display = req.data.get("username")
    if not isinstance(display, str):
        invalid("Choose a username.")
    display = display.strip()
    if not re.fullmatch(r"[A-Za-z0-9_]{1,12}", display):
        invalid("Use 1–12 letters, numbers or underscores.")
    normalized = display.lower()
    user_ref, name_ref = USERS.document(uid), NAMES.document(normalized)

    @firestore.transactional
    def claim(tx):
        user = user_ref.get(transaction=tx)
        name = name_ref.get(transaction=tx)
        if user.exists:
            existing = user.to_dict()
            if existing["normalizedUsername"] == normalized:
                return {"username": existing["username"]}
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Your username is already set.")
        if name.exists:
            fail(https_fn.FunctionsErrorCode.ALREADY_EXISTS, "That username is taken.")
        tx.create(name_ref, {"uid": uid})
        tx.create(user_ref, {"uid": uid, "username": display,
                             "normalizedUsername": normalized, "createdAt": firestore.SERVER_TIMESTAMP})
        return {"username": display}

    return claim(STORE.transaction())


def entries(value):
    if isinstance(value, list):
        return [(str(i), entry) for i, entry in enumerate(value) if isinstance(entry, dict)]
    if isinstance(value, dict):
        return [(str(key), entry) for key, entry in value.items() if isinstance(entry, dict)]
    return []


def completed_gp(race, race_results):
    sessions = [s for _, s in entries(race.get("sessions")) if s.get("name") == "Race"]
    return (race.get("status") == "COMPLETED" and len(sessions) == 1
            and sessions[0].get("status") == "COMPLETED"
            and isinstance(race_results, (list, dict)) and bool(race_results))


def canonical_eligibility(race):
    if not race.get("completed") or race.get("sessionKind") != "gp":
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
    if race.get("catalogSource") not in ("bff", "historical"):
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
    if race.get("catalogSource") == "bff":
        root = f"/season_{race['season']}/live_data"
        current = db.reference(f"{root}/calendar/{race['sourceCalendarKey']}").get()
        results = db.reference(f"{root}/resultsByRound/{race['round']}/raceResults").get()
        if (not isinstance(current, dict) or current.get("round") != race["round"]
                or current.get("meetingKey") != race.get("sourceMeetingKey")
                or not completed_gp(current, results)):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
    # Historical catalog entries are only imported by trusted Admin SDK tooling.


@https_fn.on_call()
def writeRaceCommunity(req: https_fn.CallableRequest):
    uid = authenticated(req)
    data = req.data
    action = data.get("action")
    race_id = identifier(data.get("raceId"))
    race_ref = RACES.document(race_id)
    catalog = race_ref.get().to_dict()
    if catalog is None:
        fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This Grand Prix is not available.")
    canonical_eligibility(catalog)
    if action not in ("saveRating", "deleteRating", "addComment", "editComment", "deleteComment"):
        invalid("Unknown community action.")
    review_uid = uid if action in ("saveRating", "deleteRating") else identifier(data.get("reviewUid"))
    review_ref = race_ref.collection("reviews").document(review_uid)
    comment_ref = None
    parent_ref = None
    parent_id = ""
    body = ""
    half_steps = None
    if action == "saveRating":
        half_steps = data.get("ratingHalfSteps")
        if type(half_steps) is not int or not 1 <= half_steps <= 10:
            invalid("Choose a rating from 0.5 to 5 stars.")
        body = text_value(data.get("reviewText", ""))
    elif action == "addComment":
        body = text_value(data.get("text"), required=True)
        # The client keeps an ID across retries; duplicate submission is idempotent.
        comment_ref = review_ref.collection("comments").document(identifier(data.get("commentId")))
        parent_id = data.get("parentId", "")
        if parent_id:
            parent_ref = review_ref.collection("comments").document(identifier(parent_id))
        elif parent_id != "":
            invalid("Invalid parent comment.")
    elif action in ("editComment", "deleteComment"):
        comment_ref = review_ref.collection("comments").document(identifier(data.get("commentId")))
        if action == "editComment":
            body = text_value(data.get("text"), required=True)

    @firestore.transactional
    def write(tx):
        # All reads precede writes, including parent/ownership checks.
        user = USERS.document(uid).get(transaction=tx).to_dict()
        race = race_ref.get(transaction=tx).to_dict()
        review = review_ref.get(transaction=tx).to_dict()
        comment = comment_ref.get(transaction=tx).to_dict() if comment_ref else None
        parent = parent_ref.get(transaction=tx).to_dict() if parent_ref else None
        if not user:
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Choose a RaceDash username first.")
        if not race or not race.get("completed") or race.get("sessionKind") != "gp":
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
        stamp = firestore.SERVER_TIMESTAMP
        if action in ("saveRating", "deleteRating"):
            was_active = bool(review and not review.get("deleted"))
            old_rating = review.get("ratingHalfSteps", 0) if was_active else 0
            old_written = bool(was_active and review.get("reviewText"))
            active = action == "saveRating"
            new_rating = half_steps if active else 0
            written = bool(active and body)
            count = race["ratingCount"] + int(active) - int(was_active)
            total = race["ratingSumHalfSteps"] + new_rating - old_rating
            tx.update(race_ref, {
                "ratingCount": count, "ratingSumHalfSteps": total, "rated": count > 0,
                "averageRating": total / (2 * count) if count else 0,
                "writtenReviewCount": race["writtenReviewCount"] + int(written) - int(old_written),
            })
            # Retain one UID-keyed node so existing discussions and retry semantics survive deletion.
            tx.set(review_ref, {
                "uid": uid, "username": user["username"], "ratingHalfSteps": new_rating,
                "reviewText": body if active else "", "hasReview": written, "deleted": not active,
                "feedVisible": written or bool(review and review.get("commentCount", 0)),
                "createdAt": review["createdAt"] if review else stamp, "updatedAt": stamp,
                "commentCount": review.get("commentCount", 0) if review else 0,
                "rootCommentCount": review.get("rootCommentCount", 0) if review else 0,
            })
        elif action == "addComment":
            if comment:
                if comment["authorUid"] != uid:
                    fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This comment belongs to another account.")
                return {"ok": True}
            if not review or (not review.get("hasReview") and not review.get("commentCount", 0)):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This review has no discussion.")
            if parent_ref and parent is None:
                invalid("The parent comment is not in this discussion.")
            tx.create(comment_ref, {
                "authorUid": uid, "username": user["username"], "parentId": parent_id,
                "text": body, "createdAt": stamp, "updatedAt": stamp, "deleted": False,
                "childCount": 0,
            })
            tx.update(review_ref, {"commentCount": firestore.Increment(1), "feedVisible": True,
                                   "rootCommentCount": firestore.Increment(0 if parent_id else 1)})
            tx.update(race_ref, {"commentCount": firestore.Increment(1)})
            if parent_ref:
                tx.update(parent_ref, {"childCount": firestore.Increment(1)})
        else:
            if not comment or comment["authorUid"] != uid:
                fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "You can only change your own comments.")
            if comment["deleted"]:
                if action == "deleteComment":
                    return {"ok": True}
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This comment was deleted.")
            tx.update(comment_ref, {"text": body if action == "editComment" else "",
                                    "deleted": action == "deleteComment", "updatedAt": stamp})
        return {"ok": True}

    return write(STORE.transaction())


@scheduler_fn.on_schedule(schedule="every 30 minutes", time_zone="UTC", timeout_sec=120)
def syncCommunityCatalog(event: scheduler_fn.ScheduledEvent) -> None:
    """Materialize ranking metadata from the BFF; never download reviews to rank races."""
    root = f"/season_{CURRENT_SEASON}/live_data"
    calendar = db.reference(f"{root}/calendar").get()
    if not calendar:
        raise ValueError("Canonical calendar unavailable; existing community data left untouched")
    seen_ids = set()
    for source_key, race in entries(calendar):
        round_number = race.get("round")
        if type(round_number) is not int or round_number < 1:
            continue
        race_id = f"{CURRENT_SEASON}-{round_number:02d}-gp"
        seen_ids.add(race_id)
        ref = RACES.document(race_id)
        # Read only the GP classification, never the BFF's full lap/telemetry history.
        classification = db.reference(f"{root}/resultsByRound/{round_number}/raceResults").get() if race.get("status") == "COMPLETED" else None
        completed = completed_gp(race, classification)
        session = next((s for _, s in entries(race.get("sessions")) if s.get("name") == "Race"), {})
        raw_date = session.get("dateTime", "")
        try:
            race_date = datetime.fromisoformat(raw_date.replace("Z", "+00:00"))
            if race_date.tzinfo is None:
                race_date = race_date.replace(tzinfo=timezone.utc)
        except (ValueError, TypeError, AttributeError):
            if ref.get().exists:
                ref.update({"completed": False})
            continue

        @firestore.transactional
        def sync(tx):
            old = ref.get(transaction=tx).to_dict()
            if old and old.get("sourceMeetingKey") != race.get("meetingKey"):
                # Round reassignment must be reconciled by an operator; never move existing ratings.
                raise ValueError(f"Canonical round identity changed for {race_id}")
            if not completed and not old:
                return
            metadata = {
                "raceId": race_id, "season": CURRENT_SEASON, "decade": CURRENT_SEASON // 10 * 10,
                "round": round_number, "sessionKind": "gp", "raceName": race["raceName"],
                "circuitName": race.get("circuitName", ""), "raceDate": race_date,
                "completed": completed, "catalogSource": "bff", "sourceCalendarKey": source_key,
                "sourceMeetingKey": race.get("meetingKey"),
            }
            if old is None:
                metadata.update(ratingCount=0, ratingSumHalfSteps=0, averageRating=0,
                                writtenReviewCount=0, commentCount=0, rated=False)
            tx.set(ref, metadata, merge=True)
            if completed:
                tx.set(STORE.collection("communityCatalog").document(str(CURRENT_SEASON)),
                       {"season": CURRENT_SEASON, "decade": CURRENT_SEASON // 10 * 10})
        sync(STORE.transaction())

    # A race removed from the canonical calendar must stop appearing in community reads.
    for old in RACES.where(filter=FieldFilter("season", "==", CURRENT_SEASON)).stream():
        data = old.to_dict()
        if data.get("catalogSource") == "bff" and old.id not in seen_ids:
            old.reference.update({"completed": False})
