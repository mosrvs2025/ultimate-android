# Project status

Short, current status of Ultimate for Android. The long-form state is `docs/CURRENT_STATE.md`; every version is in
`CHANGELOG.md` (generated from `app/src/main/java/app/ultimate/home/AboutInfo.kt`).

## Current version

**2.49.0** (versionCode **175**): Edge gestures, a battery-light replacement for Samsung One Hand Operation+ (Dec 7, 2026). Previous: 2.48.0 (174), Octopus Home step 1.

## 2.49.0 — Edge gestures

Full description, default map, every action's limits, battery design and permissions: `docs/EDGE_GESTURES.md`. Builders: Codex GPT-6 Luna (first draft, too thin to keep; wiring kept), Guac (rewrote the feature), Claude Sonnet 5.5 High (review + targeted fixes). **Not yet verified on a real Fold6.**

| Item | State | Where |
| --- | --- | --- |
| Accessibility service listening to no events; thin `TYPE_ACCESSIBILITY_OVERLAY` strips; no new permissions | Done | `edge/EdgeGestureService.kt`, `res/xml/edge_gesture_service.xml`, flavor manifests |
| Classifier: 2 edges × 3 zones × 3 directions × swipe/hold, sensitivity, vertical rejection | Done, unit-tested | `edge/EdgeClassifier.kt`, `test/.../edge/EdgeClassifierTest.kt` |
| Goo membrane + arrow + hold circle (plain Canvas, drawn only while a finger is down) | Done, unit-tested geometry | `edge/GooGeometry.kt`, `edge/GooView.kt` |
| 24 actions incl. flashlight without camera permission, paste, scroll to top, Quick note, Reach down | Done | `edge/EdgeAction.kt`, `edge/EdgeActions.kt` |
| Floating app drawer (4×4), Quick tools panel, Quick note card | Done | `edge/EdgePanels.kt` |
| Settings › Edge gestures: status + permission explainer, live preview, test pad, slot grid + action picker, feel, colours, battery self-check | Done | `edge/EdgeSettingsPage.kt` |
| Roborazzi shots (settings, goo mid-swipe, hold circle, Quick tools, app drawer) | Done (opt-in, `-Pscreenshots`) | `shots/EdgeGestureShotsTest.kt` |
| Hardware check on the Fold6 and a day-long battery comparison with OHO+ | Not done | see docs |

## 2.48.0 — Octopus Home, step 1: reliable cameras

Full description, security audit, known limits and the two-phone hardware procedure: `docs/OCTOPUS_HOME.md`. **Nothing here is verified on a real phone.**

| Item | State | Where |
| --- | --- | --- |
| Camera foreground service (camera type; microphone type only while sound is on), visible notification naming viewers, Stop | Done | `mesh/CameraNodeService.kt` |
| Explicit local Arm/Stop; off on first launch; no remote, boot or restart arming; "Camera was stopped — tap to re-arm" | Done | `mesh/CameraModeCard.kt`, `mesh/home/CameraController.kt` |
| Persistent camera config; screen-off operation (partial wake lock + Wi-Fi lock while armed) | Done | `mesh/home/CameraConfig.kt`, `mesh/CameraAndroid.kt` |
| State machine + bounded backoff (Live/Reconnecting/Offline/Stopped/Error) | Done | `mesh/home/CameraStateMachine.kt` |
| Health + thermal throttling, sent to viewers | Done | `mesh/home/CameraHealth.kt`, `main/.../MeshCaps.kt` |
| Security audit; per-viewer keys, approval and revocation; wire fixes | Done; short-code offline guessing and a PAKE remain open | `mesh/home/ViewerGrants.kt`, `MeshWire.kt`, `MeshNode.kt` |
| Local Only policy (default) | Done; private-network option is a reserved enum value | `mesh/home/NetworkPolicy.kt` |
| Simulated camera/transport for CI; hub/detector/recorder interfaces | Done (interfaces only for the three seams) | `app/src/test/.../mesh/home/SimKit.kt`, `mesh/home/CameraSeams.kt` |
| Flavor isolation (Ultimate has no INTERNET, no socket Mesh) | Done as a unit test of the merged manifest, next to the release workflow's aapt2 check | `FlavorIsolationTest.kt` |
| Step 2 (remote over Tailscale/WireGuard), step 3 (multi-camera grid and registry) | Not started | see `docs/OCTOPUS_HOME.md` |

## 2.47.0 — Battery Intelligence v1

