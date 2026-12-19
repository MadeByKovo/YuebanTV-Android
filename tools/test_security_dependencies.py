"""Offline checks for the CNB findings. Run on the development or export tree."""
import json
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "app/src/main/java/local/yueban/independent"


class SecurityInputs(unittest.TestCase):
    def test_pinned_versions_match(self):
        version = "1.87"
        module = "org.bouncycastle:bcprov-jdk15to18:" + version
        for path in ("app/dependencies.gradle", "stream/build.gradle"):
            text = (ROOT / path).read_text()
            self.assertEqual([module], re.findall(r"org\.bouncycastle:bcprov-[\w.:-]+", text))
        rows = []
        for path in ("distribution/runtime-artifacts.tsv", "third_party/upstream-artifacts.tsv"):
            matching = [row for row in (ROOT / path).read_text().splitlines()
                        if row.startswith("org.bouncycastle:bcprov-")]
            self.assertEqual(1, len(matching))
            self.assertEqual(module, matching[0].split("\t")[0])
            rows.append(matching[0])
        self.assertEqual(rows[0], rows[1])
        pins = json.loads((ROOT / "distribution/stream-binaries.json").read_text())
        self.assertEqual({"libs/" + name + "-jdk15to18-" + version + ".jar"
                          for name in ("bcpkix", "bcutil")},
                         {p for p in pins if p.startswith("libs/bc")})

    def test_bio_callback_prototype(self):
        header = ROOT / "third_party/moonlight/jni/moonlight-core/openssl/include/openssl/bio.h"
        text = header.read_text()
        self.assertIn("int (*read_line) (BIO *, char *, int)", text)
        self.assertNotRegex(text, r"\bgets\s*\(")
        self.assertNotRegex(text, r"\(\*gets\)")

    def test_background_calls_have_no_sql(self):
        for cls in ("RuntimeStatusActivity", "RuntimeStatusClient", "AdvancedCenterActivity", "LocalVideoActivity"):
            text = (JAVA / (cls + ".java")).read_text()
            self.assertNotRegex(text, r"java\.sql\.|android\.database\.sqlite\.|\b(?:execSQL|rawQuery)\s*\(")
            self.assertNotRegex(text, r"\b(?:worker|WORKER)\.execute\(\s*\(")
            self.assertNotRegex(text, r"guide\.update\([^;]*\+")


if __name__ == "__main__":
    unittest.main()
