# PocketPilot — Milestone 0 (M0) QA Report & Device Test Checklist

- **Branch:** `test/m0-qa` (branched from `main`)
- **App version:** `0.1.0-m0` (`versionCode = 1`, `minSdk = 29` / Android 10, `targetSdk = 35` / Android 15)
- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk` (`60,029,392` bytes / ~57.2 MiB)
- **Overall M0 status:**
  - Automated unit tests: **PASS (45/45)**
  - Dependency & manifest privacy audits: **PASS**
  - Static logging & dead-handler audit: **PASS**
  - Android Lint (`lintDebug`): **PASS (`:app:lintDebug`: 0 errors, 42 warnings after `fix/m0-lint-and-privacy`)** — see [Audit Findings](#audit-findings)
  - Real-device verification: **NEEDS USER TEST** (not yet run on physical Android hardware)

> **Rule 4 reminder:** Nothing requiring real Android hardware is marked done below. Every manual check is explicitly marked **`NEEDS USER TEST`**. Move to Milestone 1 only after real-device testing completes and blocking findings are resolved.

---

## 1. Automated Verification Summary

### 1.1 Unit Tests (`gradle testDebugUnitTest --console=plain`)

Result: **PASS** — `BUILD SUCCESSFUL`, **45 tests, 0 failures, 0 errors, 0 skipped** across all 5 modules (8 test suites).

| Module | Test Suite | Tests | Failures | Errors | Skipped | Time |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `:app` | `com.pocketpilot.app.MainViewModelTest` | 7 | 0 | 0 | 0 | 0.352 s |
| `:core-data` | `com.pocketpilot.core.data.AndroidDeviceKeyStoreTest` | 3 | 0 | 0 | 0 | 0.063 s |
| `:core-data` | `com.pocketpilot.core.data.DataStoreRepositoriesTest` | 3 | 0 | 0 | 0 | 0.546 s |
| `:core-data` | `com.pocketpilot.core.data.DeviceCodecTest` | 7 | 0 | 0 | 0 | 0.014 s |
| `:core-data` | `com.pocketpilot.core.data.SettingsThemeParserTest` | 3 | 0 | 0 | 0 | 0.002 s |
| `:core-hid` | `com.pocketpilot.core.hid.HidCapabilityEvaluatorTest` | 9 | 0 | 0 | 0 | 0.053 s |
| `:core-tv` | `com.pocketpilot.core.tv.TvCapabilityAndControllerTest` | 6 | 0 | 0 | 0 | 0.303 s |
| `:core-cast` | `com.pocketpilot.core.cast.CastCapabilityAndControllerTest` | 7 | 0 | 0 | 0 | 0.282 s |
| **Total** | **8 suites across 5 modules** | **45** | **0** | **0** | **0** | **1.615 s** |

### 1.2 Dependency Audit (`gradle :app:dependencies --configuration releaseRuntimeClasspath`)

Result: **PASS**

- **Ad SDKs:** None
- **Billing / subscription / IAP SDKs:** None
- **Analytics / telemetry / crash-reporting SDKs:** None
- **Account / auth / cloud SDKs (`firebase`, `play-services`, etc.):** None
- **HTTP client SDKs (`okhttp`, `retrofit`, `ktor`):** None
- **Resolved runtime families:** AndroidX (`activity`, `annotation`, `arch`, `autofill`, `collection`, `compose`, `concurrent`, `core`, `customview`, `datastore`, `emoji2`, `fragment`, `graphics`, `hilt`, `interpolator`, `lifecycle`, `loader`, `navigation`, `profileinstaller`, `savedstate`, `startup`, `tracing`, `versionedparcelable`, `viewpager`), Dagger/Hilt (`2.53.1`), Okio (`3.4.0`, transitive from DataStore), Kotlin stdlib (`2.0.21`), `kotlinx-coroutines` (`1.9.0`), `kotlinx-serialization-core` (`1.6.3`, transitive from Navigation), `jsr305`/`listenablefuture`/`javax.inject`/`jakarta.inject`/`annotations`/`jspecify`.

### 1.3 Merged Manifest Permission Audit

Inspected: `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml` (plus all 5 module source manifests).

Result: **PASS**

| Permission | Scope | Source Module | Reason |
| --- | --- | --- | --- |
| `android.permission.BLUETOOTH_CONNECT` | Runtime (API 31+) | `:core-hid` | Requested on demand when checking Bluetooth HID state |
| `android.permission.BLUETOOTH` (`maxSdkVersion="30"`) | Legacy (API 29–30) | `:core-hid` | Read Bluetooth adapter state on Android 10–11 |
| `android.permission.ACCESS_NETWORK_STATE` | Normal | `:core-tv`, `:core-cast` | Read-only active network check |
| `android.permission.ACCESS_WIFI_STATE` | Normal | `:core-tv`, `:core-cast` | Read-only Wi-Fi transport check |
| `com.pocketpilot.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Signature (auto) | AndroidX Core | Standard internal receiver protection |

