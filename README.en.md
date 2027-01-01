# NextClass

[Download signed APK](https://github.com/xzsxhcs/NextClass/releases/download/v3.1.0/NextClass-v3.1.0.apk) · [Releases](https://github.com/xzsxhcs/NextClass/releases) · [SHA-256](https://github.com/xzsxhcs/NextClass/releases/download/v3.1.0/SHA256SUMS.txt)

Clone this repository and open its root directory in Android Studio.

[中文](README.md) · [Privacy](docs/Privacy.md) · [Test guide](docs/Testing.md)

An offline-first Android planner for recurring classes, exceptions and everyday events. Requires Android 8 or newer. The interface is in Simplified Chinese.

<img src="docs/Today.png" width="32%" alt="Daily agenda"> <img src="docs/Scale235.png" width="32%" alt="Zoomed timeline">

## Try it

Launch the app and choose the fictional sample in step four. Finish setup, review the import and select Tuesday. Pinch to zoom, hold a gap to create an event or drag the right edge of a card to resize it. Use Settings to reopen setup, enable reminders, or [import JSON or ICS](docs/Import.md). Export a full JSON backup before replacing data.

The optional assistant requires your own HTTPS endpoint, model ID and API key. Supply the base URL without the final `/chat/completions`. Streaming and tool calls are required. Review proposals before applying them. Providers may charge for requests, including connection tests.

## Build

Use JDK 17 and Android SDK 35. Set ANDROID_HOME and run `./gradlew testDebugUnitTest assembleDebug`. On Windows use gradlew.bat. Find the APK under `app/build/outputs/apk/debug/`. Add `-PrenderTests` to run the Android 15 Robolectric suite. Release builds are unsigned unless NEXTCLASS_SIGNING_PROPERTIES points to an external file containing storeFile (absolute path), storePassword, keyAlias and keyPassword.

[MIT](LICENSE) · [Third-party notices](THIRD-PARTY.md)
