# Battery Intelligence (2.47.0, updated in 2.47.1)

One shared, on-device battery log that Tune, Timeline and the Home battery card read, plus the analysis built on it.
Everything here is written to be honest about what an unrooted app without background sampling can know.

## 1. ChargeReceiver audit: what is real

Before 2.47.0, `ChargeReceiver` was declared in the `ultimate` and `ultimateplus` manifests with an intent filter for
`ACTION_POWER_CONNECTED` / `ACTION_POWER_DISCONNECTED`. Since Android 8 (API 26), apps targeting API 26+ (Ultimate targets
35) **do not receive these implicit broadcasts through manifest-declared receivers**; they are not on Android's exemption
list. So the manifest receiver was never called, and Timeline's charging log only filled in by luck (not at all, in practice).

What 2.47.0 does instead, and what that means:

| Path | When it runs | Exact? |
| --- | --- | --- |
| `ChargeReceiver.register()` from `UltimateApp.onCreate` (runtime-registered) | Only while Ultimate's process is alive and not frozen | Yes: plug/unplug time and level |
| `ChargeLog.reconcile()` on every accepted battery reading | Whenever a reading is taken (see section 2) | No: marked `inferred`; the time is when Ultimate *noticed*, bounded by the readings on either side |
| `RulesBootReceiver` (BOOT_COMPLETED, already in the Rules editions) | Once after boot | Takes one reading so the new boot is marked |

What does **not** happen: a closed Ultimate is never woken by plugging in. Nothing in 2.47.0 assumes a dead process wakes.
A reading within 60 s of an exact plug/unplug event never undoes it (the sticky battery broadcast can lag the event).

## 2. The shared log

- `battery/BatteryLog.kt` (pure): throttle **1 reading per 5 minutes**, except a change of charging state or boot, which is
  always kept; retention **7 days** and a hard cap of **3000** readings; unreadable levels are rejected, never stored as 0.
- **Clock and time-zone changes (2.47.1).** Each reading also stores `elapsedMs` (`SystemClock.elapsedRealtime`, which a
  clock or time-zone change never moves). When a reading is added, earlier readings of the **same boot** are re-timed from
  elapsed realtime against the new reading's wall clock (`BatteryLog.reanchor`), so after the clock is set back, set forward
  or corrected by the network, order, spacing, drain and the 5-minute throttle stay right and nothing is dropped. Readings of
  other boots, and older readings without `elapsedMs`, are never moved; for those, a reading "in the future" of a new one is
  still dropped (as in 2.47.0). Time zones only change chart labels, which use the phone's current zone.
- **Fuller format (2.47.1).** A reading also carries `plugged` (`EXTRA_PLUGGED`), `tempDeciC`, `chargeCounterUah`
  (`BATTERY_PROPERTY_CHARGE_COUNTER`; unsupported = unavailable), `interactive` and `powerSave`. Anything Android did not
  report is stored as JSON `null` and read back as unavailable, never 0.
- **Migration.** The file keeps 2.47.0's first five columns unchanged and appends the new ones, so a 2.47.0 file is read as-is
  (new fields unavailable; no rewrite needed) and, if the app is ever downgraded, 2.47.0 still reads a 2.47.1 file.
- `battery/BatteryRepository.kt`: one process-wide instance over `files/battery_samples.json` (atomic temp-file + rename),
  thread-safe, memory-cached. On first run it imports Tune's older samples (`tune` prefs), which carry no boot id.
- `battery/BatterySampler.kt`: reads the sticky `ACTION_BATTERY_CHANGED` and `Settings.Global.BOOT_COUNT` (public AOSP
  API; no OEM key is read). Charging = `EXTRA_PLUGGED != 0` or status CHARGING.

Readings are taken only by things that already run:

| Source | Hook |
| --- | --- |
| `home` | `HomeActivity.onResume` (coming back to the launcher) |
| `home-card` | `LauncherRepo.refreshCards`, only when the Battery card is switched on. Once a minute while home is in front of you, and since 4.1.0 not behind other apps or with the screen off. |
| `tune` | `TuneManager.refresh` |
| `timeline` | `TimelineReader.read` |
| `charger` | runtime `ChargeReceiver` (process alive only) |
| `rules` | `LiveTriggers` battery broadcast, only if the Rules foreground service is **already** running for a rule |
| `boot` | `RulesBootReceiver` |

No new foreground service, wakelock, exact alarm, periodic worker or permission was added.

## 3. Drain math (`battery/BatteryDrain.kt`)

- A rate needs **>= 30 minutes and >= 2 percentage points**; otherwise the UI says "too little change" or "too short".
- Never across charging: a charging reading, a ChargeLog session overlapping the stretch, or the level rising by more than 1
  point all split it.
- Never across a reboot: the boot counter differs, or is known on one side and unknown on the other. Two legacy readings
  without boot ids still measure (as before 2.47.0).
- No reading, a single reading, or only charging = **unavailable**, never 0 %/h.
- `TuneEngine.estimateDrainPctPerHour` now delegates here (its minimum window went from 15 to 30 minutes).

## 4. 24 h timeline (`battery/BatteryTimeline.kt`)

Readings more than **90 minutes** apart (**6 hours** on the 7-day view; 45 minutes before 2.47.1) are not joined; the time
between is a gap ("phone idle or Ultimate not opened"),
and a boot change is a "phone restarted" gap. Empty stretches at the start and end of the window are gaps too, so a quiet
morning is never drawn as a flat line. Charging bands merge ChargeLog sessions with runs of charging readings (lighter when
inferred). A 7-day view uses the same builder. Charging readings are still merged into one band only within 45 minutes.

