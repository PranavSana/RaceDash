#!/usr/bin/env python3
"""Trusted community catalog population; previews unless --apply is explicitly supplied.

Legacy reads the SAME generated assets Android ships. OpenF1 covers past seasons
only. Active-season completion remains the existing scheduled BFF sync's job.
Uses ADC, never a checked-in service-account key. Do not run against production
until separately authorized after QA.
"""
import argparse
import json
import sys
import time
from datetime import date, datetime, timezone
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "functions"))
from catalog import (FIRST_SEASON, LEGACY_LAST_SEASON, OPENF1_FIRST_SEASON, CURRENT_SEASON,
                     canonical_id, validate_metadata, upsert_catalog)


def legacy_records(assets, first, last):
    manifest = json.loads((assets / "seasons.json").read_text(encoding="utf-8"))
    if (manifest["schemaVersion"] != 1 or manifest["source"] != "kaggle_legacy"
            or manifest["legacyFirstSeason"] != FIRST_SEASON or manifest["legacyLastSeason"] != LEGACY_LAST_SEASON
            or manifest["openF1FirstSeason"] != OPENF1_FIRST_SEASON):
        raise ValueError("Unsupported normalized archive/cutoff")
    if not FIRST_SEASON <= first <= last <= LEGACY_LAST_SEASON:
        raise ValueError("Legacy import is limited to 1950–2022; Kaggle 2023/2024 are intentionally excluded")
    records, identities = [], set()
    for year in range(first, last + 1):
        if year not in manifest["seasons"]:
            raise ValueError(f"Missing normalized season {year}")
        season = json.loads((assets / f"{year}.json").read_text(encoding="utf-8"))
        if season["season"] != year or season["schemaVersion"] != 1 or season["source"] != "kaggle_legacy":
            raise ValueError(f"Invalid normalized season {year}")
        for race in season["races"]:
            identity = canonical_id(year, race["round"])
            if (race["id"] != identity or race["season"] != year or identity in identities
                    or race["source"] != "kaggle_legacy" or race["sessionKind"] != "gp" or race["completed"] is not True
                    or not race["classification"] or any(len(row) != len(manifest["resultFields"]) for row in race["classification"])):
                raise ValueError(f"Invalid normalized race {identity}")
            identities.add(identity)
            circuit = race["circuit"]
            records.append({
                "raceId": identity, "season": year, "decade": year // 10 * 10, "round": race["round"], "sessionKind": "gp",
                "raceName": race["name"], "circuitName": circuit["name"], "circuitRef": circuit["ref"],
                "location": circuit.get("location") or "", "country": circuit["country"],
                "raceDate": datetime.combine(date.fromisoformat(race["date"]), datetime.min.time(), tzinfo=timezone.utc),
                "raceDateOnly": race["date"], "completed": True, "catalogSource": "kaggle_legacy",
                "sourceRaceId": race["sourceRaceId"], "classificationCount": len(race["classification"]),
                "provenance": {"provider": "normalized_racedash_archive", "schemaVersion": 1, "sourceSha256": manifest["sourceSha256"]},
            })
    return records


def fetch_openf1(endpoint, **params):
    url = "https://api.openf1.org/v1/" + endpoint + "?" + urlencode(params)
    for attempt in range(4):
        try:
            with urlopen(Request(url, headers={"User-Agent": "RaceDash-catalog-import/1"}), timeout=30) as response:
                rows = json.load(response)
                if not isinstance(rows, list) or any(not isinstance(row, dict) for row in rows):
                    raise ValueError(f"Unexpected OpenF1 response: {endpoint}")
                return rows
        except HTTPError as error:
            if error.code == 404:
                return []
            if attempt == 3 or error.code not in (429, 500, 502, 503, 504):
                raise
        except URLError:
            if attempt == 3:
                raise
        time.sleep(min(30, 2 ** (attempt + 1)))
    raise RuntimeError("OpenF1 request exhausted")


def utc(value):
    parsed = datetime.fromisoformat(value.replace("Z", "+00:00"))
    return parsed.replace(tzinfo=timezone.utc) if parsed.tzinfo is None else parsed.astimezone(timezone.utc)


