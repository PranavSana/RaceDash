#!/usr/bin/env python3
"""Generate the one legacy archive used by Android and the trusted catalog importer.

Inputs stay external. Only identity, GP classification, qualifying and championship CSVs are read.
No notebook code, network request, Firebase access or analytics is involved.
"""
import argparse
import csv
import hashlib
import io
import json
from collections import Counter, defaultdict
from datetime import date
from decimal import Decimal, InvalidOperation
from pathlib import Path
from zipfile import ZipFile

FIRST_SEASON = 1950
LAST_SEASON = 2022
SOURCE = "kaggle_legacy"
FILES = ("races.csv", "circuits.csv", "results.csv", "drivers.csv", "constructors.csv", "status.csv", "seasons.csv",
         "driver_standings.csv", "constructor_standings.csv", "qualifying.csv")
RESULT_FIELDS = ("resultId", "position", "positionOrder", "positionText", "driverId", "driverRef", "driverCode", "driverName",
                 "constructorId", "constructorRef", "constructorName", "grid", "points", "laps", "statusId", "status",
                 "time", "fastestLap", "fastestLapTime", "fastestLapSpeed")


def clean(value):
    return None if value is None or value.strip() in ("", "\\N") else value.strip()


def integer(value, required=False, positive=False):
    value = clean(value)
    if value is None:
        if required:
            raise ValueError("Required integer is missing")
        return None
    parsed = int(value)
    if positive and parsed <= 0:
        if required:
            raise ValueError(f"Expected positive integer, got {value}")
        return None
    return parsed


def decimal_text(value):
    value = clean(value)
    if value is None:
        return None
    parsed = Decimal(value)
    if not parsed.is_finite():
        raise ValueError(f"Non-finite decimal: {value}")
    return format(parsed.normalize(), "f")


def keyed(rows, key):
    indexed = {}
    for row in rows:
        value = integer(row[key], required=True, positive=True)
        if value in indexed:
            raise ValueError(f"Duplicate {key}: {value}")
        indexed[value] = row
    return indexed


