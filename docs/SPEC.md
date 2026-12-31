# PocketPilot: PRD and TRD

Draft v1 · 31 December 2026 · Working name

> **Licensing / Pricing Requirement (Owner addendum):** PocketPilot is **100% free** — no ads, no subscriptions, no in-app purchases, no accounts, no telemetry/tracking, and no cloud services.

## How to use this in Antigravity

Save this doc as `docs/SPEC.md` in an empty project. Then tell the lead agent: "Read `docs/SPEC.md`. Act as lead, assign the agent roles in the TRD, and build Milestone 0 only. Show me the plan before writing code." Move to the next milestone only after you have tested the current one on real devices.

---

## PRD: Product

- **Goal:** One Android phone app that controls a tablet and a TV, and shows phone content on the TV.
- **User:** Someone at home who wants to drop the TV remote and type on the tablet from the phone.
- **Assumptions:** Android phone (10+ / API 29+), Android tablet, Android TV or Google TV. Other TV brands come later.
- **Cost & Privacy:** Free, no ads, no subscriptions, no paywalls, no accounts, no cloud server.

| ID | Feature | Done when |
| --- | --- | --- |
| F1 | Keyboard for tablet | Text, Enter, Backspace and shortcuts work over Bluetooth |
| F2 | Touchpad for tablet | Move, click and scroll work |
| F3 | TV remote | D-pad, OK, Back, Home, volume and power work over Wi-Fi |
| F4 | TV typing | Phone text appears in TV search fields |
| F5 | Cast own media | Photos, videos and music stored on the phone play on the TV, with pause and seek |
| F6 | Screen mirroring | One tap opens the system cast screen; the phone display appears on a supported TV |
| F7 | Devices | Pair, save, rename, forget and auto-reconnect |
| F8 | Errors | Every failure shows a plain reason and a next step |

**Limit:** Many streaming apps block screen mirroring and show a black screen. The app must not try to bypass this. It tells the user to use that app's own Cast button.

**Not in v1:** iPhone, accounts, cloud server, ads, payments, subscriptions, custom screen streaming, TVs other than Android TV.

## PRD: Design

- Dark first, with a light theme. Near-black background, one accent color (electric violet), Material 3.
- Three bottom tabs: **Tablet**, **TV**, **Cast**. Device picker at the top.
- Large touch targets (at least 48 dp), light haptics, smooth 150–250 ms transitions.
- Every screen has loading, empty, disconnected and error states.
- Readable contrast, screen reader labels, and support for large text.

## PRD: Success measures

- First pairing takes under 2 minutes.
- Key press to action feels instant: under 100 ms on home Wi-Fi.
- Reconnects within 5 seconds after reopening.
- No crashes in a 30-minute session.

---

## TRD: Architecture

Native Android in Kotlin with Jetpack Compose, MVVM, coroutines and Hilt. No server: everything runs on the phone and the home network.

| Module | Technology |
| --- | --- |
| `:core-hid` | `BluetoothHidDevice`, keyboard and mouse reports |
| `:core-tv` | Network Service Discovery, Android TV Remote protocol v2 (unofficial), TLS pairing with on-screen code |
| `:core-cast` | Google Cast SDK with Default Media Receiver, small local HTTP server with range requests |
| `:core-data` | DataStore for settings and saved devices, Android Keystore for keys |
| `:app` | Compose screens and design system |

Each TV type implements one `TvController` interface, so new brands can be added without changing screens.

**Risks:** Some phones do not support the HID profile, so check this first and show a clear message. The TV protocol is unofficial and may change. Cast plays only certain formats; show "format not supported" rather than fail silently.

**Security:** Request only needed permissions. The media server runs only while casting, serves only the chosen file through a random URL, and stops afterwards. Never log typed text.

## TRD: Agent team

| Agent | Owns | Must not |
| --- | --- | --- |
| Lead architect | Plan, module interfaces, reviews, merging | Skip review |
| UI/UX engineer (frontend) | `:app`, design system, all screen states | Put device logic in screens |
| Connectivity engineer | `:core-hid`, `:core-tv` | Change UI |
| Media engineer (local backend) | `:core-cast`, HTTP server | Expose other files |
| Data and security engineer | `:core-data`, permissions, keys | Store secrets as plain text |
| QA engineer | Tests, device checklist, bug reports | Mark untested work as done |

### Rules for all agents

1. Agree interfaces before coding, and work in separate branches.
2. No placeholder buttons or fake success. Hide unfinished features.
3. Every task ends with a passing build, unit tests and a short note of what was tested.
4. Anything needing real hardware is marked "needs user test" with exact steps.
5. Check official documentation before adding a library; pin versions.

## TRD: Milestones

| Milestone | Deliverable | Test |
| --- | --- | --- |
| M0 | Project, modules, theme, navigation, device capability check | App runs on your phone |
| M1 | F1, F2 | Type and click on your tablet |
| M2 | F3, F4, F7 for TV | Pair and control your TV |
| M3 | F5, F6 | Play a phone video on TV |
| M4 | F8, polish, accessibility, release build | All success measures pass |

## What you need

- Computer with Antigravity, Android Studio and the Android SDK
- Your phone with USB debugging on, the tablet and the TV
- Phone and TV on the same Wi-Fi
- TV model number, to confirm it runs Android TV and supports Cast
