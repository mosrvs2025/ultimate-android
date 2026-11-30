# Project status

Short, current status of Ultimate for Android. The long-form state is `docs/CURRENT_STATE.md`; every version is in
`CHANGELOG.md` (generated from `app/src/main/java/app/ultimate/home/AboutInfo.kt`).

## Current version

**2.47.0** (versionCode **172**), branch `claude/battery`: Battery Intelligence v1.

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
