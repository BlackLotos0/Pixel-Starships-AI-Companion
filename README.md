# Pixel Starships AI Companion

Android companion for reviewing AI rules, comparing crew candidates with a local approximate simulator, browsing room data, planning ship layouts and recording battle outcomes.

## Architecture

- `core/AiRuleCatalog` is a platform-independent catalog keyed by the `C...` condition and `A...` action codes. It receives entries from the app; it does not parse Android assets or contain hard-coded command IDs.
- `app/AiEditorController` reads `ai-command-reference.json` from Android assets, creates the core catalog and owns the AI script editor.
- `core/StrategyAnalyzer` performs rule diagnostics: repeated condition/action pairs, different actions attached to the same condition, and win/loss statistics for the exact saved scenario. `MainActivity.diagnose()` only gathers inputs, invokes the analyzer and displays its result.
- `app/RoomCatalogController` owns room catalog browsing, filtering, detail rendering, PixyShip refresh and its local cache.
- `app/ShipBuilderController` owns the ship-layout editor, hull placement checks and profile-scoped saved layouts.
- `app/PixyShipCatalogRepository` owns PixyShip ship-catalog HTTP loading, JSON decoding and its private-file cache.
- `app/SimulatorController` owns the crew-comparison form and delegates calculations to the core simulator.
- `app/BattleHistoryController` owns battle recording and crew-feedback aggregation.
- `app/AppPreferencesStore` is the single SharedPreferences access layer. Existing preference file names, keys and serialized JSON values are retained.

The JSON asset is parsed in the Android app module; `core` has no Android dependency. The `required_research_ru` value is retained verbatim in catalog entries. No ordering between research labels is assumed by the application.

## Features and limitations

- The bundled AI reference contains 610 conditions and 96 actions. Codes are local catalog identifiers, not in-game numeric IDs.
- The analyzer reports repeated command pairs and conflicting actions for repeated conditions, and counts wins/losses for the exact scenario stored in battle history. It does not claim to reproduce all Pixel Starships AI semantics.
- The room catalog uses an offline snapshot and can refresh from the PixyShip rooms API when online.
- The ship builder uses available hull masks and room dimensions when the source provides them; otherwise it uses a free rectangular grid. Layouts are local planning notes, not game imports or exports.
- The crew simulator is a generic, repeatable rating model. Its percentages are comparison scores, not real battle win probabilities or a reproduction of game combat. Recorded outcomes and ratings adjust later comparisons for the same crew pair.
- Battle history, scripts and named ship layouts remain on-device.

Catalog source notes and limitations are documented in [`docs/ai-catalog-sources.md`](docs/ai-catalog-sources.md) and [`docs/room-catalog-sources.md`](docs/room-catalog-sources.md).

## Build and test

Run the same tasks used by Android CI:

```sh
gradle :core:selfTest :app:assembleDebug
```

The Android CI workflow runs these tasks and publishes the debug APK as the `pixel-starships-companion-debug` artifact on success. The project uses Java 17, Android SDK 35 and Android Gradle Plugin 8.7.3.


## Persistent release signing

Release APK signing is configured through GitHub Actions secrets; the keystore must never be committed to the repository. Configure all four repository secrets under **Settings → Secrets and variables → Actions**:

- `ANDROID_KEYSTORE_BASE64` — base64-encoded existing `.jks`/`.keystore` file.
- `ANDROID_KEYSTORE_PASSWORD` — keystore password.
- `ANDROID_KEY_ALIAS` — key alias.
- `ANDROID_KEY_PASSWORD` — key password.

When all four secrets are present, Android CI creates a signed release APK in addition to the debug APK. Keep a separate offline copy of the keystore: losing it prevents future updates signed with the same certificate. The existing debug APK and a release-signed APK have different signing identities; installing the first release build over a debug-signed installation may require uninstalling the old app after exporting its data.

## Official crew catalogue and local OCR

The app bundles an official Pixel Starships crew snapshot containing 557 character designs and 34 collections, including English/Russian names and descriptions, base/final stats, ability data and sprite metadata. The catalogue is available offline. It does not claim that every design is currently recruitable. Update the snapshot with `python3 scripts/sync_official_crew_catalog.py` and validate it with `python3 scripts/validate_official_crew_catalog.py`.

Screenshot recognition runs on-device through Tesseract4Android 4.9.0. English and Russian `tessdata_fast` 4.1.0 models are bundled in the APK under their Apache 2.0 license, checked against pinned SHA-256 hashes and extracted to private app storage. No first-launch internet connection is required. The image is not uploaded to an OCR provider. Raw OCR text remains separate from reviewable JSON suggestions; OCR matching is conservative and nothing is applied automatically. Validate the OCR integration with `python3 scripts/validate_local_ocr_assets.py`.

## Structured AI diagnostics

The analyzer reports stable diagnostic codes and line numbers for unknown commands, stale labels, duplicate condition/action pairs, repeated conditions with different actions, research metadata and unverified command semantics. It exports a versioned JSON report with catalogue provenance and history scope. Catalogue presence or a research label does not prove runtime compatibility or actual game behavior. The bundled catalogue contains 610 conditions and 96 actions; its local C/A codes are catalogue indexes, not in-game IDs.

## Crew learning compatibility

The official crew catalogue is an additional reference and comparison source. It does not replace the existing crew-learning and battle-history subsystem. Recorded outcomes, feedback, scoped predictions and calibration remain available; older history records are retained as legacy data rather than rewritten to fit the newer report format.
