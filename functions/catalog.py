"""Shared trusted catalog policy/upserts for scheduled BFF sync and admin backfills."""
import re
from datetime import date, datetime, timezone

FIRST_SEASON = 1950
LEGACY_LAST_SEASON = 2022
OPENF1_FIRST_SEASON = LEGACY_LAST_SEASON + 1
CURRENT_SEASON = 2026  # Initial BFF season and upper bound for the one-off OpenF1 import.
AGGREGATES = {"ratingCount": 0, "ratingSumHalfSteps": 0, "averageRating": 0,
              "writtenReviewCount": 0, "commentCount": 0, "rated": False}
METADATA_FIELDS = {"raceId", "season", "decade", "round", "sessionKind", "raceName", "circuitName", "circuitRef",
                   "location", "country", "raceDate", "raceDateOnly", "completed", "catalogSource", "sourceRaceId",
                   "sourceCalendarKey", "sourceMeetingKey", "sourceSessionKey", "sourceSessionEnd", "classificationCount", "provenance"}


def active_bff_season():
    from firebase_admin import db
    pointer = db.reference("/meta/activeSeason").get()
    year = pointer.get("year") if isinstance(pointer, dict) else pointer
    if year is None:
        return CURRENT_SEASON
    if type(year) is not int or not CURRENT_SEASON <= year <= 9999:
        raise ValueError("Invalid BFF active season")
    return year


def canonical_id(season, round_number):
    if type(season) is not int or not FIRST_SEASON <= season <= 9999 or type(round_number) is not int or round_number < 1:
        raise ValueError("Invalid season/round")
    return f"{season}-{round_number:02d}-gp"


def positive(value):
    return type(value) is int and value > 0


def approved_catalog_race(race):
    """Firestore client writes are denied; this additionally rejects unsupported imported provenance."""
    try:
        if (not race or race.get("completed") is not True or race.get("sessionKind") != "gp"
                or race.get("raceId") != canonical_id(race.get("season"), race.get("round"))):
            return False
    except ValueError:
        return False
    source, season = race.get("catalogSource"), race["season"]
    if source == "bff":
        return positive(race.get("sourceMeetingKey")) and isinstance(race.get("sourceCalendarKey"), str) and race["sourceCalendarKey"].isdigit()
    provenance = race.get("provenance")
    if not isinstance(provenance, dict) or provenance.get("schemaVersion") != 1 or not positive(race.get("classificationCount")):
        return False
    if source == "kaggle_legacy":
        return (season <= LEGACY_LAST_SEASON and positive(race.get("sourceRaceId"))
                and provenance.get("provider") == "normalized_racedash_archive"
                and isinstance(provenance.get("sourceSha256"), str)
                and re.fullmatch(r"[0-9a-f]{64}", provenance["sourceSha256"]) is not None)
    if source == "openf1":
        end = race.get("sourceSessionEnd")
        return (OPENF1_FIRST_SEASON <= season < CURRENT_SEASON and provenance.get("provider") == "openf1"
                and positive(race.get("sourceMeetingKey")) and positive(race.get("sourceSessionKey"))
                and isinstance(end, datetime) and end.tzinfo is not None and end <= datetime.now(timezone.utc))
    return False


def validate_metadata(metadata):
    if set(metadata) - METADATA_FIELDS:
        raise ValueError("Catalog metadata must not contain aggregates or unknown fields")
    if metadata.get("raceId") != canonical_id(metadata.get("season"), metadata.get("round")):
        raise ValueError("Canonical identity mismatch")
    if metadata.get("decade") != metadata["season"] // 10 * 10 or metadata.get("sessionKind") != "gp":
        raise ValueError("Invalid GP metadata")
    if any(not isinstance(metadata.get(field), str) or not metadata[field].strip() for field in ("raceName", "circuitName")):
        raise ValueError("Missing race/circuit name")
    if not isinstance(metadata.get("raceDate"), datetime) or metadata["raceDate"].tzinfo is None:
        raise ValueError("Race date must be timezone-aware")
    if date.fromisoformat(metadata["raceDateOnly"]).year != metadata["season"]:
        raise ValueError("Race date does not belong to its season")
    if type(metadata.get("completed")) is not bool:
        raise ValueError("Completion must be boolean")
    if metadata.get("completed") is not True and metadata.get("catalogSource") == "bff":
        # Existing BFF projections may be revoked without destroying user data.
        return
    if not approved_catalog_race(metadata):
        raise ValueError(f"Unapproved race provenance/eligibility: {metadata['raceId']}")


def upsert_catalog(store, metadata):
    """Update metadata only; initialize aggregates exclusively when a document is first created."""
    from firebase_admin import firestore
    validate_metadata(metadata)
    ref = store.collection("communityRaces").document(metadata["raceId"])

    @firestore.transactional
    def upsert(tx):
        old = ref.get(transaction=tx).to_dict()
        if old:
            for field in ("sourceRaceId", "sourceMeetingKey"):
                if old.get(field) is not None and metadata.get(field) is not None and old[field] != metadata[field]:
                    raise ValueError(f"Source identity changed for {metadata['raceId']}: {field}; reconcile explicitly")
            if any(old.get(field) != value for field, value in metadata.items()):
                tx.set(ref, metadata, merge=True)
        elif metadata["completed"]:
            tx.create(ref, {**metadata, **AGGREGATES})
        else:
            return
        if metadata["completed"]:
            tx.set(store.collection("communityCatalog").document(str(metadata["season"])),
                   {"season": metadata["season"], "decade": metadata["decade"]}, merge=True)
    upsert(store.transaction())
