# on3dmr

A native Android all-in-one browser and download manager. Built with Kotlin,
Jetpack Compose + Material 3, Room, OkHttp, and DataStore. The UI uses a
branded navigation drawer, purple chrome, compact flat download rows, counted
text tabs, and a "File(s) detected!" media dialog.

> **arm64-v8a only.** The app module sets `abiFilters += "arm64-v8a"` and no
> other ABI is shipped. See [arm64-only build](#arm64-only-build).

## Features

### Browser
- Unlimited tabs with a grid tab switcher, per-tab close, and close-all.
- Incognito tabs: no history writes, no cache persistence, cookies disabled
  while the incognito tab is selected.
- Omnibox accepts a URL or a search query. Search engine is configurable
  (Google, Bing, DuckDuckGo).
- Suggestions from history and bookmarks while typing.
- Back / forward / reload / stop, home, page progress bar, desktop-mode UA
  toggle, find-in-page with match counter, text zoom (50-200%).
- Bookmarks with folders, edit/delete, and Netscape HTML import/export.
- History with search, per-entry delete, and clear by range (last hour, today,
  everything).
- Bundled EasyList-style host filter list applied in
  `shouldInterceptRequest`.
- Media and link sniffing:
  - `DownloadListener` for navigations to downloadable content.
  - Main-frame requests for downloadable extensions.
  - Request interception and an injected script report `<video>`, `<audio>`,
    `<source>`, `performance` resource entries, `.m3u8`, and `.mpd` URLs.
  - HLS master playlists are expanded into video variant rows plus a separate
    audio rendition when the master declares one. DASH manifests are expanded
    into the best video representations plus an audio representation. Rows show
    resolution, bandwidth, duration, and segment counts.
  - "File(s) detected!" dialog with select-all, per-file checkboxes, type
    badges, resolution, duration, size, segment count, and a download button. A HEAD probe fills in missing metadata for ordinary files.
  - Capture can be switched off from the browser menu or Settings.
- Long-press context menu on links and images: open in tab, download link or
  image, copy, share.
- JavaScript alert / confirm / prompt are surfaced as Compose dialogs instead
  of WebView-owned windows.

### Download engine
- Foreground `DownloadService` (`dataSync`) with a queue and a summary
  notification plus per-task notifications that show progress, speed, ETA, and
  pause / resume / cancel actions.
- Segmented downloads: a HEAD / `Range: bytes=0-0` probe detects
  `Content-Length` and `Accept-Ranges`; the file is split into up to N parts
  (default 8, configurable 1-16) using HTTP Range requests over OkHttp, then
  merged. Falls back to a single stream when ranges are unsupported.
- Per-segment progress is persisted to Room. Parts are written with
  `RandomAccessFile`, truncated to the persisted offset on resume, and kept
  across process death. A task that was running when the process died is
  restored as paused.
- Automatic retry with linear backoff (2 attempts) for I/O failures, plus
  manual retry.
- Concurrency limit, global token-bucket speed limiter, Wi-Fi-only / metered
  network rules, and a queue pump triggered by enqueue, completion, and network
  availability.
- Filename resolution from `Content-Disposition` or URL, sanitisation,
  duplicate-name handling, and category subfolders
  (`videos`, `music`, `images`, `documents`, `apks`, `archives`, `other`).
- Cookie and User-Agent capture from WebView so authenticated resources work.
- Completion publishes the file to the app-specific external downloads
  directory and, on Android 10+, also inserts a copy into
  `MediaStore.Downloads` under `Download/on3dmr/<category>`.
- Open and share through `FileProvider`; delete removes both the app file and
  the MediaStore copy.

### HLS and DASH streams
- HLS media playlists are parsed into segment lists, including `EXT-X-MAP`
  initialisation segments, `EXT-X-BYTERANGE`, and `EXT-X-KEY` AES-128 keys.
  Segments are downloaded sequentially, decrypted when needed, appended to a
  single output file, and published as `.ts` or fMP4 `.mp4`.
- DASH `SegmentTemplate` (with `$Number$`, `$Time$`, `$RepresentationID$`, and
  `$Bandwidth$` substitution), `SegmentList`, and basic `SegmentBase`
  representations are supported. Initialisation segments are written first and
  media segments are appended to an fMP4 file.
- Stream progress is persisted as `streamIndex` plus the byte offset, so a
  paused or interrupted stream resumes at the last completed segment.
- DRM-protected DASH, SAMPLE-AES HLS, and separate audio/video muxing are not
  supported. DASH video and audio are offered as separate downloads.

### Downloads screen
- Counted text tabs: All, Downloading, Finished, Error.
- Compact white rows with a coloured category tile, filename, green
  "Resume: Yes/No", state, size or percentage, thin progress bar, and a
  three-dot action menu: pause, resume, cancel, retry, open, share,
  re-download, delete with or without the file.
- Sort by newest, oldest, name, or size.
- Long-press or tap-while-selecting for multi-select; batch pause, resume, and
  delete.
- Free / used / total storage indicator for the download volume.

### Files
- Browse the download directory tree.
- Sort by name, size, or date.
- Open with the system chooser, share, rename, delete, and create folders.

### Settings
- Download: concurrent downloads, segments per download, speed limit, Wi-Fi
  only, notifications, default subfolder.
- Browser: search engine, homepage, desktop mode default, ad blocking,
  capture audio/video (HLS/DASH sniffing), incognito default, clear data on
  exit.
- Appearance: system / light / dark theme.
- Language placeholder and about section.

### Stubbed extension points (explicitly out of scope)
The following interfaces live in `com.on3dmr.app.stubs` and are wired into
`AppContainer` as no-op implementations so they can be implemented without
restructuring the app:

- `TorrentSupport` - torrent / magnet downloads.
- `CloudSync` - backup and restore.

HLS/DASH sniffing and segment downloading are implemented in
`data/net/StreamProbe.kt` and `downloader/StreamDownloader.kt`.

## Project layout

```
app/src/main/java/com/on3dmr/app/
  MainActivity.kt            Compose host, permissions, deep-link intent
  On3DmrApp.kt               Application + AppContainer
  AppContainer.kt            Manual dependency container
  data/db/                   Room entities, DAOs, database, download states
  data/net/                  OkHttp client, probe, filename helpers, UA
  data/prefs/                DataStore settings
  data/repo/                 Library, files, download directories, intents
  downloader/                Engine, segmented transfer, service, notifications
  browser/                   Tabs, omnibox, ad-block, sniffer, bookmarks, history
  ui/downloads/              Downloads view model and screen
  files/                     File manager view model and screen
  settings/                  Settings view model and screen
  ui/theme/                  Material 3 color schemes and theme
  ui/components/             Shared Compose components
  stubs/                     Torrent and cloud sync extension interfaces
  util/                      Formatting, media types, view-model factory
```

Room schema (version 2):

- `DownloadTask` - URL, filename, MIME, paths, MediaStore URI, sizes, state,
  error, range support, segment count, category, headers, cookies, UA, referer,
  stream type, stream metadata, next stream segment index, Wi-Fi flag, speed,
  timestamps.
- `DownloadSegment` - `(taskId, idx)` primary key, byte range, downloaded bytes.
- `Bookmark` - title, URL, folder, created timestamp.
- `HistoryEntry` - title, URL, visited timestamp, visit count (unique URL).

## Build

Requirements:

- JDK 17 or newer (the reference build used OpenJDK 21).
- Android SDK with platform 34 and build-tools 34.0.0.
- Network access for Gradle and Maven dependencies.

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk
./gradlew assembleDebug
```

The debug APK is written to:

```
app/build/outputs/apk/debug/app-debug.apk
```

Install on an arm64 device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`local.properties` with `sdk.dir=/path/to/android-sdk` is also supported and is
git-ignored.

## arm64-only build

`app/build.gradle.kts` declares:

```kotlin
defaultConfig {
    ndk {
        abiFilters += "arm64-v8a"
    }
}
splits {
    abi { isEnable = false }
}
```

`abiFilters` is enforced even though the app contains no native code of its own
(the only `.so` files come from AndroidX dependencies). Verify the result:

```bash
/opt/android-sdk/build-tools/34.0.0/aapt dump badging \
  app/build/outputs/apk/debug/app-debug.apk | grep native-code
# native-code: 'arm64-v8a'

unzip -l app/build/outputs/apk/debug/app-debug.apk | grep 'lib/'
# lib/arm64-v8a/... only
```

## Manual APK release workflow

The repository includes `.github/workflows/publish-apk.yml`, which is triggered
manually from **Actions → Build and publish APK → Run workflow**.

Inputs:

- `version_name` - APK `versionName`, for example `1.0.0-beta.3`.
- `version_code` - APK `versionCode`; increase it for an installable update.
- `tag` - GitHub release tag, for example `v1.0.0-beta.3`. Leave empty to build
  and upload the workflow artifact without creating a release.
- `prerelease` - mark the GitHub release as a pre-release.
- `draft` - create the GitHub release as a draft.

The workflow runs unit tests, builds the debug APK, uploads it as a workflow
artifact, and creates a GitHub release with the APK and its SHA-256 checksum.

The same version override can be used locally:

```bash
./gradlew assembleDebug \
  -PversionName=1.0.0-beta.3 \
  -PversionCode=3
```

`workflow_dispatch` workflows must exist on the default branch before the
**Run workflow** button is available.

## Unsigned release build workflow

`.github/workflows/build-unsigned-release.yml` builds an unsigned release APK
without publishing it. It runs on pushes and pull requests that change the app
or build files, and can also be started from **Actions → Build unsigned release
APK → Run workflow**.

The workflow runs unit tests, executes `assembleRelease`, verifies that the APK
has no signature, and uploads the APK plus a SHA-256 checksum and release-info
file as a workflow artifact. Optional `version_name` and `version_code` inputs
override the Gradle defaults.

The unsigned artifact is suitable for local testing or for signing with your own
release keystore; it is not installable or distributable as-is.

Manual runs can also sign the APK with a throwaway mock key (`mock_sign`,
enabled by default). The key is generated per run, never stored, and deleted
after signing. The mock-signed APK is only for local install testing and must
not be distributed.

## Storage and permissions

- Manifest permissions: `INTERNET`, `ACCESS_NETWORK_STATE`,
  `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`,
  `POST_NOTIFICATIONS`, `WAKE_LOCK`.
- No legacy storage permissions are requested. Downloads are written to the
  app-specific external files directory and optionally published to
  `MediaStore.Downloads` on Android 10+.
- Files are shared and opened through a `FileProvider` authority
  (`com.on3dmr.app.fileprovider`).

## Security notes

- No component is exported except the launcher activity. `DownloadService` and
  the `FileProvider` are `exported="false"`.
- The `FileProvider` only exposes the app-specific external files, cache, and
  files directories declared in `res/xml/file_paths.xml`.
- `android:allowBackup="false"` and backup/data-extraction rules exclude the
  database, preferences, and downloaded files.
- No legacy storage permissions are requested. Files are written to
  app-specific storage and published through `MediaStore` on Android 10+.
- The WebView JavaScript bridge exposes a single `reportMedia` method that only
  reports a URL and optional dimensions/duration to the in-app media dialog. It
  cannot read files, cookies, or system APIs.
- Cleartext HTTP is enabled because a browser must be able to open `http://`
  pages and download from plain-HTTP servers. HTTPS is used whenever the site
  provides it; the app does not disable certificate validation.
- The bundled ad-block list is applied before requests leave the WebView.

## Known limitations

- Incognito is an approximation: WebView has no per-tab cookie jar, so cookies
  are disabled globally while an incognito tab is selected and the tab's cache
  is cleared on close.
- The MediaStore copy on Android 10+ duplicates the completed file for system
  visibility; deleting a download removes both copies.
- The ad-block list is a bundled subset, not a live EasyList subscription.
- HLS AES-128 and clear HLS are supported. SAMPLE-AES and DRM-protected
  streams are rejected with a clear error.
- DASH video/audio and HLS separate audio renditions are downloaded as
  separate files; the app does not mux them.
- Torrents and cloud sync remain stubs.

## License

MIT - see [LICENSE](LICENSE).
