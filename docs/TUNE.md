# Tune — unrooted speed, battery & thermal coach

Added in **2.43.0** (Phase 2 of the Ultimate expansion plan).

Tune turns the device facts that Phone checkup already reads into an active, honest, unrooted coaching surface. It ships in both **Ultimate+** (`app.ultimate.plus`) and offline **Ultimate** (`app.ultimate`), styled in the **Pulse** dark HUD visual language while still following `LocalLook` (so light looks such as **Paper** and dark looks such as **Terminal** stay coherent).

## What Tune does (and does not do)

Every suggestion card carries an explicit provenance badge:

| Badge | Meaning |
| --- | --- |
| **Suggestion** | Coaching advice only (e.g. "warm while fast-charging — take the case off"). Changes nothing automatically. |
| **Opens a system setting you confirm** | Deep-links into Android's own Settings screen where you review and confirm any change yourself. |
| **Runs inside Ultimate only** | Acts strictly inside Ultimate's own process: clearing Ultimate's own cache directories (`cacheDir` and `externalCacheDir`) or stopping one of Ultimate's own active live sensor sessions (`app.senses.sessions`). |

**What Tune deliberately refuses to do (unrooted):**
- Never claims to adjust CPU governors, clock speeds, or kernel parameters.
- Never silently disables, hibernates, or force-stops other apps.
- Never uses Accessibility Services to tap Android Settings on your behalf.
- Never uses `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` or prompts to exempt itself from battery optimisation.
- Never writes `Settings.Global` (such as animator scales).
- Never fabricates missing numbers: if Usage Access is off, or thermal headroom is unsupported, or unplugged battery history is shorter than 30 minutes or changed by less than 2 points (since 2.47.0; 15 minutes before), Tune explicitly says so and never penalises unmeasured factors.

Shizuku-backed opt-in actions are planned for a later phase (Phase 5) and are not part of 2.43.0.

## Battery Intelligence (2.47.0)

The score is now called the **Battery Settings Score** and the per-app list **Usage estimates** (an index, not mAh). The
Overview gained a 24 h / 7 day battery timeline, screen-off and overnight drain, Fix Now (Suggested / Verified / Reviewed),
and a charging-habits card, all read from the shared battery log. Per-app battery links use `TuneTarget.AppBattery`'s
OEM-safe chain. See `docs/BATTERY.md`.

2.47.1 (ports from Gemini's bake-off build): the Today **Battery** glance opens Tune when the edition has it (Android's
battery usage stays on its corner button); a clearer chart (scale, clock labels, shaded gaps, legend); Fix Now items can be
dismissed (remembered) and a Battery Protection item can be marked reviewed; per-app fallbacks say what to tap; readings carry
elapsed realtime and more fields so clock or time-zone changes cannot reorder them.

## Architecture

Pure Kotlin logic is separated from Android framework readers so every calculation, threshold, ranking rule, fallback chain, and wording invariant is unit-tested on the JVM:

- `app/src/main/java/app/ultimate/tune/TuneModel.kt` — immutable input, score, suggestion, drain rank, and snapshot models.
- `app/src/main/java/app/ultimate/tune/TuneIntents.kt` — system-settings deep-link targets and graceful AOSP / Samsung OEM fallback chains (`pickFirstResolvable`).
- `app/src/main/java/app/ultimate/tune/TuneEngine.kt` — pure scoring (0–100 + 7-factor breakdown), unplugged drain/hr estimator, 24 h per-app drain ranking + plain evidence builder, thermal/charging advice, display/storage/radio coaching, and Before vs After snapshot comparison.
- `app/src/main/java/app/ultimate/tune/TuneStore.kt` — pure JSON codec (`TuneCodec`) and on-device SharedPreferences / `filesDir` persistence for battery samples and Before baseline snapshots.
- `app/src/main/java/app/ultimate/tune/TuneCollector.kt` — Android reader (`UsageStatsManager`, `StorageStatsManager`, `DisplayManager`, `PowerManager`, `BatteryManager`, read-only `Settings.System` / `Settings.Global`), real Ultimate cache cleanup, and safe intent launcher.
- `app/src/main/java/app/ultimate/tune/TuneManager.kt` — coordinates refreshes, auto-records a baseline before the first applied action, and updates UI state.
- `app/src/main/java/app/ultimate/tune/TuneScreen.kt` & `TuneTool.kt` — Pulse-styled 4-tab HUD (`Overview`, `Apps`, `Display & Heat`, `Storage`) reading `LocalLook` tokens, `rememberHudFrameClock`, `PulseTempo`, `HudMotion`, and `rememberLightTick`.

