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
                writer = csv.DictWriter(content, fieldnames=list(rows[0]))
                writer.writeheader()
                writer.writerows(rows)
                zipped.writestr("nested/" + filename, content.getvalue().encode("utf-8-sig"))
        with contextlib.redirect_stdout(io.StringIO()):
            generator.generate(archive, output)
        return output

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
        self.assertEqual(set(["seasons.json"] + [f"{year}.json" for year in range(1950, 2023)]), {p.name for p in self.assets.glob("*.json")})
        self.assertEqual(list(generator.RESULT_FIELDS), manifest["resultFields"])
        ids, pairs, source_ids, result_ids = set(), set(), set(), set()
        race_count = result_count = 0
        for year in manifest["seasons"]:
            raw = (self.assets / f"{year}.json").read_text(encoding="utf-8")
            self.assertNotIn("\\N", raw)
            season = json.loads(raw)
            self.assertEqual((1, year, "kaggle_legacy"), (season["schemaVersion"], season["season"], season["source"]))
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
