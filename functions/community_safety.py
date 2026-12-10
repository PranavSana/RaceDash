"""Trusted community policy, moderation and bounded, resumable account erasure.

Imported by callables and the Admin CLI; importing never initializes Firebase.
"""
import hashlib
import json
import re
import random
import time
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

from firebase_admin import auth, firestore
from firebase_functions import https_fn
from google.cloud.firestore_v1.base_query import FieldFilter
from google.api_core.exceptions import Aborted, NotFound

LEGAL_VERSIONS = json.loads(Path(__file__).with_name("legal_versions.json").read_text())
REPORT_REASONS = {"harassment", "hate", "violence", "sexual", "privacy", "spam",
                  "impersonation", "ip", "illegal", "other"}
PAGE_SIZE = 25


def fail(code, message, reason=None):
    raise https_fn.HttpsError(code=code, message=message, details={"reason": reason} if reason else None)


def invalid(message):
    fail(https_fn.FunctionsErrorCode.INVALID_ARGUMENT, message)


def identifier(value):
    if not isinstance(value, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,128}", value):
        invalid("Invalid identifier.")
    return value


def commit_mutation(store, write):
    # A fresh retry ID breaks lock starvation after the SDK exhausts its own bounded retries.
    for attempt in range(2):
        try:
            return write(store.transaction(max_attempts=10))
        except ValueError as error:
            if attempt or not isinstance(error.__cause__, Aborted):
                raise
            time.sleep(random.uniform(.05, .15))


def text_value(value, required=False):
    # Match Android String.length; surrogate input is invalid rather than a server error.
    try:
        valid = isinstance(value, str) and len(value.encode("utf-16-le")) // 2 <= 500
    except UnicodeEncodeError:
        valid = False
    if not valid:
        invalid("Text must be 500 characters or fewer.")
    value = value.strip()
    if required and not value:
        invalid("Text is required.")
    return value


def live_auth(uid):
    try:
        user = auth.get_user(uid)
    except auth.UserNotFoundError:
        fail(https_fn.FunctionsErrorCode.UNAUTHENTICATED, "Sign in again.")
    if user.disabled:
        fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This account is disabled.")


def authenticated(req):
    if req.auth is None:
        fail(https_fn.FunctionsErrorCode.UNAUTHENTICATED, "Sign in to participate.")
    if not isinstance(req.data, dict):
        invalid("Invalid request.")
    live_auth(req.auth.uid)
    return req.auth.uid


def account_ref(store, uid):
    return store.collection("communityAccounts").document(uid)


def require_account(store, tx, uid, *, posting=False, allow_new=False, acceptance=False):
    account = account_ref(store, uid).get(transaction=tx).to_dict() or {}
    job = store.collection("communityDeletionJobs").document(uid).get(transaction=tx)
    if account.get("deleting") or job.exists:
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Account deletion is in progress.", "posting-restricted")
    if allow_new:
        # Recheck after reading the deletion lock: a stale ID token cannot recreate erased data.
        live_auth(uid)
    elif not account:
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Set up your RaceDash account first.")
    if (posting or acceptance) and account.get("suspended"):
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Community posting is suspended.", "posting-restricted")
    if posting and any(account.get(key) != value for key, value in LEGAL_VERSIONS.items()):
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION,
             "Accept the current Terms of Use and Community Guidelines before posting.", "terms-required")
    return account


def require_interaction(store, tx, uid, target_uid):
    if not target_uid or target_uid == uid:
        return
    target = account_ref(store, target_uid).get(transaction=tx).to_dict()
    blocked = account_ref(store, uid).collection("blocks").document(target_uid).get(transaction=tx)
    reverse = account_ref(store, target_uid).collection("blocks").document(uid).get(transaction=tx)
    if not target or target.get("deleting") or blocked.exists or reverse.exists:
        # Do not reveal which party blocked the other.
        fail(https_fn.FunctionsErrorCode.PERMISSION_DENIED, "This interaction is unavailable.")


def accept_terms(store, uid, data):
    if any(data.get(key) != value for key, value in LEGAL_VERSIONS.items()):
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Open and accept the current legal documents.", "terms-required")

    @firestore.transactional
    def accept(tx):
        require_account(store, tx, uid, allow_new=True, acceptance=True)
        tx.set(account_ref(store, uid), {**LEGAL_VERSIONS, "acceptedAt": firestore.SERVER_TIMESTAMP}, merge=True)
    accept(store.transaction())
    return {"ok": True, **LEGAL_VERSIONS}