- **`android.permission.INTERNET`:** **NOT present** in M0.
- **`android:allowBackup="false"`** is set on `<application>` (see [BUG-04](#audit-findings) about Android 12+ `dataExtractionRules`).
- `:app/src/main/AndroidManifest.xml` and `:core-data/src/main/AndroidManifest.xml` declare **zero** permissions.

### 1.4 Static Code Audit (`app/src`, `core-data/src`, `core-hid/src`, `core-tv/src`, `core-cast/src`)

Result: **PASS**

- **Logging / stdout scan** (`Log.`, `println(`, `printStackTrace(`, `System.out.`, `System.err.`): **0 matches** across all 5 modules. Typed text, keys, and device metadata are never logged.
- **Dead-handler / placeholder scan** (`onClick = {}`, `TODO`, `FIXME`, `NotImplementedError`, `placeholder`): **0 matches** across all 5 modules.
- **Rule 2 check (static):** No fake F1–F6 buttons, keyboard, touchpad, TV remote, cast picker, or screen-mirroring controls exist in `:app`. Each tab renders only its M0 capability card, milestone empty-state card, and (on Cast) the streaming-app DRM notice.
- **Design tokens & transitions (static):**
  - Default theme: `ThemeMode.DARK` (`#0A0A0E` near-black background, electric violet accent `#A78BFA` on dark / `#6D28D9` on light, Material 3).
  - Window background: `@color/window_background` (`#FF0A0A0E`) in `themes.xml`.
  - Navigation transitions: `fadeIn`/`fadeOut` at `200 ms` (within PRD 150–250 ms target).
  - Light haptics: `HapticFeedbackType.TextHandleMove` wired on bottom tabs, device picker pill, theme icon button, capability action button, and sheet radio rows.
  - Touch targets: `TopDeviceBar` pill `heightIn(min = 48.dp)`, theme `IconButton` `size(48.dp)`, `CapabilityCard` action button `heightIn(min = 48.dp)`, sheet rows `heightIn(min = 56.dp)`, sheet Close button `heightIn(min = 48.dp)`.

### 1.5 Android Lint (`gradle lintDebug --console=plain`)

Result: **PASS** (re-run after `fix/m0-lint-and-privacy`: `:app:lintDebug` exited 0 with **0 errors, 42 warnings**)

| Module | Errors | Warnings | Summary |
| --- | ---: | ---: | --- |
| `:app` | **1** | 43 | `StringFormatInvalid` error on `free_local_badge`; `PrivateResource` warning on `close_sheet`; `DataExtractionRules`, `UnusedResources` (3), `UnusedAttribute`, `ObsoleteSdkInt`, `MonochromeLauncherIcon` (2), `OldTargetApi`, `AndroidGradlePluginVersion` (6), `GradleDependency` (24) |
| `:core-hid` | 0 | 1 | `InlinedApi` warning on `Manifest.permission.BLUETOOTH_CONNECT` (safe; guarded by `apiLevel >= Build.VERSION_CODES.S`) |
| `:core-data` | 0 | 0 | No issues found |
| `:core-tv` | 0 | 0 | No issues found |
| `:core-cast` | 0 | 0 | No issues found |

---

## 2. Audit Findings

| ID | Severity | Status | Location | Finding & Recommended Fix |
| --- | --- | --- | --- | --- |
| **BUG-01** | **High (CI / lint blocker)** | Fixed (`fix/m0-lint-and-privacy`) | `app/src/main/res/values/strings.xml:4` | **`StringFormatInvalid` lint error breaks `lintDebug`.** `<string name="free_local_badge">100% free · No ads · No subscriptions · Local only</string>` contains `% f`, which Lint flags as an invalid format specifier. Compose renders it without `String.format` args so it won't crash at runtime, but `:app:lintDebug` fails. **Fix applied:** Added `formatted="false"`. |
| **BUG-02** | **Medium (UX / permission edge case)** | Open | `app/src/main/java/com/pocketpilot/app/ui/screens/TabletScreen.kt:58-62`, `core-hid/src/main/java/com/pocketpilot/core/hid/HidCapabilityEvaluator.kt:33-41`, `app/src/main/res/values/strings.xml:63` | **Permanently denied `BLUETOOTH_CONNECT` has no App Settings shortcut.** On Android 12+ (API 31+), after two denials or "Don't ask again", tapping **Grant Bluetooth access** cannot open the system prompt and silently triggers `onPermissionDenied()`, while the copy keeps telling the user to tap the same button. **Fix (`:app` / `:core-hid` owners):** Detect permanent denial / post-denial state and offer an **Open app settings** button (`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`) plus clearer copy. |
| **BUG-03** | **Medium (Accessibility / resource collision)** | Fixed (`fix/m0-lint-and-privacy`) | `app/src/main/res/values/strings.xml:27` | **`PrivateResource` lint warning: `close_sheet` overrides a private string in `androidx.compose.ui:ui-android:1.7.6`.** **Fix applied:** Renamed to `action_close_sheet`. |
| **BUG-04** | **Low (Privacy / Android 12+ backup rules)** | Fixed (`fix/m0-lint-and-privacy`) | `app/src/main/AndroidManifest.xml:10` | **`DataExtractionRules` lint warning:** `android:allowBackup="false"` is deprecated on API 31+ and does not govern device-to-device transfers. **Fix applied:** Added `res/xml/data_extraction_rules.xml` excluding all domains from cloud backup and device transfer. |
| **BUG-05** | **Low (Error copy / unused strings)** | Open | `app/src/main/java/com/pocketpilot/app/ui/MainViewModel.kt:153-165`, `app/src/main/res/values/strings.xml:51-52` | **`CapabilityUiState.Error` can surface raw `e.message` text**, bypassing plain-language phrasing (PRD F8), and `DEFAULT_ERROR_REASON` / `DEFAULT_ERROR_NEXT_STEP` duplicate unused `R.string.capability_unexpected_error_reason` / `R.string.capability_unexpected_error_next_step`. **Fix (`:app` owner):** Always map unexpected exceptions to plain-language strings from `strings.xml` (or sanitize). |
| **BUG-06** | **Low (Performance / responsiveness)** | Open | `app/src/main/java/com/pocketpilot/app/ui/MainViewModel.kt:147-159` | **Synchronous capability IPC on main dispatcher:** `runCapabilityCheck` runs `PackageManager`, `BluetoothManager`, and `ConnectivityManager` calls directly inside `viewModelScope.launch` without `withContext(Dispatchers.Default)` / `Dispatchers.IO`. Consider moving off the main thread in M1. |
| **BUG-07** | **Low (UX polish)** | Open | `app/src/main/java/com/pocketpilot/app/MainActivity.kt`, `MainViewModel.kt` | **No automatic capability re-check on `ON_RESUME`.** After enabling Bluetooth or granting permission in Android Settings and returning to the app, status remains stale until the user taps **Re-check**. |
| **BUG-08** | **Low (Accessibility future-proofing)** | Open | `app/src/main/java/com/pocketpilot/app/ui/components/DevicePickerSheet.kt:115` | Saved-devices `Column` omits `Modifier.selectableGroup()` (unlike `ThemePickerSheet.kt:112`). Harmless while empty in M0; add before M1/M2 populates saved devices so TalkBack announces radio group size. |
| **OBS-01** | **Info** | Noted | `app/src/main/res/values/themes.xml:4`, `app/build/outputs/apk/debug/app-debug.apk` | (a) Cold-launching after selecting **Light** theme will briefly show the `#FF0A0A0E` dark `windowBackground` before Compose draws (acceptable for dark-first M0). (b) Debug APK is ~57.2 MiB due to unminified Compose + `material-icons-extended`; release build enables R8 minify + resource shrinking (verify in M4). (c) Minor lint cleanup: `R.color.ic_launcher_background` unused, `mipmap-anydpi-v26` obsolete for `minSdk 29`, missing monochrome adaptive icon tag, and `targetSdk 35` / pinned dependency version warnings (expected per Rule 5). |

---

## 3. Real-Device Manual Test Checklist

> **Every item below is `NEEDS USER TEST`.** Test on your physical Android phone (Android 10+ / API 29+). Note your phone model and Android version in the bug report template at the bottom.

### 3.0 Install Debug Build — `NEEDS USER TEST`

- [ ] **Option A — ADB (recommended):** Connect your phone with USB debugging enabled and run:
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```
  Verify output prints `Success`. Then launch **PocketPilot** from the app drawer (or run `adb shell am start -n com.pocketpilot.app/.MainActivity`).
- [ ] **Option B — Android Studio:** Open `/home/antigravity/PocketPilot` in Android Studio, wait for Gradle sync, select your physical phone in the device dropdown, and click **Run (`app`)**.
- [ ] Confirm Android does **not** prompt for Internet, Location, Storage, Contacts, or Bluetooth permissions on install or first launch.

### 3.1 First Launch & Dark-First Theme — `NEEDS USER TEST`

- [ ] Force-stop and cold-launch PocketPilot from the home screen.
- [ ] Confirm **no white flash** appears during launch (splash/window background is near-black `#0A0A0E`).
- [ ] Confirm the app opens directly on the **Tablet** tab with a near-black background, readable off-white text, and **electric violet** accent (section labels, selected tab pill, primary action button).
- [ ] Confirm status bar and navigation bar icons are light/readable against the dark theme (edge-to-edge layout; nothing overlapped by camera cutout or gesture bar).

### 3.2 Theme Switching & Persistence — `NEEDS USER TEST`

- [ ] Tap the theme icon button (top-right of the top bar). Confirm the **Appearance** bottom sheet opens with **Dark** selected.
- [ ] Select **Light**: confirm immediate switch to light background with readable dark text, dark status/nav bar icons, and accessible electric violet accent.
- [ ] Close the sheet, **force-stop** the app (Settings → Apps → PocketPilot → Force stop), and relaunch.
- [ ] Confirm **Light** theme persisted across force-stop/relaunch. (Note any brief dark launch flash per `OBS-01` — record whether distracting.)
- [ ] Switch to **Follow system**: toggle your phone's system Dark theme off and on, and confirm PocketPilot follows the system setting.
- [ ] Switch back to **Dark**, force-stop/relaunch, and confirm **Dark** persists.

### 3.3 Bottom Navigation, Transitions & Haptics — `NEEDS USER TEST`

- [ ] Confirm exactly **3 bottom tabs** are shown: **Tablet**, **TV**, **Cast**.
- [ ] Tap between all 3 tabs repeatedly.
- [ ] Confirm transitions are smooth and quick (`200 ms` fade; target 150–250 ms) with no flicker, stutter, or layout jump.
- [ ] Confirm a **light haptic tap** is felt on tab switches, top device picker pill, theme icon button, capability action button, and sheet radio options (ensure phone touch vibration/haptics is enabled in system settings).

### 3.4 Top Device Picker Sheet & Free/Local Badge — `NEEDS USER TEST`

- [ ] Confirm the top bar pill reads **No device selected** with a dropdown chevron.
- [ ] Tap the top pill to open the **Saved devices** bottom sheet.
- [ ] Confirm empty/disconnected state displays **No paired devices yet** and explains that Tablet pairing unlocks in M1 and TV pairing in M2.
- [ ] Confirm the badge reads exactly: **`100% free · No ads · No subscriptions · Local only`** (with lock icon, legible contrast, no truncation).
- [ ] Confirm **Close** button (and swipe-down / tap outside scrim) dismisses the sheet cleanly.

### 3.5 Tablet Tab — Bluetooth HID Capability Check — `NEEDS USER TEST`

Test **every applicable scenario** for your phone's Android version:

- [ ] **Android 12+ (API 31+) — Permission not yet granted:** On first visit to Tablet tab, confirm card shows **Permission needed** badge and **Grant Bluetooth access** button (no automatic popup before tapping).
- [ ] **Android 12+ — Permission denied once:** Tap **Grant Bluetooth access** → choose **Don't allow**. Confirm amber warning note appears: *"Bluetooth permission was not granted. You can tap Grant Bluetooth access anytime to check HID support."* and card stays **Permission needed** without crashing.
- [ ] **Android 12+ — Permission denied permanently ("Don't ask again" / second denial):** Confirm app does not crash; document exact behavior (`BUG-02` expects no system dialog and no App Settings shortcut yet).
- [ ] **Android 12+ — Permission granted (or Android 10–11 install-time):**
  - [ ] **Bluetooth OFF:** Turn Bluetooth off in Quick Settings, tap **Re-check** on Tablet tab. Confirm badge shows **Turned off** with plain reason + *"Turn on Bluetooth in system settings, then check again."*
  - [ ] **Bluetooth ON:** Turn Bluetooth on, tap **Re-check**. Confirm badge shows **Ready** with note that live HID profile host registration will be confirmed during M1 pairing.
- [ ] **Wait/error check:** Verify switching away and back to Tablet tab retains state cleanly without crashing.

### 3.6 TV Tab — Wi-Fi & NSD Capability Check — `NEEDS USER TEST`

- [ ] **Airplane mode (no active network):** Enable Airplane mode (ensure Wi-Fi is off), open **TV** tab, tap **Re-check**. Confirm **Turned off** badge with *"No active network connection was detected."* and next step to connect to home Wi-Fi.
- [ ] **Cellular only (Wi-Fi OFF, Mobile data ON):** Disable Airplane mode, turn Wi-Fi off, confirm cellular data is connected, tap **Re-check**. Confirm **Turned off** badge with *"Your phone must be on home Wi-Fi with the TV (not cellular only)."*
- [ ] **Home Wi-Fi ON:** Connect to your home Wi-Fi network, tap **Re-check**. Confirm **Ready** badge indicating Wi-Fi is connected and NSD is available (and TV discovery/pairing arrives in M2).

### 3.7 Cast Tab — Local Network Readiness & DRM Notice — `NEEDS USER TEST`

- [ ] **Airplane mode / Wi-Fi OFF + Mobile data ON:** Tap **Re-check** on **Cast** tab. Confirm **Turned off** badge with clear plain-language reason (Cast devices live on home network, not cellular) and next step.
- [ ] **Home Wi-Fi ON:** Tap **Re-check**. Confirm **Ready** badge mentioning Wi-Fi is connected and *no local server runs in Milestone 0*.
- [ ] **DRM notice visibility:** Confirm the **About streaming apps** card is clearly visible on the Cast tab and reads: *"Many streaming apps block screen mirroring; use that app's own Cast button."*

### 3.8 Accessibility, Large Text & Touch Targets — `NEEDS USER TEST`

- [ ] Set **System Settings → Display → Font size (and Display size)** to the **largest** setting.
- [ ] Reopen PocketPilot and visit **Tablet**, **TV**, **Cast**, **Saved devices** sheet, and **Appearance** sheet.
  - [ ] Confirm all screens scroll vertically so no text is cut off or unreachable.
  - [ ] Confirm no overlapping text, broken wrapping, or clipped badges/buttons (check `free_local_badge`, `CapabilityCard` status badge, top device picker pill, and bottom nav labels).
  - [ ] Confirm every interactive control feels comfortably tappable (≥48 dp) with no cramped adjacent buttons.
- [ ] Reset font/display size to normal when done.
- [ ] Enable **TalkBack** (Settings → Accessibility → TalkBack):
  - [ ] Swipe through the top bar: confirm device picker announces *"Open device picker. Current selection: No device selected"* as a button, and theme button announces *"Choose app theme"*.
  - [ ] Swipe through the 3 bottom tabs: confirm each announces its descriptive label (`Tablet tab, Bluetooth HID capability check`, `TV tab, Wi-Fi and discovery capability check`, `Cast tab, local network readiness check`).
  - [ ] Swipe through `CapabilityCard`: confirm header merges title + status (e.g., *"Bluetooth HID profile status: Ready"*), body/next-step read in logical order, and button reads clearly.
  - [ ] Swipe through **Saved devices** and **Appearance** sheets: confirm headings, options, selected state, `free_local_badge`, and **Close** button are announced logically.
- [ ] Check readability/contrast in both **Dark** and **Light** modes (especially in bright room lighting).

### 3.9 Rule 2 Check — No Dead / Placeholder Controls — `NEEDS USER TEST`

- [ ] Inspect **Tablet** tab: confirm there are **no** keyboard, shortcut, touchpad, or pairing buttons yet.
- [ ] Inspect **TV** tab: confirm there are **no** D-pad, OK, Back, Home, volume, power, or text-input controls yet.
- [ ] Inspect **Cast** tab: confirm there are **no** media picker, playback, seek, or mirroring buttons yet.
- [ ] Inspect **Saved devices** sheet: confirm there are **no** dead Pair / Rename / Forget / Connect buttons.
- [ ] Confirm every visible tappable element performs a real M0 action (switch tab, open device picker sheet, open theme sheet, switch theme, close sheet, request Bluetooth permission, or re-check capability).

---

## 4. Bug Report Template (Reply Before Moving to Milestone 1)

Copy and fill out the template below with your real-device test results:

```markdown
### PocketPilot M0 Device Test Report
- **Phone model:** (e.g., Pixel 7 / Samsung Galaxy S23)
- **Android version / API:** (e.g., Android 14 / API 34)
- **Install method:** ADB / Android Studio
- **Sections tested:** 3.0 [ ], 3.1 [ ], 3.2 [ ], 3.3 [ ], 3.4 [ ], 3.5 [ ], 3.6 [ ], 3.7 [ ], 3.8 [ ], 3.9 [ ]

#### Issues Found (repeat for each bug)
- **Title:**
- **Checklist section:** (e.g., 3.5 Bluetooth permission denied)
- **Severity:** Blocker / Major / Minor / Cosmetic
- **Steps to reproduce:**
  1.
  2.
- **Expected result:**
- **Actual result:**
- **Screenshot / screen recording attached:** Yes / No
- **Notes (e.g., font size, dark/light mode, Wi-Fi vs cellular):**

#### Sign-off
- Ready to fix M0 lint error (`BUG-01`) and proceed to M1? Yes / No
```
