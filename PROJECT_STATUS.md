# Project status

Short, current status of Ultimate for Android. The long-form state is `docs/CURRENT_STATE.md`; every version is in
`CHANGELOG.md` (generated from `app/src/main/java/app/ultimate/home/AboutInfo.kt`).

## Current version

**3.4.0** (versionCode **212**)

## 3.4.0 changes

The You tab comes first by default where available. Saved choices stay in place. Home, the launcher You card,
Edge gestures, the orb and search can open Chakra directly. The You lock still applies. Search also recognizes check-in,
mood, journal, battery drain and app removal phrases. Navigation uses shared motion timing and respects reduced motion.

JsonFile preserves damaged arrays and reports failed replacements. The JSON export is labeled “Export You & settings (JSON)”.
Declutter identifies recovered space as an estimate based on sizes recorded before removal.

## 2.65.0: You Trends, You lock, Declutter fixes

Builders: **Claude Opus 5.5 Medium** (started the Trends math, then hit its usage limit); **Gemini 4 Neon** (drafted Trends UI, Declutter fixes and the biometric dependency, then stalled); **Codex (GPT 6.3 Astra)** (finished the lock, wiring, export and tests, then a partial self-review cut off by its usage limit). **No cross-review ran**: Gemini's quota was exhausted and Claude and Codex were out of usage. **Not yet verified on a real Galaxy Z Fold6** (biometric prompt, tile and launcher gating, TalkBack, scroll physics).

| Item | State | Where |
| --- | --- | --- |
| Trends: range 7/30/90, dials + chakra charts, granted-only overlays, insights with paired-day thresholds | Drafted, unit-tested | `health/YouTrends.kt`, `health/YouTrendsMath.kt` |
| You lock (USE_BIOMETRIC, androidx.biometric, MainActivity is a FragmentActivity) | Drafted, unit-tested; device check pending | `health/YouLockManager.kt`, `timeline/YouTool.kt` |
| Declutter: current Home excluded, swipe-up vs scroll, review-kept vs still-installed counts, immediate durable Keep, one eligibility source for Pluck/Declutter/Storage, notes apps never listed | Fixed, unit-tested | `declutter/*`, `pluck/*`, `storage/*` |
| Export: `journal.trends` and `settings.you_lock` | Done, unit-tested | `health/YouExport.kt` |

## 2.64.0 — Magic You + JSON export

