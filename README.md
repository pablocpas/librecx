<p align="center">
  <img src="design/librecx-icon.svg" width="128" alt="LibreCX">
</p>

# LibreCX

A modern, open-source file manager for **Android** (Android 8.0 and later)
built from scratch with Kotlin, Jetpack Compose, and Material 3. Manage local
storage, media libraries, archives, installed apps, and network or cloud
folders without ads, trackers, or telemetry.

LibreCX is an independent open-source project inspired by the workflow of
*Cx File Explorer*. It is not affiliated with or endorsed by *Cx File Explorer*
or its developers; all code and artwork are original.

## What it does

- **Home & quick access**: storage usage overview at the top with quick access
  to the analyzer, recent locations, and active network server status, paired
  with three swipeable tabs (**Local**, **Library**, and **Network**). Supports
  light, dark, system, and dynamic Material You themes.
- **File browsing & management**:
  - navigate folders with an interactive path bar and live free-space readout;
  - fast one-hand multi-selection with right-side checkboxes, *Select all*, and
    *Select range*;
  - switch between detailed list, compact list, and 2/3/4-column grids, with
    photo/video thumbnails, hidden files toggle, and folders-first sorting;
  - copy, move, rename (single or **batch rename** with live preview, counters,
    and find/replace), move to Recycle Bin or delete permanently, share,
    compress and share, bookmark folders, and inspect properties with **MD5 /
    SHA-1 / SHA-256** checksums and photo **EXIF** details;
  - conflict resolution when pasting (*Overwrite*, *Overwrite if newer*,
    *Auto-rename*, *Skip*, and *Apply to all*) with live progress;
  - search across subfolders with filters by file type, date, and size.
- **Works with every other app**:
  - **Save to LibreCX** from any app's *Share* menu: files, photos, or plain
    text land in the paste bar, so you can save them to any local folder,
    network share (SMB, SFTP, FTP, WebDAV) or cloud folder; bookmarked folders
    also appear as one-tap *Direct Share* targets;
  - **file picker** for other apps (*attach a file*, *choose image*…) that can
    pick from local storage, the media library, network shares, and cloud
    folders, with single or multiple selection and MIME filtering;
  - **Open with LibreCX** for images, videos, music, text, archives, and APKs
    from other apps, using the built-in viewers, editor (writes changes back
    when allowed), archive viewer, and installer;
  - home screen shortcuts to any folder, *View downloads* handling, and app
    settings from the system *App info* screen.
- **Network & cloud storage**: browse and transfer files over **SMB** (Windows
  and NAS shares with automatic share discovery), **SFTP** (password or private
  key with passphrase), **FTP / FTPS**, **WebDAV** (HTTP and HTTPS), and cloud
  storage providers integrated into Android, plus a local Wi-Fi network scanner.
- **Access from a computer**: built-in local **FTP** and **HTTP** file server
  with configurable port, anonymous or password-protected login, read-only mode,
  a copyable address, and a Quick Settings shortcut.
- **Archives**: create and extract **ZIP** archives (including AES-256 password
  encryption), and browse or extract **7Z**, **TAR**, **TAR.GZ / TGZ**,
  **TAR.BZ2**, **TAR.XZ**, **GZ**, **BZ2**, and **XZ** safely.
- **Built-in viewers & players**:
  - video and audio player with playback speed, skip controls, playlists,
    shuffle, and repeat;
  - image viewer with zoom, rotation, slideshow, and EXIF info;
  - text and code editor with search, word wrap, font sizing, and encoding
    selection (UTF-8, ISO-8859-1, UTF-16), plus a safe virtualized read-only
    viewer and one-tap *Open with* handoff for large plain-text files.
- **App manager**: browse installed apps, system apps, and APK files; back up
  APKs individually or in bulk; install split APKs; open, inspect, or uninstall
  apps.
- **Storage analyzer & Recycle Bin**: visual breakdown of used space, largest
  folders and files, exact duplicate detection, temporary files, and empty
  folders; built-in Recycle Bin with safe restore.
- **29 languages**: English by default plus 28 additional languages (including
  RTL Arabic and per-app language selection on Android 13+).
- **Privacy & on-device encryption**: no ads, no analytics, and no unsolicited
  background traffic. Saved server passwords and passphrases are encrypted
  locally on the device.