def openf1_records(first, last):
    if not OPENF1_FIRST_SEASON <= first <= last < CURRENT_SEASON:
        raise ValueError(f"OpenF1 backfill covers {OPENF1_FIRST_SEASON}–{CURRENT_SEASON - 1}. Active {CURRENT_SEASON} must use the BFF sync.")
    records = []
    now = datetime.now(timezone.utc)
    for year in range(first, last + 1):
        meetings = fetch_openf1("meetings", year=year)
        sessions = fetch_openf1("sessions", year=year, session_name="Race")
        by_meeting = {}
        for session in sessions:
            if session.get("session_name") == "Race" and not session.get("is_cancelled", False):
                by_meeting.setdefault(session["meeting_key"], []).append(session)
        if any(len(matches) > 1 for matches in by_meeting.values()):
            raise ValueError(f"Ambiguous Grand Prix session identity in {year}")
        # Matches HistoricalRepository.meetings: join a single GP session, date/key sort, then assign rounds.
        eligible = [meeting for meeting in meetings if not meeting.get("is_cancelled", False)
                    and len(by_meeting.get(meeting["meeting_key"], [])) == 1]
        eligible.sort(key=lambda meeting: (meeting["date_start"], meeting["meeting_key"]))
        for round_number, meeting in enumerate(eligible, start=1):
            session = by_meeting[meeting["meeting_key"]][0]
            start, end = utc(session["date_start"]), utc(session["date_end"])
            if end > now:
                continue
            results = fetch_openf1("session_result", session_key=session["session_key"])
            if not results:
                print(f"Skipping {year}-{round_number:02d}: GP classification not published", file=sys.stderr)
                continue
            if (not any(row.get("position") == 1 for row in results)
                    or any(row.get("session_key") != session["session_key"] or row.get("meeting_key") != meeting["meeting_key"] for row in results)):
                raise ValueError(f"OpenF1 classification identity mismatch for {year}-{round_number:02d}")
            records.append({
                "raceId": canonical_id(year, round_number), "season": year, "decade": year // 10 * 10,
                "round": round_number, "sessionKind": "gp", "raceName": meeting["meeting_name"],
                "circuitName": meeting["circuit_short_name"], "circuitRef": str(meeting["circuit_key"]),
                "location": meeting.get("location") or "", "country": meeting.get("country_name") or "",
                "raceDate": start, "raceDateOnly": start.date().isoformat(), "completed": True,
                "catalogSource": "openf1", "sourceMeetingKey": meeting["meeting_key"],
                "sourceSessionKey": session["session_key"], "sourceSessionEnd": end, "classificationCount": len(results),
                "provenance": {"provider": "openf1", "schemaVersion": 1},
            })
            time.sleep(.5)
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", choices=("legacy", "openf1"))
    parser.add_argument("--assets", type=Path, default=ROOT / "app/src/main/assets/historical")
    parser.add_argument("--from-season", type=int)
    parser.add_argument("--through-season", type=int)
    parser.add_argument("--project", required=True, help="Explicit Firebase project; ADC used only with --apply")
    parser.add_argument("--apply", action="store_true", help="Actually write metadata to the specified project")
    args = parser.parse_args()
    try:
        if args.source == "legacy":
            records = legacy_records(args.assets, (FIRST_SEASON if args.from_season is None else args.from_season), (LEGACY_LAST_SEASON if args.through_season is None else args.through_season))
        else:
            records = openf1_records((OPENF1_FIRST_SEASON if args.from_season is None else args.from_season), (CURRENT_SEASON - 1 if args.through_season is None else args.through_season))
        for record in records:
            validate_metadata(record)
        if len({record["raceId"] for record in records}) != len(records):
            raise ValueError("Duplicate canonical race identities")
        print(f"Prepared {len(records)} {args.source} catalog records for {args.project}; apply={args.apply}")
        if not args.apply:
            print("Preview only; no Firebase connection or writes. Add --apply only after QA and deployment authorization.")
            return
        import firebase_admin
        from firebase_admin import firestore
        firebase_admin.initialize_app(options={"projectId": args.project})
        store = firestore.client()
        for record in records:
            upsert_catalog(store, record)
        print(f"Imported metadata for {len(records)} races; existing aggregates, reviews and comments preserved.")
    except (ValueError, KeyError, OSError, TypeError) as error:
        parser.exit(1, f"Catalog import stopped: {error}\n")


if __name__ == "__main__":
    main()