Builders: **Gemini 4 Neon** (draft: magic You UI and JSON export); **Codex (GPT 6.3 Astra)** (tests and fixes); **Claude Opus 5.5 Medium** (review and fixes); **Gemini 4 Neon** (cross-review of Claude's changes). **Not yet verified on a real Galaxy Z Fold6.** Local checks: targeted You/export tests 87 tests, 0 failures; `testUltimateplusDebugUnitTest` 1841 tests, 0 failures (145 skipped opt-in shots); `lintUltimateplusRelease` 0 errors.

| Item | State | Where |
| --- | --- | --- |
| Glowing orb dials you drag to set, haptic tick per step, reduced-motion fallback, TalkBack semantics | Drafted, reviewed, unit-tested (Gradle) | `health/YouOrbs.kt`, `health/YouCheckInCard.kt` |
| Breathing chakra figure, ripple on rating, drag a center to rate it | Drafted, reviewed, unit-tested (Gradle) | `health/ChakraView.kt` |
| Rising line of light on save, background color mix from today's ratings, weekly constellation view | Drafted, reviewed, unit-tested (Gradle) | `health/YouToday.kt`, `health/YouConstellation.kt` |
| JSON export: versioned "Export everything", per-section exports, "Copy for AI" header, share sheet / SAF, one-time unencrypted warning, secret filtering, private FileProvider exports path | Drafted, reviewed, unit-tested (Gradle) | `health/YouExport.kt`, `health/YouExportScreen.kt`, `res/xml/file_paths.xml` |
| Opt-in Roborazzi shots (orbs, chakra glow, save animation, constellation, export, warning) | Drafted | `shots/YouMagicShotsTest.kt` |

## 2.63.0 — Ultimate You v1 (Phase 1B)

Builders: **Gemini 4 Neon** (draft implementation, encrypted store & verified migration, Chakra Canvas day view, unit/manifest tests, opt-in Roborazzi shots); **Codex** (review, data-safety fixes and added tests); **Claude Opus 5.5 Medium** (review and targeted fixes: mood Rules signal kept on failed saves, delete confirmation, TalkBack selection states, safer Keystore key handling). **Not yet verified on a real Galaxy Z Fold6.**

| Item | State | Where |
| --- | --- | --- |
| You › Today overhaul: 1-tap **Just mood** + 4-dial **Full check-in** (Mental, Emotional + feeling, Physical + soreness, Spiritual + practice, optional short note), several entries/day list with delete, wipe-all with confirmation | Drafted, unit-tested (Gradle); device check pending | `health/YouToday.kt`, `health/YouJournalModel.kt`, `timeline/YouTool.kt` |
| Dedicated encrypted journal store (`you_journal.enc.json`) with per-entry AES-256-GCM under non-exportable Android Keystore key, AAD binding, atomic write (`.tmp` + fsync + rename), non-crashing corruption preservation | Drafted, unit-tested (Gradle); device check pending | `health/YouJournalStore.kt`, `UltimateApp.kt` |
| Idempotent, verified `MoodLog` + `BodyPulse` migration into encrypted journal (deletes legacy `mood_log` prefs only after read-back comparison; preserves `Signal("body", "mood_*")` for Rules) | Drafted, unit-tested (Gradle); device check pending | `health/MoodLogMigration.kt`, `health/MindCheck.kt`, `health/YouToday.kt` |
| One-tap **Chakra day view** (Today stays default): Compose Canvas hand-inked meditative figure, seven lights Crown→Root with distinct geometric glyphs & traditional colors, slow breathing pulse respecting reduced motion, documented dial→chakra mapping + direct 1–5 center ratings, strictly separate from clinical Health Connect data | Drafted, unit-tested (Gradle); device check pending | `health/ChakraEngine.kt`, `health/ChakraView.kt` |
| Gentle optional support card (3+ low days in 5-day window with recent low, 3d snooze / 7d dismiss cooldown, 988 `ACTION_DIAL` + `findahelpline.com` `ACTION_VIEW` intents, zero INTERNET needed) | Drafted, unit-tested (Gradle); device check pending | `health/SupportCardEngine.kt`, `health/YouToday.kt` |
| Passive Health Connect overlays (sleep, steps, resting HR, HRV, exercise; existing grants only, no new prompt, honest "Unavailable") & `notificationsNormal` baseline from `NotificationLog` | Drafted, unit-tested (Gradle); device check pending | `health/YouToday.kt`, `health/HealthFill.kt`, `inbox/NotificationLog.kt` |
| `FLAG_SECURE` while You is open (restoring exact prior flag state on exit); excluded from `AboutMe` ("For your AI") and backups | Drafted, unit-tested (Gradle); device check pending | `timeline/YouTool.kt`, `health/YouToday.kt`, `test/.../FlavorIsolationTest.kt` |
| Launcher Today `You` card (`HomeCard.You`) & Quick Settings `Check in` tile (`BIND_QUICK_SETTINGS_TILE`, no new permissions) | Drafted, unit-tested (Gradle); device check pending | `launcher/HomeCards.kt`, `launcher/LauncherRepo.kt`, `health/YouCheckInTileService.kt`, `ultimate/AndroidManifest.xml`, `ultimateplus/AndroidManifest.xml` |
| Unit tests & opt-in Roborazzi shots (`-Pscreenshots`): Today dials, Chakra day view, logging flows, Fold cover screen (`344×882 dp`) | Done, rendered | `test/.../health/YouJournalTest.kt`, `test/.../shots/YouTodayShotsTest.kt`, `test/.../FlavorIsolationTest.kt` |
| Real Fold6 hardware check | Not done | — |

## 2.62.0 — Declutter v1 (Phase 1A, shipped — PR #110)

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
- [ ] Declutter follow-ups: restore per-card tracker report and custom unmark links; check the uninstall result again shortly after a slow commit. Next slice (2.66.0): Calendar (READ_CALENDAR) and Declutter v2.
