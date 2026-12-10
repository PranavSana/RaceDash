"""Race Ratings: public Firestore reads, authenticated and transactional callable writes.

The existing BFF remains the canonical current-season calendar/results source.
No authentication email/name/photo is copied into public community documents.
"""
import re
import json
import logging
import os
from datetime import datetime, timezone
from pathlib import Path

from firebase_admin import initialize_app, db, firestore
from firebase_functions import https_fn, scheduler_fn, options
from google.cloud.firestore_v1.base_query import FieldFilter
from fan_community import read_community, save_profile
from fan_social import read_social, write_social
from catalog import CURRENT_SEASON, approved_catalog_race, canonical_id, upsert_catalog
from community_safety import (
    fail, invalid, identifier, text_value, authenticated, require_account,
    account_ref, require_interaction, accept_terms, safety_action, adjust_rating,
    archive_ref, tombstone, delete_account_request, continue_deletion, commit_mutation,
    comment_vote_ref, comment_vote_totals, purge_list,
)

def runtime_config():
    raw_config = os.environ.get("FIREBASE_CONFIG", "").strip()
    if raw_config and not raw_config.startswith("{"):
        raw_config = Path(raw_config).read_text()
    config = json.loads(raw_config) if raw_config else {}
    project = config.get("projectId") or os.environ.get("GCLOUD_PROJECT") or os.environ.get("GOOGLE_CLOUD_PROJECT")
    if not isinstance(project, str) or not re.fullmatch(r"[a-z][a-z0-9-]{4,28}[a-z0-9]", project):
        raise RuntimeError("Firebase must supply the deployed project ID.")

    # Older local fixtures use this namespace on loopback. Deployed staging uses its own database.
    if (project == "demo-racedash-community"
            and os.environ.get("FIREBASE_DATABASE_EMULATOR_HOST") == "127.0.0.1:9000"):
        database_url = "https://racedash99-default-rtdb.asia-southeast1.firebasedatabase.app"
    else:
        database_url = config.get("databaseURL") or f"https://{project}-default-rtdb.asia-southeast1.firebasedatabase.app"
    return project, database_url


PROJECT, DATABASE_URL = runtime_config()
initialize_app(options={"projectId": PROJECT, "databaseURL": DATABASE_URL})
options.set_global_options(
    region="asia-southeast1", min_instances=0, max_instances=1,
    service_account=f"community-runtime@{PROJECT}.iam.gserviceaccount.com",
)
STORE = firestore.client()
RACES = STORE.collection("communityRaces")
USERS = STORE.collection("communityUsers")
NAMES = STORE.collection("communityUsernames")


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
        require_account(STORE, tx, uid, allow_new=True, acceptance=True)
        user = user_ref.get(transaction=tx)
        name = name_ref.get(transaction=tx)
        if user.exists:
            existing = user.to_dict()
            if existing["normalizedUsername"] == normalized:
                return {"username": existing["username"]}
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Your username is already set.")
        if name.exists:
            fail(https_fn.FunctionsErrorCode.ALREADY_EXISTS, "That username is taken.")
        tx.set(account_ref(STORE, uid), {"createdAt": firestore.SERVER_TIMESTAMP}, merge=True)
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
    if not approved_catalog_race(race):
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
    if race.get("catalogSource") == "bff":
        root = f"/season_{race['season']}/live_data"
        current = db.reference(f"{root}/calendar/{race['sourceCalendarKey']}").get()
        results = db.reference(f"{root}/resultsByRound/{race['round']}/raceResults").get()
        if (not isinstance(current, dict) or current.get("round") != race["round"]
                or current.get("meetingKey") != race.get("sourceMeetingKey")
                or not completed_gp(current, results)):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
    # Legacy/OpenF1 catalog records require approved provenance and are created by Admin tooling only.


@https_fn.on_call()
def acceptCommunityTerms(req: https_fn.CallableRequest):
    return accept_terms(STORE, authenticated(req), req.data)


@https_fn.on_call()
def communitySafety(req: https_fn.CallableRequest):
    uid = authenticated(req)
    if req.data.get("targetType") == "list":
        invalid("Use the race list reporting action.")
    return safety_action(STORE, uid, req.data)