def championships(tables, races, seasons, drivers, constructors, errors, optional_errors):
    final_races = {year: max(rows, key=lambda race: race["round"]) for year, rows in seasons.items()}
    snapshots = {"drivers": defaultdict(list), "constructors": defaultdict(list)}
    per_race = {"drivers": defaultdict(list), "constructors": defaultdict(list)}
    latest_teams = {}
    for year, rows in seasons.items():
        for race in sorted(rows, key=lambda race: race["round"]):
            for result in race["classification"]:
                latest_teams[year, result[4]] = result[10]
    for kind, filename, identity_key, row_key, identities, ref_key in (
        ("drivers", "driver_standings.csv", "driverId", "driverStandingsId", drivers, "driverRef"),
        ("constructors", "constructor_standings.csv", "constructorId", "constructorStandingsId", constructors, "constructorRef"),
    ):
        seen_rows, seen_competitors, seen_refs = set(), set(), set()
        ref_ids = {}
        for line, row in enumerate(tables[filename], start=2):
            try:
                race_id = integer(row["raceId"], required=True, positive=True)
                if race_id not in races:
                    raise ValueError(f"Unknown raceId {race_id}")
                year = integer(races[race_id]["year"], required=True)
                if year not in seasons or (kind == "constructors" and year < 1958):
                    continue
                row_id = integer(row[row_key], required=True, positive=True)
                if row_id in seen_rows:
                    raise ValueError(f"Duplicate {row_key}: {row_id}")
                seen_rows.add(row_id)
                identity_id = integer(row[identity_key], required=True, positive=True)
                if identity_id not in identities:
                    raise ValueError(f"Unknown {identity_key} {identity_id}")
                identity = identities[identity_id]
                ref = clean(identity[ref_key])
                name = (" ".join(filter(None, (clean(identity["forename"]), clean(identity["surname"]))))
                        if kind == "drivers" else clean(identity["name"]))
                if not ref or not name:
                    raise ValueError("Missing core standings identity/ref/name")
                if ref in ref_ids and ref_ids[ref] != identity_id:
                    raise ValueError(f"Duplicate {ref_key} {ref} for IDs {ref_ids[ref]} and {identity_id}")
                ref_ids[ref] = identity_id
                if (race_id, identity_id) in seen_competitors or (race_id, ref) in seen_refs:
                    raise ValueError(f"Duplicate standings competitor: {ref} at race {race_id}")
                seen_competitors.add((race_id, identity_id))
                seen_refs.add((race_id, ref))
                position = integer(row["position"], required=True, positive=True)
                points = decimal_text(row["points"])
                if points is None:
                    raise ValueError("Missing standings points")
                try:
                    wins = integer(row.get("wins"))
                    if wins is not None and wins < 0:
                        raise ValueError("Negative wins")
                except ValueError:
                    optional_errors.append({"file": filename, "line": line, "field": "wins"})
                    wins = None
                per_race[kind][race_id].append({"id": ref, "position": position, "name": name,
                                                "points": points, **({"code": clean(identity.get("code"))} if kind == "drivers" else {})})
                if race_id == final_races[year]["sourceRaceId"]:
                    snapshots[kind][year].append({
                        "id": ref, "position": position, "name": name,
                        "code": clean(identity.get("code")) if kind == "drivers" else None,
                        "team": latest_teams.get((year, identity_id)) if kind == "drivers" else None,
                        "points": points, "wins": wins,
                    })
            except (KeyError, ValueError, InvalidOperation) as error:
                errors.append(f"{filename}:{line}: {error}")
    output, progression = {}, {}
    for year, final in final_races.items():
        for kind in ("drivers", "constructors"):
            if kind == "constructors" and year < 1958:
                continue
            rows = snapshots[kind][year]
            if not rows:
                errors.append(f"Missing final {kind} snapshot for season {year}, raceId={final['sourceRaceId']}")
            elif sum(row["position"] == 1 for row in rows) != 1:
                errors.append(f"Final {kind} snapshot for season {year} must have exactly one position 1 champion")
        output[year] = {
            "schemaVersion": 1, "finalRaceId": final["sourceRaceId"], "round": final["round"],
            "constructorsContested": year >= 1958,
            "drivers": sorted(snapshots["drivers"][year], key=lambda row: (row["position"], row["id"])),
            "constructors": sorted(snapshots["constructors"][year], key=lambda row: (row["position"], row["id"])),
        }
        history = {"schemaVersion": 1, "constructorsContested": year >= 1958, "drivers": [], "constructors": [], "rounds": []}
        for race in sorted(seasons[year], key=lambda row: row["round"]):
            snapshot = {"round": race["round"], "sourceRaceId": race["sourceRaceId"]}
            for kind in ("drivers", "constructors"):
                rows = sorted(per_race[kind][race["sourceRaceId"]], key=lambda row: (row["position"], row["id"]))
                if not rows and (kind == "drivers" or year >= 1958):
                    errors.append(f"Missing {kind} snapshot for season {year}, round={race['round']}, raceId={race['sourceRaceId']}")
                elif rows and not any(row["position"] == 1 for row in rows):
                    errors.append(f"{kind} snapshot for season {year}, raceId={race['sourceRaceId']} must have a position 1 leader")
                snapshot[kind] = [[row["id"], row["position"], row["points"]] for row in rows]
            history["rounds"].append(snapshot)
        for kind in ("drivers", "constructors"):
            identities = {row["id"]: {"id": row["id"], "name": row["name"],
                                      **({"code": row["code"]} if row.get("code") else {})}
                          for race in seasons[year] for row in per_race[kind][race["sourceRaceId"]]}
            ordered = [row["id"] for row in output[year][kind]]
            history[kind] = [identities[ref] for ref in ordered + sorted(identities.keys() - set(ordered))]
        progression[year] = history
    return output, progression


