#!/usr/bin/env python3
import base64
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import URLError
from urllib.request import Request, urlopen

MAX_IMAGE_BYTES = 8 * 1024 * 1024
MAX_REQUEST_BYTES = 12 * 1024 * 1024
ALLOWED_MIME_TYPES = {"image/jpeg", "image/png", "image/webp"}
GEMINI_MODEL = os.environ.get("GEMINI_MODEL", "gemini-2.5-flash")


def parse_image_payload(payload):
    if not isinstance(payload, dict):
        raise ValueError("JSON request body must be an object.")
    mime_type = payload.get("mime_type")
    image_base64 = payload.get("image_base64")
    if mime_type not in ALLOWED_MIME_TYPES:
        raise ValueError("Only JPEG, PNG, and WebP images are supported.")
    if not isinstance(image_base64, str):
        raise ValueError("image_base64 is required.")
    try:
        image_bytes = base64.b64decode(image_base64, validate=True)
    except (ValueError, base64.binascii.Error) as error:
        raise ValueError("image_base64 is invalid.") from error
    if not image_bytes or len(image_bytes) > MAX_IMAGE_BYTES:
        raise ValueError("Image must be between 1 byte and 8 MiB.")
    return mime_type, image_bytes


def extract_model_json(response_data):
    try:
        text = response_data["candidates"][0]["content"]["parts"][0]["text"].strip()
    except (KeyError, IndexError, TypeError) as error:
        raise ValueError("Gemini returned no analysis text.") from error
    if text.startswith("```"):
        text = text.removeprefix("```json").removeprefix("```").removesuffix("```").strip()
    try:
        result = json.loads(text)
    except json.JSONDecodeError as error:
        raise ValueError("Gemini response was not valid JSON.") from error
    if not isinstance(result, dict):
        raise ValueError("Gemini response must be a JSON object.")
    return result


def analyze_with_gemini(mime_type, image_bytes, api_key):
    request_body = {
        "contents": [{
            "parts": [
                {
                    "text": (
                        "Analyze this Pixel Starships game screenshot. Extract only information "
                            "visible in the image. Do not invent missing values. Return a JSON object "
                            "with keys 'summary', 'extracted_fields' (object), and 'uncertainties' "
                            "(array of strings). In extracted_fields, use 'ai_commands' as an array "
                            "of objects with condition_name and action_name as exact visible catalog "
                            "labels; use an empty array if labels are not visible or readable. Use 'crew_candidates' "
                            "as an array of objects with visible name and integer rating from 0 to 100; "
                            "set rating to null when no numeric rating is visibly shown. Use "
                            "'battle_result' as 'win', 'loss', or 'unknown'. Never infer game ratings "
                            "or IDs from character art or names."
                    )
                },
                {
                    "inline_data": {
                        "mime_type": mime_type,
                        "data": base64.b64encode(image_bytes).decode("ascii"),
                    }
                },
            ]
        }],
        "generationConfig": {"responseMimeType": "application/json"},
    }
    request = Request(
        f"https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent",
        data=json.dumps(request_body).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "x-goog-api-key": api_key,
        },
        method="POST",
    )
    try:
        with urlopen(request, timeout=40) as response:
            data = json.loads(response.read())
    except (URLError, TimeoutError, json.JSONDecodeError) as error:
        raise RuntimeError("Gemini request failed.") from error
    return extract_model_json(data)


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if self.path != "/analyze":
            self.send_error(404)
            return
        if self.headers.get_content_type() != "application/json":
            self.send_error(415, "Content-Type must be application/json.")
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            self.send_error(400, "Invalid Content-Length.")
            return
        if length <= 0 or length > MAX_REQUEST_BYTES:
            self.send_error(413, "Request must be between 1 byte and 12 MiB.")
            return
        try:
            payload = json.loads(self.rfile.read(length))
            mime_type, image_bytes = parse_image_payload(payload)
        except (json.JSONDecodeError, UnicodeDecodeError, ValueError) as error:
            self.send_error(400, str(error))
            return

        api_key = os.environ.get("GEMINI_API_KEY")
        if not api_key:
            self.send_json(503, {"error": "Server Gemini API key is not configured."})
            return
        try:
            result = analyze_with_gemini(mime_type, image_bytes, api_key)
        except (RuntimeError, ValueError) as error:
            self.send_json(502, {"error": str(error)})
            return
        self.send_json(200, result)

    def send_json(self, status, payload):
        encoded = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(encoded)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(encoded)

    def log_message(self, format_string, *args):
        # Do not log request data, which may contain screenshot-derived information.
        return


def main():
    if not os.environ.get("GEMINI_API_KEY"):
        raise SystemExit("Set GEMINI_API_KEY in the server environment.")
    port = int(os.environ.get("PORT", "8080"))
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    print(f"Gemini screenshot service listening on 127.0.0.1:{port}")
    server.serve_forever()


if __name__ == "__main__":
    main()
