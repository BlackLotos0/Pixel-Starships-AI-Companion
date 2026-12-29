# Battle training data

This directory contains opt-in-to-GitHub training examples exported by Pixel Starships AI Companion. The Android app keeps records in a private on-device outbox first and uploads them only after the user saves a GitHub token.

## Record format

Each file under `battles/` is one JSON object with `schema_version`, `source`, `record_id`, `rules`, `crew`, `won`, `rating`, `timestamp`, `record_version`, and (when available) `model_context`. `model_context` contains the actual four user-entered comparison ratings and the model's estimated win probability.

The app excludes the profile label, free-text battle note, and free-text loss reason from public uploads. Do not add personal information to training records.

## Selection

A record is queued when either:

- the stored model win probability differs from the observed outcome by at least 0.30 (unexpected win or loss); or
- the user's recommendation rating is 1 or 5.

Records without a stored model prediction are not assigned a fabricated prediction; only explicit ratings 1 and 5 can qualify. `record_id` is a SHA-256 content hash used for duplicate prevention. The app checks the destination path before creating a GitHub file.

## Access and privacy

The repository is public, so every uploaded record is public. The app requires a fine-grained GitHub token with `Contents: Read and write` access restricted to this repository. The token is encrypted with an Android Keystore AES-GCM key and is never included in this repository or the app's ordinary preferences backup. Revoke the token in GitHub if the device is lost.
