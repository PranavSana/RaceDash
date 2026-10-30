"""Career indexes use GP classification credits and final championship snapshots."""
import json
import unittest

import test_historical_archive as historical


class CareerGeneratorTests(unittest.TestCase):
    setUp = historical.GeneratorTests.setUp
    generate = historical.GeneratorTests.generate

    def profiles(self, tables):
        output = self.generate(tables)
        paths = [output / f"{kind}_careers.json" for kind in ("driver", "constructor")]
        self.assertTrue(all(path.exists() for path in paths), "Generator must write compact career indexes")
        return [json.loads(path.read_text()) for path in paths]

    def test_missing_code_and_fractional_final_points_are_not_replaced_by_race_sum(self):
        drivers, constructors = self.profiles(historical.fixture())
        self.assertEqual((1, 1950, 2022), (drivers["schemaVersion"], drivers["firstSeason"], drivers["lastSeason"]))
        self.assertEqual({"id": "farina", "name": "José Farina", "code": None, "nationality": None,
                          "seasons": [{"year": 1950, "position": 1, "points": "30.5", "wins": 1,
                                       "podiums": 1, "qualifyingFirsts": 1, "entries": 1,
                                       "teams": [{"id": "alfa", "name": "Alfa Romeo"}],
                                       "completed": True, "source": "legacy"}]}, drivers["profiles"]["farina"])
        season = constructors["profiles"]["alfa"]["seasons"][0]
        self.assertEqual((None, None, 1, 1), (season["position"], season["points"], season["wins"], season["entries"]))
        self.assertEqual([{"id": "farina", "name": "José Farina"}], season["drivers"])

    def test_shared_drive_credits_duplicates_entries_and_multiple_teams_are_deliberate(self):
        tables = historical.fixture()
        tables["constructors.csv"].append({"constructorId": "2", "constructorRef": "other", "name": "Other"})
        tables["drivers.csv"].append({"driverId": "2", "driverRef": "shared", "forename": "Shared", "surname": "Driver", "code": "SHR"})
        base = tables["results.csv"][0]
        base["positionText"] = "1"
        # Duplicate P1 credit for one driver is deduplicated; a second driver sharing P1 keeps their credit.
        tables["results.csv"] += [{**base, "resultId": "2"}, {**base, "resultId": "3", "driverId": "2"},
                                  {**base, "resultId": "4", "constructorId": "2", "position": "3"},
                                  {**base, "resultId": "5", "driverId": "2", "constructorId": "2", "position": "\\N", "positionOrder": "20", "positionText": "W"}]
        drivers, constructors = self.profiles(tables)
        season = drivers["profiles"]["farina"]["seasons"][0]
        self.assertEqual((1, 2, 1), (season["wins"], season["podiums"], season["entries"]))
        self.assertEqual(["alfa", "other"], [team["id"] for team in season["teams"]])
        self.assertEqual(1, drivers["profiles"]["shared"]["seasons"][0]["wins"])
        self.assertEqual(1, constructors["profiles"]["alfa"]["seasons"][0]["wins"])
        self.assertEqual(["farina", "shared"], [driver["id"] for driver in constructors["profiles"]["other"]["seasons"][0]["drivers"]])

    def test_dns_and_dnq_entries_are_not_labelled_starts(self):
        tables = historical.fixture()
        tables["results.csv"][0].update(position="\\N", positionText="N", positionOrder="20", grid="0")
        drivers, _ = self.profiles(tables)
        season = drivers["profiles"]["farina"]["seasons"][0]
        self.assertEqual((1, 0, 0), (season["entries"], season["wins"], season["podiums"]))
        self.assertNotIn("starts", season)

    def test_qualifying_metric_requires_exactly_one_p1_for_every_gp_in_season(self):
        for coverage in ("missing", "no-p1", "duplicate-p1", "complete"):
            with self.subTest(coverage=coverage):
                tables = historical.fixture()
                tables["races.csv"].append({**tables["races.csv"][0], "raceId": "2", "round": "2"})
                tables["results.csv"].append({**tables["results.csv"][0], "resultId": "2", "raceId": "2"})
                tables["driver_standings.csv"].append({**tables["driver_standings.csv"][0], "driverStandingsId": "2", "raceId": "2"})
                if coverage != "missing":
                    tables["qualifying.csv"].append({**tables["qualifying.csv"][0], "qualifyId": "2", "raceId": "2", "position": "2" if coverage == "no-p1" else "1"})
                if coverage == "duplicate-p1":
                    tables["qualifying.csv"].append({**tables["qualifying.csv"][-1], "qualifyId": "3"})
                drivers, constructors = self.profiles(tables)
                for profile in (drivers["profiles"]["farina"], constructors["profiles"]["alfa"]):
                    self.assertEqual(2 if coverage == "complete" else None, profile["seasons"][0]["qualifyingFirsts"])

    def test_post_2022_rows_never_affect_profiles_or_qualifying_coverage(self):
        tables = historical.fixture()
        baseline = self.profiles(tables)
        for year in (2023, 2024):
            tables["races.csv"].append({**tables["races.csv"][0], "raceId": str(year), "year": str(year), "date": f"{year}-05-13"})
            tables["seasons.csv"].append({"year": str(year)})
            tables["results.csv"].append({**tables["results.csv"][0], "raceId": str(year), "resultId": str(year), "driverId": "999"})
            tables["qualifying.csv"].append({**tables["qualifying.csv"][0], "raceId": str(year), "qualifyId": str(year), "driverId": "999"})
            tables["driver_standings.csv"].append({**tables["driver_standings.csv"][0], "raceId": str(year), "driverId": "999"})
        tables["sprint_results.csv"] = [{**tables["results.csv"][0], "raceId": "1", "resultId": "999"}]
        self.assertEqual(baseline, self.profiles(tables))

    def test_invalid_qualifying_core_references_fail_without_writing_assets(self):
        for field in ("driverId", "constructorId", "raceId"):
            with self.subTest(field=field):
                tables = historical.fixture()
                tables["qualifying.csv"][0][field] = "999"
                with self.assertRaisesRegex(ValueError, rf"qualifying.csv:2: Unknown {field} 999"):
                    self.generate(tables)
                self.assertFalse((self.root / "output").exists())

    def test_standings_only_driver_keeps_title_without_fabricated_zero_results(self):
        tables = historical.fixture()
        tables["drivers.csv"].append({"driverId": "2", "driverRef": "reserve", "forename": "Reserve", "surname": "Driver", "code": "\\N"})
        tables["driver_standings.csv"][0]["driverId"] = "2"
        drivers, _ = self.profiles(tables)
        season = drivers["profiles"]["reserve"]["seasons"][0]
        self.assertEqual((1, "30.5", None, None, None), (season["position"], season["points"], season["wins"], season["podiums"], season["entries"]))
        self.assertEqual([], season["teams"])

    def test_invalid_optional_classification_position_is_unknown_instead_of_zero(self):
        tables = historical.fixture()
        tables["results.csv"][0]["position"] = "bad"
        drivers, constructors = self.profiles(tables)
        season = drivers["profiles"]["farina"]["seasons"][0]
        self.assertEqual((None, None, 1), (season["wins"], season["podiums"], season["entries"]))
        self.assertIsNone(constructors["profiles"]["alfa"]["seasons"][0]["wins"])

    def test_malformed_qualifying_position_invalidates_complete_coverage(self):
        tables = historical.fixture()
        tables["qualifying.csv"].append({**tables["qualifying.csv"][0], "qualifyId": "2", "position": "bad"})
        drivers, constructors = self.profiles(tables)
        self.assertIsNone(drivers["profiles"]["farina"]["seasons"][0]["qualifyingFirsts"])
        self.assertIsNone(constructors["profiles"]["alfa"]["seasons"][0]["qualifyingFirsts"])

    def test_unknown_result_reference_reports_field_and_id(self):
        for field in ("driverId", "constructorId", "statusId"):
            with self.subTest(field=field):
                tables = historical.fixture()
                tables["results.csv"][0][field] = "999"
                with self.assertRaisesRegex(ValueError, rf"results.csv:2: Unknown {field} 999"):
                    self.generate(tables)


