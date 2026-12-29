# Pixel Starships AI Companion

Android companion prototype for reviewing AI rules, comparing crew candidates in a local approximate simulator, keeping battle outcomes on-device, and optionally parsing screenshots with Gemini.

## What works in this prototype

- Builds AI scripts from the bundled local reference catalogue (610 condition entries and 96 action entries) and runs shared core diagnostics for unknown codes, stale saved labels, exact duplicate pairs, repeated conditions, catalogue research metadata, and saved battle history. C/A codes are local catalogue indexes, not game IDs; research availability and runtime compatibility are not inferred. CI validates all 706 codes, source metadata, row-order continuity, and collision-free user-facing labels.
- Loads an offline room-catalog snapshot, with filters and detail views; refreshes from the PixyShip rooms API when online and caches the latest response on-device.
- Provides a personal ship-layout editor: choose a known hull when available, place rooms from the catalog, drag rooms to rearrange them, and save named layouts in separate local profiles. Placement is checked against known hull masks, grid bounds, and other rooms.
- Saves win/loss and recommendation rating locally in Android app preferences.
- Compares all two-person combinations from up to 12 user-entered crew candidates (`Name=rating`) using 500 repeatable trials per combination.
- Adjusts the model's ranking using recorded outcomes and ratings for the same crew pair; the app shows how many personal battles influenced each estimate.
- Offers screenshot upload only after an explicit confirmation. Extracted JSON is editable; after review, users can explicitly apply recognized AI commands, rated crew, and battle result to the form, or save the JSON locally. The original image is not saved. The Android app requires an HTTPS service URL, and the Gemini API key stays on the server.

The simulator currently uses a generic, configurable rating model. It is not a reproduction of Pixel Starships combat mechanics, and its percentages must not be interpreted as real win probabilities. Rule diagnostics use the bundled local catalogue and distinguish exact duplicate pairs from repeated conditions with different actions. Research names are shown as catalogue metadata only; the app does not verify a player's research state, establish runtime compatibility, infer command priority, or simulate the game's full AI semantics.

The bundled AI condition/action reference and room snapshot are offline aids, not an authoritative or guaranteed complete game database. Their sources and limitations are documented in [`docs/ai-catalog-sources.md`](docs/ai-catalog-sources.md) and [`docs/room-catalog-sources.md`](docs/room-catalog-sources.md).

The builder has its own interface and does not copy Pixel Prestige's code or graphics. Hull shapes and room dimensions are only enforced when the data source provides them; otherwise the editor clearly uses a free rectangular grid and a default room footprint. Layouts are planning notes stored in private app storage, not game imports or exports.

## Build the Android app

Open this repository in Android Studio with Android SDK 35 installed. The project uses Java 17 and Android Gradle Plugin 8.7.3. No Android SDK or Gradle installation is bundled in this repository yet.

The Android CI workflow builds a debug APK and publishes it as the `pixel-starships-companion-debug` artifact on successful runs.

## Run the Gemini screenshot service locally

The service uses only the Python standard library. It listens on loopback and should not be exposed directly to the internet.

```sh
export GEMINI_API_KEY="your-server-side-key"
python3 service/gemini_server.py
```

For emulator testing, place an authenticated HTTPS reverse proxy in front of this service and configure its `/analyze` URL in the app. Do not put the Gemini key in the Android app. For production, add authentication, TLS termination, rate limits, and a deployment-specific access policy before exposing the service. Screenshot content is sent to Google Gemini only after the user confirms the upload.

## Run local checks

```sh
mkdir -p /tmp/pixelstarships-core-test
javac -d /tmp/pixelstarships-core-test \
  $(find core/src/main/java core/src/test/java -name '*.java')
java -cp /tmp/pixelstarships-core-test \
  com.blacklotos0.pixelstarships.core.CoreSelfTest

cd service
python3 -m unittest -v
```

## Official crew reference snapshot

The app package now includes an official Pixel Starships API snapshot with **557 character designs and 34 collection designs**, including English and Russian names/descriptions, base/final stats, ability parameters, collection metadata, and verified sprite-sheet file/crop metadata for character portraits. The current snapshot uses CharacterDesignVersion 1377 and CollectionDesignVersion 573. It is an unfiltered API catalogue; it does not claim that every design is currently recruitable.

Refresh the snapshot when online with `python3 scripts/sync_official_crew_catalog.py`, then validate it with `python3 scripts/validate_official_crew_catalog.py`. The generated asset is bundled so it can be read offline. The sync script uses only Python's standard library; no API key is required.

The Android crew screen reads the official catalog offline, supports search and rarity/collection filters, ranks by the selected final stat, and compares two selected designs using transparent raw-stat totals. Official head/body/leg sprite sheets are downloaded only when a character is opened and cached for later offline viewing. The former manual-rating Monte Carlo battle estimate and its synthetic crew-rating classes have been removed from the app/core.

The static AI analyzer also checks exact duplicate pairs, repeated conditions with multiple actions, stale saved labels, declared research prerequisites, and possible adjacency around catalogued Skip Next actions. It preserves row order and does not claim to simulate game execution or infer cycles without verified control-flow semantics.

The crew catalog checks official API version numbers when the app opens, at most once per 24 hours, and also has a manual update button. It downloads a new bilingual snapshot only when character, collection, sprite, or file versions change; the complete result is validated before atomically replacing the app-private cache. If the network is unavailable or validation fails, the last valid local catalog remains in use. This is an app-open check, not a scheduled background job while the app is closed.