Drawing (2.47.1, ported from Gemini's bake-off build): a 0/50/100 % scale, clock-time labels in the phone's current zone
(weekday on the 7-day view), gaps shaded, restarts marked with a dashed line, charging bands with a green top edge, the line
green while charging, and a legend. Static: nothing animates, so reduced motion needs nothing.

## 5. Screen-off and overnight drain (`battery/ScreenDrain.kt`)

Uses `UsageStatsManager.queryEvents` `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` (API 28+; minSdk is 29) with the
Usage Access Tune already uses; no new permission. Without Usage Access the card says unavailable.

A screen-off spell is measured from the reading nearest its start to the reading nearest its end, each within **10 minutes**
(usually the home-screen readings just before locking and just after unlocking), so up to 10 minutes of screen-on time at
each edge is included. Spells with charging or a reboot inside are left out with the reason. The combined screen-off rate is
total drop over total measured time and obeys the 30 min / 2 point rule. "Overnight" is the longest spell of 3 h+ that
overlaps midnight to 6 am local time.

## 6. Fix Now (`battery/FixNow.kt`)

| State | Meaning |
| --- | --- |
| Suggested | Worth doing; not done or not confirmed yet |
| Verified done | Ultimate reads the setting itself, and a **later** re-measure showed it changed (evidence: "Was X, now Y") |
| Reviewed (unverified) | Ultimate cannot read it; you marked it reviewed |

Readable (Verified possible): Battery Saver (`PowerManager.isPowerSaveMode`, suggested only when <= 30 % off the charger or
drain >= 8 %/h), screen timeout, adaptive brightness, refresh rate (only when a lower mode exists). Unreadable (Reviewed
only): Adaptive Battery (its key is not read), **Battery Protection / charge limit** (2.47.1; long-term health, not today's
runtime; opens `TuneTarget.BatteryProtection`'s fallback chain, never reads Samsung's `protect_battery` or any OEM key), and
the top background usage-estimate app's battery setting. A setting that was already fine is never listed or claimed as a fix;
one that regresses goes back to Suggested.

**Dismiss (2.47.1).** Any item can be dismissed. The dismissal is stored with the item's record (`fix_now` prefs), so it stays
hidden after re-measuring and restarts; its state keeps being tracked while hidden. "Show N dismissed" brings them all back.

## 7. Per-app battery settings (`TuneTarget.AppBattery`)

Chain, first one the phone resolves: OEM per-app page (table intentionally empty: no public Samsung per-app battery intent
exists and Tune does not guess private ones) -> `android.settings.APP_BATTERY_SETTINGS` with the package (2.47.1; hidden in
the SDK but exported by some OEM Settings apps) -> `android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL` (AOSP per-app battery
page, Android 12+) -> App info (`APPLICATION_DETAILS_SETTINGS`; its Battery entry holds the same choice) -> Samsung Device
Care battery (Samsung only) -> Battery usage -> Settings. Every fallback step carries a short "what to tap" line that Tune
shows when it had to fall back (2.47.1). Every place that opens it shows: "Restricting background can break
messaging, alarms, wearables and VPNs." Ultimate never writes the setting and never uses `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

## 8. Not done on purpose

No Samsung "Protect battery" or other OEM keys are read; no RAM cleaner; no root or Shizuku; no secure/OEM settings written.

## 9. Needs a real phone (Galaxy Z Flip 6)

- How often readings actually land in a normal day (launcher resumes vs. Doze), and how big the gaps are overnight.
- Whether `VIEW_ADVANCED_POWER_USAGE_DETAIL` resolves on One UI 6/7, or App info is used.
- `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` with the cover screen: whether the Flip's outer display produces its own
  interactive events (spells may be split by cover-screen glances).
- `Settings.Global.BOOT_COUNT` being reported on One UI.
- The runtime `ChargeReceiver` firing when Ultimate is in the background but not frozen; inferred sessions otherwise.
- Battery Saver Verified flow end to end (turn on in Settings, come back, re-measure).

## What runs when nobody looks (4.1.0)

The rule: what is looked up again and again, is looked up only while its page is in front of the person. Checked in the code; what it saves was not measured on a device yet.

- **Home**: cards (every minute), spaces (every 20 s) and the Now row (every 30 s) stop behind other apps and with the screen off.
- **Alfie's senses**: only with the screen on, and not with battery saver on. Which way is down is read about 16 times a second instead of 50.
- **Spatial, kept on**: Bluetooth listens a quarter of the time instead of always. The watch may be silent for 15 s before it counts as gone.
- **Watch pages** use `WhileHere` for asking the phone; before, Devices and Cameras went on asking after you went back to the watch face. New pages must use it too.
- **Watch beacon**: four signals a second while the watch is lit, one otherwise. **Heart rate**: follows the phone's own messages about a recording instead of looking every 10 s, and never measures when only walking is shared.
- **Watch, More, Battery** (`BatteryActivity.kt`) lists what goes on after you leave the app, with a switch each. Something new that runs in the background gets a line in `Runs`.
- **Report for Claude** has the battery use of the last 24 hours, with the screen off, and which of our services run.

## What the watch really uses (4.2.0)

`DrainLog` writes down how full the watch is, whether it charges and which of `Runs` are on, about every half hour. The alarm doesn't wake the watch: it waits until something else does. A week is kept, on the watch. Every six hours one line goes to the phone, for the report for Claude.

`Drain` compares the hours a part was on with the hours it was off, from 8 hours of each on, and leaves out charging, holes of more than 8 hours and stretches in which it was switched. It is a comparison and no proof: a day at work and a night in bed differ in more than one switch.

Finger taps no longer feel for knocks when no finger was taught.