| Item | State | Where |
| --- | --- | --- |
| ChargeReceiver audit (Android 8+ manifest broadcast limits) | Done: manifest receiver removed (it was never called), runtime registration while the process lives, missed charges filled in from readings and marked approximate | `timeline/ChargeLog.kt`, `docs/BATTERY.md` §1 |
| Shared battery sample repository (7 days, cap 3000) | Done; used by Tune, Timeline and the Home card | `battery/BatteryLog.kt`, `battery/BatteryRepository.kt` |
| Opportunistic sampling (launcher resume, charger, Rules if running), 1 per 5 min | Done; no new service, wakelock, alarm, worker or permission | `battery/BatterySampler.kt`, `launcher/HomeActivity.kt`, `rules/RulesService.kt` |
| 24 h drain timeline with charging bands and gaps | Done (plus 7-day view) | `battery/BatteryTimeline.kt`, `tune/TuneBatteryCards.kt` |
| Screen-off and overnight drain (UsageStats screen events) | Done; needs Usage Access, else "unavailable" | `battery/ScreenDrain.kt` |
| Fix Now: Verified / Suggested / Reviewed | Done | `battery/FixNow.kt` |
| Honest labels | Done: "Battery Settings Score", "Usage estimates" | `tune/TuneScreen.kt` |
| Per-app battery settings fallback chain + warning | Done; never writes the setting | `tune/TuneIntents.kt`, `battery/BatterySettings.kt` |
| Home Battery card -> Tune, Android battery usage one tap away | Done (off by default, Settings > Home screen cards) | `launcher/HomeCards.kt`, `launcher/LauncherRepo.kt` |
| Stretch: 7-day chart | Done | `tune/TuneBatteryCards.kt` |
| Stretch: charging-habits summary (long-term health) | Done, separate card from daily runtime | `battery/BatteryInsights.kt` |

Tested on the JVM and Robolectric only. Needs a real Galaxy Z Flip 6: see `docs/BATTERY.md` §9.

## Rules kept

Drain needs >= 30 min and >= 2 points, never across charging or reboot; unsupported readings say "unavailable", never 0.
No OEM battery keys read (Samsung "Protect battery" included), no RAM cleaner, no root/Shizuku, no secure/OEM settings
written.

## Bake-off result (Nov 30, 2026)

Claude (#90, merged) and Gemini (#91, draft, comparison only, never merged) built 2.47.0 from the same spec. Both builds are green, with no test cheating. Claude: 1397 app tests, 96 skipped. Gemini: 1367, 98 skipped (+2 gated screenshot tests). Baseline: 1348, 96 skipped.
Scored against the spec, Gemini came out ahead, 130 to 120 out of 150. Claude's build stays on `main` because it is smaller and cleaner.
Its winning pieces were ported in 2.47.1 (below).

## 2.47.1 — ported from Gemini #91

| Item | State | Where |
| --- | --- | --- |
| Home **Battery** glance on Today opens Tune when present; Android battery usage is the corner button | Done (launcher Battery card from 2.47.0 kept) | `home/Today.kt` |
| Fix Now: Dismiss (remembered, "Show N dismissed" restores) plus a Battery Protection "Reviewed" item with its own settings chain | Done | `battery/FixNow.kt`, `tune/TuneManager.kt`, `tune/TuneIntents.kt` |
| Timeline drawing: % and time axes, legend, shaded gaps, reboot marker; lines join up to 90 min (24 h) / 6 h (7 days); charging bands still 45 min | Done | `battery/BatteryTimeline.kt`, `tune/TuneBatteryCards.kt` |
| Settings fallbacks: short per-step instructions, `APP_BATTERY_SETTINGS` tried first (only when it resolves) | Done | `tune/TuneIntents.kt`, `tune/TuneCollector.kt` |
| Fuller sample format: `elapsedRealtime`, plugged type, temperature, charge counter, interactive, power save (all nullable); same-boot samples re-timed from elapsed time so clock / time-zone changes don't reorder or drop them; old files read as-is | Done | `battery/BatteryLog.kt`, `battery/BatterySampler.kt`, `docs/BATTERY.md` |
| Roborazzi shots for the battery Overview and the empty-history state (opt-in, `-Pscreenshots`) | Done | `shots/TuneShotsTest.kt` |

Claude's missed-charge backfill (`ChargeLog.reconcile`) is unchanged. Still no new permission, service, wakelock, alarm or worker.

## Next

- [ ] Real-device pass on Galaxy Z Flip 6: 7-day curve, OEM settings landing (incl. `APP_BATTERY_SETTINGS`), UsageStats screen events, ChargeReceiver under Deep Sleeping, clock/time-zone change while sampling.
