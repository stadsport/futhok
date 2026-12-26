import contextlib
import io
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

import release as r

BADGING = "package: name='dev.flowtype.app' versionCode='2' versionName='0.1.0' platformBuildVersionName='16'\n"


class ReleaseTest(unittest.TestCase):
    """The owner's key is never used here."""

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)

    def test_reads_the_apk(self):
        app = r.facts(BADGING)
        self.assertEqual(app, {"id": "dev.flowtype.app", "code": 2, "name": "0.1.0", "debug": False})
        self.assertEqual(r.file_name(app), "futhok-0.1.0-2.apk")
        self.assertTrue(r.facts(BADGING + "application-debuggable\n")["debug"])

    def test_refuses_what_testers_must_not_get(self):
        app = r.facts(BADGING)
        self.assertIsNone(r.refusal(app, []))
        self.assertIsNone(r.refusal(app, [1]))
        self.assertIn("isn't above 2", r.refusal(app, [1, 2]))
        self.assertIn("debug", r.refusal({**app, "debug": True}, []))
        self.assertIn("foss", r.refusal({**app, "id": "dev.flowtype.app.foss"}, []))

    def test_knows_what_went_out(self):
        for name in ("futhok-0.1.0-2.apk", "futhok-0.2.0-11.apk", "other.apk", "signing.tmp"):
            (self.folder / name).touch()
        self.assertEqual(sorted(r.released(self.folder)), [2, 11])

    def test_key_is_private_and_never_replaced(self):
        key, certificate = self.folder / "key/release.p12", self.folder / "certificate"
        with contextlib.redirect_stdout(io.StringIO()):
            r.keygen(key, certificate, password="throwaway")
        self.assertEqual(key.stat().st_mode & 0o777, 0o600)
        with self.assertRaises(SystemExit):
            r.keygen(key, certificate, password="throwaway")
        key.unlink()
        certificate.write_text("0" * 64)  # a lost key must not silently get a new one either
        with self.assertRaises(SystemExit):
            r.keygen(key, certificate, password="throwaway")

    def test_key_stays_out_of_the_repository(self):
        with self.assertRaises(SystemExit):
            r.keygen(r.ROOT / "tools/release/key.p12", self.folder / "certificate", password="throwaway")

    def test_bundles_are_counted_apart_from_apks(self):
        # The same version goes out both ways, so an APK must not block its bundle.
        for name in ("futhok-0.2.1-5.apk", "futhok-0.2.0-4.aab"):
            (self.folder / name).touch()
        app = {**r.facts(BADGING), "code": 5, "name": "0.2.1"}
        self.assertEqual(r.file_name(app, "aab"), "futhok-0.2.1-5.aab")
        self.assertIsNone(r.refusal(app, r.released(self.folder, "aab")))
        self.assertIn("isn't above 5", r.refusal(app, r.released(self.folder)))

    def test_signs_a_bundle_with_the_upload_key_only(self):
        bundle, out = self.folder / "app.aab", self.folder / "out"
        with zipfile.ZipFile(bundle, "w") as z:
            z.writestr("base/manifest/AndroidManifest.xml", "x")
        keys = [self.folder / n / "upload.p12" for n in ("first", "second")]
        certificate = self.folder / "certificate"
        app = {"id": r.APP_ID, "code": 5, "name": "0.2.1", "debug": False}
        with contextlib.redirect_stdout(io.StringIO()):
            for key in keys:
                r.keygen(key, self.folder / "none", password="throwaway")
            with mock.patch.object(r, "bundle_facts", return_value=app):
                done = r.sign_bundle(keys[0], bundle, out, certificate, "throwaway")
                self.assertEqual(done.name, "futhok-0.2.1-5.aab")
                self.assertEqual(r.bundle_signer(done), certificate.read_text().strip())
                done.unlink()
                with self.assertRaises(SystemExit):
                    r.sign_bundle(keys[1], bundle, out, certificate, "throwaway")
        self.assertEqual(list(out.iterdir()), [])
        with self.assertRaises(SystemExit):
            r.bundle_signer(bundle)  # not signed


if __name__ == "__main__":
    unittest.main()
