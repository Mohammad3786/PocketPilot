# PocketPilot — Milestone 3 QA Audit & Real-Device Test Checklist

- **Version:** `0.3.0-m3` (`versionCode = 3`)
- **Commit audited:** `90ff4b5` (`feat/m3-cast` and `feat/m3-cast-ui` merged onto `main`)
- **QA branch:** `test/m3-qa`
- **APK:** `app/build/outputs/apk/debug/app-debug.apk`
  - **Size:** `67,497,170` bytes (`65M`)
  - **SHA-256:** `26a71864413214ea8df08ae6402b2206b6f39015f5d6da3e60bfa5cf835b6996`
- **Status summary:**
  - Automated unit tests: **PASS (140/140 across 15 suites)**
  - Android Lint (`:app:lintDebug`): **PASS (0 errors, 48 warnings)**; core modules: **0 errors, 1 pre-existing warning** (`:core-hid` `InlinedApi`)
  - Merged manifest audit: **PASS** (zero storage permissions, no `BLUETOOTH_SCAN`, no location permissions, no ad/billing/analytics permissions; `OPTIONS_PROVIDER_CLASS_NAME` merged cleanly; `allowBackup="false"` and `dataExtractionRules` present)
  - Transitive dependency audit: **PASS with Cast SDK note** (official Google Cast SDK `play-services-cast-framework:22.0.0` + `mediarouter:1.7.0`; **zero** ad, billing/IAP, Firebase product, analytics/crash, auth, cloud, or extra HTTP SDKs — see note on `firebase-encoders*` / `datatransport` internals below)
  - Static logging & stub scan: **PASS (0 matches)** across all 5 modules
  - Real-device verification (phone + Chromecast / Android TV / Google TV): **`NEEDS USER TEST`**

> **Rule 4 reminder:** Every check requiring real Android hardware, Chromecast, or Android TV / Google TV is marked **`NEEDS USER TEST`** below with exact steps. Nothing requiring hardware is marked done. Also confirm prior **M0–M2** regressions from [M2_TEST_CHECKLIST.md](M2_TEST_CHECKLIST.md) if you have not tested them yet.

---

## 1. Automated Verification Summary

