# MyMusic Mobile

A phone-sized version of the desktop **MyMusic** player. The library, cover art,
search and audio all come from **HomeTunes** (`MyMusicMobileServer`) running on
your PC — the phone never scans folders or keeps a copy of the music.

The UI is the desktop MyMusic markup and stylesheet adapted for touch: same
Home screen, All Songs list, playlists, favorites, recommendations, search,
now-playing bar, full player, settings and About/update panel. Only the MyMusic
parts of the shared desktop sheet are kept — the MyCinema (video/library) and
MyPhotos (gallery/viewer/select) rules and the music/cinema/photos mode
switcher were removed, because this app is a music player only.

## How it works

1. Start HomeTunes on the PC. It shows a 6-digit pairing code and a QR code.
2. Open MyMusic on the phone. Either scan the QR code (`hometunes://pair?...`
   opens the app) or type the address and code shown in HomeTunes.
3. The app calls `POST /api/v1/pair` and stores the returned key. JSON requests
   send `Authorization: Bearer <key>` through the native HTTP bridge.
4. Audio and covers use direct media URLs with the key as `?key=<key>` so
   `<audio>` and cover images stream progressively (with HTTP Range seeking)
   instead of downloading the whole file into JavaScript first. Nothing is
   written to the phone's storage.

> The direct media URLs require the updated HomeTunes server: `/stream` and
> `/cover` accept `?key=` and send CORS headers (preflight `OPTIONS` is
> answered with `204`). Rebuild or replace `HomeTunes.exe` from
> `MyMusicMobileServer` when updating the phone app.

The connection lives in `localStorage` (`mymusic.connection.v1`), together with
favorites, playlists, volume and the last played song, so a restart resumes the
same library and the same paused track.

### HomeTunes endpoints used

| Endpoint | Purpose |
| --- | --- |
| `GET /api/v1/status` | Reachability before pairing |
| `POST /api/v1/pair` | Exchange the 6-digit code for a key |
| `DELETE /api/v1/pair` | Forget this phone (Settings → Disconnect) |
| `GET /api/v1/songs` | Library sync |
| `GET /api/v1/search?q=` | Server-side search |
| `GET /api/v1/songs/{id}/cover?key=` | Cover art (direct `<img>` URL) |
| `GET /api/v1/songs/{id}/stream?key=` | Audio (progressive/range stream) |

Server song ids are used everywhere (favorites, playlists, resume state), so
renaming a file on the PC does not break the phone's saved data.

## Requirements

- Node.js 20+ (22 is what CI uses)
- For Android builds: JDK 21 and the Android SDK (platform 37, build-tools 36)
- Android 10 (API 29) or newer for the Android app (required by the bundled
  `tsnet-android` native library)