def careers(tables, races, seasons, snapshots, drivers, constructors, errors, optional_errors):
    """Build bounded indexes; preserve official shared-drive classification credits."""
    profiles = {"drivers": {}, "constructors": {}}
    identities = {"drivers": drivers, "constructors": constructors}
    refs = {"drivers": "driverRef", "constructors": "constructorRef"}
    by_ref = {kind: {clean(row[refs[kind]]): source_id for source_id, row in rows.items()}
              for kind, rows in identities.items()}
    used_ids, credits, entries, relationships = {}, defaultdict(set), defaultdict(set), defaultdict(dict)
    uncertain_classifications = set()

    def identity(kind, source_id):
        row = identities[kind][source_id]
        ref = clean(row[refs[kind]])
        name = (" ".join(filter(None, (clean(row["forename"]), clean(row["surname"]))))
                if kind == "drivers" else clean(row["name"]))
        if not ref or not name:
            raise ValueError(f"Missing core {kind} identity/ref/name for {source_id}")
        key = kind, ref
        if key in used_ids and used_ids[key] != source_id:
            raise ValueError(f"Duplicate {refs[kind]} {ref} for IDs {used_ids[key]} and {source_id}")
        used_ids[key] = source_id
        return {"id": ref, "name": name}

    def season_record(kind, source_id, year):
        person = identity(kind, source_id)
        if person["id"] not in profiles[kind]:
            profile = {**person, "seasons": {}}
            if kind == "drivers":
                row = identities[kind][source_id]
                profile.update(code=clean(row.get("code")), nationality=clean(row.get("nationality")))
            profiles[kind][person["id"]] = profile
        return profiles[kind][person["id"]]["seasons"].setdefault(year, {
            "year": year, "position": None, "points": None, "wins": None,
            **({"podiums": None} if kind == "drivers" else {}),
            "qualifyingFirsts": None, "entries": None,
            "teams" if kind == "drivers" else "drivers": [], "completed": True, "source": "legacy",
        })

    try:
        for year, race_rows in sorted(seasons.items()):
            for race in race_rows:
                race_id = race["sourceRaceId"]
                for result in race["classification"]:
                    driver, constructor = identity("drivers", result[4]), identity("constructors", result[8])
                    for kind, source_id, person, related in (("drivers", result[4], driver, constructor),
                                                              ("constructors", result[8], constructor, driver)):
                        season_record(kind, source_id, year)
                        key = kind, person["id"], year
                        entries[key].add(race_id)
                        relationships[key][related["id"]] = related
                        if result[1] in (1, 2, 3):
                            credits[key].add((race_id, result[1]))
                        elif result[1] is None:
                            text = result[3]
                            # R/F/W/N/D/E are known non-finishes/non-qualifications; classified
                            # positions below the podium are also unambiguously not credits.
                            known_non_podium = text in ("R", "F", "W", "N", "D", "E") or (text is not None and text.isdigit() and int(text) > 3)
                            if not known_non_podium:
                                uncertain_classifications.add(key)
            for kind in profiles:
                for row in snapshots[year][kind]:
                    record = season_record(kind, by_ref[kind][row["id"]], year)
                    record.update(position=row["position"], points=row["points"])
    except (ValueError, KeyError) as error:
        errors.append(f"Career identity integrity: {error}")

    qualifying = defaultdict(list)
    seen_qualifying, uncertain_qualifying = set(), set()
    retained_ids = {race["sourceRaceId"] for rows in seasons.values() for race in rows}
    for line, row in enumerate(tables["qualifying.csv"], start=2):
        try:
            race_id = integer(row["raceId"], required=True, positive=True)
            if race_id not in races:
                raise ValueError(f"Unknown raceId {race_id}")
            if race_id not in retained_ids:
                continue
            qualify_id = integer(row["qualifyId"], required=True, positive=True)
            if qualify_id in seen_qualifying:
                raise ValueError(f"Duplicate qualifyId {qualify_id}")
            seen_qualifying.add(qualify_id)
            pair = []
            for kind, field in (("drivers", "driverId"), ("constructors", "constructorId")):
                source_id = integer(row[field], required=True, positive=True)
                if source_id not in identities[kind]:
                    raise ValueError(f"Unknown {field} {source_id}")
                pair.append(identity(kind, source_id)["id"])
            try:
                position = integer(row.get("position"), positive=True)
            except ValueError:
                position = None
                optional_errors.append({"file": "qualifying.csv", "line": line, "field": "position"})
            if position == 1:
                qualifying[race_id].append(pair)
            if position is None:
                uncertain_qualifying.add(race_id)
        except (KeyError, ValueError) as error:
            errors.append(f"qualifying.csv:{line}: {error}")

    qualifying_counts = Counter()
    complete_qualifying = set()
    for year, race_rows in seasons.items():
        if all(len(qualifying[race["sourceRaceId"]]) == 1 and race["sourceRaceId"] not in uncertain_qualifying for race in race_rows):
            complete_qualifying.add(year)
            for race in race_rows:
                for kind, ref in zip(("drivers", "constructors"), qualifying[race["sourceRaceId"]][0]):
                    qualifying_counts[kind, ref, year] += 1
    output = {}
    for kind, indexed in profiles.items():
        for ref, profile in indexed.items():
            for year, record in profile["seasons"].items():
                key = kind, ref, year
                if entries[key]:
                    if key not in uncertain_classifications:
                        record["wins"] = sum(position == 1 for _, position in credits[key])
                        if kind == "drivers":
                            record["podiums"] = len(credits[key])
                    record["entries"] = len(entries[key])
                    if year in complete_qualifying:
                        record["qualifyingFirsts"] = qualifying_counts[key]
                relationship_key = "teams" if kind == "drivers" else "drivers"
                record[relationship_key] = [value for _, value in sorted(relationships[key].items())]
            profile["seasons"] = [row for _, row in sorted(profile["seasons"].items())]
        output[kind] = {"schemaVersion": 1, "firstSeason": FIRST_SEASON, "lastSeason": LAST_SEASON,
                        "profiles": dict(sorted(indexed.items()))}
    return output


