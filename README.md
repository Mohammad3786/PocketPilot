# PocketPilot

**One free Android phone app to control your tablet and Android TV / Google TV, and cast your own photos, videos, and music — all over Bluetooth and your home Wi-Fi.**

> **100% Free & Private:** No ads, no subscriptions, no in-app purchases, no accounts, no analytics/telemetry, and no cloud server. Everything runs directly on your phone and home network.

## Features (v1.0.0)

| ID | Feature | Summary |
| --- | --- | --- |
| **F1** | Keyboard for tablet | US-ASCII text, Enter, Backspace, Tab, Esc, Space, arrow keys, and shortcuts (`Ctrl+A/C/V/X/Z`, `Alt+Tab`) over Bluetooth HID |
| **F2** | Touchpad for tablet | 1-finger move & tap (left click), 2-finger tap (right click), 2-finger natural scroll, drag lock, and accessible click/scroll buttons |
| **F3** | TV remote | D-pad, OK, Back, Home, Volume Up/Down, Mute, and Power over home Wi-Fi (Android TV Remote v2) |
| **F4** | TV typing | Send phone text, Enter, and Backspace straight into TV search fields |
| **F5** | Cast own media | Cast local photos, videos, and music via Google Cast Default Media Receiver with pause, seek, and stop (zero storage permissions — uses Android's system document picker) |
| **F6** | Screen mirroring | One-tap shortcut to the system Cast screen (with graceful fallback) and a clear notice about streaming-app DRM restrictions |
| **F7** | Devices | Pair, save, rename, forget, and reconnect tablets and TVs (saved locally with DataStore; client keys live in Android Keystore) |
| **F8** | Plain errors | Every failure displays a plain-language reason and an actionable next step |

### Streaming-App Limit
Many streaming apps block screen mirroring and show a black screen. PocketPilot does **not** bypass DRM; use that app's own Cast button instead.

### Not in v1
iPhone, accounts, cloud server, ads, payments/subscriptions, custom screen streaming, or TV brands other than Android TV / Google TV.

---

## Architecture & Modules

Native Android (Kotlin, Jetpack Compose, Material 3, MVVM, Coroutines, Hilt). Minimum Android 10 (`minSdk = 29`), `compileSdk = 35`, `targetSdk = 35`.

| Module | Purpose |
| --- | --- |
| `:app` | Material 3 dark-first UI (with light & system themes), navigation (`Tablet`, `TV`, `Cast`), accessibility, ViewModel |
| `:core-data` | DataStore settings & non-secret device metadata, hardware-backed `AndroidKeyStore` 2048-bit RSA identity & public SHA-256 TV cert fingerprint pinning |
| `:core-hid` | `BluetoothHidDevice` composite keyboard + mouse descriptor, US-ASCII key mapper, `Mutex`-serialized HID reports |
| `:core-tv` | `NsdManager` discovery (`_androidtvremote2._tcp.`), pure-Kotlin protobuf codec, Polo 6-char hex TLS pairing, pinned mTLS `TvController` with auto-reconnect |
| `:core-cast` | Google Cast SDK (`22.0.0`) Default Media Receiver sender, format validator (`"Format not supported"`), hardened single-file local HTTP/1.1 server with byte-range seeking |

## Security & Privacy Guarantees

- **Zero logging** of typed text, pairing codes, URIs, tokens, or local stream URLs.
- **Zero plaintext private keys:** TV mTLS client keypair is generated and stored inside `AndroidKeyStore`. TV certificates are pinned via constant-time `MessageDigest.isEqual` SHA-256 verification.
- **Minimal local HTTP server:** Runs **only while casting** a single chosen file, binds to the phone's LAN IPv4 address (`wlan`/`eth`/`ap`), serves only `/<32-char-SecureRandom-token>/media.<ext>` using constant-time token matching (`GET`/`HEAD` only, `no-store`, `nosniff`, rejects traversal & non-LAN IPs), and shuts down immediately on Stop/Disconnect/Error.
- **No backup / transfer leakage:** `android:allowBackup="false"`, `dataExtractionRules`, and `fullBackupContent` exclude all app data from cloud backups and device transfers.
- **Minimal permissions:** `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` (API 31+, requested on demand), legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` (`<=30`), `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `INTERNET` (LAN-only TV & Cast), and `CHANGE_WIFI_MULTICAST_STATE` (NSD scan only). **No storage, location, or `BLUETOOTH_SCAN` permissions.**

---

## Build & Test

Requirements: JDK 17+, Android SDK (`android-35`, build-tools `35.0.0`), Gradle `8.8`.

```bash
# Run all unit tests (141 tests across 15 suites)
gradle testDebugUnitTest --console=plain

# Run Android Lint
gradle :app:lintDebug --console=plain

# Build debug APK
gradle :app:assembleDebug --console=plain

# Build minified/shrunk R8 release APK (unsigned)
gradle :app:assembleRelease --console=plain
```

### Installing the Debug APK
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signing the Release APK (Local Keystore)
PocketPilot does **not** include or commit any signing keys. To sign `app/build/outputs/apk/release/app-release-unsigned.apk` with your own keystore:

```bash
# 1. Create a local keystore (keep it private; *.jks/*.keystore are gitignored)
keytool -genkeypair -v -keystore my-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias pocketpilot

# 2. Sign and verify with Android SDK build-tools
$ANDROID_HOME/build-tools/35.0.0/apksigner sign \
  --ks my-release.jks --ks-key-alias pocketpilot \
  --out app-release-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk

$ANDROID_HOME/build-tools/35.0.0/apksigner verify --verbose app-release-signed.apk
```

---

## Docs & Test Checklists

- [Product & Technical Spec (`docs/SPEC.md`)](docs/SPEC.md)
- [Milestone 0 Checklist](docs/M0_TEST_CHECKLIST.md)
- [Milestone 1 Checklist (Tablet Keyboard & Touchpad)](docs/M1_TEST_CHECKLIST.md)
- [Milestone 2 Checklist (Android TV Remote & Pairing)](docs/M2_TEST_CHECKLIST.md)
- [Milestone 3 Checklist (Cast & Screen Mirroring)](docs/M3_TEST_CHECKLIST.md)
- [Milestone 4 Release Checklist & PRD Success Measures](docs/M4_RELEASE_CHECKLIST.md)

*Note: All real-hardware checks (phone + tablet + Android TV / Chromecast) require physical device testing before declaring v1.0.0 ready for daily use.*
