import contextlib
import copy
import csv
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import generate_historical_archive as generator
import import_community_catalog as importer


def fixture():
    return {
        "races.csv": [{"raceId": "1", "year": "1950", "round": "1", "circuitId": "1", "name": "British Grand Prix", "date": "1950-05-13"}],
        "circuits.csv": [{"circuitId": "1", "circuitRef": "silverstone", "name": "Silverstone", "location": "\\N", "country": "UK"}],
        "drivers.csv": [{"driverId": "1", "driverRef": "farina", "forename": "José", "surname": "Farina", "code": "\\N"}],
        "constructors.csv": [{"constructorId": "1", "constructorRef": "alfa", "name": "Alfa Romeo"}],
        "status.csv": [{"statusId": "1", "status": "Finished"}],
        "seasons.csv": [{"year": "1950"}],
        "driver_standings.csv": [{"driverStandingsId": "1", "raceId": "1", "driverId": "1", "position": "1", "points": "30.50", "wins": "0"}],
        "constructor_standings.csv": [{"constructorStandingsId": "1", "raceId": "1", "constructorId": "1", "position": "1", "points": "8", "wins": "1"}],
        "qualifying.csv": [{"qualifyId": "1", "raceId": "1", "driverId": "1", "constructorId": "1", "position": "1"}],
        "results.csv": [{"resultId": "1", "raceId": "1", "driverId": "1", "constructorId": "1", "statusId": "1", "positionOrder": "1", "position": "1", "points": "9.00", "time": "\\N", "fastestLapSpeed": "bad"}],
    }


class GeneratorTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)

    def generate(self, tables):
        archive, output = self.root / "fixture.zip", self.root / "output"
        with ZipFile(archive, "w") as zipped:
            for filename, rows in tables.items():
                content = io.StringIO(newline="")
                writer = csv.DictWriter(content, fieldnames=list(rows[0]) if rows else ["qualifyId", "raceId", "driverId", "constructorId", "position"])
                writer.writeheader()
                writer.writerows(rows)
                zipped.writestr("nested/" + filename, content.getvalue().encode("utf-8-sig"))
        with contextlib.redirect_stdout(io.StringIO()):
            generator.generate(archive, output)
        return output

    def test_final_round_snapshot_preserves_identity_points_and_zero_wins(self):
        tables = fixture()
        # Lower source ID is the later round; final standings include a driver absent from that grid.
        tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2", "round": "2", "date": "1950-09-03"})
        tables["races.csv"][0]["raceId"] = "10"
        tables["results.csv"][0]["raceId"] = "10"
        tables["qualifying.csv"][0]["raceId"] = "10"
        tables["constructor_standings.csv"][0]["raceId"] = "10"
        tables["results.csv"].append({**tables["results.csv"][0], "raceId": "2", "resultId": "2"})
        tables["drivers.csv"].append({"driverId": "99", "driverRef": "reserve", "forename": "Reserve", "surname": "Driver", "code": "RES"})
        tables["driver_standings.csv"] = [
            {**tables["driver_standings.csv"][0], "raceId": "10", "points": "1000"},
            {**tables["driver_standings.csv"][0], "driverStandingsId": "2", "raceId": "2", "driverId": "99", "points": "30.50"},
            {**tables["driver_standings.csv"][0], "driverStandingsId": "3", "raceId": "2", "position": "2", "points": "20"},
        ]
        output = self.generate(tables)
        season = json.loads((output / "1950.json").read_text())
        self.assertTrue("championship" in season, "Season must include final championship snapshot")
        championship = season["championship"]
        self.assertEqual((1, 2, 2, False, []), (championship["schemaVersion"], championship["finalRaceId"], championship["round"], championship["constructorsContested"], championship["constructors"]))
        self.assertEqual({"id": "reserve", "position": 1, "name": "Reserve Driver", "code": "RES", "team": None, "points": "30.5", "wins": 0}, championship["drivers"][0])
        self.assertEqual("Alfa Romeo", championship["drivers"][1]["team"])

    def test_1957_1958_constructor_boundary(self):
        for year in (1957, 1958):
            with self.subTest(year=year):
                tables = fixture()
                tables["races.csv"][0].update(year=str(year), date=f"{year}-05-13")
                tables["seasons.csv"][0]["year"] = str(year)
                season = json.loads((self.generate(tables) / f"{year}.json").read_text())
                self.assertTrue("championship" in season, "Season must include final championship snapshot")
                championship = season["championship"]
                self.assertEqual(year >= 1958, championship["constructorsContested"])
                expected = [{"id": "alfa", "position": 1, "name": "Alfa Romeo", "code": None, "team": None, "points": "8", "wins": 1}] if year >= 1958 else []
                self.assertEqual(expected, championship["constructors"])

    def test_invalid_core_standings_fail_before_any_output(self):
        mutations = [(table, field, value) for table, identity in (("driver_standings.csv", "driverId"), ("constructor_standings.csv", "constructorId"))
                     for field, value in ((identity, "99"), ("raceId", "99"), ("position", "0"), ("position", "\\N"), ("points", "\\N"), ("points", "NaN"), ("points", "bad"), ("position", "2"))]
        mutations += [("drivers.csv", "driverRef", "\\N"), ("drivers.csv", "forename", "\\N"), ("constructors.csv", "constructorRef", "\\N"), ("constructors.csv", "name", "\\N")]
        for table, field, value in mutations:
            with self.subTest(table=table, field=field, value=value):
                tables = fixture()
                tables["races.csv"][0].update(year="1958", date="1958-05-13")
                tables["seasons.csv"][0]["year"] = "1958"
                if field == "forename":
                    tables["drivers.csv"][0]["surname"] = "\\N"
                tables[table][0][field] = value
                with self.assertRaisesRegex(ValueError, "Core archive integrity"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_unknown_standings_identity_reports_source_field_and_id(self):
        for table, identity in (("driver_standings.csv", "driverId"), ("constructor_standings.csv", "constructorId")):
            with self.subTest(table=table):
                tables = fixture()
                tables["races.csv"][0].update(year="1958", date="1958-05-13")
                tables["seasons.csv"][0]["year"] = "1958"
                tables[table][0][identity] = "99"
                with self.assertRaisesRegex(ValueError, rf"{table}:2: Unknown {identity} 99"):
                    self.generate(tables)

    def test_missing_final_snapshot_never_falls_back_to_previous_round(self):
        for table in ("driver_standings.csv", "constructor_standings.csv"):
            with self.subTest(table=table):
                tables = fixture()
                tables["races.csv"][0].update(year="1958", date="1958-05-13")
                tables["seasons.csv"][0]["year"] = "1958"
                tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2", "round": "2"})
                tables["results.csv"].append({**tables["results.csv"][0], "resultId": "2", "raceId": "2"})
                other = "constructor_standings.csv" if table == "driver_standings.csv" else "driver_standings.csv"
                tables[other][0]["raceId"] = "2"
                with self.assertRaisesRegex(ValueError, "Missing final.*snapshot"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_duplicate_standings_ids_competitors_or_champions_rejected(self):
        for table, identity in (("driver_standings.csv", "driverId"), ("constructor_standings.csv", "constructorId")):
            for mutation in ("row", "competitor", "champion", "ref"):
                with self.subTest(table=table, mutation=mutation):
                    tables = fixture()
                    tables["races.csv"][0].update(year="1958", date="1958-05-13")
                    tables["seasons.csv"][0]["year"] = "1958"
                    row = dict(tables[table][0])
                    if mutation != "row":
                        row["driverStandingsId" if identity == "driverId" else "constructorStandingsId"] = "2"
                    if mutation in ("champion", "ref"):
                        source = "drivers.csv" if identity == "driverId" else "constructors.csv"
                        tables[source].append({**tables[source][0], identity: "2"})
                        if mutation == "champion":
                            tables[source][-1]["driverRef" if identity == "driverId" else "constructorRef"] = "other"
                        row[identity] = "2"
                    tables[table].append(row)
                    with self.assertRaisesRegex(ValueError, "Core archive integrity"):
                        self.generate(tables)
                    self.assertFalse((self.root / "output").exists())

    def test_post_2022_standings_are_ignored_even_if_incomplete(self):
        tables = fixture()
        for year in (2023, 2024):
            race_id = str(year)
            tables["races.csv"].append({**tables["races.csv"][0], "raceId": race_id, "year": str(year), "date": f"{year}-05-13"})
            tables["results.csv"].append({**tables["results.csv"][0], "resultId": race_id, "raceId": race_id})
            tables["seasons.csv"].append({"year": str(year)})
            for table in ("driver_standings.csv", "constructor_standings.csv"):
                tables[table].append({**tables[table][0], "raceId": race_id, "position": "\\N", "points": "bad"})
        output = self.generate(tables)
        manifest = json.loads((output / "seasons.json").read_text())
        self.assertEqual([1950], manifest["seasons"])
        self.assertEqual({"1950.json", "seasons.json", "driver_careers.json", "constructor_careers.json"}, {p.name for p in output.glob("*.json")})
        self.assertEqual({"2023", "2024"}, set(manifest["report"]["excluded"]))

    def test_optional_wins_ties_and_penalty_points_remain_faithful(self):
        tables = fixture()
        tables["driver_standings.csv"][0].update(points="-2.50", wins="\\N")
        for identity, ref, wins in ((2, "second", "0"), (3, "third", "invalid")):
            tables["drivers.csv"].append({**tables["drivers.csv"][0], "driverId": str(identity), "driverRef": ref})
            tables["driver_standings.csv"].append({**tables["driver_standings.csv"][0], "driverStandingsId": str(identity), "driverId": str(identity), "position": "2", "points": "0", "wins": wins})
        output = self.generate(tables)
        championship = json.loads((output / "1950.json").read_text())["championship"]
        self.assertEqual([("farina", 1, "-2.5", None), ("second", 2, "0", 0), ("third", 2, "0", None)],
                         [(row["id"], row["position"], row["points"], row["wins"]) for row in championship["drivers"]])
        manifest = json.loads((output / "seasons.json").read_text())
        self.assertIn({"file": "driver_standings.csv", "line": 4, "field": "wins"}, manifest["report"]["invalidOptionalValues"])

    def test_invalid_snapshot_preserves_existing_assets(self):
        output = self.generate(fixture())
        original = {p.name: p.read_bytes() for p in output.iterdir()}
        tables = fixture()
        tables["driver_standings.csv"][0]["points"] = "bad"
        with self.assertRaisesRegex(ValueError, "no assets written"):
            self.generate(tables)
        self.assertEqual(original, {p.name: p.read_bytes() for p in output.iterdir()})

    def test_unicode_null_and_invalid_optional_values(self):
        output = self.generate(fixture())
        raw = (output / "1950.json").read_text(encoding="utf-8")
        race = json.loads(raw)["races"][0]
        row = dict(zip(generator.RESULT_FIELDS, race["classification"][0]))
        self.assertIn("José", raw)
        self.assertNotIn("\\N", raw)
        self.assertIsNone(race["circuit"]["location"])
        self.assertIsNone(row["driverCode"])
        self.assertIsNone(row["time"])
        self.assertIsNone(row["fastestLapSpeed"])
        self.assertEqual("9", row["points"])
        manifest = json.loads((output / "seasons.json").read_text())
        self.assertEqual([{"file": "results.csv", "line": 2, "field": "fastestLapSpeed"}], manifest["report"]["invalidOptionalValues"])
        records = importer.legacy_records(output, 1950, 1950)
        self.assertEqual("1950-01-gp", records[0]["raceId"])
        importer.validate_metadata(records[0])

    def test_duplicate_season_round_rejected_before_output(self):
        tables = fixture()
        tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2"})
        tables["results.csv"].append({**tables["results.csv"][0], "resultId": "2", "raceId": "2"})
        with self.assertRaisesRegex(ValueError, "duplicate \\(season, round\\)"):
            self.generate(tables)
        self.assertFalse((self.root / "output").exists())

    def test_missing_circuit_rejected_before_output(self):
        tables = fixture()
        tables["races.csv"][0]["circuitId"] = "99"
        with self.assertRaisesRegex(ValueError, "Core archive integrity"):
            self.generate(tables)
        self.assertFalse((self.root / "output").exists())

    def test_invalid_core_identities_rejected(self):
        for table, field, value in (("races.csv", "round", "0"), ("races.csv", "raceId", "-1"),
                                    ("results.csv", "driverId", "99"), ("drivers.csv", "driverRef", "\\N")):
            with self.subTest(table=table, field=field):
                tables = fixture()
                tables[table][0][field] = value
                with self.assertRaises((ValueError, KeyError)):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_duplicate_result_id_rejected(self):
        tables = fixture()
        tables["results.csv"].append(copy.deepcopy(tables["results.csv"][0]))
        with self.assertRaisesRegex(ValueError, "Duplicate resultId"):
            self.generate(tables)

    def test_race_date_must_belong_to_its_season(self):
        tables = fixture()
        tables["races.csv"][0]["date"] = "1951-05-13"
        with self.assertRaisesRegex(ValueError, "date.*season"):
            self.generate(tables)
        self.assertFalse((self.root / "output").exists())

    def test_2023_source_rows_are_excluded(self):
        tables = fixture()
        tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2", "year": "2023", "date": "2023-05-13"})
        tables["results.csv"].append({**tables["results.csv"][0], "resultId": "2", "raceId": "2"})
        tables["seasons.csv"].append({"year": "2023"})
        output = self.generate(tables)
        manifest = json.loads((output / "seasons.json").read_text())
        self.assertEqual([1950], manifest["seasons"])
        self.assertEqual({"races": 1, "results": 1}, manifest["report"]["excluded"]["2023"])
        self.assertFalse((output / "2023.json").exists())


class BundledArchiveTests(unittest.TestCase):
    assets = ROOT / "app/src/main/assets/historical"

    def test_representative_champions_are_from_final_standings(self):
        for year, driver, constructor, points in ((1950, "farina", None, "30"), (1957, "fangio", None, "40"),
                                                 (1958, "hawthorn", "vanwall", "42"), (1993, "prost", "williams", "99"),
                                                 (2013, "vettel", "red_bull", "397"), (2022, "max_verstappen", "red_bull", "454")):
            with self.subTest(year=year):
                season = json.loads((self.assets / f"{year}.json").read_text())
                self.assertTrue("championship" in season, "Season must include final championship snapshot")
                championship = season["championship"]
                final = max(season["races"], key=lambda race: race["round"])
                self.assertEqual((final["sourceRaceId"], final["round"]), (championship["finalRaceId"], championship["round"]))
                self.assertEqual((driver, points), (championship["drivers"][0]["id"], championship["drivers"][0]["points"]))
                self.assertEqual([constructor] if constructor else [], [row["id"] for row in championship["constructors"] if row["position"] == 1])

    def test_representative_races_preserve_dates_winners_and_unicode(self):
        for year, name, date, winner in ((1950, "British Grand Prix", "1950-05-13", "Nino Farina"),
                                         (1998, "Australian Grand Prix", "1998-03-08", "Mika Häkkinen"),
                                         (2022, "Bahrain Grand Prix", "2022-03-20", "Charles Leclerc")):
            with self.subTest(year=year):
                race = json.loads((self.assets / f"{year}.json").read_text(encoding="utf-8"))["races"][0]
                self.assertEqual((name, date), (race["name"], race["date"]))
                result = dict(zip(generator.RESULT_FIELDS, race["classification"][0]))
                self.assertEqual((1, winner), (result["position"], result["driverName"]))

    def test_full_archive_integrity_and_catalog_projection(self):
        manifest = json.loads((self.assets / "seasons.json").read_text(encoding="utf-8"))
        self.assertEqual(1, manifest["schemaVersion"])
        self.assertEqual(list(range(1950, 2023)), manifest["seasons"])
        self.assertEqual(set(["seasons.json", "driver_careers.json", "constructor_careers.json", "modern_careers.json"] + [f"{year}.json" for year in range(1950, 2023)]), {p.name for p in self.assets.glob("*.json")})
        self.assertEqual(list(generator.RESULT_FIELDS), manifest["resultFields"])
        ids, pairs, source_ids, result_ids = set(), set(), set(), set()
        race_count = result_count = driver_standings_count = constructor_standings_count = 0
        for year in manifest["seasons"]:
            raw = (self.assets / f"{year}.json").read_text(encoding="utf-8")
            self.assertNotIn("\\N", raw)
            season = json.loads(raw)
            self.assertEqual((1, year, "kaggle_legacy"), (season["schemaVersion"], season["season"], season["source"]))
            championship = season["championship"]
            self.assertEqual((1, year >= 1958), (championship["schemaVersion"], championship["constructorsContested"]))
            self.assertEqual((season["races"][-1]["sourceRaceId"], season["races"][-1]["round"]), (championship["finalRaceId"], championship["round"]))
            for kind in ("drivers", "constructors"):
                rows = championship[kind]
                if kind == "constructors" and year < 1958:
                    self.assertEqual([], rows)
                    continue
                self.assertEqual(1, sum(row["position"] == 1 for row in rows))
                self.assertEqual(len(rows), len({row["id"] for row in rows}))
                self.assertEqual(sorted(row["position"] for row in rows), [row["position"] for row in rows])
                for row in rows:
                    self.assertTrue(row["id"] and row["name"])
                    self.assertGreater(row["position"], 0)
                    self.assertEqual(row["points"], generator.decimal_text(row["points"]))
                    self.assertTrue(row["wins"] is None or type(row["wins"]) is int and row["wins"] >= 0)
            driver_standings_count += len(championship["drivers"])
            constructor_standings_count += len(championship["constructors"])
            for race in season["races"]:
                self.assertEqual(f"{year}-{race['round']:02d}-gp", race["id"])
                self.assertEqual(year, race["season"])
                self.assertTrue(race["date"].startswith(str(year) + "-"))
                for identity, seen in ((race["id"], ids), ((year, race["round"]), pairs), (race["sourceRaceId"], source_ids)):
                    self.assertNotIn(identity, seen)
                    seen.add(identity)
                circuit = race["circuit"]
                self.assertGreater(circuit["sourceId"], 0)
                for field in ("ref", "name", "country"):
                    self.assertTrue(circuit[field])
                self.assertTrue(race["classification"])
                for values in race["classification"]:
                    self.assertEqual(len(generator.RESULT_FIELDS), len(values))
                    row = dict(zip(generator.RESULT_FIELDS, values))
                    self.assertNotIn(row["resultId"], result_ids)
                    result_ids.add(row["resultId"])
                    for field in ("resultId", "positionOrder", "driverId", "constructorId", "statusId"):
                        self.assertIs(type(row[field]), int)
                        self.assertGreater(row[field], 0)
                    result_count += 1
                race_count += 1
        self.assertEqual((3146, 900), (driver_standings_count, constructor_standings_count))
        self.assertEqual((73, 1079, 25840), (len(manifest["seasons"]), race_count, result_count))
        records = importer.legacy_records(self.assets, 1950, 2022)
        self.assertEqual(1079, len(records))
        self.assertEqual(ids, {record["raceId"] for record in records})
        for record in records:
            importer.validate_metadata(record)

    def test_importer_rejects_cutoff_schema_and_identity_changes(self):
        with self.assertRaisesRegex(ValueError, "limited to"):
            importer.legacy_records(self.assets, 2022, 2023)
        for target, field, value in (("seasons.json", "schemaVersion", 2), ("1950.json", "season", 1951)):
            with self.subTest(target=target), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                for name in ("seasons.json", "1950.json"):
                    data = json.loads((self.assets / name).read_text())
                    if name == target:
                        data[field] = value
                    (root / name).write_text(json.dumps(data))
                with self.assertRaises(ValueError):
                    importer.legacy_records(root, 1950, 1950)

    def test_importer_rejects_malformed_duplicate_race_records(self):
        for mutation in ("identity", "duplicate", "classification"):
            with self.subTest(mutation=mutation), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                (root / "seasons.json").write_bytes((self.assets / "seasons.json").read_bytes())
                season = json.loads((self.assets / "1950.json").read_text())
                if mutation == "identity":
                    season["races"][0]["id"] = "1950-01-sprint"
                elif mutation == "duplicate":
                    season["races"].append(copy.deepcopy(season["races"][0]))
                else:
                    season["races"][0]["classification"][0].pop()
                (root / "1950.json").write_text(json.dumps(season))
                with self.assertRaisesRegex(ValueError, "Invalid normalized race"):
                    importer.legacy_records(root, 1950, 1950)


if __name__ == "__main__":
    unittest.main()
