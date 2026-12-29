# Pixel Starships AI Companion

Android companion prototype for reviewing AI rules, comparing crew candidates in a local approximate simulator, keeping battle outcomes on-device.

## What works in this prototype

- Checks AI commands written one per line as `condition_id -> action_id`; labels a small known subset, flags repeated conditions, and checks documented research gates.
- Loads an offline room-catalog snapshot, with filters and detail views; refreshes from the PixyShip rooms API when online and caches the latest response on-device.
- Provides a personal ship-layout editor: choose a known hull when available, place rooms from the catalog, drag rooms to rearrange them, and save named layouts in separate local profiles. Placement is checked against known hull masks, grid bounds, and other rooms.
- Saves win/loss and recommendation rating locally in Android app preferences.
- Compares all two-person combinations from up to 12 user-entered crew candidates (`Name=rating`) using 500 repeatable trials per combination.
- Adjusts the model's ranking using recorded outcomes and ratings for the same crew pair; the app shows how many personal battles influenced each estimate.

The simulator currently uses a generic, configurable rating model. It is not a reproduction of Pixel Starships combat mechanics, and its percentages must not be interpreted as real win probabilities. Rule diagnostics recognize only the bundled condition/action subset, flag repeated commands, and check its recorded research gates; they do not simulate the game's full AI semantics.

The bundled AI condition/action reference and room snapshot are offline aids, not an authoritative or guaranteed complete game database. Their sources and limitations are documented in [`docs/ai-catalog-sources.md`](docs/ai-catalog-sources.md) and [`docs/room-catalog-sources.md`](docs/room-catalog-sources.md).

The builder has its own interface and does not copy Pixel Prestige's code or graphics. Hull shapes and room dimensions are only enforced when the data source provides them; otherwise the editor clearly uses a free rectangular grid and a default room footprint. Layouts are planning notes stored in private app storage, not game imports or exports.

## Build the Android app

Open this repository in Android Studio with Android SDK 35 installed. The project uses Java 17 and Android Gradle Plugin 8.7.3. No Android SDK or Gradle installation is bundled in this repository yet.

The Android CI workflow builds a debug APK and publishes it as the `pixel-starships-companion-debug` artifact on successful runs.

## Run local checks

```sh
mkdir -p /tmp/pixelstarships-core-test
javac -d /tmp/pixelstarships-core-test \
  $(find core/src/main/java core/src/test/java -name '*.java')
java -cp /tmp/pixelstarships-core-test \
  com.blacklotos0.pixelstarships.core.CoreSelfTest

```
