# Pixel Starships AI Companion

Android companion prototype for reviewing AI rules, comparing crew candidates in a local approximate simulator, keeping battle outcomes on-device, and optionally parsing screenshots with Gemini.

## What works in this prototype

- Checks rules written one per line as `WHEN condition -> action`; flags malformed, repeated, and conflicting triggers.
- Saves win/loss and recommendation rating locally in Android app preferences.
- Compares all two-person combinations from up to 12 user-entered crew candidates (`Name=rating`) using 500 repeatable trials per combination.
- Adjusts the model's ranking using recorded outcomes and ratings for the same crew pair; the app shows how many personal battles influenced each estimate.
- Offers screenshot upload only after an explicit confirmation. Extracted JSON is editable and saved on-device only after a separate confirmation; the original image is not saved. The Android app requires an HTTPS service URL, and the Gemini API key stays on the server.

The simulator currently uses a generic, configurable rating model. It is not a reproduction of Pixel Starships combat mechanics, and its percentages must not be interpreted as real win probabilities. Rule diagnostics verify only text format and simple conflicts; they do not know the game's AI semantics. Integrating a verified ruleset and meaningful in-game stats is a prerequisite for accurate analysis.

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
