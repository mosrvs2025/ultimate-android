# Project status

Short, current status of Ultimate for Android. The long-form state is `docs/CURRENT_STATE.md`; every version is in
`CHANGELOG.md` (generated from `app/src/main/java/app/ultimate/home/AboutInfo.kt`).

## Current version

**2.62.0** (versionCode **190**, in progress): **Declutter v1** — one merged cleanup screen combining unused apps and apps an Ultimate tool already replaces (Dec 14, 2026). Previous release on `main`: **2.61.0** (versionCode **189**, Dec 11, 2026), Desktop pages.

## 2.62.0 — Declutter v1 (Phase 1A)

Builders: **Gemini 4 Neon** (draft implementation, first unit tests, opt-in Roborazzi shots); **Codex** (review, bug fixes and added tests); **Claude Opus 5.5 Medium** (review and targeted fixes: deck card scroll cue and collapsible "What it doesn't do" list, neutral "Still installed" wording, unbroken summary/done headlines, session kept across leaving the screen, Summary unchecks remembered). **Not yet verified on a real Galaxy Z Fold6.**

| Item | State | Where |
| --- | --- | --- |
| Merged Declutter tool & screen, wired from Home (Phone), Storage › Apps to drop, Pluck › Cleanup (standalone Pluck keeps `CleanupScreen`), Tune, and Home search commands | Done, unit-tested; device check pending | `declutter/DeclutterTool.kt`, `declutter/DeclutterScreen.kt`, `storage/StorageTool.kt`, `pluck/ui/MainScreens.kt`, `tune/TuneScreen.kt`, `home/HomeScreen.kt`, `home/Commands.kt` |
| Piles: **Not used** (30+ days idle or never opened, reusing `UnusedApps` + honest "at least N days" wording; empty without Usage access) and **Ultimate already does this** (`Replacements.known` + guess + custom marks, honest missing list, "Try it first", "Back up APK first") | Done, unit-tested; device check pending | `declutter/DeclutterModel.kt`, `declutter/DeclutterEngine.kt`, `declutter/DeclutterLoader.kt` |
| Review deck (index cards on a drafting desk, left-edge filing slot, filling freed-space vessel, swipe right = Keep 90d / left = Remove / up = Later, visible buttons + TalkBack + Undo, reduced motion & cover-screen layout) | Done, unit-tested; device check pending | `declutter/DeclutterScreen.kt`, `declutter/DeclutterVisuals.kt`, `declutter/KeptAppsStore.kt` |
| Summary ("Remove N apps · free about X", editable list, Pluck "Back up APKs first" toggle), sequential `ACTION_DELETE` verified by `PackageManager.getPackageInfo` (ignoring `EXTRA_RETURN_RESULT` / `resultCode`), Done screen with Reinstall links and Kept list | Done, unit-tested; device check pending | `declutter/DeclutterScreen.kt`, `declutter/DeclutterEngine.kt`, `declutter/DeclutterLoader.kt` |
| Extended `Replacements`: One Hand Operation+ (`com.samsung.android.sidegesturepad`) → Edge gestures, flashlight apps → Edge gestures, third-party launchers → Home screen (layout note), `orbitpreview`/`companion` in `ours`, strict notes/memo exclusion | Done, unit-tested; device check pending | `pluck/model/Replacements.kt`, `home/Shell.kt`, `home/UltimateRoot.kt` |
| Honest sizes (cache subtracted from `dataBytes`, never double-counted; APK-only fallback labeled without Usage access); no new permissions; offline Ultimate stays without `INTERNET`; backup stays disabled | Done, unit-tested; device check pending | `declutter/DeclutterEngine.kt`, `test/.../FlavorIsolationTest.kt` |
| Unit tests (pile classification, precious rules, notes exclusion, 90-day kept expiry, uninstall verifier, freed-space math, deck undo, extended replacements) | Done, passing (Gradle) | `test/.../declutter/DeclutterTest.kt`, `test/.../pluck/TrackerScannerTest.kt`, `test/.../ScreensSmokeTest.kt` |
| Opt-in Roborazzi shots (`-Pscreenshots`): phone overview, deck, summary, done, no-usage-access, and Fold cover-screen deck (`344×882 dp`) | Done, rendered | `test/.../shots/DeclutterShotsTest.kt` |
| Gradle unit tests (ultimateplus + ultimate) | Done | — |
| Real Fold6 hardware check | Not done | — |