@https_fn.on_call()
def deleteRaceDashAccount(req: https_fn.CallableRequest):
    return delete_account_request(STORE, req)


@https_fn.on_call()
def prepareRaceTracking(req: https_fn.CallableRequest):
    uid = authenticated(req)
    if req.data:
        invalid("No tracking data is needed for setup.")

    @firestore.transactional
    def prepare(tx):
        account = require_account(STORE, tx, uid, allow_new=True)
        if not account:
            tx.set(account_ref(STORE, uid), {"createdAt": firestore.SERVER_TIMESTAMP}, merge=True)
        return {"ready": True}

    return prepare(STORE.transaction())


# The local demo runner has no Play Integrity provider. Cloud deployments enforce App Check.
DEMO_EMULATOR = (
    os.environ.get("FUNCTIONS_EMULATOR") == "true"
    and PROJECT == "demo-racedash-community"
    and os.environ.get("FIRESTORE_EMULATOR_HOST") == "127.0.0.1:8080"
)


@https_fn.on_call(enforce_app_check=not DEMO_EMULATOR)
def saveFanProfile(req: https_fn.CallableRequest):
    return save_profile(STORE, authenticated(req), req.data)


# Each Gen 2 read service has its own capacity, independent from writes and deletion.
FAN_READ_OPTIONS = {"max_instances": 4, "concurrency": 8, "cpu": 1, "timeout_sec": 25,
                    "enforce_app_check": not DEMO_EMULATOR}


@https_fn.on_call(**FAN_READ_OPTIONS)
def readFanCommunity(req: https_fn.CallableRequest):
    if not isinstance(req.data, dict):
        invalid("Invalid request.")
    return read_community(STORE, req.auth.uid if req.auth else None, req.data)


@https_fn.on_call(enforce_app_check=not DEMO_EMULATOR)
def writeFanSocial(req: https_fn.CallableRequest):
    return write_social(STORE, authenticated(req), req.data)


@https_fn.on_call(**FAN_READ_OPTIONS)
def readFanSocial(req: https_fn.CallableRequest):
    if not isinstance(req.data, dict):
        invalid("Invalid request.")
    viewer = (authenticated(req) if req.data.get("action") == "activity"
              else req.auth.uid if req.auth else None)
    return read_social(STORE, viewer, req.data)


