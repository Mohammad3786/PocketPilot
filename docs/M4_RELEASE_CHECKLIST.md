# PocketPilot v1.0.0 — Milestone 4 Final QA Audit & Release Checklist

- **Release version:** `1.0.0` (`versionCode = 4`)
- **Commit base:** `feat/m4-polish` + `feat/m4-release` merged onto `main`
- **Cost & privacy commitment:** **100% free** — no ads, no subscriptions, no in-app purchases, no accounts, no analytics/telemetry, no cloud server.
- **Automated status:** **PASS**
  - Unit tests: **141/141 passed** across 15 suites (`0` failed, `0` errors, `0` skipped)
  - Android Lint (`:app:lintDebug`): **0 errors, 42 warnings** (`0` `UnusedResources`, `0` `MonochromeLauncherIcon`, `0` `DataExtractionRules`, `0` `PrivateResource`, `0` `StringFormatInvalid`)
  - R8 release build (`:app:assembleRelease` + `lintVitalRelease`): **PASS**
  - Static logging & dead-handler audit: **PASS (0 matches)**
  - Merged release manifest & dependency audit: **PASS**
- **Real-device verification:** **`NEEDS USER TEST`** (all hardware & PRD success-measure checks below require physical Android phone + tablet + Android TV / Google TV)

---

## 1. Final Automated Build & Artifact Summary

| Artifact | Path | Size | SHA-256 |
| --- | --- | ---: | --- |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | `64 MB` | `68125aa9154076701561740cc41e60cf62ee0fcd693c00125a5e34ef63cbc460` |
| **Release APK (R8 minified + resource shrunk, unsigned)** | `app/build/outputs/apk/release/app-release-unsigned.apk` | **`4.6 MB`** (`~93%` smaller!) | `ff27db71370d858f5beca4d1215c6c7fdbdd7f87f4f96421ba5e0b5814b8faf8` |

### 1.1 Unit Tests (`141/141 passed`)

| Module | Suite | Tests | Result |
| --- | --- | ---: | --- |
| `:app` | `MainViewModelTest` | 27 | PASS |
| `:core-data` | `AndroidDeviceKeyStoreTest` | 12 | PASS |
| `:core-data` | `DataStoreRepositoriesTest` | 3 | PASS |
| `:core-data` | `DeviceCodecTest` | 7 | PASS |
| `:core-data` | `SettingsThemeParserTest` | 3 | PASS |
| `:core-hid` | `HidCapabilityEvaluatorTest` | 9 | PASS |
| `:core-hid` | `HidKeyMapperTest` | 7 | PASS |
| `:core-hid` | `HidReportBuilderTest` | 10 | PASS |
| `:core-tv` | `AndroidTvProtocolTest` | 13 | PASS |
| `:core-tv` | `ProtoWireTest` | 18 | PASS |
| `:core-tv` | `TvCapabilityAndControllerTest` | 6 | PASS |
| `:core-cast` | `CastCapabilityAndControllerTest` | 7 | PASS |
| `:core-cast` | `CastFormatValidatorTest` | 6 | PASS |
| `:core-cast` | `HttpRangeParserTest` | 4 | PASS |
| `:core-cast` | `SingleFileHttpServerTest` | 9 | PASS |
| **Total** | **15 suites** | **141** | **PASS** |

### 1.2 Lint & Code Quality

- `:app:lintDebug`: **0 errors, 42 warnings** (`GradleDependency`: 33, `AndroidGradlePluginVersion`: 6, `ObsoleteSdkInt`: 1, `OldTargetApi`: 1, `UnusedAttribute`: 1).
- All M0–M3 resource/privacy/a11y warnings cleared (`UnusedResources`, `MonochromeLauncherIcon`, `DataExtractionRules`, `PrivateResource`, `StringFormatInvalid` all **0**).
- Static scan across all 5 modules (`*/src`): **0** matches for `Log.`, `println(`, `printStackTrace(`, `System.out.`, `System.err.`, `onClick = {}`, `TODO`, `FIXME`, `NotImplementedError`.

### 1.3 Merged Release Manifest & Dependency Privacy Audit