- HomeTunes reachable from the phone over the same Wi-Fi, or over Tailscale
  (with the Tailscale app or the app's own built-in Tailscale node)

HomeTunes is plain HTTP on the LAN. In the browser build this works as-is. In
the Android build the WebView loads `https://localhost`, so two things make the
plain-HTTP API reachable:

- `android:usesCleartextTraffic="true"` in `AndroidManifest.xml`
- `CapacitorHttp` enabled in `capacitor.config.json`, which moves requests out
  of the WebView's network stack (no CORS, no mixed-content block) and also
  gives real connect/read timeouts.

JSON calls use `CapacitorHttp` on Android (no CORS, no mixed-content block,
and real timeouts). Audio and cover images bypass JavaScript fetching
completely: their URLs carry `?key=` on the stream/cover routes, and the server
adds the CORS headers required by the WebView's `<audio crossOrigin>` and cover
color sampler. The browser build works the same way against a HomeTunes server
running the media-key update.

## Run it in a browser

```bash
npm install
npm start          # syncs the version, then serves www/ on http://localhost:4174
```

`npm start` prints the URL and opens nothing; `npm run dev` opens the browser.

## Run it on Android

```bash
npm run build:android   # version sync → cap sync → gradlew assembleDebug
```

The APK lands at `android/app/build/outputs/apk/debug/app-debug.apk`.
`npm run run:android` installs it on a connected device with `adb`.

`android/` is a normal Capacitor 7 project checked into the repo. If it is ever
deleted, `npm run add:android` regenerates it — but the manifest tweaks
(cleartext, `hometunes://pair` intent filter), `MainActivity`, colours, styles
and icons have to be re-applied, so keep the directory under version control.

### Android specifics

- **Deep links:** `hometunes://pair?host=…&port=…&code=…` is registered as a
  `VIEW` intent filter on `MainActivity`. `app.js` handles both
  `App.getLaunchUrl()` (cold start) and the `appUrlOpen` listener (app already
  running), pre-filling the pairing sheet.
- **Back button:** `window.handleMyMusicBack` in `music.js` closes dialogs
  first, then the player, then sub-pages, then Home; otherwise the app is
  minimised rather than killed.
- **Icons and splash** are generated from `www/assets/icon-source.png` into
  `android/app/src/main/res/mipmap-*` and `drawable/splash.png`.
- **In-app updates:** `MusicUpdaterPlugin` (registered in `MainActivity`)
  downloads the release APK inside the app, reports progress to the About
  panel, verifies the package name/version/signing certificate against the
  installed copy, and opens the system installer via `FileProvider` +
  `REQUEST_INSTALL_PACKAGES`. Android asks once for permission to install
  unknown apps from MyMusic; the check button then resumes the download.
  Opening a browser is only a fallback for the web build when the native
  plugin is not present.

### Built-in Tailscale (Android)

The Android app can reach a HomeTunes server on a Tailscale `100.64.0.0/10`
address without installing the Tailscale app. Settings shows two extra rows
when the native plugin is present: **Built-in Tailscale** (on/off + status) and
**Tailscale account** (sign in / sign out + status). Both rows stay hidden in
the browser build and on non-Android builds.

The pairing screen shows a **Tailscale** sign-in row on Android so a new user
can sign in before pairing; entering a `100.x` address and tapping **Pair &
connect** also turns the built-in node on and opens Tailscale's login page when
needed. After signing in, tap **Pair & connect** again.

- The node is `tsnet-android` v0.3.0, vendored as
  `android/app/libs/tsnet-android-0.3.0.aar`. The build checks its pinned
  SHA-256 in `android/app/build.gradle` (`verifyTsnetAar`) before every build.
- Node state lives in `noBackupFilesDir/tailnet` so it is never backed up or
  restored onto another device. The SOCKS5 proxy password is random for every
  node start.
- The node starts with an empty auth key. When sign-in is needed, the login URL
  reported by Tailscale is opened in the phone's browser; no auth key is stored
  in the source or APK.
- Android's WebView cannot speak SOCKS5, so a loopback-only relay
  (`TailscaleRelay` on `127.0.0.1`, random port) forwards TCP bytes to the one
  paired HomeTunes Tailscale target through tsnet's authenticated SOCKS5 proxy.
  It handles many simultaneous connections and streaming/Range requests
  without buffering whole songs, and refuses any target outside
  `100.64.0.0/10`.
- `Node.networkChanged` is called when Wi-Fi/mobile data changes so the node
  follows the new network.
- The saved `serverUrl` stays the real address. `resolveServerBase` in
  `www/js/hometunes-core.js` is the single decision used by API requests,
  pairing/unpairing, search, cover URLs and audio URLs: when the built-in
  switch is on and the saved server is a Tailscale `100.x` address, every URL
  goes to `http://127.0.0.1:<relay port>`; LAN/Wi-Fi addresses and the browser
  build keep working directly as before. Requests wait until the node is
  connected and the relay target matches; the app never falls back to a direct
  `100.x` connection while the built-in relay is enabled but not ready.
- If the relay gets a new loopback port, covers are re-requested and the
  current song's stream URL is rebuilt at its current position.
- Turning the switch off stops the node and closes the relay; signing out also
  deletes the node state.

Third-party notices and the license for the bundled `tsnet-android` binary are
in `third_party/tsnet-android/THIRD_PARTY_NOTICES.txt` and
`third_party/tsnet-android/LICENSE` (the AAR also embeds the notices asset).

### Background playback

`MusicPlaybackService` is a foreground service (`mediaPlayback`) with a
platform `MediaSession` and media-style notification. It mirrors the `<audio>`
state from the WebView and sends previous/play-pause/next/seek commands back to
the app, so music and the built-in Tailscale node keep running with the screen
off. The notification stays while a track is loaded or while built-in Tailscale
is on. Android 13+ asks for notification permission once at first launch.

## Versioning and releases

`package.json` is the single source of truth:

```bash
npm version patch --no-git-tag-version
npm run version:sync
```

That updates `www/js/config.js` (`APP_VERSION`), `package-lock.json` and
`android/app/build.gradle` (`versionCode` = `major*10000 + minor*100 + patch`,
`versionName`).

`.github/workflows/android.yml` verifies syntax and unit tests, builds the APK,
and — when the four signing secrets exist — publishes `MyMusic-<version>.apk`,
`update.json` and `SHA256SUMS.txt` to a GitHub release on `master`.

Signing secrets (separate key from MyCinema — never reuse that keystore):

| Secret | Value |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | base64 of `mymusic-release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias (`mymusic`) |
| `ANDROID_KEY_PASSWORD` | key password |

Without the keystore the workflow still builds and uploads a debug APK, but it
does not publish a release: a debug-signed APK cannot replace an installed
release build.

The in-app update check reads `UPDATE_API`/`UPDATE_FEED` from
`www/js/config.js`. Point `UPDATE_REPO` at the public repository that publishes
the releases before relying on it. The Android app downloads the APK attached
to the latest release itself and hands it to the system installer; it does not
open Chrome. Because the updater checks the signing certificate first, an
update will only install over a build signed with the same MyMusic release key
(installing the GitHub release APK once is enough after a debug or differently
signed install).

## Tests

```bash
npm test
```

- `tests/hometunes-core.test.mjs` — pairing URL/code parsing, error mapping,
  version comparison, and built-in Tailscale address switching (LAN/browser
  direct, relay ready, disabled, pending/login/relay errors, target mismatch
  and `100.64.0.0/10` validation).
- `tests/app-logic.test.mjs` — recommendation cold start, tracking, finish,
  persistence, pruning, invalidation and empty-library behaviour.
- `tests/updates.test.mjs` — update version checks, GitHub API + `update.json`
  fallback, cache/dismissal, and native-only install handling.

Both suites are pure Node (no browser). The UI itself is exercised with a
headless-Chrome smoke test against a mock HomeTunes server during development.

## Layout

```
www/
  index.html              desktop MyMusic markup, adapted
  css/styles.css          desktop stylesheet (shared look)
  css/mobile.css          phone layout and touch affordances
  js/config.js            app identity and update feed
  js/hometunes-core.js    pure pairing/error helpers (also loaded by tests)
  js/app.js               HomeTunes client, pairing, caches, native shell
  js/music.js             player/library/playlist controller
  js/recommendation.js    recommender
  js/theme.js, scroll-fade.js
  assets/                 icons and manifest
scripts/
  dev-server.mjs          static server for browser development
  sync-version.mjs        one version number everywhere
  build-android.mjs       gradlew wrapper for npm run build:android
tests/                    Node unit tests
android/                  Capacitor Android project
third_party/tsnet-android/
  LICENSE                 tsnet-android BSD 3-Clause license
  THIRD_PARTY_NOTICES.txt bundled third-party licenses (Tailscale, Go, ...)
```
