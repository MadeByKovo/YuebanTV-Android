"""Isolated filesystem and APK fixtures. Never invokes ADB, the Android SDK, or a device."""
import hashlib
import io
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/standard/assets"
sys.path.insert(0, str(ROOT / "distribution"))
from check_apk import inspect_eden
from check_resources import inspect

NAME = "Turnip_v26.3.0-R6-Oneui.zip"
ANDROID_DATA = "/Android/data/dev.eden.eden_emulator/files"
KEY = b"master_key_00 = " + b"0" * 32 + b"\n"


def archive(files):
    stream = io.BytesIO()
    with zipfile.ZipFile(stream, "w") as bundle:
        for name, value in files.items():
            bundle.writestr(name, value)
    return stream.getvalue()


def tree(root):
    return {p.relative_to(root): (p.read_bytes(), p.stat().st_mtime_ns)
            for p in root.rglob("*") if p.is_file()}


class Configuration(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        temp = Path(self.temp.name)
        self.files = temp / "sdcard" / ANDROID_DATA[1:]
        self.files.mkdir(parents=True)
        self.ini = self.files / "config/config.ini"
        self.driver = self.files / "gpu_drivers" / NAME
        self.key = self.files / "keys/prod.keys"
        self.trace = temp / "stops"
        self.apk = temp / "internal.apk"
        self.apk.write_bytes(archive({"assets/" + NAME: (ASSETS / NAME).read_bytes()}))
        self.script = temp / "configure.sh"
        original = (ASSETS / "eden-731b-driver.sh").read_text()
        self.script.write_text(original.replace("/sdcard/Android/data", str(temp / "sdcard/Android/data"))
                               .replace("/storage/emulated/0/Android/data", str(temp / "sdcard/Android/data")))
        bin_dir = temp / "bin"
        bin_dir.mkdir()
        commands = {"pm": 'echo "package:fixture"', "getprop": 'echo "$EDEN_MODEL"',
                    "am": 'echo "$*" >> "$EDEN_STOPS"'}
        if not shutil.which("sha256sum"):
            commands["sha256sum"] = 'exec shasum -a 256 "$@"'
        for name, body in commands.items():
            cmd = bin_dir / name
            cmd.write_text("#!/bin/sh\n" + body + "\n")
            cmd.chmod(0o700)
        self.env = dict(os.environ, PATH=str(bin_dir) + ":" + os.environ["PATH"], EDEN_STOPS=str(self.trace))
        for filename in ("nand/user/save/slot.bin", "user/favorites", "user/history"):
            self.put(self.files / filename, b"\x01\x02fixture")
        self.user_data = tree(self.files)

    @staticmethod
    def put(path, data):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)

    def run_setup(self, expected, model="SM-F731B"):
        result = subprocess.run(["/bin/sh", str(self.script), str(self.apk)],
                                env=dict(self.env, EDEN_MODEL=model), capture_output=True, text=True, check=True)
        self.assertEqual(expected, result.stdout.strip())
        current = tree(self.files)
        self.assertEqual(self.user_data, {p: current[p] for p in self.user_data})

    def test_missing_creates_nothing_and_never_stops_eden(self):
        before = sorted(self.files.rglob("*"))
        self.run_setup("KEYS_MISSING")
        self.assertEqual(before, sorted(self.files.rglob("*")))
        self.assertFalse(self.trace.exists())

    def test_unrecognized_key_preserves_entire_existing_configuration(self):
        self.put(self.key, b"unknown")
        self.put(self.ini, b"[GpuDriver]\ndriver_path=custom\n")
        before = tree(self.files)
        self.run_setup("KEYS_REVIEW")
        self.assertEqual(before, tree(self.files))
        self.assertFalse(self.trace.exists())

    def test_after_user_supplies_key_731b_then_repeated_configuration(self):
        self.run_setup("KEYS_MISSING")
        self.put(self.key, KEY)
        self.put(self.ini, b"[Renderer]\naspect=3\n[GpuDriver]\nother=keep\n")
        self.run_setup("DRIVER_AND_KEYS")
        self.assertEqual(self.driver.read_bytes(), (ASSETS / NAME).read_bytes())
        self.assertIn("aspect=3", self.ini.read_text())
        self.assertIn("other=keep", self.ini.read_text())
        first = tree(self.files)
        self.run_setup("DRIVER_AND_KEYS")
        self.assertEqual(first, tree(self.files))

    def test_731n_fresh_driver_uses_pinned_bytes(self):
        self.put(self.key, KEY)
        self.run_setup("DRIVER_AND_KEYS", "SM-F731N")
        self.assertEqual((ASSETS / NAME).read_bytes(), self.driver.read_bytes())
        self.assertIn("driver_path\\default=false", self.ini.read_text())

    def test_non_731_model_only_reloads_keys(self):
        self.put(self.key, KEY)
        before = tree(self.files)
        self.run_setup("KEYS_READY", "host generic")
        self.assertEqual(before, tree(self.files))
        self.assertEqual("force-stop dev.eden.eden_emulator", self.trace.read_text().strip())

    def test_active_custom_driver_is_reused(self):
        self.put(self.key, KEY)
        custom = self.driver.with_name("custom.zip")
        self.put(custom, archive({"meta.json": '{"libraryName": "driver.so"}', "driver.so": b"fixture"}))
        self.put(self.ini, ("[GpuDriver]\ndriver_path=" + str(custom) + "\n").encode())
        before = tree(self.files)
        self.run_setup("EXISTING_DRIVER_AND_KEYS")
        self.assertEqual(before, tree(self.files))

    def test_unverifiable_selection_stops_without_overwrite(self):
        self.put(self.key, KEY)
        self.put(self.ini, b"[GpuDriver]\ndriver_path=/another/location/custom.zip\n")
        before = tree(self.files)
        self.run_setup("DRIVER_REVIEW")
        self.assertFalse(self.trace.exists())
        self.assertEqual(before, tree(self.files))

    def test_name_collision_keeps_user_bytes_and_parameters(self):
        self.put(self.key, KEY)
        self.put(self.driver, b"user custom")
        before = tree(self.files)
        self.run_setup("DRIVER_REVIEW")
        self.assertEqual(before, tree(self.files))
        self.assertFalse(self.trace.exists())