class BundledCareerTests(unittest.TestCase):
    assets = historical.BundledArchiveTests.assets

    def index(self, kind):
        path = self.assets / f"{kind}_careers.json"
        self.assertTrue(path.exists(), "Bundled career index must be generated")
        return json.loads(path.read_text())

    def test_exact_representative_driver_seasons(self):
        profiles = self.index("driver")["profiles"]
        for year, driver, points, wins, podiums, qualifying, entries in (
                (1950, "farina", "30", 3, 3, None, 6), (1958, "hawthorn", "42", 1, 7, None, 10),
                (1993, "prost", "99", 7, 12, None, 16), (2013, "vettel", "397", 13, 16, 9, 19),
                (2022, "max_verstappen", "454", 15, 17, 8, 22)):
            with self.subTest(year=year, driver=driver):
                season = next(row for row in profiles[driver]["seasons"] if row["year"] == year)
                self.assertEqual((1, points, wins, podiums, qualifying, entries), tuple(season[key] for key in ("position", "points", "wins", "podiums", "qualifyingFirsts", "entries")))

    def test_exact_constructor_seasons_and_pre_championship_participation(self):
        profiles = self.index("constructor")["profiles"]
        for year, constructor, position, points, wins, drivers in (
                (1950, "alfa", None, None, 6, ["fagioli", "fangio", "farina", "reg_parnell", "sanesi", "taruffi"]),
                (1958, "vanwall", 1, "48", 6, ["brooks", "lewis-evans", "moss"]),
                (1993, "williams", 1, "168", 10, ["damon_hill", "prost"]),
                (2013, "red_bull", 1, "596", 13, ["vettel", "webber"]),
                (2022, "red_bull", 1, "759", 17, ["max_verstappen", "perez"])):
            with self.subTest(year=year, constructor=constructor):
                season = next(row for row in profiles[constructor]["seasons"] if row["year"] == year)
                self.assertEqual((position, points, wins, drivers), (season["position"], season["points"], season["wins"], [row["id"] for row in season["drivers"]]))

    def test_complete_indexes_keep_all_identities_and_supported_boundaries(self):
        drivers, constructors = self.index("driver")["profiles"], self.index("constructor")["profiles"]
        self.assertEqual((855, 210), (len(drivers), len(constructors)))
        for kind, profiles, relationships, related in (("driver", drivers, "teams", constructors), ("constructor", constructors, "drivers", drivers)):
            for key, profile in profiles.items():
                self.assertEqual(key, profile["id"])
                self.assertTrue(profile["name"])
                years = [season["year"] for season in profile["seasons"]]
                self.assertEqual(sorted(set(years)), years)
                self.assertTrue(all(1950 <= year <= 2022 for year in years))
                for season in profile["seasons"]:
                    self.assertEqual((True, "legacy"), (season["completed"], season["source"]))
                    for identity in season[relationships]:
                        self.assertIn(identity["id"], related)
                    if kind == "constructor" and season["year"] < 1958:
                        self.assertIsNone(season["position"])
                        self.assertIsNone(season["points"])


if __name__ == "__main__":
    unittest.main()