@https_fn.on_call()
def writeRaceCommunity(req: https_fn.CallableRequest):
    uid = authenticated(req)
    data = req.data
    action = data.get("action")
    if action not in ("saveRating", "deleteRating", "addComment", "editComment", "deleteComment", "voteComment"):
        invalid("Unknown community action.")
    if action == "voteComment" and (set(data) != {"action", "raceId", "reviewId", "commentId", "vote"}
                                    or data.get("vote") not in ("UP", "DOWN", "NONE")):
        invalid("Choose UP, DOWN or NONE using only the comment identifiers and vote.")
    posting = action in ("saveRating", "addComment", "editComment", "voteComment")
    race_id = identifier(data.get("raceId"))
    race_ref = RACES.document(race_id)
    if posting:
        catalog = race_ref.get().to_dict()
        if catalog is None or catalog.get("raceId") != race_id:
            fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This Grand Prix is not available.")
        canonical_eligibility(catalog)
    index_ref = account_ref(STORE, uid).collection("ratings").document(race_id)
    # Allocate once across transaction retries; the private index enforces uniqueness.
    proposed_ref = race_ref.collection("reviews").document()
    requested_review = identifier(data.get("reviewId")) if "Comment" in action else None
    comment_id = identifier(data.get("commentId")) if "Comment" in action else None
    body = ""
    half_steps = None
    if action == "saveRating":
        half_steps = data.get("ratingHalfSteps")
        if type(half_steps) is not int or not 1 <= half_steps <= 10:
            invalid("Choose a rating from 0.5 to 5 stars.")
        body = text_value(data.get("reviewText", ""))
    elif action in ("addComment", "editComment"):
        body = text_value(data.get("text"), required=True)
    requested_parent = data.get("parentId", "") if action == "addComment" else ""
    if requested_parent != "":
        identifier(requested_parent)

    @firestore.transactional
    def write(tx):
        require_account(STORE, tx, uid, posting=posting)
        user = USERS.document(uid).get(transaction=tx).to_dict()
        race = race_ref.get(transaction=tx).to_dict()
        index = index_ref.get(transaction=tx).to_dict() if requested_review is None else None
        review_ref = (race_ref.collection("reviews").document(requested_review) if requested_review
                      else race_ref.collection("reviews").document(index["reviewId"]) if index else proposed_ref)
        review = review_ref.get(transaction=tx).to_dict()
        comment_ref = review_ref.collection("comments").document(comment_id) if comment_id else None
        comment = comment_ref.get(transaction=tx).to_dict() if comment_ref else None
        vote_ref = comment_vote_ref(STORE, uid, comment_ref) if action == "voteComment" else None
        vote = vote_ref.get(transaction=tx).to_dict() if vote_ref else None
        parent_id = comment.get("parentId", "") if action == "editComment" and comment else requested_parent
        parent_ref = review_ref.collection("comments").document(parent_id) if parent_id else None
        parent = parent_ref.get(transaction=tx).to_dict() if parent_ref else None
        if not user:
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Choose a RaceDash username first.")
        if not race or (posting and (not approved_catalog_race(race) or race.get("raceId") != race_id)):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This Grand Prix is not available.")
        if posting and requested_review:
            if (review or {}).get("hidden") or (parent or {}).get("hidden"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This discussion is unavailable.")
            require_interaction(STORE, tx, uid, (review or {}).get("authorUid"))
            require_interaction(STORE, tx, uid, (parent or {}).get("authorUid"))
        if action == "voteComment":
            if (not review or review.get("hidden")
                    or not comment or comment.get("deleted") or comment.get("hidden")):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This comment is not available for voting.")
            require_interaction(STORE, tx, uid, comment.get("authorUid"))
            if vote and (vote.get("commentPath") != comment_ref.path or vote.get("vote") not in ("UP", "DOWN")):
                fail(https_fn.FunctionsErrorCode.INTERNAL, "Comment vote requires administrator attention.")
            before, desired = vote["vote"] if vote else "NONE", data["vote"]
            totals = comment_vote_totals(comment, before, desired)
            if before != desired or any(key not in comment for key in totals):
                tx.update(comment_ref, totals)
            if before != desired:
                if desired == "NONE":
                    tx.delete(vote_ref)
                else:
                    tx.set(vote_ref, {"commentPath": comment_ref.path, "raceId": race_id,
                                      "reviewId": review_ref.id, "commentId": comment_id,
                                      "vote": desired, "updatedAt": firestore.SERVER_TIMESTAMP})
            return {"ok": True, "reviewId": review_ref.id, "commentId": comment_id,
                    "vote": desired, **totals}
        stamp = firestore.SERVER_TIMESTAMP
        if action in ("saveRating", "deleteRating"):
            if action == "deleteRating" and not index:
                return {"ok": True}
            if review and review.get("authorUid") not in (None, "", uid):
                fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This rating belongs to another account.")
            if action == "saveRating" and review and review.get("hidden"):
                fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This review is hidden by moderation.")
            if action == "saveRating":
                # Identical retries need no writes to the contended race aggregate or edit timestamp.
                if (review and not review.get("deleted") and review.get("ratingHalfSteps") == half_steps
                        and review.get("reviewText", "") == body and review.get("hasReview") == bool(body)
                        and review.get("feedVisible") == bool(body or review.get("commentCount", 0))):
                    return {"ok": True, "reviewId": review_ref.id}
                replacement = {
                    "authorUid": uid, "username": user["username"], "ratingHalfSteps": half_steps,
                    "reviewText": body, "hasReview": bool(body), "deleted": False, "hidden": False,
                    "feedVisible": bool(body or (review or {}).get("commentCount", 0)),
                    "createdAt": review["createdAt"] if review else stamp, "updatedAt": stamp,
                    "commentCount": (review or {}).get("commentCount", 0),
                    "rootCommentCount": (review or {}).get("rootCommentCount", 0),
                }
                tx.set(index_ref, {"reviewId": review_ref.id})
            else:
                if not review:
                    return {"ok": True}
                replacement = tombstone(review, True)
                tx.delete(archive_ref(STORE, review_ref))
            adjust_rating(tx, race_ref, race, review, replacement)
            tx.set(review_ref, replacement)
        elif action == "addComment":
            if comment:
                if comment.get("authorUid") != uid:
                    fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This comment ID is unavailable.")
                return {"ok": True, "reviewId": review_ref.id}
            if not review or (not review.get("hasReview") and not review.get("commentCount", 0)):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This review has no discussion.")
            if parent_ref and parent is None:
                invalid("The parent comment is not in this discussion.")
            if parent_id == comment_id:
                invalid("A comment cannot reply to itself.")
            tx.create(comment_ref, {
                "authorUid": uid, "username": user["username"], "parentId": parent_id,
                "text": body, "createdAt": stamp, "updatedAt": stamp, "deleted": False,
                "hidden": False, "childCount": 0,
                "upvoteCount": 0, "downvoteCount": 0, "voteScore": 0, "voteRevision": 0,
            })
            tx.update(review_ref, {"commentCount": firestore.Increment(1), "feedVisible": True,
                                   "rootCommentCount": firestore.Increment(0 if parent_id else 1)})
            tx.update(race_ref, {"commentCount": firestore.Increment(1)})
            if parent_ref:
                tx.update(parent_ref, {"childCount": firestore.Increment(1)})
        else:
            if comment and comment.get("deleted") and action == "deleteComment":
                return {"ok": True, "reviewId": review_ref.id}
            if not comment or comment.get("authorUid") != uid:
                fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "You can only change your own comments.")
            if action == "editComment":
                if comment.get("deleted") or comment.get("hidden"):
                    fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This comment cannot be edited.")
                tx.update(comment_ref, {"text": body, "updatedAt": stamp})
            else:
                tx.set(comment_ref, tombstone(comment, False))
                tx.delete(archive_ref(STORE, comment_ref))
        return {"ok": True, "reviewId": review_ref.id}

    # Ratings on one race contend on its aggregate; allow a full group to serialize.
    return commit_mutation(STORE, write)