def safety_action(store, uid, data):
    action = data.get("action")
    if action not in ("report", "block", "unblock"):
        invalid("Unknown safety action.")
    target_type = data.get("targetType") if action == "report" else "user"
    if target_type not in ("user", "review", "comment", "list"):
        invalid("Invalid report target.")
    if action == "report":
        reason = data.get("reason")
        if not isinstance(reason, str) or reason not in REPORT_REASONS:
            invalid("Choose a report reason.")
        details = text_value(data.get("details", ""))
    if target_type == "user":
        target_uid = identifier(data.get("targetUid"))
        target_ref = store.collection("communityUsers").document(target_uid)
    elif target_type == "list":
        target_ref = store.collection("communityFanLists").document(identifier(data.get("listId")))
    else:
        race_id, review_id = identifier(data.get("raceId")), identifier(data.get("reviewId"))
        race_ref = store.collection("communityRaces").document(race_id)
        target_ref = race_ref.collection("reviews").document(review_id)
        if target_type == "comment":
            target_ref = target_ref.collection("comments").document(identifier(data.get("commentId")))
    report_ref = store.collection("communityReports").document()

    @firestore.transactional
    def change(tx):
        require_account(store, tx, uid, allow_new=True)
        target = target_ref.get(transaction=tx).to_dict()
        if action == "unblock":
            if target_uid == uid:
                invalid("You cannot block yourself.")
            tx.delete(account_ref(store, uid).collection("blocks").document(target_uid))
            return
        if not target or target.get("deleted"):
            fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This account or content is unavailable.")
        resolved_uid = target_uid if target_type == "user" else target.get("authorUid")
        if not resolved_uid:
            fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This account or content is unavailable.")
        if data.get("targetUid") is not None and data["targetUid"] != resolved_uid:
            invalid("The reported account does not match this content.")
        if resolved_uid == uid:
            invalid("Choose another user's account or content.")
        target_account = account_ref(store, resolved_uid).get(transaction=tx).to_dict() or {}
        if target_account.get("deleting"):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This account or content is unavailable.")
        if target_type == "list":
            if not target.get("published") or target.get("hidden") or target_account.get("suspended"):
                fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This race list is unavailable.")
            require_interaction(store, tx, uid, resolved_uid)
        if target_type in ("review", "comment"):
            race = race_ref.get(transaction=tx).to_dict() or {}
            if race.get("completed") is not True:
                fail(https_fn.FunctionsErrorCode.NOT_FOUND, "This content is unavailable.")
        if action == "block":
            tx.set(account_ref(store, uid).collection("blocks").document(resolved_uid), {
                "targetUid": resolved_uid, "username": target.get("username", ""),
                "createdAt": firestore.SERVER_TIMESTAMP,
            })
        else:
            tx.create(report_ref, {
                "reporterUid": uid, "targetUid": resolved_uid, "targetType": target_type,
                "targetPath": target_ref.path, "reason": reason, "details": details,
                "createdAt": firestore.SERVER_TIMESTAMP, "status": "open",
            })
    change(store.transaction())
    return {"ok": True}


def adjust_rating(tx, race_ref, race, before, after):
    def contribution(review):
        active = bool(review and not review.get("deleted") and not review.get("hidden"))
        return (int(active), review.get("ratingHalfSteps", 0) if active else 0,
                int(bool(active and review.get("reviewText"))))
    old_count, old_sum, old_written = contribution(before)
    new_count, new_sum, new_written = contribution(after)
    count = race["ratingCount"] + new_count - old_count
    total = race["ratingSumHalfSteps"] + new_sum - old_sum
    written = race["writtenReviewCount"] + new_written - old_written
    if min(count, total, written) < 0:
        fail(https_fn.FunctionsErrorCode.INTERNAL, "Community totals require administrator attention.")
    tx.update(race_ref, {"ratingCount": count, "ratingSumHalfSteps": total, "rated": count > 0,
                         "averageRating": total / (2 * count) if count else 0,
                         "writtenReviewCount": written})


