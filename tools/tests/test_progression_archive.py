"""Progression retains official per-race standings, including dropped scores and gaps."""
import json
import unittest
from decimal import Decimal

import test_historical_archive as historical


def two_rounds(year=1958):
    tables = historical.fixture()
    tables["seasons.csv"][0]["year"] = str(year)
    tables["races.csv"][0].update(raceId="10", year=str(year), date=f"{year}-05-13")
    tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2", "round": "2"})
    for name in ("results.csv", "qualifying.csv"):
        tables[name][0]["raceId"] = "10"
    tables["results.csv"].append({**tables["results.csv"][0], "raceId": "2", "resultId": "2"})
    for name, key in (("driver_standings.csv", "driverStandingsId"), ("constructor_standings.csv", "constructorStandingsId")):
        tables[name][0]["raceId"] = "10"
        tables[name].append({**tables[name][0], key: "2", "raceId": "2", "points": "42.500"})
    return tables


class ProgressionGeneratorTests(unittest.TestCase):
    setUp = historical.GeneratorTests.setUp
    generate = historical.GeneratorTests.generate

    def season(self, tables, year=1958):
        return json.loads((self.generate(tables) / f"{year}.json").read_text())

    def test_round_snapshots_keep_official_fractional_points_in_race_round_order(self):
        season = self.season(two_rounds())
        self.assertIn("progression", season)
        self.assertEqual({"schemaVersion": 1, "constructorsContested": True,
                          "drivers": [{"id": "farina", "name": "José Farina"}],
                          "constructors": [{"id": "alfa", "name": "Alfa Romeo"}],
                          "rounds": [
                              {"round": 1, "sourceRaceId": 10, "drivers": [["farina", 1, "30.5"]], "constructors": [["alfa", 1, "8"]]},
                              {"round": 2, "sourceRaceId": 2, "drivers": [["farina", 1, "42.5"]], "constructors": [["alfa", 1, "42.5"]]}]}, season["progression"])

    def test_identity_union_orders_final_classification_then_absent_ids_and_keeps_ties(self):
        tables = two_rounds()
        base = tables["drivers.csv"][0]
        for source_id, ref in ((2, "z_reserve"), (3, "a_reserve"), (4, "winner")):
            tables["drivers.csv"].append({**base, "driverId": str(source_id), "driverRef": ref, "code": ref.upper()})
        row = tables["driver_standings.csv"][0]
        tables["driver_standings.csv"] += [
            {**row, "driverStandingsId": "3", "driverId": "2", "position": "2", "points": "2.50"},
            {**row, "driverStandingsId": "4", "driverId": "3", "position": "2", "points": "2.50"},
            {**row, "driverStandingsId": "5", "driverId": "4", "raceId": "2", "points": "50"},
        ]
        tables["driver_standings.csv"][1]["position"] = "2"
        progression = self.season(tables)["progression"]
        self.assertEqual(["winner", "farina", "a_reserve", "z_reserve"], [row["id"] for row in progression["drivers"]])
        self.assertEqual("WINNER", progression["drivers"][0]["code"])
        self.assertEqual([["farina", 1, "30.5"], ["a_reserve", 2, "2.5"], ["z_reserve", 2, "2.5"]], progression["rounds"][0]["drivers"])
        self.assertEqual([["winner", 1, "50"], ["farina", 2, "42.5"]], progression["rounds"][1]["drivers"])

    def test_missing_intermediate_snapshot_fails_instead_of_reconstructing_results(self):
        for kind in ("driver", "constructor"):
            with self.subTest(kind=kind):
                tables = two_rounds()
                tables[f"{kind}_standings.csv"].pop(0)
                with self.assertRaisesRegex(ValueError, rf"Missing {kind}s snapshot.*1958.*raceId=10"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_canonical_ref_cannot_represent_different_source_ids_across_rounds(self):
        for kind, identity_key, ref_key in (("driver", "driverId", "driverRef"), ("constructor", "constructorId", "constructorRef")):
            with self.subTest(kind=kind):
                tables = two_rounds()
                for source_id, race_id in (("99", "10"), ("100", "2")):
                    tables[f"{kind}s.csv"].append({**tables[f"{kind}s.csv"][0], identity_key: source_id, ref_key: "standings_only"})
                    tables[f"{kind}_standings.csv"].append({**tables[f"{kind}_standings.csv"][0], identity_key: source_id,
                                                           f"{kind}StandingsId": source_id, "raceId": race_id, "position": "2"})
                with self.assertRaisesRegex(ValueError, rf"Duplicate {ref_key} .*IDs"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_intermediate_tied_leaders_keep_their_official_positions(self):
        tables = two_rounds()
        tables["drivers.csv"].append({**tables["drivers.csv"][0], "driverId": "99", "driverRef": "tied"})
        tables["driver_standings.csv"].append({**tables["driver_standings.csv"][0], "driverId": "99", "driverStandingsId": "99"})
        self.assertEqual([["farina", 1, "30.5"], ["tied", 1, "30.5"]], self.season(tables)["progression"]["rounds"][0]["drivers"])

    def test_intermediate_snapshot_requires_an_official_position_one(self):
        for kind in ("driver", "constructor"):
            with self.subTest(kind=kind):
                tables = two_rounds()
                tables[f"{kind}_standings.csv"][0]["position"] = "2"
                with self.assertRaisesRegex(ValueError, rf"{kind}s snapshot.*1958.*raceId=10.*position 1"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_missing_snapshot_preserves_previously_generated_assets(self):
        tables = two_rounds()
        output = self.generate(tables)
        before = {path.name: path.read_bytes() for path in output.glob("*.json")}
        tables["driver_standings.csv"].pop(0)
        with self.assertRaisesRegex(ValueError, "no assets written"):
            self.generate(tables)
        self.assertEqual(before, {path.name: path.read_bytes() for path in output.glob("*.json")})

    def test_invalid_intermediate_refs_and_points_fail_before_output(self):
        for table, field, value in (("drivers.csv", "driverRef", "\\N"), ("constructors.csv", "constructorRef", "\\N"),
                                    ("driver_standings.csv", "driverId", "999"), ("constructor_standings.csv", "constructorId", "999"),
                                    ("driver_standings.csv", "points", "NaN"), ("constructor_standings.csv", "position", "0")):
            with self.subTest(table=table, field=field):
                tables = two_rounds()
                if table.endswith("standings.csv"):
                    tables[table][0][field] = value
                else:
                    tables[table].append({**tables[table][0], "driverId" if table == "drivers.csv" else "constructorId": "99", field: value})
                    standings = "driver_standings.csv" if table == "drivers.csv" else "constructor_standings.csv"
                    tables[standings][0]["driverId" if table == "drivers.csv" else "constructorId"] = "99"
                with self.assertRaisesRegex(ValueError, "Core archive integrity"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_pre_1958_constructors_and_future_participants_are_not_read(self):
        tables = two_rounds(1950)
        tables["constructor_standings.csv"] = [{"raceId": "10"}, {"raceId": "2"}]
        tables["races.csv"].append({**tables["races.csv"][0], "raceId": "999", "year": "2023", "date": "2023-05-13"})
        for name in ("driver_standings.csv", "constructor_standings.csv"):
            tables[name].append({"raceId": "999"})
        progression = self.season(tables, 1950)["progression"]
        self.assertFalse(progression["constructorsContested"])
        self.assertEqual([], progression["constructors"])
        self.assertTrue(all(row["constructors"] == [] for row in progression["rounds"]))

    def test_repeated_generation_is_byte_identical(self):
        tables = two_rounds()
        output = self.generate(tables)
        before = {path.name: path.read_bytes() for path in output.glob("*.json")}
        self.generate(tables)
        self.assertEqual(before, {path.name: path.read_bytes() for path in output.glob("*.json")})


class BundledProgressionTests(unittest.TestCase):
    assets = historical.BundledArchiveTests.assets

    def season(self, year):
        season = json.loads((self.assets / f"{year}.json").read_text())
        self.assertIn("progression", season)
        return season

    def test_representative_official_intermediate_snapshots(self):
        for year, round_number, race_id, driver, points, constructor, constructor_points in (
                (1950, 4, 836, "farina", "18", None, None),
                (1958, 6, 770, "moss", "23", "ferrari", "28"),
                (1993, 9, 281, "prost", "67", "williams", "95"),
                (2013, 10, 890, "vettel", "172", "red_bull", "277"),
                (2022, 12, 1085, "max_verstappen", "233", "red_bull", "396")):
            with self.subTest(year=year):
                snapshot = self.season(year)["progression"]["rounds"][round_number - 1]
                self.assertEqual((round_number, race_id), (snapshot["round"], snapshot["sourceRaceId"]))
                self.assertEqual([driver, 1, points], snapshot["drivers"][0])
                self.assertEqual([constructor, 1, constructor_points] if constructor else [], snapshot["constructors"][0] if constructor else snapshot["constructors"])

    def test_all_round_joins_identity_unions_and_official_final_snapshots(self):
        for year in range(1950, 2023):
            season = self.season(year)
            progression, championship = season["progression"], season["championship"]
            self.assertEqual((1, year >= 1958), (progression["schemaVersion"], progression["constructorsContested"]))
            self.assertEqual([(r["round"], r["sourceRaceId"]) for r in season["races"]], [(r["round"], r["sourceRaceId"]) for r in progression["rounds"]])
            for kind in ("drivers", "constructors"):
                final = championship[kind]
                self.assertEqual([[r["id"], r["position"], r["points"]] for r in final], progression["rounds"][-1][kind])
                ids = [identity["id"] for identity in progression[kind]]
                union = {row[0] for snapshot in progression["rounds"] for row in snapshot[kind]}
                final_ids = [row["id"] for row in final]
                self.assertEqual(final_ids + sorted(union - set(final_ids)), ids)
                self.assertEqual(len(union), len(ids))
                for snapshot in progression["rounds"]:
                    self.assertTrue(bool(snapshot[kind]) if kind == "drivers" or year >= 1958 else not snapshot[kind])
                    self.assertEqual(len(snapshot[kind]), len({row[0] for row in snapshot[kind]}))
                    for ref, position, points in snapshot[kind]:
                        self.assertIn(ref, ids)
                        self.assertGreater(position, 0)
                        self.assertIsInstance(points, str)
                        self.assertTrue(Decimal(points).is_finite())

    def test_1988_dropped_scores_are_official_points_not_race_sums(self):
        season = self.season(1988)
        final = season["progression"]["rounds"][-1]["drivers"]
        self.assertEqual([["senna", 1, "90"], ["prost", 2, "87"]], final[:2])
        sums = {driver: sum(Decimal(row[12]) for race in season["races"] for row in race["classification"] if row[5] == driver) for driver in ("senna", "prost")}
        self.assertEqual({"senna": Decimal("94"), "prost": Decimal("105")}, sums)


if __name__ == "__main__":
    unittest.main()
