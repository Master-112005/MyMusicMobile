# MyMusic Mobile

A phone-sized version of the desktop **MyMusic** player. The library, cover art,
search and audio all come from **HomeTunes** (`MyMusicMobileServer`) running on
your PC — the phone never scans folders or keeps a copy of the music.

The app is written natively in Kotlin with Jetpack Compose.

## How it works

1. Start HomeTunes on the PC. It shows a 6-digit pairing code and a QR code.
2. Open MyMusic on the phone. Either scan the QR code (`hometunes://pair?...`
   opens the app) or type the address and code shown in HomeTunes.
3. The app calls `POST /api/v1/pair` and stores the returned key. JSON requests
   send `Authorization: Bearer <key>`.
4. Audio and covers use URLs with the key as `?key=<key>`, so ExoPlayer streams
   progressively with HTTP Range seeking. Songs are not saved to the phone.
5. Up to **two** phones can pair with the same server at once. `GET /status`
   only says whether at least one phone is paired; a second phone still tries
   `POST /pair` and the server answers `409 already_paired` only when both
   slots are full. Pairing a phone again replaces its old key instead of
   taking a second slot.

> The direct media URLs require a HomeTunes server whose `/stream` and `/cover`
> routes accept `?key=`.

The connection, favorites, playlists and last played song are stored in the
app's `SharedPreferences`. The player's volume bar controls the phone's media
volume directly through `AudioManager` (like MyCinema Mobile), so it snaps to
the device's volume steps and stays in sync with the hardware volume buttons.

On tablets (smallest width 600dp and above) the home screen is a split
layout: in landscape the library or playlist takes 65% on the left and the
player sits in a rounded vertical card on the right (35%); in portrait the
library or playlist takes 70% on top and the player sits in a rounded
horizontal card along the bottom (30%), with the artwork and controls
balanced across the middle and equal visible gaps on the left and right.
Shortcut and playlist cards share one grid so every card has the same square
size and shape. The tablet full-player view uses equal gaps to the edges: in
portrait the artwork and controls are centred vertically with the controls
right below the artwork, and in landscape the artwork is on the left and the
controls are on the right, balanced on both sides. The expand button on the
artwork's top-right opens the full-player view. Phones keep the original
single-column layout.

### HomeTunes endpoints used

| Endpoint | Purpose |
| --- | --- |
| `GET /api/v1/status` | Reachability before pairing (`name` may be `HomeTunes` or `MyMusicServer`) |
| `POST /api/v1/pair` | Exchange the 6-digit code for a key |
| `DELETE /api/v1/pair` | Forget this phone (Settings → Disconnect) |
| `GET /api/v1/songs` | Library sync |
| `GET /api/v1/search?q=` | Server-side search |
| `GET /api/v1/songs/{id}/cover?key=` | Cover art (direct `<img>` URL) |
| `GET /api/v1/songs/{id}/stream?key=` | Audio (progressive/range stream) |

Server song ids are used everywhere (favorites, playlists, resume state), so
renaming a file on the PC does not break the phone's saved data.

## Requirements

- JDK 21
- Android SDK: platform 37, build-tools 36
- A phone on Android 10 (API 29) or newer
- HomeTunes reachable over the same Wi-Fi or over Tailscale

## Build

```bash
./gradlew testDebugUnitTest   # unit tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat`. Save sources as UTF-8 (PowerShell redirection
defaults to UTF-16, which does not compile).

## Built-in Tailscale

The app can reach a HomeTunes server on a `100.64.0.0/10` address without the
Tailscale app. It uses the vendored `tsnet-android` 0.3.0 library (checksum
verified on every build) and a loopback relay, `TailscaleRelay`. License and
notices are in `third_party/tsnet-android/`.

## Versioning and releases

Edit `appVersionName` and `appVersionCode` in `app/build.gradle.kts`
(`code = major*10000 + minor*100 + patch`).

`.github/workflows/android.yml` runs the tests and builds the APK. On `master`,
when the signing secrets exist and the version has no release yet, it publishes
`MyMusic-<version>.apk`, `update.json` and `SHA256SUMS.txt`.

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of `mymusic-release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias (`mymusic`) |
| `ANDROID_KEY_PASSWORD` | key password |

Without the keystore it uploads a debug APK and publishes nothing.

## Layout

```
app/src/main/java/com/myplayer/music/
  core/       server URL and pairing logic, search, recommendations
  data/       HomeTunes client, storage, updates
  playback/   ExoPlayer engine and foreground service
  ui/         Jetpack Compose screens
  util/       media-volume step scaling
app/src/test/ unit tests
app/libs/     tsnet-android AAR
third_party/  tsnet-android license and notices
```