- **Present permissions (minimal):** `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`, legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` (`<=30`), `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `INTERNET` (LAN-only TV Remote v2 + Cast/HTTP server), `CHANGE_WIFI_MULTICAST_STATE` (NSD scan only), transitive `FOREGROUND_SERVICE` (from `play-services-cast-framework:22.0.0` while reconnection service is explicitly disabled), and AndroidX `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Absent:** zero storage permissions, zero `BLUETOOTH_SCAN`, zero location permissions, zero ad/billing/analytics permissions.
- **Backup & transfer:** `android:allowBackup="false"`, `android:dataExtractionRules="@xml/data_extraction_rules"`, and `android:fullBackupContent="@xml/backup_rules"` (excludes `root`, `file`, `database`, `sharedpref`, `external`).
- **Keep rules:** `:core-cast/consumer-rules.pro` keeps `PocketPilotCastOptionsProvider`; `app/proguard-rules.pro` keeps `SourceFile,LineNumberTable` only for readable local crash traces (no PII).
- **Dependencies (`releaseRuntimeClasspath`):** zero ad (`admob`/`play-services-ads`), billing/IAP, analytics, crash-reporting, auth, HTTP client, or BouncyCastle SDKs. *(Transitive `datatransport` + pure `firebase-encoders` annotations come from official `play-services-cast-framework:22.0.0`; no `google-services.json` or Firebase product SDKs exist.)*

---

## 2. M4 Changes Shipped on `feat/m4-polish`

- **F8 plain-language error polish:** Audited all error paths across `:app` (`MainViewModel`, `AddTvByIpDialog`, `TvConnectionCard`, `TvPairingDialog`, `CapabilityCard`, `TabletHidStatusCard`, `CastDeviceCard`, `CastMediaPickerCard`, `CastScreen`, `TabletScreen`, `DevicePickerSheet`), ensuring no raw `e.message` or technical leakage. Removed duplicate unused error strings.
- **Accessibility & UI polish:** Confirmed `>= 48.dp` touch targets, `contentDescription` on icon-only actions, `heading()` semantics, `LiveRegionMode.Polite` on error/feedback banners, scrollable columns for large font sizes, and added Android 13+ monochrome adaptive launcher icon (`ic_launcher_monochrome.xml`).
- **Privacy backup coverage:** Added `res/xml/backup_rules.xml` (`android:fullBackupContent`) alongside `res/xml/data_extraction_rules.xml` for full API 29–35 coverage. Updated `AndroidManifest.xml` header comment accurately.
- **Release config:** Bumped `versionCode = 4`, `versionName = "1.0.0"`, added minimal `app/proguard-rules.pro`, verified `minifyReleaseWithR8` + `shrinkReleaseRes` pass cleanly.

---

## 3. PRD Success Measures & Real-Device Sign-Off (**ALL `NEEDS USER TEST`**)

Before calling PocketPilot v1.0.0 ready for daily home use, sign `app-release-unsigned.apk` with your own local keystore (see [README.md](../README.md)) and test the **release** build (not just debug — this verifies R8 keep rules on real hardware!).

### 3.1 PRD Success Measures

- [ ] **`NEEDS USER TEST`** **First pairing under 2 minutes:** Time Bluetooth tablet pairing (`Tablet` tab → discoverable → pair) and Android TV pairing (`TV` tab → scan/IP → 6-char hex code). Both complete in `< 2 min`.
- [ ] **`NEEDS USER TEST`** **Instant feel (< 100 ms on home Wi-Fi):** Rapid D-pad, OK, Back, Home, Volume presses on the TV feel instant with zero noticeable lag.
- [ ] **`NEEDS USER TEST`** **Reconnect within 5 seconds after reopening:** Force-close PocketPilot, reopen on home Wi-Fi, confirm paired TV reconnects within `5 s` (and paired tablet reconnects cleanly via Device Picker / Bluetooth).
- [ ] **`NEEDS USER TEST`** **No crashes in a 30-minute session:** Use Tablet keyboard/touchpad, TV remote/typing, and Cast video/audio/photo playback + screen mirroring shortcut over a continuous 30-minute home session with zero crashes or ANRs.

### 3.2 End-to-End Release Build (R8) Smoke Tests

- [ ] **`NEEDS USER TEST`** R8 Cast initialization works (`PocketPilotCastOptionsProvider` kept properly — no `ClassNotFoundException` on Cast tab!).
- [ ] **`NEEDS USER TEST`** R8 Android Keystore + mTLS pairing works with your TV.
- [ ] **`NEEDS USER TEST`** R8 DataStore persistence works (theme mode + saved devices survive app restart).
- [ ] **`NEEDS USER TEST`** Every feature **F1–F8** passes end-to-end (see [M1](M1_TEST_CHECKLIST.md), [M2](M2_TEST_CHECKLIST.md), and [M3](M3_TEST_CHECKLIST.md) checklists for step-by-step details).
- [ ] **`NEEDS USER TEST`** Monochrome themed icon looks crisp on Android 13+ launcher (if applicable).
- [ ] **`NEEDS USER TEST`** Dark/Light/System themes, largest system font size (no clipping), and TalkBack navigation pass on all 3 tabs.
- [ ] **`NEEDS USER TEST`** Streaming-app DRM notice visible on Cast tab; unsupported media shows `"Format not supported"` cleanly and local stream server stays stopped.
