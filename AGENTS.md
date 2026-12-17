# AGENTS.md

## Build

- JDK 17+ and Android SDK platform 34 / build-tools 34.0.0 are required.
- `local.properties` is git-ignored; set `sdk.dir` or export `ANDROID_HOME`.
- Debug build: `./gradlew assembleDebug`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- The app is arm64-v8a only (`abiFilters` in `app/build.gradle.kts`). Verify
  with `aapt dump badging` (`native-code: 'arm64-v8a'`) and `unzip -l` (only
  `lib/arm64-v8a/`).

## Stack

- Kotlin 2.0.21, AGP 8.7.3, Gradle 8.10.2, compileSdk 34, minSdk 26,
  targetSdk 34.
- Compose BOM 2024.10.01 + Material 3, Room 2.6.1 (KSP), OkHttp 4.12.0,
  DataStore Preferences.
- Manual dependency container: `AppContainer` created in `On3DmrApp`.

## Conventions

- Feature packages under `com.on3dmr.app` (`browser`, `downloader`, `files`,
  `settings`, `ui/downloads`, `data/*`, `stubs`, `util`).
- Download state is a string constant set in `DownloadState`.
- Torrent and cloud-sync features are interfaces in `stubs/` with no-op implementations. HLS/DASH sniffing lives in `data/net/StreamProbe.kt` and `downloader/StreamDownloader.kt`.
- No legacy storage permissions: use app-specific external storage and
  MediaStore.
