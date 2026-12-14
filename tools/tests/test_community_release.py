"""Exercise the release gate with synthetic metadata only."""
import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from check_community_release import ROOT, gaps, signature


class CommunityReleaseTest(unittest.TestCase):
    def test_legacy_production_is_blocked(self):
        issues = list(gaps("match /{document=**} { allow read, write: if false; }", [], []))
        self.assertTrue(any("rules differ" in message for message in issues))
        self.assertTrue(any("prepareRaceTracking" in message for message in issues))
        self.assertTrue(any("communityFanLists" in message for message in issues))

    def test_ready_indexes_and_active_functions(self):
        names = """
            claimCommunityUsername acceptCommunityTerms communitySafety deleteRaceDashAccount
            prepareRaceTracking saveFanProfile readFanCommunity writeFanSocial readFanSocial
            writeRaceCommunity processCommunityDeletions syncCommunityCatalog
        """.split()
        functions = [{"name": f"functions/{name}", "state": "ACTIVE"} for name in names]
        indexes = json.loads((ROOT / "firestore.indexes.json").read_text())["indexes"]
        for idx in indexes:
            idx["state"] = "READY"
        rules = (ROOT / "firestore.rules").read_text()
        self.assertEqual([], list(gaps(rules, functions, indexes)))
        functions[4]["state"] = "FAILED"
        indexes[0]["state"] = "CREATING"
        self.assertEqual(2, len(list(gaps(rules, functions, indexes))))

    def test_implicit_name_direction_is_preserved(self):
        index = {"collectionGroup": "reviews", "queryScope": "COLLECTION_GROUP",
                 "fields": [{"fieldPath": "createdAt", "order": "DESCENDING"}]}
        expected = signature(index)
        index["fields"].append({"fieldPath": "__name__", "order": "DESCENDING"})
        self.assertEqual(expected, signature(index))
        index["fields"][-1]["order"] = "ASCENDING"
        self.assertNotEqual(expected, signature(index))
