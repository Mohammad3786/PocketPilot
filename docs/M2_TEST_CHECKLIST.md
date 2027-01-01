# PocketPilot — Milestone 2 QA Audit & Real-Device Test Checklist

- **Version:** `0.2.0-m2` (`versionCode = 2`)
- **Commit audited:** `feat/m2-tv-ui` merged onto `main`
- **APK:** `app/build/outputs/apk/debug/app-debug.apk` (`~59M`, SHA-256 `1b2a0cff20e42a166d8f05e3b0f42fb73d4a5338f0b6c61e7880b43ad0977a03`)
- **Status summary:**
  - Automated unit tests: **PASS (116/116)**
  - Android Lint (`:app:lintDebug`): **PASS (0 errors, 42 warnings)**
  - Dependency & privacy audit: **PASS (zero ad, billing, analytics, cloud, auth, HTTP, or BouncyCastle SDKs)**
  - Merged manifest audit: **PASS (LAN-only `INTERNET` and `CHANGE_WIFI_MULTICAST_STATE` added for TV Remote v2; no location or `BLUETOOTH_SCAN`)**
  - Static logging & Rule 2 scan: **PASS (0 matches for `Log.`, `println(`, `onClick = {}`, `TODO`, `FIXME`)**
  - Real-device verification (phone + Android TV / Google TV): **`NEEDS USER TEST`**

> **Rule 4 reminder:** Nothing requiring real hardware is marked done below. Every physical phone/TV/tablet test is marked **`NEEDS USER TEST`**. Also confirm prior **M0/M1** checks from [M1_TEST_CHECKLIST.md](M1_TEST_CHECKLIST.md) if you have not tested them yet.

---

## 1. Automated Verification Summary

### 1.1 Unit Tests (`gradle :app:lintDebug testDebugUnitTest :app:assembleDebug --console=plain`)

Result: **`BUILD SUCCESSFUL in 50s`** — **116 passed, 0 failed, 0 errors, 0 skipped** (12 suites).

| Module | Suite | Tests | Result |
| --- | --- | ---: | --- |
| `:app` | `MainViewModelTest` | 21 | PASS |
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
| **Total** | **12 suites** | **116** | **PASS** |

### 1.2 Android Lint

- `:app:lintDebug`: **0 errors, 42 warnings**
- `:core-data`, `:core-tv`, `:core-cast`: **0 errors, 0 warnings**
- `:core-hid`: **0 errors, 1 pre-existing guarded `InlinedApi` warning**

### 1.3 Merged Manifest Permissions (`app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`)

