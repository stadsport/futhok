import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import models as m


class ManifestTest(unittest.TestCase):
    def test_shipped_manifest_is_up_to_date(self):
        self.assertEqual((m.ASSETS / "manifest.json").read_text(), m.built(), "run tools/models/models.py build")

    def test_rejects_unused_files(self):
        catalog = json.loads(m.CATALOG.read_text())
        catalog["models"]["gemma-4-e2b"]["files"] = ["parakeet-v3-tokenizer"]
        with self.assertRaises(ValueError):
            m.build(catalog, json.loads(m.PINS.read_text()))


class KeyTest(unittest.TestCase):
    """With a throwaway key without a passphrase; the owner's key is never used here."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.key, self.assets = self.folder / "key/private.pem", self.folder / "assets"
        self.assets.mkdir()
        (self.assets / "manifest.json").write_text(m.built())

    def run_quietly(self, function, *args, **kwargs):
        with contextlib.redirect_stdout(io.StringIO()):
            return function(*args, **kwargs)

    def test_sign_and_verify(self):
        self.run_quietly(m.keygen, self.key, self.assets, encrypt=False)
        self.assertEqual(self.key.stat().st_mode & 0o777, 0o600)
        self.run_quietly(m.sign, self.key, self.assets)
        self.assertTrue(m.verify(self.assets))
        with (self.assets / "manifest.json").open("a") as f:
            f.write(" ")
        self.assertFalse(m.verify(self.assets))

    def test_never_replaces_a_key(self):
        self.run_quietly(m.keygen, self.key, self.assets, encrypt=False)
        before = self.key.read_bytes()
        with self.assertRaises(SystemExit):
            self.run_quietly(m.keygen, self.key, self.assets, encrypt=False)
        self.key.unlink()  # a lost private key must not silently get a new public half either
        with self.assertRaises(SystemExit):
            self.run_quietly(m.keygen, self.key, self.assets, encrypt=False)
        self.assertNotEqual(before, b"")

    def test_key_stays_out_of_the_repository(self):
        with self.assertRaises(SystemExit):
            m.keygen(m.ROOT / "tools/models/private.pem", self.assets, encrypt=False)

    def test_another_key_cannot_sign(self):
        self.run_quietly(m.keygen, self.key, self.assets, encrypt=False)
        other = self.folder / "other/private.pem"
        self.run_quietly(m.keygen, other, self.folder / "other-assets", encrypt=False)
        with self.assertRaises(SystemExit):
            self.run_quietly(m.sign, other, self.assets)
        self.assertFalse((self.assets / "manifest.json.sig").exists())


if __name__ == "__main__":
    unittest.main()