def archive_ref(store, content_ref):
    return store.collection("communityModerationArchive").document(
        hashlib.sha256(content_ref.path.encode()).hexdigest())


def comment_vote_ref(store, uid, comment_ref):
    return account_ref(store, uid).collection("commentVotes").document(
        hashlib.sha256(comment_ref.path.encode()).hexdigest())


def comment_vote_totals(comment, before, after):
    """Desired-state deltas are shared by voting and resumable account erasure."""
    up, down = comment.get("upvoteCount", 0), comment.get("downvoteCount", 0)
    score = comment.get("voteScore", up - down) if type(up) is int and type(down) is int else None
    revision = comment.get("voteRevision", 0)
    if (type(up) is not int or type(down) is not int or min(up, down) < 0
            or type(score) is not int or score != up - down
            or type(revision) is not int or revision < 0
            or before not in ("UP", "DOWN", "NONE") or after not in ("UP", "DOWN", "NONE")):
        fail(https_fn.FunctionsErrorCode.INTERNAL, "Comment totals require administrator attention.")
    up += int(after == "UP") - int(before == "UP")
    down += int(after == "DOWN") - int(before == "DOWN")
    if min(up, down) < 0:
        fail(https_fn.FunctionsErrorCode.INTERNAL, "Comment totals require administrator attention.")
    return {"upvoteCount": up, "downvoteCount": down, "voteScore": up - down,
            "voteRevision": revision + int(before != after)}


def remove_comment_vote(store, uid, vote_ref):
    @firestore.transactional
    def remove(tx):
        account = account_ref(store, uid).get(transaction=tx).to_dict() or {}
        vote = vote_ref.get(transaction=tx).to_dict()
        if not vote:
            return
        if not account.get("deleting"):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Account deletion is not in progress.")
        # Validate private metadata before following its document path, even for Admin-written data.
        path = vote.get("commentPath", "")
        parts = path.split("/") if isinstance(path, str) else []
        if (len(parts) != 6 or parts[0] != "communityRaces" or parts[2] != "reviews" or parts[4] != "comments"
                or parts[1::2] != [vote.get("raceId"), vote.get("reviewId"), vote.get("commentId")]
                or not all(re.fullmatch(r"[A-Za-z0-9_-]{1,128}", part) for part in parts[1::2])
                or vote_ref.id != hashlib.sha256(path.encode()).hexdigest()
                or vote.get("vote") not in ("UP", "DOWN")):
            fail(https_fn.FunctionsErrorCode.INTERNAL, "Comment vote requires administrator attention.")
        ref = store.document(path)
        comment = ref.get(transaction=tx).to_dict()
        if comment is not None:
            tx.update(ref, comment_vote_totals(comment, vote["vote"], "NONE"))
        tx.delete(vote_ref)
    remove(store.transaction(max_attempts=10))


def tombstone(content, is_review):
    result = {**content, "authorUid": "", "username": "", "deleted": True,
              "hidden": False, "updatedAt": firestore.SERVER_TIMESTAMP}
    if is_review:
        result.update(ratingHalfSteps=0, reviewText="", hasReview=False,
                      feedVisible=bool(content.get("commentCount", 0)))
    else:
        result["text"] = ""
    result.pop("uid", None)
    return result