- **Present (minimal M0–M2 set):**
  - `android.permission.BLUETOOTH_CONNECT` (API 31+, requested on demand on Tablet tab)
  - `android.permission.BLUETOOTH_ADVERTISE` (API 31+, requested on demand on discoverable tap)
  - `android.permission.BLUETOOTH` & `BLUETOOTH_ADMIN` (`maxSdkVersion="30"`)
  - `android.permission.ACCESS_NETWORK_STATE` & `ACCESS_WIFI_STATE`
  - `android.permission.INTERNET` (added in `:core-tv` for **local home Wi-Fi** TCP/TLS ports `6466`/`6467` only; zero cloud endpoints)
  - `android.permission.CHANGE_WIFI_MULTICAST_STATE` (multicast lock acquired only during active NSD scan and released immediately on stop)
  - `com.pocketpilot.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX internal)
- **Absent:** `BLUETOOTH_SCAN`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, ad/billing/analytics permissions.
- **Backup/transfer:** `android:allowBackup="false"`, `android:dataExtractionRules="@xml/data_extraction_rules"` (excludes all domains).

### 1.4 Dependency & Static Code Audit

- `releaseRuntimeClasspath` grep for `admob|ads|billing|play-services|firebase|analytics|crashlytics|sentry|amplitude|mixpanel|facebook|okhttp|retrofit|ktor|bouncy`: **0 matches** (`DEPS CLEAN`).
- Static scan across `app/src`, `core-data/src`, `core-hid/src`, `core-tv/src`, `core-cast/src`: **0 matches** for `Log.`, `println(`, `printStackTrace(`, `System.out.`, `System.err.`, `onClick = {}`, `TODO`, `FIXME`, `NotImplementedError`.
- Security note: Private RSA key stays inside `AndroidKeyStore`; only public SHA-256 TV cert fingerprints are pinned for constant-time `MessageDigest.isEqual` verification. Pairing codes and typed text are never logged.

---

## 2. Notes & Process Transparency

- The UI/UX subagent authored all 15 files on `feat/m2-tv-ui` and hit a quota limit before running the final report; the **Lead Architect** ran the full build/lint/test suite, static privacy/Rule 2 audit, dependency audit, spot-checked `TvRemotePanel.kt` / `TvPairingDialog.kt`, committed & merged `feat/m2-tv-ui`, and completed this QA checklist.
- Unofficial protocol risk (PRD/TRD): Android TV Remote Protocol v2 field numbers are reverse-engineered from Google TV; real-TV verification below is essential before starting Milestone 3.

---

## 3. Real-Device Manual Test Checklist (**ALL `NEEDS USER TEST`**)

### 3.0 Install
```bash
adb install -r /home/antigravity/PocketPilot/app/build/outputs/apk/debug/app-debug.apk
```
- [ ] **`NEEDS USER TEST`** App installs cleanly over M0/M1 (version `0.2.0-m2`) and launches without crashing.

### 3.1 TV Discovery & Pairing (F7)
- [ ] **`NEEDS USER TEST`** Put phone and Android TV / Google TV on the **same home Wi-Fi** (not guest / AP-isolated network).
- [ ] **`NEEDS USER TEST`** Open **TV** tab → tap **Scan for TVs**. Confirm your TV appears in under ~10 seconds (if mDNS is blocked, test **Add TV by IP** with the TV's LAN IP from TV Wi-Fi settings).
- [ ] **`NEEDS USER TEST`** Tap **Pair** → confirm TV displays a **6-character hex pairing code** and PocketPilot shows the pairing dialog.
- [ ] **`NEEDS USER TEST`** Enter an **incorrect** 6-char code first → confirm plain-language error appears without crashing or freezing.
- [ ] **`NEEDS USER TEST`** Enter the **correct** 6-char code → confirm pairing succeeds in **under 2 minutes** (PRD success measure), TV saves automatically, and connects to remote control mode.

### 3.2 TV Remote Control (F3)
- [ ] **`NEEDS USER TEST`** D-pad **Up / Down / Left / Right** and **OK** respond smoothly (**< 100 ms** feel on home Wi-Fi).
- [ ] **`NEEDS USER TEST`** **Back** and **Home** work reliably.
- [ ] **`NEEDS USER TEST`** **Volume Up / Down** and **Mute** work; check whether live volume readout updates if your TV reports it.
- [ ] **`NEEDS USER TEST`** **Power** puts the TV into standby (note: waking from deep sleep depends on TV network standby settings).
- [ ] **`NEEDS USER TEST`** Leave app idle for > 30 seconds → confirm connection stays alive (ping/pong handling).

### 3.3 TV Typing (F4)
- [ ] **`NEEDS USER TEST`** Open a search field on the TV (e.g., YouTube or Play Store search). Confirm active text field indicator behaves cleanly if reported by TV.
- [ ] **`NEEDS USER TEST`** Type text in PocketPilot → tap **Send** → confirm exact text appears in the TV search box and phone field clears on success.
- [ ] **`NEEDS USER TEST`** Test **Enter** and **Backspace** buttons.

### 3.4 Save, Rename, Forget & Reconnect (F7)
- [ ] **`NEEDS USER TEST`** Open top **Device Picker** → confirm saved TV appears → **Rename** it (try blank name first to confirm rejection) → confirm custom name appears on TV banner & picker pill.
- [ ] **`NEEDS USER TEST`** Close/reopen app → confirm TV attempts one-shot auto-reconnect within **5 seconds** (PRD success measure).
- [ ] **`NEEDS USER TEST`** Toggle phone Wi-Fi off/on → confirm `Reconnecting` banner appears and recovers when Wi-Fi returns.
- [ ] **`NEEDS USER TEST`** Remove **PocketPilot** from TV **Settings → Remotes & accessories** → confirm app surfaces **Needs pairing** with a **Re-pair** button instead of looping silently.
- [ ] **`NEEDS USER TEST`** Test **Forget** in Device Picker → confirm confirmation dialog removes saved TV metadata and pinned fingerprint.

### 3.5 Regressions, Accessibility & Rule 2
- [ ] **`NEEDS USER TEST`** **Tablet tab (M1 polish):** If paired, confirm `ConnectedTabletBanner` shows custom renamed name (`M1-OBS-02`).
- [ ] **`NEEDS USER TEST`** **Cast tab (Rule 2):** Confirm **no dead/fake Cast or mirroring buttons** exist yet (unlocks in Milestone 3).
- [ ] **`NEEDS USER TEST`** **Dark/Light/System themes**, **largest system font scale** (no clipping on D-pad/typing panels), and **TalkBack** labels across all TV controls.

---

## 4. Bug Report Template (before Milestone 3)

```text
Phone model / Android version:
TV model / Android TV or Google TV version:
Network setup (same router Wi-Fi / mesh / guest?):
Checklist item that failed:
What happened (and any error text shown):
Steps to reproduce:
Ready for Milestone 3 (Cast & system screen mirroring)? Yes / No
```
