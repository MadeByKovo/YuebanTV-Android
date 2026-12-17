"""Exercise read-only Eden status modes with the B filesystem fixture."""
import subprocess
import unittest
import test_eden_isolation as baseline


class StatusModes(unittest.TestCase):
    def setUp(self):
        self.fixture = baseline.Configuration()
        self.fixture.setUp()
        self.addCleanup(self.fixture.doCleanups)

    def probe(self, mode, model="SM-F731N"):
        f = self.fixture
        before = baseline.tree(f.files)
        stopped = f.trace.read_bytes() if f.trace.exists() else None
        result = subprocess.run(["sh", str(f.script), str(f.apk), mode],
                                env=dict(f.env, EDEN_MODEL=model), check=True, capture_output=True, text=True)
        self.assertEqual(before, baseline.tree(f.files))
        self.assertEqual(stopped, f.trace.read_bytes() if f.trace.exists() else None)
        return result.stdout.strip()

    def test_empty_key_preserved_and_distinct_from_missing(self):
        f = self.fixture
        self.assertEqual("KEYS_MISSING", self.probe("keys"))
        f.put(f.key, b"")
        self.assertEqual("KEYS_EMPTY", self.probe("keys"))
        self.assertEqual("KEYS_EMPTY", self.probe("apply"))
        self.assertFalse(f.driver.exists())

    def test_inspect_does_not_install_select_or_stop_eden(self):
        f = self.fixture
        f.put(f.key, baseline.KEY)
        self.assertEqual("KEYS_READY", self.probe("keys"))
        self.assertEqual("DRIVER_UNSELECTED", self.probe("driver"))
        f.run_setup("DRIVER_AND_KEYS", "SM-F731N")
        self.assertEqual("DRIVER_AND_KEYS", self.probe("driver"))
        f.key.unlink()
        self.assertEqual("KEYS_MISSING", self.probe("keys"))
        self.assertEqual("DRIVER_AND_KEYS", self.probe("driver"))

    def test_generic_device_and_conflicting_driver(self):
        f = self.fixture
        self.assertEqual("DRIVER_NOT_REQUIRED", self.probe("driver", "generic"))
        f.put(f.driver, b"not the pinned file")
        self.assertEqual("DRIVER_REVIEW", self.probe("driver"))

    def test_custom_driver_and_unselected_valid_zip(self):
        f = self.fixture
        f.put(f.driver, (baseline.ASSETS / baseline.NAME).read_bytes())
        self.assertEqual("DRIVER_UNSELECTED", self.probe("driver"))
        custom = f.driver.with_name("custom.zip")
        f.put(custom, baseline.archive({"meta.json": '{"libraryName":"lib.so"}', "lib.so": b"fixture"}))
        f.put(f.ini, ("[GpuDriver]\ndriver_path=" + str(custom) + "\n").encode())
        self.assertEqual("EXISTING_DRIVER_AND_KEYS", self.probe("driver"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