def generate(archive, output):
    tables, hashes = {}, {}
    with ZipFile(archive) as zipped:
        for filename in FILES:
            matches = [entry for entry in zipped.namelist() if entry.rsplit("/", 1)[-1] == filename]
            if len(matches) != 1:
                raise ValueError(f"Expected exactly one {filename}, found {matches}")
            content = zipped.read(matches[0])
            hashes[filename] = hashlib.sha256(content).hexdigest()
            tables[filename] = list(csv.DictReader(io.StringIO(content.decode("utf-8-sig"), newline="")))
    races = keyed(tables["races.csv"], "raceId")
    circuits = keyed(tables["circuits.csv"], "circuitId")
    drivers = keyed(tables["drivers.csv"], "driverId")
    constructors = keyed(tables["constructors.csv"], "constructorId")
    statuses = keyed(tables["status.csv"], "statusId")
    known_seasons = {integer(row["year"], required=True) for row in tables["seasons.csv"]}
    kept = {key: row for key, row in races.items() if FIRST_SEASON <= integer(row["year"], required=True) <= LAST_SEASON}
    by_race = defaultdict(list)
    errors, optional_errors = [], []
    seen_results = set()
    referenced_drivers, referenced_teams, referenced_statuses, referenced_circuits = set(), set(), set(), set()
    for line, row in enumerate(tables["results.csv"], start=2):
        try:
            race_id = integer(row["raceId"], required=True, positive=True)
            if race_id not in races:
                raise ValueError(f"Unknown raceId {race_id}")
            if race_id not in kept:
                continue
            result_id = integer(row["resultId"], required=True, positive=True)
            if result_id in seen_results:
                raise ValueError(f"Duplicate resultId {result_id}")
            seen_results.add(result_id)
            driver_id = integer(row["driverId"], required=True, positive=True)
            team_id = integer(row["constructorId"], required=True, positive=True)
            status_id = integer(row["statusId"], required=True, positive=True)
            for field, value, identities in (("driverId", driver_id, drivers), ("constructorId", team_id, constructors), ("statusId", status_id, statuses)):
                if value not in identities:
                    raise ValueError(f"Unknown {field} {value}")
            driver, team, status = drivers[driver_id], constructors[team_id], statuses[status_id]
            order = integer(row["positionOrder"], required=True, positive=True)
            name = " ".join(filter(None, (clean(driver["forename"]), clean(driver["surname"]))))
            if not name or not clean(driver["driverRef"]) or not clean(team["constructorRef"]) or not clean(team["name"]) or not clean(status["status"]):
                raise ValueError("Missing core result identity")
            def optional(field, convert=clean):
                try:
                    return convert(row.get(field))
                except (ValueError, InvalidOperation):
                    optional_errors.append({"file": "results.csv", "line": line, "field": field})
                    return None
            values = [result_id, optional("position", lambda v: integer(v, positive=True)), order, optional("positionText"),
                      driver_id, clean(driver["driverRef"]), clean(driver["code"]), name,
                      team_id, clean(team["constructorRef"]), clean(team["name"]), optional("grid", integer),
                      optional("points", decimal_text), optional("laps", integer), status_id, clean(status["status"]),
                      optional("time"), optional("fastestLap", lambda v: integer(v, positive=True)),
                      optional("fastestLapTime"), optional("fastestLapSpeed", decimal_text)]
            by_race[race_id].append(values)
            referenced_drivers.add(driver_id); referenced_teams.add(team_id); referenced_statuses.add(status_id)
        except (KeyError, ValueError) as error:
            errors.append(f"results.csv:{line}: {error}")
    seasons = defaultdict(list)
    identity_pairs = set()
    for race_id, row in sorted(kept.items()):
        try:
            season = integer(row["year"], required=True)
            round_number = integer(row["round"], required=True, positive=True)
            if season not in known_seasons or (season, round_number) in identity_pairs:
                raise ValueError(f"Missing season or duplicate (season, round): {(season, round_number)}")
            identity_pairs.add((season, round_number))
            circuit_id = integer(row["circuitId"], required=True, positive=True)
            circuit = circuits[circuit_id]
            for value in (row["name"], circuit["circuitRef"], circuit["name"], circuit["country"]):
                if not clean(value):
                    raise ValueError("Missing core race/circuit metadata")
            race_date = date.fromisoformat(row["date"]).isoformat()
            if date.fromisoformat(race_date).year != season:
                raise ValueError("Race date does not belong to its season")
            classification = sorted(by_race[race_id], key=lambda result: (result[2], result[0]))
            if not classification:
                raise ValueError(f"Race {race_id} has no results")
            referenced_circuits.add(circuit_id)
            seasons[season].append({
                "id": f"{season}-{round_number:02d}-gp", "season": season, "decade": season // 10 * 10,
                "round": round_number, "name": clean(row["name"]), "date": race_date,
                "circuit": {"sourceId": circuit_id, "ref": clean(circuit["circuitRef"]), "name": clean(circuit["name"]),
                            "location": clean(circuit["location"]), "country": clean(circuit["country"])},
                "sourceRaceId": race_id, "source": SOURCE, "completed": True, "sessionKind": "gp",
                "classification": classification,
            })
        except (KeyError, ValueError) as error:
            errors.append(f"races.csv raceId={race_id}: {error}")
    championship_by_year, progression_by_year = championships(tables, races, seasons, drivers, constructors, errors, optional_errors)
    career_indexes = careers(tables, races, seasons, championship_by_year, drivers, constructors, errors, optional_errors)
    if errors:
        raise ValueError("Core archive integrity errors; no assets written:\n" + "\n".join(errors))
    excluded = {}
    result_years = Counter(integer(races[integer(row["raceId"], required=True)]["year"], required=True)
                           for row in tables["results.csv"])
    for season in sorted({integer(r["year"], required=True) for r in races.values()} - set(seasons)):
        excluded[str(season)] = {"races": sum(integer(r["year"], required=True) == season for r in races.values()), "results": result_years[season]}
    report = {
        "sourceRows": {name: len(tables[name]) for name in FILES},
        "retained": {"firstSeason": min(seasons), "lastSeason": max(seasons), "seasons": len(seasons), "races": len(kept),
                     "results": sum(len(rows) for rows in by_race.values()), "racesWithResults": len(by_race),
                     "circuits": len(referenced_circuits), "drivers": len(referenced_drivers),
                     "constructors": len(referenced_teams), "statuses": len(referenced_statuses)},
        "excluded": excluded, "missingReferences": [], "invalidCoreRows": [], "invalidOptionalValues": optional_errors,
    }
    digest = hashlib.sha256()
    for name in FILES:
        digest.update(f"{name}:{hashes[name]}\n".encode("utf-8"))
    manifest = {
        "schemaVersion": 1, "source": SOURCE, "sourceSha256": digest.hexdigest(), "inputSha256": hashes,
        "legacyFirstSeason": FIRST_SEASON, "legacyLastSeason": LAST_SEASON, "openF1FirstSeason": LAST_SEASON + 1,
        "resultFields": RESULT_FIELDS, "seasons": sorted(seasons), "report": report,
    }
    output.mkdir(parents=True, exist_ok=True)
    def write_json(name, content):
        (output / name).write_text(json.dumps(content, ensure_ascii=False, separators=(",", ":"), allow_nan=False) + "\n", encoding="utf-8")
    for season, rows in sorted(seasons.items()):
        write_json(f"{season}.json", {"schemaVersion": 1, "season": season, "source": SOURCE,
                                   "races": sorted(rows, key=lambda r: r["round"]), "championship": championship_by_year[season],
                                   "progression": progression_by_year[season]})
    for kind, index in career_indexes.items():
        write_json("driver_careers.json" if kind == "drivers" else "constructor_careers.json", index)
    write_json("seasons.json", manifest)
    report["outputFiles"] = len(seasons) + 3
    report["outputBytes"] = sum(path.stat().st_size for path in output.glob("*.json"))
    report["careerProfiles"] = {kind: len(index["profiles"]) for kind, index in career_indexes.items()}
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path, help="External Kaggle-derived archive.zip")
    parser.add_argument("--output", type=Path, default=Path(__file__).resolve().parents[1] / "app/src/main/assets/historical")
    args = parser.parse_args()
    try:
        generate(args.archive, args.output)
    except (ValueError, KeyError, OSError) as error:
        parser.exit(1, f"Archive generation stopped: {error}\n")
