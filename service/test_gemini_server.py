import base64
import json
import os
import threading
import unittest
from http.server import ThreadingHTTPServer
from unittest.mock import patch
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from gemini_server import Handler, extract_model_json, parse_image_payload


class GeminiServerTests(unittest.TestCase):
    def test_accepts_valid_image_payload(self):
        original = b"image bytes"
        mime_type, decoded = parse_image_payload({
            "mime_type": "image/png",
            "image_base64": base64.b64encode(original).decode("ascii"),
        })
        self.assertEqual(mime_type, "image/png")
        self.assertEqual(decoded, original)

    def test_rejects_unsupported_mime_and_invalid_base64(self):
        with self.assertRaisesRegex(ValueError, "Only JPEG"):
            parse_image_payload({"mime_type": "image/gif", "image_base64": "aW1hZ2U="})
        with self.assertRaisesRegex(ValueError, "invalid"):
            parse_image_payload({"mime_type": "image/jpeg", "image_base64": "???"})

    def test_extracts_json_model_output(self):
        result = extract_model_json({
            "candidates": [{
                "content": {"parts": [{"text": '{"summary":"ok","extracted_fields":{},"uncertainties":[]}'}]}
            }]
        })
        self.assertEqual(result["summary"], "ok")

    def test_rejects_non_json_model_output(self):
        with self.assertRaisesRegex(ValueError, "not valid JSON"):
            extract_model_json({
                "candidates": [{"content": {"parts": [{"text": "not json"}]}}]
            })

    def test_endpoint_requires_a_server_side_key(self):
        server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        payload = json.dumps({
            "mime_type": "image/png",
            "image_base64": base64.b64encode(b"image bytes").decode("ascii"),
        }).encode("utf-8")
        request = Request(
            f"http://127.0.0.1:{server.server_port}/analyze",
            data=payload,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with patch.dict(os.environ, {"GEMINI_API_KEY": ""}):
                with self.assertRaises(HTTPError) as error:
                    urlopen(request, timeout=3)
            self.assertEqual(error.exception.code, 503)
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=3)


if __name__ == "__main__":
    unittest.main()