class Packaging(unittest.TestCase):
    def examine(self, files):
        with zipfile.ZipFile(io.BytesIO(archive(files))) as apk:
            return inspect_eden(apk)

    def test_direct_and_nested_mixed_case_names_block(self):
        self.assertEqual(2, len(self.examine({"assets/Prod.Keys": b"", "asset.dat":
                                              archive({"docs/pRoD.kEyS": b"synthetic"})})))

    def test_known_content_renamed_inside_nested_apk_blocks(self):
        digest = hashlib.sha256(b"test bytes").hexdigest()
        with patch("check_resources.EXCLUDED_EDEN_SHA256", digest):
            self.assertEqual(1, len(self.examine({"renamed": archive({"renamed.bin": b"test bytes"})})))

    def test_key_filename_in_help_text_allowed(self):
        self.assertEqual([], self.examine({"guide.txt": b"Choose your own prod.keys"}))

    def test_source_allowlisting_does_not_override_deny(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "third_party/notices").mkdir(parents=True)
            rel = "app/src/standard/assets/PROD.KEYS"
            asset = root / rel
            asset.parent.mkdir(parents=True)
            asset.write_bytes(b"public test fixture")
            inv = {rel: {"class": "licensed", "sha256": hashlib.sha256(asset.read_bytes()).hexdigest()}}
            for public in (True, False):
                self.assertTrue(any("forbidden Eden" in line for line in inspect(root, inv, public)))


if __name__ == "__main__":
    unittest.main(verbosity=2)
