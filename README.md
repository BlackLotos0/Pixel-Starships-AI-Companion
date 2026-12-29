# Pixel Starships AI Companion

Android companion prototype for reviewing AI rules, comparing crew candidates in a local approximate simulator, keeping battle outcomes on-device, and optionally parsing screenshots locally with Tesseract OCR.

## What works in this prototype

- Builds AI scripts from the bundled local reference catalogue (610 condition entries and 96 action entries) and runs shared core diagnostics for unknown codes, stale saved labels, exact duplicate pairs, repeated conditions, catalogue research metadata, and saved battle history. Findings expose stable diagnostic codes, severity levels, and 1-based rule-line references. The analysis service can export a versioned JSON report with ordered rules, stable diagnostics, the exact profile, script key, selected crew IDs, and history scope; the existing message display remains available. C/A codes are local catalogue indexes, not game IDs; research availability and runtime compatibility are not inferred. CI validates all 706 codes, source metadata, row-order continuity, and collision-free user-facing labels.
- Loads an offline room-catalog snapshot, with filters and detail views; refreshes from the PixyShip rooms API when online and caches the latest response on-device.
- Provides a personal ship-layout editor: choose a known hull when available, place rooms from the catalog, drag rooms to rearrange them, and save named layouts in separate local profiles. Placement is checked against known hull masks, grid bounds, and other rooms.
- Saves win/loss and recommendation rating locally in Android app preferences. Battle-history statistics are scoped to the active ship profile, exact ordered AI script, and selected crew pair when one is selected. Older records without a stored profile or official crew IDs are reported separately instead of being assigned by guess.
- Compares all two-person combinations from up to 12 user-entered crew candidates (`Name=rating`) using 500 repeatable trials per combination.
- Adjusts the model's ranking using recorded outcomes and ratings for the same crew pair; the app shows how many personal battles influenced each estimate.
- Runs screenshot OCR on the Android device with Tesseract4Android 4.9.0. English/Russian tessdata_fast 4.1.0 models are downloaded once from their pinned upstream release, SHA-256 verified, and cached in private app storage for later offline use. Images are decoded locally and are never uploaded to an OCR provider. Extracted text is editable; exact bilingual catalogue-name matches can be converted into reviewable JSON suggestions. Nothing is applied until the user explicitly confirms it.

The structured analyzer report schema and diagnostic-code meanings are documented in [docs/ai-diagnostic-schema.md](docs/ai-diagnostic-schema.md).

The simulator currently uses a generic, configurable rating model. It is not a reproduction of Pixel Starships combat mechanics, and its percentages must not be interpreted as real win probabilities. Rule diagnostics use the bundled local catalogue and distinguish exact duplicate pairs from repeated conditions with different actions. Research names are shown as catalogue metadata only; the app does not verify a player's research state, establish runtime compatibility, infer command priority, or simulate the game's full AI semantics.

The bundled AI condition/action reference and room snapshot are offline aids, not an authoritative or guaranteed complete game database. Their sources and limitations are documented in [`docs/ai-catalog-sources.md`](docs/ai-catalog-sources.md) and [`docs/room-catalog-sources.md`](docs/room-catalog-sources.md).

The builder has its own interface and does not copy Pixel Prestige's code or graphics. Hull shapes and room dimensions are only enforced when the data source provides them; otherwise the editor clearly uses a free rectangular grid and a default room footprint. Layouts are planning notes stored in private app storage, not game imports or exports.

## Build the Android app

Open this repository in Android Studio with Android SDK 35 installed. The project uses Java 17 and Android Gradle Plugin 8.7.3. No Android SDK or Gradle installation is bundled in this repository yet.

The Android CI workflow builds a debug APK and publishes it as the `pixel-starships-companion-debug` artifact on successful runs.

## Offline screenshot OCR

Screenshot recognition runs on-device through Tesseract4Android 4.9.0. On first use, the app downloads the English and Russian tessdata_fast language models from the pinned upstream 4.1.0 release, verifies their exact SHA-256 hashes, and stores them in private app storage. Later OCR runs use the cached models and work offline. If the initial download cannot complete, OCR reports the error and can be retried later.

The screenshot itself is decoded and recognized locally and is never uploaded to an OCR provider. Only the language-model files are downloaded. The recognized text remains editable in the review panel. Catalogue matching accepts exact English or Russian command-name matches only; ambiguous matches and OCR typos are not guessed. Repeated rows are preserved for analyzer diagnostics. The generated JSON must be checked manually before applying it.

The Android dependency is cz.adaptech.tesseract4android:tesseract4android-openmp:4.9.0, resolved through JitPack. The Tesseract4Android wrapper and bundled tessdata_fast model files have separate license notices under licenses/.

Validate the bundled assets and integration:

python3 scripts/validate_local_ocr_assets.py

## Run local checks

```sh
mkdir -p /tmp/pixelstarships-core-test
javac -d /tmp/pixelstarships-core-test \
  $(find core/src/main/java core/src/test/java -name '*.java')
java -cp /tmp/pixelstarships-core-test \
  com.blacklotos0.pixelstarships.core.CoreSelfTest

python3 scripts/validate_local_ocr_assets.py
```

## Official crew reference snapshot

The app package now includes an official Pixel Starships API snapshot with **557 character designs and 34 collection designs**, including English and Russian names/descriptions, base/final stats, ability parameters, collection metadata, and verified sprite-sheet file/crop metadata for character portraits. The current snapshot uses CharacterDesignVersion 1377 and CollectionDesignVersion 573. It is an unfiltered API catalogue; it does not claim that every design is currently recruitable.

Refresh the snapshot when online with `python3 scripts/sync_official_crew_catalog.py`, then validate it with `python3 scripts/validate_official_crew_catalog.py`. The generated asset is bundled so it can be read offline. The sync script uses only Python's standard library; no API key is required.

The Android crew screen reads the official catalog offline, supports search and rarity/collection filters, ranks by the selected final stat, and compares two selected designs using transparent raw-stat totals. Official head/body/leg sprite sheets are downloaded only when a character is opened and cached for later offline viewing. The former manual-rating Monte Carlo battle estimate and its synthetic crew-rating classes have been removed from the app/core.

The static AI analyzer also checks exact duplicate pairs, repeated conditions with multiple actions, stale saved labels, declared research prerequisites, and possible adjacency around catalogued Skip Next actions. It preserves row order and does not claim to simulate game execution or infer cycles without verified control-flow semantics.

The crew catalog checks official API version numbers when the app opens, at most once per 24 hours, and also has a manual update button. It downloads a new bilingual snapshot only when character, collection, sprite, or file versions change; the complete result is validated before atomically replacing the app-private cache. If the network is unavailable or validation fails, the last valid local catalog remains in use. This is an app-open check, not a scheduled background job while the app is closed.
