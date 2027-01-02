# Local OCR models
The APK contains English and Russian models from the upstream Apache-2.0 licensed Tesseract tessdata_fast 4.1.0 release, verified against the hashes previously pinned in the app:
- [eng.traineddata](https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/eng.traineddata): 7d4322bd2a7749724879683fc3912cb542f19906c83bcc1a52132556427170b2
- [rus.traineddata](https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/rus.traineddata): e16e5e036cce1d9ec2b00063cf8b54472625b9e14d893a169e2b0dedeb4df225

The original license is shipped alongside models. No OCR image, raw text, or training data is sent to a remote OCR service. Local cache reuse is conditional on size and SHA-256; extraction writes a temporary file and atomically replaces the cache only once verified. APK size increases by approximately 7.7 MiB before compression. Offline OCR integration still needs a fresh-install airplane-mode device test.