## Android API honesty notes

- **Per-app battery / wakeup ranking:** Uses `UsageStatsManager.queryAndAggregateUsageStats` (`totalTimeInForeground`, `totalTimeForegroundServiceUsed`, `totalTimeVisible`, `lastTimeUsed`) and `queryEvents` (`ACTIVITY_RESUMED`, `FOREGROUND_SERVICE_START`/`STOP`, `STANDBY_BUCKET_CHANGED`) over the last 24 hours once Usage Access is granted. Android does **not** expose per-app mAh draw or `getAppStandbyBucket(otherPackage)` to third-party apps; Tune therefore calls `getAppStandbyBucket()` for Ultimate itself only, shows other apps' standby buckets only when the OS emits a `STANDBY_BUCKET_CHANGED` event, and links directly to Android's own Battery usage screen for exact mAh.
- **Unplugged drain/hr:** Computed strictly from the shared battery log's unplugged samples spanning at least 30 minutes and 2 percentage points, one boot, with no intervening charge (`battery/BatteryDrain.kt`). Returns `null` when insufficient history exists rather than extrapolating noise.
- **Thermal headroom:** `PowerManager.currentThermalStatus` is read on API 29+; `PowerManager.getThermalHeadroom(10)` is read on API 30+ and treated as unavailable whenever the device returns `NaN` or throws.
- **Settings deep links:** Uses `PackageManager.resolveActivity` over ordered candidate chains (for example, `ACTION_MANAGE_STORAGE` → `ACTION_INTERNAL_STORAGE_SETTINGS` → `ACTION_SETTINGS`, and AOSP battery intents → `com.samsung.android.sm.ACTION_BATTERY` → `ACTION_POWER_USAGE_SUMMARY` → `ACTION_SETTINGS`) so Samsung and AOSP differences degrade gracefully without crashing.

## Permissions

**Zero new manifest permissions were added.**

Tune reuses only permissions already declared by existing editions:
- `PACKAGE_USAGE_STATS` (already declared in `src/ultimate/AndroidManifest.xml` and `src/ultimateplus/AndroidManifest.xml` for Phone checkup & Screen time; optional, user-granted in Android Settings).
- `QUERY_ALL_PACKAGES` (already declared in `ultimate` and `ultimateplus` for Pluck and Phone checkup).
- Radio indicators (`Wi-Fi`, `Bluetooth`, `Airplane mode`) are read via read-only `Settings.Global` keys and `LocationManager.isLocationEnabled`, so the offline **Ultimate** edition retains **no `INTERNET` permission** and **no `ACCESS_NETWORK_STATE` / `ACCESS_WIFI_STATE` permissions**.
- Tune does **not** declare or invoke `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

## Verification

- **Unit tests** (`app/src/test/java/app/ultimate/tune/TuneEngineTest.kt`): score math and clamping, drain/hr window rules, missing-data non-penalisation, silent background drainer ranking and evidence wording, thermal/display/storage thresholds, provenance invariants and no-governor/no-root-claim checks, Samsung/AOSP intent fallback resolution, Before/After snapshot comparison, and JSON codec round-trips.
- **Robolectric test** (`app/src/test/java/app/ultimate/tune/TuneCollectorTest.kt`): real file deletion in Ultimate's `cacheDir` and graceful fallback when no Settings activity resolves.
- **Roborazzi screenshots** (`app/src/test/java/app/ultimate/shots/TuneShotsTest.kt`): Overview, Apps, Display & Heat, Storage, Paper (light) look, and reduced-motion renderings in `docs/screenshots/tune-*.png`.
- **Not yet tried on a real phone:** live `UsageStatsManager` foreground-service telemetry, `PowerManager.getThermalHeadroom` values, Samsung/Pixel deep-link targets, and multi-hour real unplugged battery drain curves.
