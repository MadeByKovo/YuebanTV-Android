"""Check the distributor input boundary without running an installer."""
import io
import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "distribution"))
from check_acquisition import installer_issues
from check_apk import inspect_staged_public


def archive(files):
    buffer = io.BytesIO()
    with ZipFile(buffer, "w") as package:
        for name, body in files.items():
            package.writestr(name, body)
    return buffer.getvalue()


class PublicInstallerBoundary(unittest.TestCase):
    def test_both_original_managers_excluded_even_when_renamed(self):
        assets = root / "app/src/standard/assets/offline-components"
        for name in ("shizuku.apk", "shizuku-731b.apk"):
            with self.subTest(name=name):
                self.assertTrue(installer_issues("resource.bin", (assets / name).read_bytes()))

    def test_renamed_application_inside_archive_blocks_staging(self):
        sample = archive({"AndroidManifest.xml": b"fixture", "classes.dex": b"fixture"})
        with tempfile.TemporaryDirectory() as directory:
            tree = Path(directory)
            (tree / "bundle.zip").write_bytes(archive({"component.dat": sample}))
            self.assertEqual(["bundle.zip!/component.dat: embedded Android application"],
                             inspect_staged_public(tree))

    def test_licenses_and_jars_without_android_manifest_allowed(self):
        self.assertFalse(installer_issues("Shizuku-LICENSE.txt", b"Shizuku"))
        self.assertFalse(installer_issues("helper.jar", archive({"classes.dex": b"fixture"})))

    def test_frozen_hdmi_classpath_only_at_its_inventoried_location(self):
        data = (root / "app/src/main/assets/hdmi-display-wrapper.jar").read_bytes()
        self.assertFalse(installer_issues("assets/hdmi-display-wrapper.jar", data))
        self.assertTrue(installer_issues("assets/other.dat", data))
        changed = archive({"AndroidManifest.xml": b"fixture", "classes.dex": b"fixture"})
        self.assertTrue(installer_issues("assets/hdmi-display-wrapper.jar", changed))


if __name__ == "__main__":
    unittest.main(verbosity=2)
