import base64
import unittest

from gemini_server import extract_model_json, parse_image_payload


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


if __name__ == "__main__":
    unittest.main()
