"""Verify D.4 inclusion rules with local, in-memory package fixtures."""
import io
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'distribution'))
from check_apk import inspect_eden, inspect_staged_public
from check_resources import TURNIP_ARCHIVE, TURNIP_SOURCE, read_inventory


def packed(name, body):
    data = io.BytesIO()
    with zipfile.ZipFile(data, 'w') as archive:
        archive.writestr(name, body)
    return data.getvalue()


def check(name, data, *, exclude_driver=True):
    with zipfile.ZipFile(io.BytesIO(packed(name, data))) as archive:
        return inspect_eden(archive, exclude_driver=exclude_driver)


class Distribution(unittest.TestCase):
    def test_case_insensitive_driver_name_is_blocked(self):
        self.assertTrue(check('assets/' + TURNIP_ARCHIVE.upper(), b'fixture'))

    def test_renamed_frozen_zip_is_blocked_inside_companion(self):
        original = (ROOT / TURNIP_SOURCE).read_bytes()
        hits = check('assets/companion.apk', packed('assets/local.dat', original))
        self.assertIn('forbidden Turnip resource assets/companion.apk!/assets/local.dat', hits)

    def test_repacked_renamed_native_library_is_blocked_by_digest(self):
        with zipfile.ZipFile(ROOT / TURNIP_SOURCE) as archive:
            library = archive.read('libvulkan_freedreno.so')
        self.assertEqual(['forbidden Turnip resource payload!/lib.bin'],
                         check('payload', packed('lib.bin', library)))

    def test_guide_can_name_user_supplied_driver(self):
        self.assertEqual([], check('guide.txt', TURNIP_ARCHIVE.encode()))

    def test_d4_keeps_keys_blocked(self):
        self.assertTrue(check('other', packed('keys/PROD.KEYS', b'fixture')))

    def test_historical_fixture_access_unchanged(self):
        self.assertEqual([], check(TURNIP_ARCHIVE, (ROOT / TURNIP_SOURCE).read_bytes(), exclude_driver=False))

    def test_curated_public_overlay_cannot_reintroduce_driver_via_an_attachment(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            overlay = root / 'standard/assets'
            overlay.mkdir(parents=True)
            (overlay / 'attachment').write_bytes(packed(TURNIP_ARCHIVE, b'fixture'))
            self.assertEqual(['forbidden Turnip resource standard/assets/attachment!/' + TURNIP_ARCHIVE],
                             inspect_staged_public(root))

    def test_internal_source_excluded_from_public_inventory(self):
        self.assertEqual('excluded', read_inventory(ROOT / 'distribution/resources.tsv')[TURNIP_SOURCE]['class'])
        self.assertNotIn('assets/' + TURNIP_ARCHIVE, read_inventory(ROOT / 'distribution/apk-entries.tsv'))


if __name__ == '__main__':
    unittest.main(verbosity=2)
