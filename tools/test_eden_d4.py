"""Exercise the public shell path on local filesystem fixtures. No device access."""
import subprocess
import unittest
from pathlib import Path

import test_eden_isolation as original


class LocalDriver(unittest.TestCase):
    def setUp(self):
        self.f = original.Configuration()
        self.f.setUp()
        self.addCleanup(self.f.doCleanups)
        self.zip = (original.ASSETS / original.NAME).read_bytes()
        self.local = Path(self.f.temp.name) / "eden-turnip-340123.zip"
        self.local.write_bytes(self.zip)
        # A public package has no bundled driver.
        self.f.apk.write_bytes(original.archive({"assets/guide.txt": b"fixture"}))
        self.f.put(self.f.key, original.KEY)
        self.initial = original.tree(self.f.files)

    def invoke(self, mode, *args, model="SM-F731N"):
        return subprocess.run(["sh", self.f.script, self.f.apk, mode, *args],
                              check=True, capture_output=True, text=True,
                              env=dict(self.f.env, EDEN_MODEL=model)).stdout.strip()

    def assertUserFiles(self):
        now = original.tree(self.f.files)
        self.assertEqual(self.initial, {path: now[path] for path in self.initial})

    def test_missing_driver_requests_file_without_mutation_or_stopping_eden(self):
        for mode in ("driver-public", "apply-public"):
            self.assertEqual("DRIVER_IMPORT_REQUIRED", self.invoke(mode))
            self.assertEqual(self.initial, original.tree(self.f.files))
        self.assertFalse(self.f.trace.exists())

    def test_import_installs_selects_and_reads_back_731n(self):
        self.f.put(self.f.ini, b"[Renderer]\nresolution=2\n[GpuDriver]\nother=keep\n")
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("import", self.local))
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("driver-public"))
        self.assertIn("driver_path=" + str(self.f.driver), self.f.ini.read_text())
        self.assertIn("driver_path\\default=false", self.f.ini.read_text())
        self.assertIn("resolution=2", self.f.ini.read_text())
        self.assertIn("other=keep", self.f.ini.read_text())
        self.assertEqual(self.zip, self.f.driver.read_bytes())
        self.assertUserFiles()

    def test_731b_repeat_uses_existing_selection_even_if_source_gone(self):
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("import", self.local, model="SM-F731B"))
        before = original.tree(self.f.files)
        self.local.unlink()
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("apply-public", model="SM-F731B"))
        self.assertEqual(before, original.tree(self.f.files))

    def test_cached_valid_driver_selected_without_picker_or_rewrite(self):
        self.f.put(self.f.driver, self.zip)
        uploaded = self.f.driver.stat().st_mtime_ns
        self.assertEqual("DRIVER_UNSELECTED", self.invoke("driver-public"))
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("apply-public"))
        self.assertEqual(uploaded, self.f.driver.stat().st_mtime_ns)
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("driver-public"))
        self.assertUserFiles()

    def test_already_selected_custom_driver_and_configuration_are_kept(self):
        custom = self.f.driver.with_name("chosen.zip")
        self.f.put(custom, original.archive({"meta.json": b'{"libraryName":"existing.so"}', "existing.so": b"installed"}))
        self.f.put(self.f.ini, ("[GpuDriver]\ndriver_path=" + str(custom) + "\n").encode())
        before = original.tree(self.f.files)
        self.assertEqual("EXISTING_DRIVER_AND_KEYS", self.invoke("import", self.local))
        self.assertEqual(before, original.tree(self.f.files))

    def test_verified_existing_zip_with_localized_name_is_selected_in_place(self):
        renamed = self.f.driver.with_name("我的驱动 R6.zip")
        self.f.put(renamed, self.zip)
        before = renamed.stat().st_mtime_ns
        self.assertEqual("DRIVER_UNSELECTED", self.invoke("driver-public"))
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("apply-public"))
        self.assertIn("driver_path=" + str(renamed), self.f.ini.read_text())
        self.assertEqual("EXISTING_DRIVER_AND_KEYS", self.invoke("driver-public"))
        self.assertFalse(self.f.driver.exists())
        self.assertEqual(before, renamed.stat().st_mtime_ns)

    def test_missing_selected_file_and_ambiguous_default_are_preserved(self):
        for flag in ("true", "false"):
            self.f.put(self.f.ini, (f"[GpuDriver]\ndriver_path\\default={flag}\ndriver_path={self.f.driver}\n").encode())
            before = original.tree(self.f.files)
            self.assertEqual("DRIVER_REVIEW", self.invoke("import", self.local))
            self.assertEqual(before, original.tree(self.f.files))

    def test_invalid_or_missing_staged_source_keeps_existing_settings(self):
        self.f.put(self.f.ini, b"[Renderer]\nresolution=2\n")
        before = original.tree(self.f.files)
        self.local.write_bytes(b"unrelated local file")
        self.assertEqual("DRIVER_IMPORT_FAILED", self.invoke("import", self.local))
        self.local.unlink()
        self.assertEqual("DRIVER_IMPORT_FAILED", self.invoke("import", self.local))
        self.assertEqual(before, original.tree(self.f.files))

    def test_same_name_collision_preserves_every_existing_file(self):
        self.f.put(self.f.driver, b"existing user file")
        before = original.tree(self.f.files)
        self.assertEqual("DRIVER_REVIEW", self.invoke("import", self.local))
        self.assertEqual(before, original.tree(self.f.files))

    def test_zero_byte_or_missing_key_never_writes_driver(self):
        self.f.key.write_bytes(b"")
        self.assertEqual("KEYS_EMPTY", self.invoke("import", self.local))
        self.assertEqual(b"", self.f.key.read_bytes())
        self.f.key.unlink()
        self.assertEqual("KEYS_MISSING", self.invoke("import", self.local))
        self.assertFalse(self.f.driver.exists())
        self.assertFalse(self.f.ini.exists())
        self.assertFalse(self.f.trace.exists())

    def test_configuration_failure_and_retry_preserve_non_driver_fields(self):
        self.f.put(self.f.ini, b"[Renderer]\nmemory=2\n")
        # Simulate a failed atomic INI commit while the staged, checksum-pinned file is available.
        stub = Path(self.f.temp.name) / "bin/mv"
        stub.write_text('#!/bin/sh\nfor arg do\n  case "$arg" in */config.ini) exit 1 ;; esac\ndone\nexec /bin/mv "$@"\n')
        stub.chmod(0o700)
        try:
            try:
                result = self.invoke("import", self.local)
            except subprocess.CalledProcessError:
                result = "WRITE_FAILED"
            self.assertNotIn(result, ("DRIVER_AND_KEYS", "EXISTING_DRIVER_AND_KEYS"))
            self.assertEqual(b"[Renderer]\nmemory=2\n", self.f.ini.read_bytes())
            self.assertNotEqual("DRIVER_AND_KEYS", self.invoke("driver-public"))
        finally:
            stub.unlink()
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("import", self.local))
        self.assertEqual("DRIVER_AND_KEYS", self.invoke("driver-public"))
        self.assertIn("memory=2", self.f.ini.read_text())
        self.assertUserFiles()


if __name__ == "__main__":
    unittest.main(verbosity=2)