| Check | Result | Details |
| --- | --- | --- |
| Build & full pass (`gradle :app:lintDebug testDebugUnitTest :app:assembleDebug --console=plain`) | **PASS** | `BUILD SUCCESSFUL in 3s` (259 tasks: 1 executed, 258 up-to-date) |
| Unit tests (all 5 modules) | **PASS** | **140 passed, 0 failed, 0 errors, 0 skipped** across **15 suites** (+24 tests / +3 suites vs M2) |
| Android Lint (`:app`) | **PASS** | **0 errors, 48 warnings** (33 `GradleDependency`, 6 `AndroidGradlePluginVersion`, 3 `UnusedResources`, 2 `MonochromeLauncherIcon`, 1 `DataExtractionRules`, 1 `ObsoleteSdkInt`, 1 `OldTargetApi`, 1 `UnusedAttribute`) |
| Android Lint (core modules) | **PASS** | `:core-cast`: **0/0** · `:core-data`: **0/0** · `:core-tv`: **0/0** · `:core-hid`: **0 errors, 1 pre-existing guarded `InlinedApi` warning** |
| Merged manifest permissions | **PASS** | Zero storage, `BLUETOOTH_SCAN`, location, ad, billing, or analytics permissions |
| Merged manifest Cast metadata & backup | **PASS** | `com.google.android.gms.cast.framework.OPTIONS_PROVIDER_CLASS_NAME` = `com.pocketpilot.core.cast.PocketPilotCastOptionsProvider`; `allowBackup="false"`; `dataExtractionRules="@xml/data_extraction_rules"` |
| Transitive dependency audit (`releaseRuntimeClasspath`) | **PASS (noted)** | `play-services-cast-framework:22.0.0`, `play-services-cast:22.0.0`, `mediarouter:1.7.0`. Zero ads, billing, analytics/crash, auth, cloud, Firebase product, or HTTP client SDKs. (See §1.4 note on Cast's transitive `datatransport` + `firebase-encoders*`.) |
| Static scan (`*/src`) | **PASS** | **0 matches** for `Log.`, `Timber`, `logger`/`Logger`, `println(`, `printStackTrace(`, `System.out.`, `System.err.`, `onClick = {}`, `TODO`, `FIXME`, `NotImplementedError`. Zero logging of URLs, tokens, URIs, filenames, typed text, or pairing codes. |
| Debug APK (`app/build/outputs/apk/debug/app-debug.apk`) | **PASS** | `67,497,170` bytes (`65M`) · SHA-256 `26a71864413214ea8df08ae6402b2206b6f39015f5d6da3e60bfa5cf835b6996` |

### 1.1 Unit Test Breakdown (XML reports)

| Module | Suite | Tests | Fail / Err / Skip | Result |
| --- | --- | ---: | :---: | --- |
| `:app` | `MainViewModelTest` | 26 | 0 / 0 / 0 | PASS |
| `:core-cast` | `CastCapabilityAndControllerTest` | 7 | 0 / 0 / 0 | PASS |
| `:core-cast` | `CastFormatValidatorTest` | 6 | 0 / 0 / 0 | PASS |
| `:core-cast` | `HttpRangeParserTest` | 4 | 0 / 0 / 0 | PASS |
| `:core-cast` | `SingleFileHttpServerTest` | 9 | 0 / 0 / 0 | PASS |
| `:core-data` | `AndroidDeviceKeyStoreTest` | 12 | 0 / 0 / 0 | PASS |
| `:core-data` | `DataStoreRepositoriesTest` | 3 | 0 / 0 / 0 | PASS |
| `:core-data` | `DeviceCodecTest` | 7 | 0 / 0 / 0 | PASS |
| `:core-data` | `SettingsThemeParserTest` | 3 | 0 / 0 / 0 | PASS |
| `:core-hid` | `HidCapabilityEvaluatorTest` | 9 | 0 / 0 / 0 | PASS |
| `:core-hid` | `HidKeyMapperTest` | 7 | 0 / 0 / 0 | PASS |
| `:core-hid` | `HidReportBuilderTest` | 10 | 0 / 0 / 0 | PASS |
| `:core-tv` | `AndroidTvProtocolTest` | 13 | 0 / 0 / 0 | PASS |
| `:core-tv` | `ProtoWireTest` | 18 | 0 / 0 / 0 | PASS |
| `:core-tv` | `TvCapabilityAndControllerTest` | 6 | 0 / 0 / 0 | PASS |
| **Total** | **15 suites** | **140** | **0 / 0 / 0** | **PASS** |

### 1.2 Lint Findings Note (Non-Blocking Warnings)

- `:app` has **0 errors** and **48 warnings** (up from 42 in M2; delta is from updated `GradleDependency` notices, all non-blocking).
- Pre-existing minor cleanup items to consider during **Milestone 4 (F8 / polish / release build)**:
  - `UnusedResources`: `R.color.ic_launcher_background`, `R.string.capability_unexpected_error_reason`, `R.string.capability_unexpected_error_next_step`
  - `MonochromeLauncherIcon`: `ic_launcher.xml`, `ic_launcher_round.xml`
  - `DataExtractionRules`: `android:fullBackupContent` companion for API 29–30 (note `allowBackup="false"` is already set)
  - `ObsoleteSdkInt`: `mipmap-anydpi-v26` folder can fold into `mipmap-anydpi` (`minSdk = 29`)
  - `UnusedAttribute`: `enableOnBackInvokedCallback` (API 33+)
  - `OldTargetApi`: `targetSdk = 35`

### 1.3 Merged Manifest Audit (`app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`)

- **Confirmed present (minimal M0–M3 set):**
  - `android.permission.BLUETOOTH_CONNECT` (API 31+, requested on demand on Tablet tab)
  - `android.permission.BLUETOOTH_ADVERTISE` (API 31+, requested on demand on discoverable tap)
  - `android.permission.BLUETOOTH` & `android.permission.BLUETOOTH_ADMIN` (`maxSdkVersion="30"`)
  - `android.permission.ACCESS_NETWORK_STATE` & `android.permission.ACCESS_WIFI_STATE`
  - `android.permission.INTERNET` (local home Wi-Fi for Android TV Remote v2 ports `6466`/`6467` and Cast discovery / single-file LAN HTTP server; zero cloud endpoints)
  - `android.permission.CHANGE_WIFI_MULTICAST_STATE` (multicast lock acquired only during active NSD scan)
  - `android.permission.FOREGROUND_SERVICE` (merged transitively from `play-services-cast-framework:22.0.0` for `ReconnectionService`; PocketPilot explicitly sets `setEnableReconnectionService(false)` and `setResumeSavedSession(false)` in `PocketPilotCastOptionsProvider`)
  - `com.pocketpilot.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX signature permission)
- **Confirmed ABSENT:**
  - Storage permissions (`READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `READ_MEDIA_VIDEO`, `READ_MEDIA_IMAGES`, `READ_MEDIA_AUDIO`, `MANAGE_EXTERNAL_STORAGE`) — media selection uses the system document/photo picker only
  - `BLUETOOTH_SCAN`
  - Location permissions (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`)
  - Ad, billing/IAP, analytics, or tracking permissions (e.g., `AD_ID`, `BILLING`)
- **Cast metadata & backup hygiene:**
  - `<meta-data android:name="com.google.android.gms.cast.framework.OPTIONS_PROVIDER_CLASS_NAME" android:value="com.pocketpilot.core.cast.PocketPilotCastOptionsProvider" />` merged cleanly
  - `<queries><package android:name="com.google.android.gms.policy_cast_dynamite" /></queries>` merged from Cast SDK
  - `android:allowBackup="false"` and `android:dataExtractionRules="@xml/data_extraction_rules"` present
  - `com.google.android.gms.cast.framework.media.MediaIntentReceiver` and `ReconnectionService` both `android:exported="false"`
  - `com.pocketpilot.core.cast.SingleFileHttpServer` verified by code review: ephemeral port, `SecureRandom` 24-byte Base64URL token, constant-time `MessageDigest.isEqual` path check, rejects traversal/encoding/queries/fragments with `404`, allows `GET`/`HEAD` only (`405` otherwise), allows site-local/loopback clients only (`403` otherwise), and closes listening + active sockets on `stop()`.

### 1.4 Transitive Dependency Audit (`gradle :app:dependencies --configuration releaseRuntimeClasspath`)

- **Expected M3 Cast libraries (pinned):**
  - `com.google.android.gms:play-services-cast-framework:22.0.0` (pulls `play-services-cast:22.0.0`, `play-services-base:18.5.0`, `play-services-basement:18.4.0`, `play-services-tasks:18.2.0`, `play-services-flags:18.1.0`)
  - `androidx.mediarouter:mediarouter:1.7.0`
- **Confirmed ZERO matches for:**
  - Ads: `admob`, `ads`, `play-services-ads`
  - Billing / IAP: `billing`
  - Analytics / crash / telemetry: `analytics`, `crashlytics`, `sentry`, `amplitude`, `mixpanel`, `facebook`
  - Auth / cloud / extra HTTP clients: `auth`, `cloud`, `okhttp`, `retrofit`, `ktor`, `bouncy`
  - Firebase product SDKs: no `firebase-analytics`, `firebase-crashlytics`, `firebase-auth`, `firebase-firestore`, `firebase-messaging`, etc.
- **QA transparency note on transitive Cast SDK internals:**
  - `play-services-cast-framework:22.0.0` transitively pulls `com.google.android.datatransport:transport-api:3.0.0`, `transport-runtime:3.1.3`, `transport-backend-cct:3.1.3`, and the pure annotation/encoder libraries `com.google.firebase:firebase-encoders:17.0.0`, `firebase-encoders-proto:16.0.0`, and `firebase-encoders-json:18.0.0` (and merges `TransportBackendDiscovery`, `JobInfoSchedulerService`, and `AlarmManagerSchedulerBroadcastReceiver` into the manifest, all `exported="false"`). These are internal dependencies of the official Google Cast SDK AAR, not app-level Firebase/analytics integration. No `google-services.json` or Firebase initialization exists in PocketPilot. Worth noting in the M4 privacy/release check if desired.

### 1.5 Static Code & Logging Scan

Scanned `app/src`, `core-cast/src`, `core-data/src`, `core-hid/src`, and `core-tv/src`:
- **0 matches** for `Log.`, `Timber`, `logger`/`Logger`, `println(`, `printStackTrace(`, `System.out.`, `System.err.`, `onClick = {}`, `TODO`, `FIXME`, `NotImplementedError`.
- Confirmed zero logging of URLs, random tokens, `content://` URIs, filenames, typed text, or TV pairing codes.
- Static touch-target spot check across `CastDeviceCard.kt`, `CastMediaPickerCard.kt`, `CastNowPlayingCard.kt`, and `ScreenMirrorCard.kt`: primary buttons and action rows use `heightIn(min = 48.dp)` (media picker tiles `64.dp`, transport controls `52.dp`, disconnect icon button `size(48.dp)`).

---

## 2. Real-Device Manual Test Checklist (**ALL `NEEDS USER TEST`**)

### 2.0 Install
```bash
adb install -r /home/antigravity/PocketPilot/app/build/outputs/apk/debug/app-debug.apk
```
- [ ] **`NEEDS USER TEST`** APK installs cleanly over M2 (`versionName = 0.3.0-m3`, `versionCode = 3`) and launches without crashing.
- [ ] **`NEEDS USER TEST`** Bottom badge still reads `100% free · No ads · No subscriptions · Local only`.

### 2.1 Cast Device Discovery (Same Wi-Fi)
- [ ] **`NEEDS USER TEST`** Ensure phone and Chromecast / Android TV / Google TV are on the **same home Wi-Fi** (not guest / AP-isolated network).
- [ ] **`NEEDS USER TEST`** Open the **Cast** tab. Confirm **Local network cast readiness** shows `Ready` and the **`Local stream active` chip is HIDDEN while idle**.
- [ ] **`NEEDS USER TEST`** Tap **Scan** in the **Cast TVs** card. Confirm your TV / Chromecast appears within ~10 seconds.
- [ ] **`NEEDS USER TEST`** Tap **Connect** on your TV. Confirm status changes to `Connecting` → `Connected` (`Connected · Local Wi-Fi`), **Cast own media** card fades in smoothly, and **`Local stream active` is STILL hidden** until a file is chosen.
- [ ] **`NEEDS USER TEST`** Confirm **Stop scan** stops scanning cleanly when tapped during discovery.

### 2.2 F5 Video Casting (`MP4` H.264)
- [ ] **`NEEDS USER TEST`** Under **Cast own media**, tap **Video** and pick a local **MP4 (H.264)** file using the system picker.
- [ ] **`NEEDS USER TEST`** Confirm the TV launches the Default Media Receiver and **plays the video with audio**.
- [ ] **`NEEDS USER TEST`** Confirm the **`Local stream active` chip IS visible** while casting and **Now casting** card appears (`Loading on TV…` → `Playing`).
- [ ] **`NEEDS USER TEST`** Tap **Pause** → confirm video pauses on TV and status updates to `Paused`. Tap **Play** → confirm video resumes smoothly.
- [ ] **`NEEDS USER TEST`** Scrub the **seek slider** forward and backward → confirm TV seeks to the new position (verifies HTTP `Range` `206 Partial Content` streaming on real hardware).
- [ ] **`NEEDS USER TEST`** Tap **Stop** → confirm TV stops playback, **Now casting** card disappears, and the **`Local stream active` chip hides immediately**.
- [ ] **`NEEDS USER TEST`** (Bonus edge case) Test a short **WebM** video if available on device.

### 2.3 F5 Audio Casting (`MP3` / `M4A` / `WAV` / `FLAC`)
- [ ] **`NEEDS USER TEST`** Tap **Music** and pick an **MP3**, **M4A**, **WAV**, or **FLAC** file.
- [ ] **`NEEDS USER TEST`** Confirm audio plays on the TV, **`Local stream active`** chip is visible, and elapsed/duration text updates.
- [ ] **`NEEDS USER TEST`** Test **Pause / Play** and **seek slider** scrubbing.
- [ ] **`NEEDS USER TEST`** Tap **Stop** → confirm TV stops audio and **`Local stream active`** hides immediately.

### 2.4 F5 Photo Casting (`JPG` / `PNG` / `WebP`)
- [ ] **`NEEDS USER TEST`** Tap **Photo** and pick a **JPG**, **PNG**, or **WebP** image.
- [ ] **`NEEDS USER TEST`** Confirm the photo displays clearly on the TV and **`Local stream active`** chip is visible.
- [ ] **`NEEDS USER TEST`** Confirm the **Now casting** card shows `Showing on TV` / `Photo is displayed on TV` with **NO dead seek slider** and **NO Play/Pause button**.
- [ ] **`NEEDS USER TEST`** Tap **Stop** → confirm TV clears/stops the photo, server shuts down, and **`Local stream active`** hides immediately.

### 2.5 F5 Unsupported Formats
- [ ] **`NEEDS USER TEST`** Pick an unsupported file — e.g., **MKV**, **AVI**, **MOV**, **HEIC**, or **WMA** (try via **Video** / **Photo** / **Music** picker).
- [ ] **`NEEDS USER TEST`** Confirm PocketPilot shows a clear **`Format not supported for casting.`** error with a plain-language next step (suggesting MP4/WebM, MP3/M4A/WAV/FLAC, or JPG/PNG/WebP/GIF) — no silent failure, no crash.
- [ ] **`NEEDS USER TEST`** Confirm the **`Local stream active` chip stays HIDDEN** (local HTTP server is never started for rejected formats).

### 2.6 Security & Network Edge Cases
- [ ] **`NEEDS USER TEST`** Confirm PocketPilot **never requests any storage / Photos & videos / Music & audio permission** (check **App info → Permissions** on phone; only Nearby devices should ever appear if used on Tablet tab).
- [ ] **`NEEDS USER TEST`** While casting, note the phone's LAN IP (if checking with a laptop/tool on the same Wi-Fi); verify that after tapping **Stop** (or **Disconnect** or closing the app), the local HTTP server port is **unreachable** (connection refused).
- [ ] **`NEEDS USER TEST`** Confirm **wrong path / missing token** cannot browse other files (already covered by unit tests in `SingleFileHttpServerTest`; optionally verify via `curl http://<phone-ip>:<port>/` returning `404` while casting).
- [ ] **`NEEDS USER TEST`** Turn off **Wi-Fi** and leave **cellular data only** enabled → re-check **Cast** tab. Confirm **Local network cast readiness** shows disabled/unavailable state with clear guidance to connect to home Wi-Fi (and does not crash or spin forever).
- [ ] **`NEEDS USER TEST`** Force-stop and reopen PocketPilot after casting → confirm it does **not** auto-resume a stale Cast session or leave a background reconnection notification (`setResumeSavedSession(false)`, `setEnableReconnectionService(false)`).

### 2.7 F6 Screen Mirroring & DRM Notice
- [ ] **`NEEDS USER TEST`** On the **Cast** tab, scroll to **Screen mirroring**. Confirm the **About streaming apps** DRM notice is clearly visible without tapping anything: *"Many streaming apps block screen mirroring and show a black screen. Use that app's own Cast button."*
- [ ] **`NEEDS USER TEST`** Tap **Open screen mirroring** → confirm **one tap** opens Android's built-in **Cast / Wireless display** settings screen (or, on phones without a direct Cast settings activity, shows the warning box with the **Open Wi-Fi settings** fallback button).
- [ ] **`NEEDS USER TEST`** From Android's system Cast screen, start mirroring to a supported TV / Chromecast and verify the phone display appears on the TV.
- [ ] **`NEEDS USER TEST`** (Optional verification of PRD limit) Confirm DRM-protected streaming apps show black screen as expected and PocketPilot makes no attempt to bypass it.

### 2.8 Accessibility, Large Text & Themes
- [ ] **`NEEDS USER TEST`** Confirm all interactive Cast buttons, media picker tiles, and the seek slider meet **≥ 48 dp** touch targets and feel comfortable to tap one-handed (no accidental Stop/Disconnect taps).
- [ ] **`NEEDS USER TEST`** Enable **TalkBack** and sweep through **Cast TVs**, **Cast own media**, **Now casting** (video/audio & photo states), and **Screen mirroring**. Confirm meaningful labels for `Local stream active`, `Photo`/`Video`/`Music`, `Seek playback position`, elapsed/duration announcement, `Play`/`Pause`/`Stop`, and `Open screen mirroring`.
- [ ] **`NEEDS USER TEST`** Test **largest system font scale** (Settings → Display → Font size / Display size) — confirm no clipping, overlap, or hidden buttons on **Cast**, **Now casting**, or **Screen mirroring** cards.
- [ ] **`NEEDS USER TEST`** Switch between **Dark**, **Light**, and **Follow system** themes — confirm readable contrast on badges, `Local stream active` chip, error banner, and **About streaming apps** DRM notice.

### 2.9 Quick Regression Spot-Check (M1/M2)
- [ ] **`NEEDS USER TEST`** **Tablet tab:** Quick Bluetooth HID typing/touchpad sanity check still works (if paired).
- [ ] **`NEEDS USER TEST`** **TV tab:** Quick D-pad / Volume / Type to TV sanity check still works over Wi-Fi (if paired).
- [ ] **`NEEDS USER TEST`** Run a 30-minute combined session (TV remote + casting a video) — confirm **no crashes** and no ANRs.

---

## 3. Bug Report Template (before Milestone 4)

Milestone 4 covers **F8 error audit, polish, accessibility, and release build**. Please share any failures or UX rough edges using this template:

```text
Phone model / Android version:
TV or Chromecast model / Android TV or Google TV version:
Network setup (same router Wi-Fi / mesh / 2.4 vs 5 GHz / guest?):
Checklist item that failed (e.g. 2.2 Video seek):
Media file type / codec / approx size (if F5):
What happened (and exact error text shown on phone or TV):
Did "Local stream active" hide immediately after Stop? Yes / No
Steps to reproduce:
Severity (Blocker / Major / Minor / Polish):
Ready for Milestone 4 (F8 error audit, polish, accessibility, release build)? Yes / No
```
