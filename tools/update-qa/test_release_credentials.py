"""Check the publisher's authenticated Latest retry without making network requests."""
from io import BytesIO
from pathlib import Path
import os
import sys
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "stable-update"))
import publish


class ReleaseCredentialTest(unittest.TestCase):
    def test_only_latest_can_retry_with_a_read_token(self):
        url = publish.API + "/-/releases/latest"
        denied = HTTPError(url, 401, "Unauthorized", {}, None)
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp) / "bytes"
            credential = Path(tmp) / "fixture"
            credential.write_text("unit-test-value")
            with patch.dict(os.environ, {"YUEBAN_RELEASE_READ_TOKEN_FILE": str(credential)}), \
                    patch.object(publish, "retrieve", side_effect=denied), \
                    patch("urllib.request.build_opener") as make:
                with self.assertRaises(HTTPError):
                    publish.release_info("https://example.invalid/latest", output, 500)
                make.assert_not_called()
                response = BytesIO(b'{"draft":false}')
                response.status = 200
                make.return_value.open.return_value = response
                publish.release_info(url, output, 500)
                request = make.return_value.open.call_args.args[0]
                self.assertEqual(request.full_url, url)
                self.assertEqual(request.unredirected_hdrs["Authorization"], "Bearer unit-test-value")
                self.assertIsNone(make.call_args.args[0].redirect_request(request, None, 302, "", {}, "https://example.invalid"))
                self.assertEqual(output.read_bytes(), b'{"draft":false}')


if __name__ == "__main__":
    unittest.main()
