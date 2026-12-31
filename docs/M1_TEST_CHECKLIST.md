# PocketPilot — Milestone 1 (M1) QA Report & Device Test Checklist

- **Branch:** `test/m1-qa` (branched from `main` at `a8ba433`)
- **App version:** `0.1.0-m0` (`versionCode = 1`, `minSdk = 29` / Android 10, `targetSdk = 35` / Android 15) — see [`M1-OBS-01`](#2-audit-findings--observations)
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
  - **Size:** `60,510,123` bytes (~57.7 MiB)
  - **Timestamp:** `2026-12-31 13:31:35.823183472 +0000` (UTC)
  - **SHA-256:** `4fb33d3239e18dab3c3875822f5ec311adc259064e6ff585651eadbdf797fc28`
- **Scope:** F1 Keyboard, F2 Touchpad, F7 Tablet device management, M0 follow-up fixes (`BUG-02`, `BUG-05`–`BUG-08`), and Lead 2-finger natural scroll sign fix (`0b79812`).
- **Overall M1 status:**
  - Build & Lint (`:app:lintDebug testDebugUnitTest :app:assembleDebug`): **PASS**
  - Automated unit tests: **PASS (67/67 across 5 modules)**
  - Dependency & merged manifest privacy audits: **PASS**
  - Static logging, dead-handler & Rule 2 audits: **PASS**
  - Real-device verification (phone + tablet): **`NEEDS USER TEST`** (not yet run on physical Android hardware)

> **Rule 4 reminder:** Nothing requiring real Android phone + tablet hardware is marked done below. Every manual check is explicitly marked **`NEEDS USER TEST`**. Move to Milestone 2 only after real-device testing completes, blocking issues are resolved, and you share your **TV model number**.

---

## 1. Automated Verification Summary

Command run from `/home/antigravity/PocketPilot`:
```bash
gradle :app:lintDebug testDebugUnitTest :app:assembleDebug --console=plain
```
Result: **`BUILD SUCCESSFUL in 25s`** (`259 actionable tasks: 17 executed, 242 up-to-date`).

### 1.1 Unit Tests (`*/build/test-results/testDebugUnitTest/TEST-*.xml`)

Result: **PASS** — **67 tests, 0 failures, 0 errors, 0 skipped** (10 suites across 5 modules).

| Module | Test Suite | Tests | Failures | Errors | Skipped | Time |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `:app` | `com.pocketpilot.app.MainViewModelTest` | 12 | 0 | 0 | 0 | 0.627 s |
| `:core-data` | `com.pocketpilot.core.data.AndroidDeviceKeyStoreTest` | 3 | 0 | 0 | 0 | 0.063 s |
| `:core-data` | `com.pocketpilot.core.data.DataStoreRepositoriesTest` | 3 | 0 | 0 | 0 | 0.546 s |
| `:core-data` | `com.pocketpilot.core.data.DeviceCodecTest` | 7 | 0 | 0 | 0 | 0.014 s |
| `:core-data` | `com.pocketpilot.core.data.SettingsThemeParserTest` | 3 | 0 | 0 | 0 | 0.002 s |
| `:core-hid` | `com.pocketpilot.core.hid.HidCapabilityEvaluatorTest` | 9 | 0 | 0 | 0 | 0.068 s |
| `:core-hid` | `com.pocketpilot.core.hid.HidKeyMapperTest` | 7 | 0 | 0 | 0 | 0.128 s |
| `:core-hid` | `com.pocketpilot.core.hid.HidReportBuilderTest` | 10 | 0 | 0 | 0 | 0.048 s |
| `:core-tv` | `com.pocketpilot.core.tv.TvCapabilityAndControllerTest` | 6 | 0 | 0 | 0 | 0.303 s |
| `:core-cast` | `com.pocketpilot.core.cast.CastCapabilityAndControllerTest` | 7 | 0 | 0 | 0 | 0.282 s |
| **Total** | **10 suites across 5 modules** | **67** | **0** | **0** | **0** | **2.081 s** |

### 1.2 Android Lint (`*/build/reports/lint-results-debug.xml`)

Result: **PASS** — **0 errors, 43 warnings total** across all 5 modules.

| Module | Errors | Warnings | Breakdown |
| --- | ---: | ---: | --- |
| `:app` | 0 | 42 | `GradleDependency` (27), `AndroidGradlePluginVersion` (6), `UnusedResources` (3: `R.color.ic_launcher_background`, `R.string.capability_unexpected_error_reason`, `R.string.capability_unexpected_error_next_step`), `MonochromeLauncherIcon` (2), `DataExtractionRules` (1), `ObsoleteSdkInt` (1), `OldTargetApi` (1), `UnusedAttribute` (1: `enableOnBackInvokedCallback`) |
| `:core-hid` | 0 | 1 | `InlinedApi` (1: `Manifest.permission#BLUETOOTH_CONNECT` in `AndroidHidCapabilityChecker.kt:44`, guarded for API 31+) |
| `:core-data` | 0 | 0 | No issues found |
| `:core-tv` | 0 | 0 | No issues found |
| `:core-cast` | 0 | 0 | No issues found |

### 1.3 Merged Manifest Permission & Backup Audit

Inspected: `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml` (plus all 5 module source manifests).

Result: **PASS**

| Check | Status | Details |
| --- | --- | --- |
| `android.permission.INTERNET` | **PASS (absent)** | Not declared anywhere |
| `android.permission.BLUETOOTH_SCAN` | **PASS (absent)** | Not declared anywhere |
| `android.permission.ACCESS_FINE_LOCATION` / `COARSE_LOCATION` | **PASS (absent)** | Not declared anywhere |
| Ad / billing / analytics / telemetry permissions | **PASS (absent)** | None present |
| `android:allowBackup="false"` | **PASS** | Set on `<application>` (line 32) |
| `android:dataExtractionRules` | **PASS** | Set to `@xml/data_extraction_rules` (line 34); excludes `root`, `file`, `database`, `sharedpref`, `external` from both `<cloud-backup>` and `<device-transfer>` |

**Permissions present in merged debug manifest:**

| Permission | Scope | Source Module | Reason |
| --- | --- | --- | --- |
| `android.permission.BLUETOOTH_CONNECT` | Runtime (API 31+) | `:core-hid` | Bluetooth HID state, bonded devices, connect, send reports |
| `android.permission.BLUETOOTH_ADVERTISE` | Runtime (API 31+) | `:core-hid` | Requested only when user taps **Make phone discoverable (2 min)** |
| `android.permission.BLUETOOTH` (`maxSdkVersion="30"`) | Legacy (API 29–30) | `:core-hid` | Bluetooth access on Android 10–11 |
| `android.permission.BLUETOOTH_ADMIN` (`maxSdkVersion="30"`) | Legacy (API 29–30) | `:core-hid` | Discoverable prompt on Android 10–11 |
| `android.permission.ACCESS_NETWORK_STATE` | Normal | `:core-tv`, `:core-cast` | Read-only active network check |
| `android.permission.ACCESS_WIFI_STATE` | Normal | `:core-tv`, `:core-cast` | Read-only Wi-Fi transport check |
| `com.pocketpilot.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Signature (auto) | AndroidX Core | Standard internal receiver protection |

### 1.4 Dependency Audit (`gradle :app:dependencies --configuration releaseRuntimeClasspath`)

Result: **PASS**

- Scanned **317 distinct resolved/constrained coordinates** across the `releaseRuntimeClasspath` tree.
- **Ad SDKs:** None
- **Billing / subscription / IAP SDKs:** None
- **Analytics / telemetry / crash-reporting SDKs:** None
- **Cloud / auth / Play Services / Firebase SDKs:** None
- **HTTP client SDKs (`okhttp`, `retrofit`, `ktor`, `volley`, `apollo`):** None
- **Only third-party runtime families:** AndroidX, Kotlin stdlib / `kotlinx-coroutines` / `kotlinx-serialization-core` (transitive from Navigation), Dagger/Hilt (`2.53.1`), Okio (`3.4.0`, transitive from DataStore), and standard annotation/futures libs (`jsr305`, `listenablefuture`, `javax.inject`, `jakarta.inject`, `annotations`, `jspecify`).

### 1.5 Static Code, Logging & Rule 2 Audit

Scanned: `app/src`, `core-data/src`, `core-hid/src`, `core-tv/src`, `core-cast/src`.

| Check | Status | Details |
| --- | --- | --- |
| `Log.`, `println(`, `printStackTrace(`, `System.out.`, `System.err.` | **PASS (0 matches)** | No logging anywhere; typed text, keystrokes, shortcuts, and raw HID report bytes are never logged |
| `onClick = {}`, `TODO`, `FIXME`, `NotImplementedError` | **PASS (0 matches)** | No empty click handlers or unfinished stubs |
| TV screen (M2) Rule 2 check | **PASS** | `TvScreen.kt` renders only `ScreenHeader`, `CapabilityCard` (Wi-Fi & TV discovery), and `ConnectionEmptyState` — **zero** fake F3/F4 remote or typing buttons |
| Cast screen (M3) Rule 2 check | **PASS** | `CastScreen.kt` renders only `ScreenHeader`, `CapabilityCard` (Local network cast readiness), `ConnectionEmptyState`, and the streaming-app DRM notice — **zero** fake F5/F6 media/mirroring buttons |
| Lead scroll fix (`0b79812`) | **PASS (static)** | `TabletTouchpadPanel.kt:184-185` passes `steps` (`deltaY < 0` when fingers move up → negative wheel report → page scrolls down), matching `Scroll ↑` (`+2`) and `Scroll ↓` (`-2`). Confirm direction on real tablet in Section 3.4 |

### 1.6 M0 Follow-Up Fix Verification (Static)

| ID | Status (Code) | Verification |
| --- | --- | --- |
| **BUG-02** | Fixed (code) — `NEEDS USER TEST` | `TabletScreen.kt:188-194, 268-273, 346-401` detects permanent denial via `!shouldShowRequestPermissionRationale(...)`, swaps copy to `permission_bt_permanently_denied_note`, and shows **Open app settings** (`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`) on both temporary and permanent denial |
| **BUG-05** | Fixed (code) | `MainViewModel.kt:553-566` no longer surfaces raw `e.message`; always returns plain-language `DEFAULT_ERROR_REASON` / `DEFAULT_ERROR_NEXT_STEP` |
| **BUG-06** | Fixed (code) | `MainViewModel.kt:555` executes capability checks on `withContext(ioDispatcher)` (`Dispatchers.IO`) |
| **BUG-07** | Fixed (code) — `NEEDS USER TEST` | `PocketPilotRoot.kt:90-97` triggers `onResumeRefresh()` (`refreshCapabilities()` + `refreshBondedDevices()`) via `LifecycleEventEffect(Lifecycle.Event.ON_RESUME)` after first resume |
| **BUG-08** | Fixed (code) — `NEEDS USER TEST` | `DevicePickerSheet.kt:139` adds `Modifier.selectableGroup()` to the saved devices column |

---

## 2. Audit Findings & Observations

No build, lint, security, or privacy blockers were found. Minor non-blocking items noted during M1 QA:

| ID | Severity | Status | Location | Observation & Recommendation |
| --- | --- | --- | --- | --- |
| **M1-OBS-01** | Low (Versioning) | Open | `app/build.gradle.kts:18` | `versionName` is still `"0.1.0-m0"`. Bump to `"0.2.0-m1"` (or next milestone version) when convenient. |
| **M1-OBS-02** | Low (UX / Custom Name) | Open | `app/src/main/java/com/pocketpilot/app/ui/screens/TabletScreen.kt:213-216` | After renaming a saved tablet in the Device Picker sheet, the top bar pill and picker sheet show the custom name, but `ConnectedTabletBanner` displays `hidState.deviceName` (raw Bluetooth device name) instead of the saved custom name. |
| **M1-OBS-03** | Low (UX / Cross-tab feedback) | Open | `app/src/main/java/com/pocketpilot/app/ui/MainViewModel.kt:276-293` | If the user opens the Device Picker sheet while on the **TV** or **Cast** tab and taps **Connect** on a saved tablet while HID service is `Idle`, the sheet closes and posts `HID_START_FIRST_MESSAGE` to `tabletFeedback`, which is only rendered on the **Tablet** tab. |
| **M1-OBS-04** | Low (F7 Auto-reconnect) | Note | `app/src/main/java/com/pocketpilot/app/ui/MainViewModel.kt` | Reconnect is currently **manual** (tap **Start keyboard & touchpad** → **Connect**). There is no automatic reconnect on cold app launch yet; PRD success measure *"Reconnects within 5 seconds after reopening"* should be tracked during M1/M4 review. |
| **M1-OBS-05** | Info (Copy / Unused strings / Lint) | Open | `app/src/main/res/values/strings.xml`, `app/src/main/AndroidManifest.xml:5-6` | (a) `R.string.capability_unexpected_error_reason` / `next_step` remain unused because `MainViewModel.kt` uses companion string constants (2 `UnusedResources` warnings); M1 feedback messages are also hardcoded English strings rather than `strings.xml`. (b) `TvScreen` / `CastScreen` body copy still references *"Milestone 0"*. (c) `app/src/main/AndroidManifest.xml` header comment omits `BLUETOOTH_ADVERTISE` and `BLUETOOTH_ADMIN (<=30)` declared by `:core-hid`. (d) `DataExtractionRules` lint warning persists because `minSdk = 29` and `android:fullBackupContent` is not set alongside `dataExtractionRules` (`allowBackup="false"` covers API 29–30). |
| **M1-OBS-06** | Info (APK size) | Noted | `app/build/outputs/apk/debug/app-debug.apk` | Debug APK is ~57.7 MiB (`60,510,123` bytes) due to unminified Compose + `material-icons-extended`. Release build enables R8 minify + resource shrinking (verify in M4). |

---

## 3. Real-Device Manual Test Checklist

> **Every item below is `NEEDS USER TEST`.** Test with your physical **Android phone (Android 10+ / API 29+)** and **Android tablet**. Keep the tablet unlocked and nearby on the Bluetooth/notes/browser screen during input tests. Record phone + tablet models, Android versions, and results in [Section 4](#4-bug-report-template-reply-before-milestone-2).

### 3.0 Install Debug Build — `NEEDS USER TEST`

- [ ] Connect your phone via USB debugging and install the M1 debug APK:
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```
  Confirm output prints `Success`.
- [ ] Launch PocketPilot from the app drawer (or `adb shell am start -n com.pocketpilot.app/.MainActivity`).
- [ ] Confirm Android does **not** prompt for Internet, Location, Storage, Contacts, or Bluetooth permissions automatically on install or launch.

### 3.1 Bluetooth Permissions & Recovery (`BUG-02`, `BUG-07`) — `NEEDS USER TEST`

> *Tip:* For a clean first-time permission test on Android 12+ (API 31+), go to **Settings → Apps → PocketPilot → Permissions** and reset **Nearby devices** to **Don't allow** (or uninstall & reinstall before running `adb install`).

- [ ] **First prompt (API 31+):** Open the **Tablet** tab. Confirm the card shows **Permission needed** and a **Grant Bluetooth access** button (no surprise popup before tapping).
- [ ] **Deny once (API 31+):** Tap **Grant Bluetooth access** → **Don't allow**. Confirm amber banner displays with *"Bluetooth permission was not granted..."* **and** an **Open app settings** button.
- [ ] **Deny twice / permanent denial (`BUG-02`, API 31+):** Tap **Grant Bluetooth access** → **Don't allow** again. Confirm banner switches to *"Bluetooth permission is blocked. Open app settings, allow Nearby devices, then return here."* with the **Open app settings** button.
- [ ] **Settings recovery + `ON_RESUME` refresh (`BUG-02` + `BUG-07`):** Tap **Open app settings** → confirm Android opens PocketPilot's App Info screen → **Permissions → Nearby devices → Allow** → press **Back** to return to PocketPilot. Confirm status **automatically refreshes** to **Ready** (or **Turned off** if Bluetooth is off) **without** tapping **Re-check**.
- [ ] **`ON_RESUME` Bluetooth toggle (`BUG-07`):** Turn Bluetooth **OFF** in Quick Settings/System Settings, return to PocketPilot → confirm card auto-refreshes to **Turned off**. Turn Bluetooth **ON**, return → confirm card auto-refreshes to **Ready**.
- [ ] **`BLUETOOTH_ADVERTISE` prompt (API 31+):** On the **Tablet** tab, tap **Make phone discoverable (2 min)**.
  - [ ] Confirm Android prompts for Nearby devices / discoverable permission if not yet granted.
  - [ ] Test **Deny**: confirm warning banner *"Discoverable permission was denied. Allow Nearby devices advertising to pair your tablet."* appears with no crash.
  - [ ] Tap again and **Allow**: confirm the system **"Allow Bluetooth to be visible for 120 seconds"** prompt opens.

### 3.2 First-Time Pairing with Tablet (< 2 minutes) — `NEEDS USER TEST`

- [ ] Start a stopwatch.
- [ ] On the phone's **Tablet** tab, tap **Start keyboard & touchpad**. Confirm status transitions **Starting** → **Ready** (if **Unavailable** appears, record phone model & exact reason/next-step — some OEM ROMs disable Bluetooth HID Device profile).
- [ ] Tap **Make phone discoverable (2 min)** → **Allow**.
- [ ] On the **tablet**, open **Settings → Connected devices / Bluetooth → Pair new device** and select your phone (confirm pairing code on both devices).
- [ ] Return to PocketPilot on the phone (confirm **Paired Bluetooth devices** auto-refreshes, or tap **Refresh**).
- [ ] Tap **Connect** beside your tablet.
- [ ] Confirm status shows **Connecting…** and then switches to the connected banner (**Connected via Bluetooth HID**) with **Keyboard** / **Touchpad** mode switcher.
- [ ] **Stop stopwatch:** Record total first-time pairing duration (PRD target: **< 2 minutes**).

### 3.3 F1 Keyboard Tests — `NEEDS USER TEST`

Open a text editor, search bar, or notes app on the tablet and tap **Keyboard** mode on the phone.

- [ ] **Printable ASCII:** Type a short sentence like `Hello Tablet 12345` and tap **Send** (and also test the soft-keyboard **Send** IME action). Confirm exact text arrives on tablet and the phone's input field **clears** only on success.
- [ ] **Repeated characters:** Send `"hello"` (check double `l`) and `"aaabbbccc111"`. Confirm **no** dropped or swallowed repeated characters on the tablet.
- [ ] **Shifted symbols:** Send `!@#$%^&*()` and verify every symbol renders accurately on the tablet (also check `_+{}|:"<>?~` and `-=[]\;',./` if convenient).
- [ ] **Special keys row:** Tap each button and confirm expected action on tablet:
  - [ ] **Enter** (submits / newline)
  - [ ] **Backspace** (deletes previous character)
  - [ ] **Tab** (moves focus / inserts tab)
  - [ ] **Esc** (dismisses dialog/menu or cancels edit)
  - [ ] **Space** (inserts space)
- [ ] **Arrow keys:** Tap **↑**, **↓**, **←**, **→** inside multi-line text or a list and confirm cursor/focus moves in each direction.
- [ ] **All 6 shortcut chips:**
  - [ ] **Select all** (`Ctrl+A`) — highlights all text in field
  - [ ] **Copy** (`Ctrl+C`) — copies selection
  - [ ] **Paste** (`Ctrl+V`) — pastes copied text
  - [ ] **Cut** (`Ctrl+X`) — removes selected text and keeps in clipboard
  - [ ] **Undo** (`Ctrl+Z`) — reverts last edit/cut
  - [ ] **Switch app** (`Alt+Tab`) — switches recent app on tablet
- [ ] **Non-ASCII skipped count warning:** Send mixed text containing unsupported characters, e.g. `hi 😀 €10` (2 unsupported characters: `😀` is 2 UTF-16 code units — check exact count displayed!). Confirm:
  - Supported ASCII (`hi  10`) arrives on the tablet.
  - Amber warning banner reads `"Sent supported text. N unsupported non-ASCII character(s) skipped."`
  - Also try sending **only** unsupported characters (e.g. `😀€`) → confirm error banner `"No supported US-ASCII characters to send..."` and input field is **not** cleared.
- [ ] **Feel / latency check:** Confirm key presses and sends feel responsive (PRD note: instant feel, no stuck repeating keys, no disconnects).

### 3.4 F2 Touchpad Tests — `NEEDS USER TEST`

Switch to **Touchpad** mode on the phone while viewing a scrollable webpage, app drawer, or home screen on the tablet.

- [ ] **1-finger move sensitivity:** Slide one finger smoothly in circles and diagonally across the touchpad area. Confirm cursor appears on tablet, tracks smoothly without jumps, and sensitivity feels comfortable (note if too fast or too slow).
- [ ] **1-finger tap (left click):** Tap once on the touchpad over a button/link on the tablet. Confirm left-click activates it (plus light haptic on phone).
- [ ] **Left click / Right click buttons:** Confirm the **Left click** and **Right click** tonal buttons below the touchpad perform real left/right clicks on the tablet.
- [ ] **2-finger tap (right click):** Tap the touchpad with two fingers simultaneously over text/link/home screen. Confirm context menu / secondary click opens on tablet.
- [ ] **2-finger natural scroll (verifies Lead fix `0b79812`):** Open a long scrollable page on the tablet:
  - [ ] Slide **two fingers UP** on the phone touchpad → confirm the page on the tablet **scrolls DOWN** (revealing lower content).
  - [ ] Slide **two fingers DOWN** on the phone touchpad → confirm the page on the tablet **scrolls UP** (revealing upper content).
  - [ ] Confirm smooth, controlled steps with no unintended left/right clicks when lifting fingers.
- [ ] **Drag lock toggle + drag & release:**
  - [ ] Position cursor over a draggable icon, slider, or selectable text on the tablet.
  - [ ] Tap **Drag lock** chip → confirm chip highlights and **"Drag lock active"** badge appears with thicker violet border on touchpad.
  - [ ] Slide one finger on the touchpad → confirm item drags / text highlights continuously.
  - [ ] Tap **Drag lock** again (or single-tap touchpad) → confirm left mouse button releases cleanly and normal cursor movement resumes without sticking.
- [ ] **Accessible Scroll ↑ / ↓ buttons:** Tap **Scroll ↑** and **Scroll ↓** repeatedly. Confirm **Scroll ↑** scrolls up and **Scroll ↓** scrolls down smoothly on the tablet.

### 3.5 F7 Tablet Device Management — `NEEDS USER TEST`

- [ ] **Auto-saved to Device Picker sheet:** After connecting your tablet once, tap the top device picker pill. Confirm the tablet appears automatically in **Saved devices** with the **Connected** badge and radio selection checkmark.
- [ ] **Rename — blank rejected:** Tap the **Edit (pencil)** icon on the saved tablet → clear the name (or enter only spaces) → confirm error *"Enter a name to save."* appears and **Save** is disabled.
- [ ] **Rename — custom name saved & preserved:** Enter a custom name (e.g., `Living Room Tab`) → tap **Save**.
  - [ ] Confirm top device picker pill and Device Picker sheet show `Living Room Tab`.
  - [ ] Disconnect, force-stop PocketPilot, reopen, and reconnect the tablet → confirm `Living Room Tab` is **preserved** (note: check `M1-OBS-02` whether the `ConnectedTabletBanner` still shows the raw Bluetooth name).
- [ ] **Disconnect & reconnect within 5 seconds:**
  - [ ] Tap **Disconnect** on the connected banner (or in Device Picker sheet). Confirm service returns to **Ready** cleanly and drag lock releases if active.
  - [ ] Start a timer and tap **Connect** beside your tablet (or from Device Picker sheet). Confirm it reconnects cleanly — record time (target: **≤ 5 seconds**).
  - [ ] Also check what happens when you **force-stop** and reopen PocketPilot (note per `M1-OBS-04` whether manual Start + Connect takes ≤ 5 seconds).
- [ ] **Forget confirmation dialog:**
  - [ ] Tap the **Delete (trash)** icon on the saved tablet → confirm **"Forget device?"** dialog appears explaining it removes the device from PocketPilot (and reminds user to unpair in Bluetooth settings to fully unpair).
  - [ ] Tap **Cancel** → confirm device remains saved.
  - [ ] Tap **Delete** → **Forget** → confirm device is removed from **Saved devices** and top pill reverts to **No device selected**.
  - [ ] Confirm reconnecting the tablet from the Tablet tab auto-saves it again cleanly.

### 3.6 M0 Regression Checks — `NEEDS USER TEST`

- [ ] **Dark/Light/System theme persistence:** Switch **Dark → Light**, force-stop, reopen → confirm **Light** persists. Switch back to **Dark** (or **Follow system**) and confirm persistence.
- [ ] **TV tab readiness check:** Open **TV** tab on home Wi-Fi (and optionally Wi-Fi off) → confirm honest readiness badge & **Re-check** still work.
- [ ] **Cast tab readiness check & DRM notice:** Open **Cast** tab → confirm readiness check works and **"About streaming apps"** DRM card is still visible.
- [ ] **Large text:** Set **System Settings → Display → Font size / Display size** to **largest** → inspect Tablet (idle + connected Keyboard + connected Touchpad), Device Picker sheet, Rename/Forget dialogs, TV, and Cast. Confirm vertical scrolling works, no clipped/overlapping text, and ≥ 48 dp tap targets. Reset font size after testing.
- [ ] **TalkBack:** Enable TalkBack briefly and swipe through:
  - [ ] Top bar, 3 bottom tabs, **Keyboard** / **Touchpad** switcher, shortcut chips, arrow keys (`Arrow up/down/left/right`).
  - [ ] Touchpad surface hint, **Drag lock**, **Scroll ↑** (`Scroll up`), **Scroll ↓** (`Scroll down`).
  - [ ] **Saved devices** sheet (`BUG-08` — verify TalkBack announces radio group items/selection and Rename/Forget/Connect labels clearly).
- [ ] **30-minute stability note (optional in M1):** Note any freezes, disconnects, or crashes during extended testing.

### 3.7 Rule 2, Privacy & Security Checks — `NEEDS USER TEST`

- [ ] Inspect **TV** tab: confirm **zero** fake D-pad, OK, Back, Home, volume, power, or text-input buttons.
- [ ] Inspect **Cast** tab: confirm **zero** fake media picker, play/pause, seek, or mirroring buttons.
- [ ] Open **Settings → Apps → PocketPilot → Permissions**: confirm **only** **Nearby devices** (and no Location, Contacts, Storage, Microphone, Camera, etc.) is requested/granted.
- [ ] Open **Settings → Apps → PocketPilot → Mobile data / Wi-Fi** (or check app info): confirm the app shows no internet usage/ads/trackers, and badge in **Saved devices** sheet reads **`100% free · No ads · No subscriptions · Local only`**.

---

## 4. Bug Report Template (Reply Before Milestone 2)

Copy and fill out the template below and share it back before we start Milestone 2:

```markdown
### PocketPilot M1 Device Test Report
- **Phone model & Android version / API:** (e.g., Pixel 7, Android 14 / API 34)
- **Tablet model & Android version / API:** (e.g., Galaxy Tab S9, Android 14 / API 34)
- **TV model number (NEEDED FOR M2):** (e.g., Sony Bravia XR-55X90L / TCL 55C745 — confirms Android TV / Google TV & Cast support)
- **Phone & TV on same Wi-Fi network?:** Yes / No
- **First-time pairing duration:** ___ seconds (target < 120 s)
- **Disconnect → reconnect duration:** ___ seconds (target ≤ 5 s)
- **2-finger natural scroll direction correct? (fingers up → page down):** Yes / No
- **Sections tested:** 3.0 [ ], 3.1 [ ], 3.2 [ ], 3.3 [ ], 3.4 [ ], 3.5 [ ], 3.6 [ ], 3.7 [ ]

#### Issues Found (repeat for each bug)
- **Title:**
- **Checklist section:** (e.g., 3.3 F1 Keyboard — non-ASCII count / 3.4 Touchpad)
- **Severity:** Blocker / Major / Minor / Cosmetic
- **Steps to reproduce:**
  1.
  2.
- **Expected result:**
- **Actual result:**
- **Screenshot / screen recording attached:** Yes / No
- **Notes (e.g., touchpad sensitivity, font size, dark/light mode, emoji count):**

#### Sign-off
- Ready to proceed to Milestone 2 (TV remote, typing & pairing)? Yes / No
```
