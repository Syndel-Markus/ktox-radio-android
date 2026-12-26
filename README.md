# KTOX Radio (Android)

Native Android (Kotlin) player for **KTOX Radio** — the Icecast streams at `http://ktox.in:8000`.

- **Official streams pinned on top**
  - **KTOX Live** — plays `/KTOX-Live` when the live show is on air; when it is offline, automatically falls back to the
    Auto-DJ at `/stream` and says so (`LIVE` vs `Auto-DJ (Fallback)`), with the current song title.
    While on the fallback, the player checks every 30 s and switches to the live show when it starts.
  - **KTOX SDR** — `/sdr`, shows the tuned station title or `Offline`.
- **Other Live Streams** — any other live mount reported by `status-json.xsl` is listed automatically.
- Station list refreshes every 15 s while the app is open, plus a manual refresh button.
- **Adjustable buffer** (default 5 s; presets 2 / 5 / 10 / 20 / 30 s, or any value 1–60 s) — applied live; the player
  is rebuilt with the new `LoadControl` and the stream reconnects.
- Built for flaky cell networks: 15 s connect/read timeouts, automatic reconnect with backoff (2 s, 4 s, 8 s, then every 15 s),
  immediate reconnect when the network returns or switches between Wi-Fi and cellular, and fresh reconnect when resuming
  after a long pause.
- Shows live codec, sample rate, bitrate and channels, and follows mid-stream format changes.
- ICY "now playing" metadata in the app, the notification, the lock screen and Bluetooth/car displays (Media3 `MediaSession`).
- Pauses on headphone unplug and handles audio focus (calls, navigation prompts).

## Stack

100 % free and open-source: Kotlin, AndroidX, Material Components 3, AndroidX Media3 (ExoPlayer, Session, DataSource, UI).
No Google Play Services, no Firebase, no analytics, no trackers, no ads. The only network traffic is to `ktox.in`.

Plain HTTP is allowed **only** for `ktox.in` (`app/src/main/res/xml/network_security_config.xml`); everything else stays HTTPS-only.

| | |
|---|---|
| Package | `in.ktox.radio` |
| minSdk / targetSdk / compileSdk | 24 (Android 7.0) / 34 / 34 |
| Permissions | INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK, POST_NOTIFICATIONS |

## Building

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34.0.0).

```sh
echo "sdk.dir=/path/to/android-sdk" > local.properties   # or export ANDROID_HOME
./gradlew test assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease           # unsigned unless keystore.properties exists
```

Optional local release signing — create `keystore.properties` (git-ignored) in the project root:

```properties
storeFile=/absolute/path/to/release.jks
storePassword=...
keyAlias=ktox
keyPassword=...
```

## F-Droid notes

- Builds with the Gradle wrapper from source, no prebuilt binaries, no proprietary dependencies.
- `dependenciesInfo { includeInApk = false }` is set so the APK carries no Google-encrypted dependency blob.
- Store listing text lives in `fastlane/metadata/android/en-US/` (F-Droid picks this up automatically).
- Suggested fdroiddata recipe once the source is in a public git repo with a `v1.0.0` tag:

```yaml
Categories:
  - Multimedia
License: GPL-3.0-only
SourceCode: https://github.com/Syndel-Markus/ktox-radio-android
RepoType: git
Repo: https://github.com/Syndel-Markus/ktox-radio-android.git

Builds:
  - versionName: 1.0.0
    versionCode: 1
    commit: v1.0.0
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0.0
CurrentVersionCode: 1
```

- Expected anti-features: none. The app only talks to the KTOX Icecast server (Icecast is free software).

## License

GPL-3.0 — see [LICENSE](LICENSE).