## 2.50.0 – 2.61.0 — Recent releases (Dec 9–11, 2026)

| Version | Highlights |
| --- | --- |
| **2.61.0** (189) | Desktop pages: Android widgets, Ultimate cards and search bar on any page; press-and-hold/pinch page overview (`DeskPages.kt`, `DesktopStyle.kt`, `TodayPage.kt`). |
| **2.60.0** (188) | Smaller audio: Squeeze shrinks oversized sound tracks to 128 kbps AAC; Video to Audio "Smallest that still sounds right" check and long-pause shortening (`SoundCheck.kt`). |
| **2.59.0** (187) | Desktop Today page with mixed Android widgets and Ultimate cards; live Devices card for Octopus Mesh (Ultimate+). |
| **2.58.0** (186) | Ink comes alive: Echo sonar hand reaction, light squint, fold hide, heart-paced breathing guide, and fold squeeze-box chords. |
| **2.57.0** (185) | Hologram for folding phones: hinge-aware off-axis 3D room with optional front-camera eye tracking. |
| **2.56.0** (184) | Device-centric Octopus Mesh hubs, sharp live video stream (zoom/pan/quality), flashlight while streaming fix, and live mapped octopus arms. |
| **2.54.0 – 2.55.0** | Octopus Mesh device remotes (live camera, synced flashlight, ring, clipboard, speak), per-device camera cards and friendly device names. |
| **2.53.0 – 2.53.1** | Two-tap Octopus Mesh cameras, one-scan QR pairing, multi-camera grid, watch Cameras screen (watch 1.10.0), browser grid, Tailscale optional. |
| **2.52.0** | Desktop home style (wallpaper, Android widgets, paged icon grid, A–Z drawer) and animated pinch overview. |
| **2.51.0** | Recorder list overhaul (inline playback, multi-select, MP3/WAV export, join), two-finger tab swipe, and smarter Squeeze bitrate/encoder learning. |
| **2.50.0** | Three new home styles (Sketch, Bubbles, Shelves) and live pinch style picker. |
| **2.49.1** | Fixed Pulse clock and day rollovers (You › Today, Health, Footprint) after sleep and midnight. |

## Earlier milestones (2.47.0 – 2.49.0)

- **2.49.0 (175) — Edge gestures** (`docs/EDGE_GESTURES.md`): battery-light replacement for Samsung One Hand Operation+. No-event accessibility service, thin `TYPE_ACCESSIBILITY_OVERLAY` strips, gooey swipe/hold Canvas view, 24 actions (incl. no-camera-permission flashlight, Quick tools, floating app drawer, Quick note, Reach down), Settings › Edge gestures with preview, test pad and battery check. Builders: Codex (wiring), Guac (rewrite), Claude (review).
- **2.48.0 (174) — Octopus Home, step 1: reliable cameras** (`docs/OCTOPUS_HOME.md`): camera foreground service, explicit local Arm/Stop, bounded backoff, thermal throttling, per-viewer grants, Local Only default, flavor isolation manifest test.
- **2.47.0 – 2.47.1 — Battery Intelligence v1** (`docs/BATTERY.md`): shared opportunistic battery log (no new service/wakelock/permission), 24 h / 7 d timeline with charging bands and honest gaps, UsageStats screen-off/overnight drain, Fix Now (Verified / Suggested / Reviewed + Dismiss), per-app battery fallback chain.

## Rules kept

- No root or Shizuku; never write secure or OEM settings; never uninstall silently; never claim speed boosts or RAM cleaning.
- Anything unreadable says "unavailable" rather than 0; `dataBytes` already includes `cacheBytes` (never double-counted).
- Plain `ultimate` flavor has no `INTERNET` permission; cloud backup stays disabled (`allowBackup="false"`, `data_extraction_rules.xml`).
- No private details in the repository.

## Next

- [ ] Real-device pass on Galaxy Z Fold6: Declutter review deck (inner & cover screen), `ACTION_DELETE` + `getPackageInfo` verification, Pluck APK backup before uninstall, Edge gestures battery check, and Battery Intelligence 7-day curve.
- [ ] Declutter follow-ups: don't offer the current default launcher as replaceable; let swipe-up (Later) work while a card's content can still scroll; restore per-card tracker report and custom unmark links; check the uninstall result again shortly after a slow commit.