def change_content(store, ref, action, *, reason="", operator="", deleting_uid=None):
    """One transaction for moderation and account erasure; discussion counters stay structural."""
    is_review = ref.parent.id == "reviews"
    review_ref = ref if is_review else ref.parent.parent
    race_ref = review_ref.parent.parent
    saved_ref = archive_ref(store, ref)
    event_ref = store.collection("communityModerationEvents").document()

    @firestore.transactional
    def change(tx):
        content = ref.get(transaction=tx).to_dict()
        saved = saved_ref.get(transaction=tx).to_dict()
        race = race_ref.get(transaction=tx).to_dict() if is_review else None
        if not content:
            return
        owner = content.get("authorUid") or (saved or {}).get("authorUid")
        state = account_ref(store, owner).get(transaction=tx).to_dict() if owner else None
        if deleting_uid is not None and owner != deleting_uid:
            return
        if action in ("erase", "remove"):
            replacement = tombstone(content, is_review)
        elif action == "hide":
            if content.get("deleted") or content.get("hidden") or not owner:
                return
            if not state or state.get("deleting"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This account is being deleted.")
            fields = ("authorUid", "username", "ratingHalfSteps", "reviewText", "hasReview") if is_review else ("authorUid", "username", "text")
            replacement = {**content, "hidden": True, "updatedAt": firestore.SERVER_TIMESTAMP,
                           "username": ""}
            if is_review:
                replacement.update(ratingHalfSteps=0, reviewText="", hasReview=False,
                                   feedVisible=bool(content.get("commentCount", 0)))
            else:
                replacement["text"] = ""
            tx.set(saved_ref, {"authorUid": owner, "contentPath": ref.path,
                               "fields": {key: content.get(key) for key in fields},
                               "reason": reason, "hiddenAt": firestore.SERVER_TIMESTAMP})
        elif action == "restore":
            if not saved or not content.get("hidden") or content.get("deleted"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "No restorable content exists.")
            if not owner or not state or state.get("deleting"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Deleted accounts cannot be restored.")
            live_auth(owner)
            replacement = {**content, **saved["fields"], "hidden": False,
                           "updatedAt": firestore.SERVER_TIMESTAMP}
            if is_review:
                replacement["feedVisible"] = bool(replacement.get("hasReview") or content.get("commentCount", 0))
        else:
            invalid("Unknown moderation action.")
        if is_review:
            if not race:
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "Missing race aggregate.")
            adjust_rating(tx, race_ref, race, content, replacement)
        tx.set(ref, replacement)
        if action != "hide":
            tx.delete(saved_ref)
        if action != "erase":
            tx.create(event_ref, {"targetUid": owner, "contentPath": ref.path, "action": action,
                                  "reason": reason, "operator": operator, "createdAt": firestore.SERVER_TIMESTAMP})
    change(store.transaction())


def list_tombstone(content):
    return {"authorUid": content["authorUid"], "deleted": True, "pendingPurge": True,
            "published": False, "updatedAt": firestore.SERVER_TIMESTAMP}


def change_list(store, ref, action, *, reason, operator):
    saved_ref = archive_ref(store, ref)
    event_ref = store.collection("communityModerationEvents").document()

    @firestore.transactional
    def change(tx):
        content = ref.get(transaction=tx).to_dict()
        saved = saved_ref.get(transaction=tx).to_dict()
        if not content or content.get("deleted"):
            return
        uid = content["authorUid"]
        owner = account_ref(store, uid).get(transaction=tx).to_dict() or {}
        if owner.get("deleting"):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This account is being deleted.")
        stamp = firestore.SERVER_TIMESTAMP
        if action == "hide":
            if not content.get("published") or content.get("hidden"):
                return
            tx.set(saved_ref, {"authorUid": uid, "contentPath": ref.path, "reason": reason, "hiddenAt": stamp,
                               "fields": {k: content[k] for k in ("title", "description", "raceIds", "publishedAt")}})
            tx.update(ref, {"hidden": True, "published": False, "updatedAt": stamp,
                            "description": "", "title": "List hidden by moderation", "raceIds": [],
                            "revision": firestore.Increment(1)})
        elif action == "restore":
            if not saved or not content.get("hidden"):
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "No restorable list exists.")
            if not owner:
                fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "This account is unavailable.")
            live_auth(uid)
            # Restoration returns a private draft. Its owner must choose to publish again.
            tx.update(ref, {**saved["fields"], "hidden": False, "published": False, "updatedAt": stamp,
                            "revision": firestore.Increment(1)})
            tx.delete(saved_ref)
        elif action == "remove":
            tx.set(ref, list_tombstone(content))
            tx.delete(saved_ref)
        else:
            invalid("Unknown moderation action.")
        tx.create(event_ref, {"targetUid": uid, "contentPath": ref.path, "action": action,
                              "reason": reason, "operator": operator, "createdAt": stamp})

    commit_mutation(store, change)


def purge_list(store, ref, *, erase=False):
    # The list is locked by its own tombstone or by its owner's deletion job.
    likes = list(ref.collection("fanListLikes").limit(PAGE_SIZE).stream())
    if likes:
        batch = store.batch()
        for like in likes:
            batch.delete(like.reference)
        batch.commit()
    elif erase:
        ref.delete()
    else:
        # Keep a minimal tombstone until account deletion so stale requests cannot resurrect it.
        try:
            ref.update({"pendingPurge": firestore.DELETE_FIELD})
        except NotFound:
            pass


