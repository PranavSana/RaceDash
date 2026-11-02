import contextlib
import io
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
import generate_legal_site as exporter


class LegalExportTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "app/src/main/assets/legal"
        shutil.copytree(ROOT / "app/src/main/assets/legal", self.source)
        (self.root / "functions").mkdir()
        self.output = self.root / "legal-site/public"

    def export(self, release=False):
        args = ["generate_legal_site.py"] + (["--release"] if release else [])
        with patch.multiple(exporter, ROOT=self.root, SOURCE=self.source, OUTPUT=self.output), patch.object(sys, "argv", args):
            with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
                exporter.main()

    def configure(self, **overrides):
        config = json.loads((self.source / "config.json").read_text())
        config.update(dict(zip(exporter.TOKENS, ("Example Operator", "privacy@example.org", "Example jurisdiction", "https://example.org/privacy", "https://example.org/delete"))))
        config.update(overrides)
        (self.source / "config.json").write_text(json.dumps(config), encoding="utf-8")
        return config

    def test_committed_site_and_backend_versions_match_canonical_source(self):
        self.export()
        self.assertEqual(8, len(list(self.output.iterdir())))
        for path in self.output.iterdir():
            with self.subTest(path=path.name):
                self.assertEqual((ROOT / "legal-site/public" / path.name).read_bytes(), path.read_bytes())
        self.assertEqual((ROOT / "functions/legal_versions.json").read_bytes(), (self.root / "functions/legal_versions.json").read_bytes())
        config = json.loads((self.source / "config.json").read_text())
        for slug in exporter.DOCUMENTS:
            page = (self.output / f"{slug}.html").read_text(encoding="utf-8")
            if "{{EFFECTIVE_DATE}}" in (self.source / f"{slug}.md").read_text():
                self.assertIn(config["effectiveDate"], page)
            self.assertNotIn("{{EFFECTIVE_DATE}}", page)
            self.assertIn("release contact and public URLs are not yet configured", page)
            self.assertIn("<meta charset=\"utf-8\">", page)
            self.assertNotIn("<script", page)

    def test_bundled_font_and_circuit_notices_are_accessible_in_legal_text(self):
        notices = (ROOT / "app/src/main/assets/legal/open-source-licences.md").read_text()
        for name in ("inter_tight_license.txt", "licenses/google-sans-OFL.txt", "circuit_paths_license.txt"):
            with self.subTest(name=name):
                supplied = (ROOT / "app/src/main/assets" / name).read_text().strip()
                self.assertIn("\n".join(line.rstrip() for line in supplied.splitlines()), notices)

    def test_release_rejects_unresolved_config_without_writing(self):
        with self.assertRaises(SystemExit) as error:
            self.export(release=True)
        self.assertEqual(2, error.exception.code)
        self.assertFalse(self.output.exists())
        self.assertFalse((self.root / "functions/legal_versions.json").exists())

    def test_release_rejects_bad_contact_or_unencrypted_credential_urls(self):
        for key, value in ((exporter.TOKENS[1], "not-an-email"), (exporter.TOKENS[3], "http://example.org/privacy"),
                           (exporter.TOKENS[4], "https://user:password@example.org/delete")):
            with self.subTest(key=key, value=value):
                self.configure(**{key: value})
                with self.assertRaises(SystemExit) as error:
                    self.export(release=True)
                self.assertEqual(2, error.exception.code)
                self.assertFalse(self.output.exists())

    def test_configured_release_escapes_identity_preserves_unicode_and_versions(self):
        config = self.configure(**{exporter.TOKENS[0]: "José & <Operator>"})
        self.export(release=True)
        page = (self.output / "privacy.html").read_text(encoding="utf-8")
        self.assertIn("José &amp; &lt;Operator&gt;", page)
        self.assertNotIn("<Operator>", page)
        self.assertNotIn("<aside>", page)
        self.assertIn("mailto:privacy@example.org", page)
        versions = json.loads((self.root / "functions/legal_versions.json").read_text())
        self.assertEqual({key: config[key] for key in ("termsVersion", "guidelinesVersion")}, versions)
        for token in exporter.TOKENS:
            self.assertNotIn(token, page)


if __name__ == "__main__":
    unittest.main()
