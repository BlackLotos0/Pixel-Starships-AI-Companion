#!/usr/bin/env python3
"""Validate pinned offline Tesseract model sources and Android local-OCR integration."""
from pathlib import Path
import hashlib

ROOT = Path(__file__).resolve().parents[1]
service = (ROOT / "app/src/main/java/com/blacklotos0/pixelstarships/ocr/LocalOcrService.java").read_text(encoding="utf-8")
expected = {
    "eng": ("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/eng.traineddata",
            "7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2"),
    "rus": ("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/rus.traineddata",
            "e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225"),
}
for language, (url, digest) in expected.items():
    asset = ROOT / "app/src/main/assets/tessdata" / f"{language}.traineddata"
    if not asset.is_file() or asset.stat().st_size > 5 * 1024 * 1024:
        raise SystemExit(f"Missing or oversized bundled {language} model")
    if hashlib.sha256(asset.read_bytes()).hexdigest() != digest or digest not in service:
        raise SystemExit(f"Incorrect {language} checksum")
    print(f"OK bundled {language} model SHA-256: {digest}")
if "getAssets().open" not in service or "MAX_MODEL_BYTES" not in service or "ATOMIC_MOVE" not in service:
    raise SystemExit("Model extraction/hash/atomic safeguards missing")
if "HttpURLConnection" in service or "new URL(" in service:
    raise SystemExit("Runtime OCR depends on the network")
bundled_license = ROOT / "app/src/main/assets/tessdata/LICENSE.txt"
if not bundled_license.is_file() or "Apache License" not in bundled_license.read_text():
    raise SystemExit("Missing bundled licensed-model notice")
for license_path in (
    ROOT / "licenses/TESSDATA_FAST_LICENSE.txt",
    ROOT / "licenses/TESSERACT4ANDROID_LICENSE.txt",
):
    if not license_path.is_file() or "Apache License" not in license_path.read_text(encoding="utf-8"):
        raise SystemExit(f"Missing or invalid upstream license file: {license_path}")
    print(f"OK license {license_path.name}")

main = (ROOT / "app/src/main/java/com/blacklotos0/pixelstarships/MainActivity.java").read_text(encoding="utf-8")
controller = (ROOT / "app/src/main/java/com/blacklotos0/pixelstarships/ocr/ScreenshotOcrController.java").read_text(encoding="utf-8")
ocr_service = (ROOT / "app/src/main/java/com/blacklotos0/pixelstarships/ocr/LocalOcrService.java").read_text(encoding="utf-8")
if "MAX_IMAGE_BYTES" not in ocr_service or "MAX_PIXELS" not in ocr_service:
    raise SystemExit("LocalOcrService is missing compressed-file or decoded-pixel bounds")
if "endpointInput" in main or "image_base64" in main:
    raise SystemExit("Obsolete remote screenshot upload reference remains in MainActivity")
if "ScreenshotOcrController" not in main:
    raise SystemExit("MainActivity is not connected to ScreenshotOcrController")
if "LocalOcrService" not in controller or "ScreenshotTextParser" not in controller:
    raise SystemExit("ScreenshotOcrController is not connected to local OCR and catalogue parsing")
gradle = (ROOT / "app/build.gradle").read_text(encoding="utf-8")
settings = (ROOT / "settings.gradle").read_text(encoding="utf-8")
if "tesseract4android-openmp:4.9.0" not in gradle or "jitpack.io" not in settings:
    raise SystemExit("Pinned Tesseract dependency or JitPack repository is missing")
print("OK local OCR integration and bundled-model safeguards")