## Screenshots

| Home (Local) | Library | Network |
| :---: | :---: | :---: |
| [<img src="docs/assets/screenshots/phone-home.png" width="220" alt="LibreCX Home">](docs/assets/screenshots/phone-home.png) | [<img src="docs/assets/screenshots/phone-library.png" width="220" alt="LibreCX Library">](docs/assets/screenshots/phone-library.png) | [<img src="docs/assets/screenshots/phone-network.png" width="220" alt="LibreCX Network">](docs/assets/screenshots/phone-network.png) |

| File browser | Storage analyzer (Dark) | Access from PC (Dark) |
| :---: | :---: | :---: |
| [<img src="docs/assets/screenshots/phone-browser.png" width="220" alt="LibreCX File Browser">](docs/assets/screenshots/phone-browser.png) | [<img src="docs/assets/screenshots/phone-analyzer.png" width="220" alt="LibreCX Storage Analyzer">](docs/assets/screenshots/phone-analyzer.png) | [<img src="docs/assets/screenshots/phone-pc-access.png" width="220" alt="LibreCX Access from Network">](docs/assets/screenshots/phone-pc-access.png) |

## Install on Android

Download the APK from [*Releases*](https://github.com/pablocpas/librecx/releases)
and install it on any device running **Android 8.0 (API 26) or later** (directly
on the phone or via `adb install`).

Every release includes a matching `.sha256` file so you can verify integrity
before installing:

```bash
sha256sum -c LibreCX-0.4.2-release.apk.sha256
```

The app only requests permissions needed for the features you use: storage
access to browse files, local network access for remote servers and the PC file
server, notifications for active background services, and package access if you
use the app manager.

## Build

With the Android SDK installed (JDK 17+ and API 37):

```bash
./gradlew assembleDebug          # Debug APK
./gradlew testDebugUnitTest lintRelease
```

### Tests

- `./gradlew testDebugUnitTest`: runs the 10 JVM test suites (72 tests covering
  file operations, archives, recycle bin, storage analyzer, embedded FTP/HTTP
  servers, WebDAV/SMB parsing, performance, and Compose UI layout checks). Runs
  without an emulator.
- `./gradlew lintRelease`: runs Android Lint on the release variant.

### Release

```bash
./gradlew assembleRelease
```

In `app/build.gradle.kts`, the `release` build type never silently falls back to
the debug key. Without signing configuration, Gradle outputs an unsigned release
APK (`app-release-unsigned.apk`).

To sign a release with your own LibreCX key outside Git, either:

1. Provide environment variables (`LIBRECX_KEYSTORE_FILE`,
   `LIBRECX_KEYSTORE_PASSWORD`, `LIBRECX_KEY_ALIAS`, and optionally
   `LIBRECX_KEY_PASSWORD`) or a local `keystore.properties` file in the project
   root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`).
2. Build unsigned with Gradle and sign separately using `zipalign -p 4` and
   `apksigner sign` (for example passing the password from a system keyring via
   environment variable), so Gradle never sees or caches signing credentials.

`keystore.properties`, `signing.properties`, and `.jks` / `.keystore` / `.p12`
files are ignored by Git. Keep a safe backup of your release key: without it,
you cannot publish updates over an already installed copy.

## Code structure

A single `:app` Gradle module under `org.librecx.explorer`:

- `data/model`: file, category, network, app, and UI state models;
- `data/preferences`: persistent preferences and Android Keystore credential
  encryption;
- `data/repository`: local file operations, remote protocol clients (SMB, SFTP,
  FTP/FTPS, WebDAV, SAF), archive engine, storage analyzer, recycle bin,
  thumbnail cache, app manager, and split APK installer;
- `service`: embedded FTP and HTTP servers, foreground service, Quick Settings
  tile, and audio playback service;
- `ui`: Jetpack Compose screens, built-in viewers, shared components, Material 3
  theme, and state management.

The editable vector icon source lives in
[`design/librecx-icon.svg`](design/librecx-icon.svg), with its Android adaptive
icon layers (background, foreground, and monochrome) in
`app/src/main/res/drawable/`.

## License

[Apache-2.0](LICENSE).