def remove_list_like(store, uid, ref):
    list_ref = ref.parent.parent

    @firestore.transactional
    def remove(tx):
        current = list_ref.get(transaction=tx).to_dict()
        like = ref.get(transaction=tx).to_dict()
        if not like or like.get("likerUid") != uid:
            return
        if current and not current.get("deleted"):
            tx.update(list_ref, {"likeCount": max(0, current["likeCount"] - 1)})
        tx.delete(ref)

    commit_mutation(store, remove)


def suspend_account(store, uid, suspended, reason, operator):
    @firestore.transactional
    def change(tx):
        require_account(store, tx, uid)
        tx.set(account_ref(store, uid), {"suspended": suspended}, merge=True)
        tx.create(store.collection("communityModerationEvents").document(), {
            "targetUid": uid, "action": "suspend" if suspended else "unsuspend", "reason": reason,
            "operator": operator, "createdAt": firestore.SERVER_TIMESTAMP,
        })
    change(store.transaction())


SOCIAL_DELETION_PHASES = ("fanLists", "fanListLikes", "incomingFollows", "fanFollowing")
DELETION_PHASES = ("reviews", "comments", "reportsBy", "reportsAbout", "archives", "moderation",
                   "incomingBlocks", "blocks", "ratings", "commentVotes", "viewings", "watchLater",
                   *SOCIAL_DELETION_PHASES, "profile", "auth")


def request_deletion(store, uid, *, channel="app", verification=""):
    ref = store.collection("communityDeletionJobs").document(uid)

    @firestore.transactional
    def request(tx):
        existing = ref.get(transaction=tx)
        if existing.exists:
            return
        if channel == "app":
            live_auth(uid)
        # The job and lock must exist together before any content cleanup can start.
        tx.set(account_ref(store, uid), {"deleting": True}, merge=True)
        tx.create(ref, {"phase": "reviews", "requestedAt": firestore.SERVER_TIMESTAMP,
                        "nextAttemptAt": datetime.now(timezone.utc), "attempts": 0,
                        "channel": channel, "verification": verification, "leaseToken": ""})
    request(store.transaction())
    return {"pending": True}


def delete_account_request(store, req):
    uid = authenticated(req)
    if req.data.get("confirm") is not True:
        invalid("Confirm account deletion first.")
    auth_time = req.auth.token.get("auth_time")
    if type(auth_time) not in (int, float) or not 0 <= time.time() - auth_time <= 300:
        fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION,
             "Sign in again before deleting your account (recent sign-in required).", "recent-login-required")
    return request_deletion(store, uid)


def deletion_query(store, uid, phase):
    filters = {
        "reviews": (store.collection_group("reviews"), "authorUid"),
        "comments": (store.collection_group("comments"), "authorUid"),
        "reportsBy": (store.collection("communityReports"), "reporterUid"),
        "reportsAbout": (store.collection("communityReports"), "targetUid"),
        "archives": (store.collection("communityModerationArchive"), "authorUid"),
        "moderation": (store.collection("communityModerationEvents"), "targetUid"),
        "incomingBlocks": (store.collection_group("blocks"), "targetUid"),
        "fanLists": (store.collection("communityFanLists"), "authorUid"),
        "fanListLikes": (store.collection_group("fanListLikes"), "likerUid"),
        "incomingFollows": (store.collection_group("fanFollowing"), "targetUid"),
    }
    if phase in filters:
        collection, field = filters[phase]
        return collection.where(filter=FieldFilter(field, "==", uid)).limit(PAGE_SIZE)
    return account_ref(store, uid).collection(phase).limit(PAGE_SIZE)


def retry_deletion(store, uid):
    ref = store.collection("communityDeletionJobs").document(uid)

    @firestore.transactional
    def retry(tx):
        job = ref.get(transaction=tx).to_dict()
        if not job:
            fail(https_fn.FunctionsErrorCode.NOT_FOUND, "No deletion request exists.")
        if job.get("leaseUntil", datetime.min.replace(tzinfo=timezone.utc)) > datetime.now(timezone.utc):
            fail(https_fn.FunctionsErrorCode.FAILED_PRECONDITION, "A deletion worker is already active.")
        tx.update(ref, {"nextAttemptAt": datetime.now(timezone.utc), "lastError": firestore.DELETE_FIELD})
    retry(store.transaction())


