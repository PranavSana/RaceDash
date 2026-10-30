"""Offline validation of reviewed, bundled editorial facts (no network or scrape input)."""
import hashlib
import json
import re
import unittest
from datetime import date
from pathlib import Path
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"


def reviewed_digest(fact):
    return hashlib.sha256(json.dumps(fact, ensure_ascii=False, sort_keys=True,
                                     separators=(",", ":")).encode()).hexdigest()


class ProfileFactsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.asset = json.loads((ASSETS / "profile_facts.json").read_text())
        cls.ledger = json.loads((ROOT / "tools/profile_facts_research.json").read_text())
        cls.drivers, cls.constructors, cls.races = set(), set(), set()
        for path in (ASSETS / "historical").glob("*.json"):
            for race in json.loads(path.read_text()).get("races", []):
                cls.races.add(race["id"])
                for result in race["classification"]:
                    cls.drivers.add(result[5])
                    cls.constructors.add(result[9])

    def test_schema_and_original_concise_content(self):
        self.assertEqual(self.asset["schemaVersion"], 1)
        self.assertTrue(self.asset["facts"])
        seen_ids, seen_text = set(), set()
        required = {"id", "title", "text", "driverIds", "constructorIds", "seasons",
                    "raceIds", "category", "sources", "verifiedAt"}
        for fact in self.asset["facts"]:
            with self.subTest(fact=fact["id"]):
                self.assertTrue(required <= fact.keys())
                self.assertTrue(fact.keys() <= required | {"detail"})
                self.assertRegex(fact["id"], r"^[a-z0-9]+(?:-[a-z0-9]+)*$")
                self.assertNotIn(fact["id"], seen_ids)
                seen_ids.add(fact["id"])
                self.assertTrue(fact["title"].strip())
                self.assertTrue(fact["text"].strip())
                self.assertLessEqual(len(fact["text"]), 420)
                self.assertLessEqual(len(re.findall(r"[.!?](?:\s|$)", fact["text"])), 2)
                normalized = re.sub(r"[^\w]", "", fact["text"].casefold())
                self.assertNotIn(normalized, seen_text)
                seen_text.add(normalized)
                self.assertRegex(fact["verifiedAt"], r"^\d{4}-\d{2}-\d{2}$")
                date.fromisoformat(fact["verifiedAt"])
                self.assertEqual(fact["verifiedAt"], self.ledger["verifiedAt"])
                self.assertNotRegex(fact["text"].lower(), r"only (?:driver |team )?ever|still holds|most successful")

    def test_context_matches_archive_identities_without_lineage_merging(self):
        for fact in self.asset["facts"]:
            with self.subTest(fact=fact["id"]):
                self.assertTrue(fact["driverIds"] or fact["constructorIds"])
                for key, known in (("driverIds", self.drivers), ("constructorIds", self.constructors),
                                   ("raceIds", self.races)):
                    self.assertEqual(len(fact[key]), len(set(fact[key])))
                    self.assertFalse(set(fact[key]) - known, f"Dangling {key}: {fact[key]}")
                self.assertTrue(all(type(year) is int and 1950 <= year <= 2026 for year in fact["seasons"]))
                self.assertEqual(len(fact["seasons"]), len(set(fact["seasons"])))
                for race_id in fact["raceIds"]:
                    self.assertIn(int(race_id[:4]), fact["seasons"])
        six_wheeler = next(f for f in self.asset["facts"] if f["id"] == "tyrrell-six-wheels-sweden")
        self.assertEqual(six_wheeler["constructorIds"], ["tyrrell"])

    def test_sources_are_reviewed_https_links_without_social_data(self):
        self.assertNotRegex(json.dumps(self.asset).lower(), r"reddit|avatar|username|upvote|comment.?id|comment.?score|sml\.load|<script")
        for fact in self.asset["facts"]:
            with self.subTest(fact=fact["id"]):
                self.assertTrue(fact["sources"])
                for source in fact["sources"]:
                    self.assertEqual(set(source), {"title", "url"})
                    self.assertTrue(source["title"].strip())
                    url = urlparse(source["url"])
                    self.assertEqual(url.scheme, "https")
                    self.assertTrue(url.hostname and "." in url.hostname)
                    self.assertIn(url.hostname, {"www.formula1.com", "www.fia.com"})
                    self.assertFalse(url.username or url.password)
                    self.assertNotIn(url.hostname, {"reddit.com", "www.reddit.com", "redd.it"})
                    self.assertFalse(re.search(r"\s", source["url"]))

    def test_asset_matches_reviewed_ledger_and_evidence(self):
        self.assertEqual(self.ledger["schemaVersion"], 1)
        accepted = [entry for entry in self.ledger["candidates"] if entry["decision"] == "accepted"]
        rejected = [entry for entry in self.ledger["candidates"] if entry["decision"] == "rejected"]
        self.assertEqual(self.ledger["counts"], {"reviewedRows": len(accepted) + len(rejected),
                                               "acceptedRows": len(accepted), "rejectedRows": len(rejected),
                                               "shippedFacts": len(self.asset["facts"])})
        reviewed = {}
        rows = set()
        for entry in self.ledger["candidates"]:
            self.assertGreaterEqual(entry["row"], 2)
            self.assertNotIn(entry["row"], rows)
            rows.add(entry["row"])
            self.assertTrue(entry["candidate"].strip())
            self.assertTrue(entry["reason"].strip())
            if entry["decision"] == "rejected":
                self.assertFalse(entry.get("facts"))
            else:
                self.assertEqual(entry["decision"], "accepted")
                for review in entry["facts"]:
                    self.assertNotIn(review["id"], reviewed)
                    self.assertTrue(review["verification"])
                    self.assertTrue(all(v["evidence"].strip() and v["url"].startswith("https://")
                                        for v in review["verification"]))
                    reviewed[review["id"]] = review
        self.assertEqual(set(reviewed), {fact["id"] for fact in self.asset["facts"]})
        for fact in self.asset["facts"]:
            self.assertEqual(reviewed[fact["id"]]["sha256"], reviewed_digest(fact))
            evidence_urls = {item["url"] for item in reviewed[fact["id"]]["verification"]}
            self.assertTrue({s["url"] for s in fact["sources"]} <= evidence_urls)


if __name__ == "__main__":
    unittest.main()
