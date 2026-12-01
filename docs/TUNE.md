# Tune — unrooted battery intelligence, display & thermal coach

Added in **2.43.0** (Phase 2 of the Ultimate expansion plan) and expanded with **Battery Intelligence v1** in **2.47.0**.

Tune turns the device facts that Phone checkup and opportunistic sampling read into an active, honest, unrooted battery & thermal coaching surface (**Understand → Improve → Verify**). It ships in both **Ultimate+** (`app.ultimate.plus`) and offline **Ultimate** (`app.ultimate`), styled in the **Pulse** dark HUD visual language while following `LocalLook` (so light looks such as **Paper** and dark looks such as **Terminal** stay coherent). The Home **Battery** glance card opens Tune Overview whenever Tune is present in an edition (keeping Android's own Battery usage screen one tap away on both the card corner action and Tune Overview).

## What Tune does (and does not do)

Every card carries an explicit provenance badge:

| Badge | Meaning |
| --- | --- |
| **Suggestion** | Coaching advice only (e.g. "warm while fast-charging — take the case off"). Changes nothing automatically. |
| **Opens a system setting you confirm** | Deep-links into Android's own Settings screen where you review and confirm any change yourself. |
| **Runs inside Ultimate only** | Acts strictly inside Ultimate's own process: local opportunistic battery timeline sampling, clearing Ultimate's own cache directories (`cacheDir` and `externalCacheDir`, framed honestly as a storage win rather than a battery win), or stopping one of Ultimate's own active live sensor sessions (`app.senses.sessions`). |

**What Tune deliberately refuses to do (unrooted):**
- Never claims to adjust CPU governors, clock speeds, RAM cleaners, "boost" buttons, or kernel parameters.
- Never silently disables, hibernates, or force-stops other apps.
- Never uses Accessibility Services to tap Android Settings on your behalf.
- Never uses `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` or prompts to exempt itself from battery optimisation (unit tests enforce this across every Tune target chain).
- Never writes `Settings.Global`, `Settings.Secure`, or OEM keys, and **never reads Samsung `protect_battery` or other undocumented OEM charge-protection keys** in v1.
- Never starts a new foreground service, wakelock, exact alarm, keepalive timer, or periodic worker just to sample battery.
- Never fabricates missing numbers or curves: unsupported readings display **Unavailable** (never 0), missing history is drawn as a visible gap (never interpolated), and unmeasured factors are never penalised.
- Never claims unmeasured battery savings or conflates long-term battery health (an 80–85% charge limit preserves lifetime capacity; it does not extend today's runtime) with daily endurance.

Shizuku-backed opt-in read-only telemetry (`dumpsys batterystats`) is planned for a later phase (Phase 5) and is not part of 2.47.0.

## Battery Intelligence v1 (2.47.0)

### ChargeReceiver audit & dynamic registration
- **Audit finding:** Previously, `ChargeReceiver` was declared in `app/src/ultimate/AndroidManifest.xml` and `app/src/ultimateplus/AndroidManifest.xml` with `<intent-filter>` for `ACTION_POWER_CONNECTED` and `ACTION_POWER_DISCONNECTED`. On Android 8+ (API 26+, and Ultimate's `minSdk` is 29), implicit power broadcasts are restricted and do **not** wake a dead process via a manifest receiver.
- **Fix:** Removed the non-functional manifest `<receiver>` declarations from both manifests and registered `ChargeReceiver` dynamically on the process `applicationContext` (`ChargeReceiver.register(context)` in `UltimateApp.onCreate()`, reinforced on launcher resume and Tune refresh).
- **What is reliable:** Any charging transition observed while Ultimate's process is already alive (Ultimate Home launcher, `MainActivity`/Tune, `RulesService` FGS, notification listener, Focus service, etc.) is recorded immediately (never throttled) into both `ChargeLog` and the shared `TuneStore`. If the phone is unplugged while Ultimate's process is killed, `ChargeLog.reconcileWithSticky` clears a stale open session when sticky `ACTION_BATTERY_CHANGED` confirms unplugged without fabricating an unknown unplug time, and gaps appear honestly on the timeline.

### Shared opportunistic sample repository
- Single process-wide store (`TuneStore.shared(context)`, persisted atomically to `filesDir/tune_battery_samples.json` with one-time migration from 2.43.0 SharedPreferences).
- **Retention & cap:** **7 days**, max **3,000 samples**.
- **Rich schema (`BatterySample`):** `wallTimeMs`, `elapsedRealtimeMs`, `levelPercent`, `pluggedType`, `chargingStatus`, `temperatureDeciC`, `chargeCounterUah` (nullable; unavailable → `null`, never `0`), `interactive`, `powerSaveMode`, `source`, `bootCount`.
- **Clocks & reboots:** Intra-boot durations use `elapsedRealtimeMs` (immune to wall-clock / timezone shifts); `bootCount` + `elapsedRealtimeMs` resets detect reboots so rates are never computed across a reboot; `wallTimeMs` is used only for chart axis labels.
- **Opportunistic hooks & throttling:**
  - **Launcher resume (`HomeActivity.onResume`):** at most **1 sample per 5 minutes** (zero disk writes when throttled or on Compose recompositions).
  - **Home dashboard (`Today.kt`):** throttled 1 / 5 min.
  - **Rules FGS (`RulesService.LiveTriggers`):** piggybacks ONLY when `RulesService` is already running (never starts Rules); honours the 5-minute throttle unless a charging transition occurs.
  - **Charge callbacks (`ChargeReceiver`):** immediate (unthrottled).
  - **Explicit Tune refresh (`TuneManager.refresh`):** immediate (deduplicates identical rapid reads within 2 minutes).

### Drain math & 24 h / 7 d timeline
- **Drain math (`TuneTimeline`):**
  - Shows a nonzero discharge rate only when total eligible unplugged time is **≥ 30 minutes** and total drop is **≥ 2 percentage points**.
  - Zero loss over a qualifying ≥ 30 min window returns `0.0%/hr` explicitly marked `resolutionLimited = true`.
  - Excludes charging / plugged intervals (including paused charge-limit `NotCharging` + plugged), reboots, uncertain charging states (`ChargingStatus.Unknown`), level increases, and intervals overlapped by a `ChargeLog` session.
  - Aggregates as **total loss / total eligible time** — never an average of per-segment rates.
- **Timeline (`BatteryTimelineCard` on Overview):** 24-hour default view with a **7-day** toggle (stretch item 9) over the same repository, displaying charging bands, discharging curves, and shaded honest gaps (Doze, killed process, or reboot) with zero interpolation and zero looping animation. Empty / single-sample history renders an honest waiting state.

### Screen-on, screen-off & overnight drain
- Reads `UsageStatsManager` `SCREEN_INTERACTIVE` and `SCREEN_NON_INTERACTIVE` events (API 28+, last 48 h) using the existing optional Usage Access permission (zero new manifest permissions).
- Classifies an eligible discharging interval as screen-on or screen-off only when screen-state coverage is **≥ 85%** and the dominant state is confident (≥ 80% screen-on or ≥ 85% screen-off). Mixed or poorly covered stretches stay unclassified.
- Overnight analysis examines the most recent local 22:00–09:00 window, filters for individually confirmed screen-off unplugged intervals (so morning phone use after waking does not invalidate overnight sleep), requires ≥ 3 hours continuous idle unplugged time, and explicitly distinguishes **Plugged in overnight** from **Unavailable** (Usage Access off, partial coverage, or active nighttime use).

### Verified Fix Now list & honest labels
- Curated short **Fix Now** list on Overview after the timeline with three honest states:
  - **Verified setting** — granted **only** after a subsequent re-measure observes the public Android API fact changed (e.g. `PowerManager.isPowerSaveMode()`, Usage Access, refresh rate, screen timeout, stopped Ultimate session), never on button tap, and revoked if reverted. Explicitly distinguished from proving battery savings.
  - **Suggested** — actionable items with trade-offs or partial visibility (e.g. brightness readability trade-off; background app restriction warning that restricting apps can delay or break messaging, alarms, wearables, or VPNs).
  - **Reviewed (unverified)** — toggles Android does not expose (e.g. OEM Battery Protection 80–85% charge limit or per-app background restriction); user can mark Reviewed without ever presenting it as system-verified.
- Dismissed, reviewed, attempted, and verified ids persist via `TuneStore` (`tune_fix_now.json`). Storage/cache items stay on the Storage tab unless storage is critically low (< 10% free).
- **Honest relabelling:** Score is **Battery Settings Score** (kept visibly distinct from **Observed endurance** and **Battery condition**, noting Android "Good" ≠ retained capacity); Apps tab is **Most-used apps — review battery usage (24 h)** with **usage estimate** scores; instantaneous current/watts is labelled **Live power (instantaneous)**; 7-day ChargeLog charging habits (stretch item 10) are kept explicitly separate as **Lifetime battery health**.
- **Per-app battery navigation (`TuneTarget.AppBattery`):** OEM-safe fallback chain (`ACTION_APP_BATTERY_SETTINGS` with package URI/extra → `ACTION_APPLICATION_DETAILS_SETTINGS` → `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` → `ACTION_POWER_USAGE_SUMMARY` → `ACTION_SETTINGS` with short instructions), skipping unexported OEM activities so missing or private OEM screens never crash.

## Architecture

Pure Kotlin logic is separated from Android framework readers so every calculation, threshold, timeline gap, overnight classifier, Fix Now transition, fallback chain, and wording invariant is unit-tested on the JVM:

- `app/src/main/java/app/ultimate/tune/TuneModel.kt` — immutable models for samples, timelines, drain breakdowns, charging habits, Fix Now items/memory, score, suggestions, and snapshots.
- `app/src/main/java/app/ultimate/tune/TuneIntents.kt` — system-settings deep-link targets (`AppBattery`, `BatteryProtection`, etc.) and graceful AOSP / Samsung OEM fallback chains (`pickFirstResolvable`).
- `app/src/main/java/app/ultimate/tune/TuneTimeline.kt` — pure drain math, 24 h / 7 d timeline builder, screen-on/off/overnight attribution, and 7-day ChargeLog charging-habits summary.
- `app/src/main/java/app/ultimate/tune/TuneFixNow.kt` — pure Fix Now state machine (re-measure verification, trade-off warnings, Reviewed/dismissed transitions).
- `app/src/main/java/app/ultimate/tune/TuneEngine.kt` — pure Battery Settings Score (0–100 + 7-factor breakdown), 24 h per-app usage estimate ranking, thermal/charging/display/storage coaching, and Before vs After comparison.
- `app/src/main/java/app/ultimate/tune/TuneStore.kt` — pure JSON codec (`TuneCodec`), shared atomic file-backed repository (`TuneStore.shared`), and opportunistic `BatterySampler`.
- `app/src/main/java/app/ultimate/tune/TuneCollector.kt` — Android reader (`UsageStatsManager` usage + screen events, `StorageStatsManager`, `DisplayManager`, `PowerManager`, `BatteryManager`, read-only `Settings.System`/`Settings.Global`), real Ultimate cache cleanup, and safe multi-fallback intent launcher.
- `app/src/main/java/app/ultimate/tune/TuneManager.kt` — coordinates refreshes, shared store & ChargeLog reads, Fix Now persistence, Before/After baselines, and UI state.
- `app/src/main/java/app/ultimate/tune/TuneScreen.kt` & `TuneTool.kt` — Pulse-styled 4-tab HUD (`Overview`, `Apps`, `Heat & Display`, `Storage`) reading `LocalLook` tokens only.

## Permissions

**Zero new manifest permissions were added.**

Tune reuses only permissions already declared by existing editions:
- `PACKAGE_USAGE_STATS` (already declared in `src/ultimate/AndroidManifest.xml` and `src/ultimateplus/AndroidManifest.xml`; optional, user-granted in Android Settings).
- `QUERY_ALL_PACKAGES` (already declared in `ultimate` and `ultimateplus`).
- Offline **Ultimate** (`app.ultimate`) retains **no `INTERNET` permission** and **no `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` permissions**.
- Tune never declares or invokes `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

## Verification

- **Pure JVM unit tests** (`TuneEngineTest`, `TuneBatteryIntelligenceTest`): 7-day retention, 3,000-sample cap, source tracking, throttle rules (5-min launcher/Rules, immediate charging transitions & Tune refresh), drain math edge cases (30 min, ≥ 2 pp, resolution-limited 0%/hr, charging/reboot/uncertain exclusion, clock jumps via `elapsedRealtime`, total-loss/total-time aggregation), 24 h & 7 d timeline gaps & charging bands, screen-on/off/overnight attribution, Fix Now re-measure state machine, OEM fallback chains & no-`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` invariant, 7-day charging habits, and honesty/wording invariants.
- **Robolectric integration tests** (`TuneCollectorTest`, `BatteryIntegrationTest`, `ChargeLogTest`): manifest audit (no broken manifest implicit `ChargeReceiver`), dynamic registration in `UltimateApp`, immediate plug/unplug logging to `ChargeLog` + `TuneStore`, stale session reconciliation, zero-write throttling & legacy migration, `HomeActivity.onResume` sampling without starting `RulesService`, `LiveTriggers` piggyback, per-app fallback skipping unexported activities, real Ultimate cache deletion, and Home Battery card opening Tune Overview with one-tap Android battery usage.
- **Roborazzi screenshots** (`TuneShotsTest`): `docs/screenshots/tune-overview-pulse.png`, `tune-overview-paper.png`, `tune-overview-reduced-motion.png`, `tune-overview-empty-pulse.png`, `tune-fix-now-habits-pulse.png`, `tune-apps-pulse.png`, `tune-display-thermal-pulse.png`, `tune-storage-pulse.png`, `tune-before-after-pulse.png`.
- **Not yet tried on a real phone (Galaxy Z Flip 6 target):** real multi-day / 7-day battery curves and real Doze gaps, physical Samsung One UI / AOSP per-app battery & Battery Protection deep-link landing, live `UsageStatsManager` `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` and foreground-service telemetry, `PowerManager.getThermalHeadroom` and `BATTERY_PROPERTY_CHARGE_COUNTER` hardware reporting, and dynamic `ChargeReceiver` process-survival cadence under Samsung background limits.