def continue_deletion(store, uid):
    """Process at most one bounded page or phase; retain the UID privately until Auth is gone."""
    ref = store.collection("communityDeletionJobs").document(uid)
    token = uuid.uuid4().hex
    now = datetime.now(timezone.utc)

    @firestore.transactional
    def claim(tx):
        job = ref.get(transaction=tx).to_dict()
        if not job or job.get("nextAttemptAt", now) > now or job.get("leaseUntil", now) > now:
            return None
        tx.update(ref, {"leaseToken": token, "leaseUntil": now + timedelta(minutes=10),
                        "attempts": firestore.Increment(1)})
        return job

    job = claim(store.transaction())
    if not job:
        return
    phase = job["phase"]

    @firestore.transactional
    def finish_page(tx, next_phase, error=None, completed=False):
        current = ref.get(transaction=tx).to_dict()
        if not current or current.get("leaseToken") != token:
            return
        if completed:
            tx.delete(account_ref(store, uid))
            tx.delete(ref)
            return
        tx.update(ref, {"phase": next_phase, "leaseToken": "", "leaseUntil": datetime.min.replace(tzinfo=timezone.utc),
                        "nextAttemptAt": datetime.now(timezone.utc) + timedelta(minutes=30 if error else 0),
                        "lastError": error or firestore.DELETE_FIELD, "updatedAt": firestore.SERVER_TIMESTAMP})

    try:
        # Resume jobs created before a private subcollection was added.
        if phase in ("profile", "auth"):
            for private_phase in ("commentVotes", "viewings", "watchLater", *SOCIAL_DELETION_PHASES):
                if next(deletion_query(store, uid, private_phase).stream(), None):
                    phase = private_phase
                    break
        if phase == "profile":
            @firestore.transactional
            def remove_profile(tx):
                profile_ref = store.collection("communityUsers").document(uid)
                profile = profile_ref.get(transaction=tx).to_dict() or {}
                name_ref = store.collection("communityUsernames").document(profile["normalizedUsername"]) if profile.get("normalizedUsername") else None
                name = name_ref.get(transaction=tx).to_dict() if name_ref else None
                if name_ref and name and name.get("uid") == uid:
                    tx.delete(name_ref)
                tx.delete(profile_ref)
                # Drop consent/suspension metadata but keep the lock through Auth deletion.
                tx.set(account_ref(store, uid), {"deleting": True})
            remove_profile(store.transaction())
            finish_page(store.transaction(), "auth")
        elif phase == "auth":
            try:
                auth.delete_user(uid)
            except auth.UserNotFoundError:
                pass
            # If this commit fails, the durable job retries UserNotFound safely.
            finish_page(store.transaction(), phase, completed=True)
        else:
            docs = list(deletion_query(store, uid, phase).stream())
            # Older jobs and quiet accounts should cross empty social collections in one visit.
            while not docs and phase in SOCIAL_DELETION_PHASES:
                phase = DELETION_PHASES[DELETION_PHASES.index(phase) + 1]
                if phase == "profile":
                    finish_page(store.transaction(), phase)
                    return
                docs = list(deletion_query(store, uid, phase).stream())
            if phase in ("reviews", "comments"):
                for doc in docs:
                    change_content(store, doc.reference, "erase", deleting_uid=uid)
            elif phase == "commentVotes":
                for doc in docs:
                    remove_comment_vote(store, uid, doc.reference)
            elif phase == "fanLists":
                for doc in docs[:1]:
                    purge_list(store, doc.reference, erase=True)
            elif phase == "fanListLikes":
                for doc in docs:
                    remove_list_like(store, uid, doc.reference)
            elif docs:
                batch = store.batch()
                for doc in docs:
                    batch.delete(doc.reference)
                batch.commit()
            next_phase = phase if docs else DELETION_PHASES[DELETION_PHASES.index(phase) + 1]
            finish_page(store.transaction(), next_phase)
    except Exception as error:
        # Store only the exception class, never token/email/content-bearing SDK messages.
        finish_page(store.transaction(), phase, error=type(error).__name__)
        raise