@scheduler_fn.on_schedule(schedule="every 5 minutes", timezone="UTC", timeout_sec=540)
def processCommunityDeletions(event: scheduler_fn.ScheduledEvent) -> None:
    # Each invocation selects a bounded fair page; leases cover scheduler overlap.
    jobs = STORE.collection("communityDeletionJobs").where(
        filter=FieldFilter("nextAttemptAt", "<=", datetime.now(timezone.utc))
    ).order_by("nextAttemptAt").limit(10).stream()
    for job in jobs:
        try:
            continue_deletion(STORE, job.id)
        except Exception as error:
            logging.error("Community deletion page failed: %s", type(error).__name__)

    removed = STORE.collection("communityFanLists").where(filter=FieldFilter("pendingPurge", "==", True))
    for removed_list in removed.limit(10).stream():
        try:
            purge_list(STORE, removed_list.reference)
        except Exception as error:
            logging.error("Community list cleanup failed: %s", type(error).__name__)


@scheduler_fn.on_schedule(schedule="every 30 minutes", timezone="UTC", timeout_sec=120)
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
        race_id = canonical_id(CURRENT_SEASON, round_number)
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
            race_date = race_date.astimezone(timezone.utc)
        except (ValueError, TypeError, AttributeError):
            if ref.get().exists:
                ref.update({"completed": False})
            continue

        metadata = {
            "raceId": race_id, "season": CURRENT_SEASON, "decade": CURRENT_SEASON // 10 * 10,
            "round": round_number, "sessionKind": "gp", "raceName": race["raceName"],
            "circuitName": race.get("circuitName", ""), "circuitRef": str(race.get("circuitKey", "")),
            "location": race.get("location", ""), "country": race.get("countryName", ""),
            "raceDate": race_date, "raceDateOnly": race_date.date().isoformat(),
            "completed": completed, "catalogSource": "bff", "sourceCalendarKey": source_key,
            "sourceMeetingKey": race.get("meetingKey"), "sourceSessionKey": session.get("sessionKey"),
        }
        upsert_catalog(STORE, metadata)

    # A race removed from the canonical calendar must stop appearing in community reads.
    for old in RACES.where(filter=FieldFilter("season", "==", CURRENT_SEASON)).stream():
        data = old.to_dict()
        if data.get("catalogSource") == "bff" and old.id not in seen_ids:
            old.reference.update({"completed": False})
