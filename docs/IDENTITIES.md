# Places — knows where you are, on this phone

Up to 3.40.0 this was called *Identities*, and the code still calls it that. *Now* asks one thing: is this right, or where are you? One tap teaches it. Below that are three switches for what the phone does when you get there (`identities/HereCard.kt`); they are ordinary rules, so they also show in *Rules*, and they put things back when you leave.

Added in **2.44.0** (Phase 3 of the Ultimate expansion plan).

Everything stays on the phone, and nothing is sent. Identities turns the sensors your phone already has into a standing, explainable read of where you are and what you are doing (`Home`, `Work`, `Car`, `Gym`, `Sleeping`, `Walking`, `Unknown`, plus any custom place you name), with a plain sentence for every decision ("Home, because familiar Home Wi-Fi and dim room, 86%") and `identity:*` signals on the senses bus for Rules.

The offline **Ultimate** edition gets the full engine with **no internet permission**. Identities is **off by default** until you switch it on.

## What is sensed (every signal is optional and permission-honest)

| Signal | What it contributes | Default / permission |
| --- | --- | --- |
| Accelerometer, gyroscope, magnetometer | Classifies short bursts as Still, Walking, Vehicle vibration, Gentle rocking, or Active exercise; detects face-down / flat orientation and moving magnetic field variance in vehicles. | On when Identities is enabled; no runtime permission required. |
| Ambient light & proximity | Dark room vs dim room vs bright indoor vs outdoor daylight; pocket and face-down on a nightstand. | On when Identities is enabled; on-change, no permission required. |
| Barometer | Weak elevation/floor-change prior while walking. | On when hardware exists; no permission required. |
| Step counter / detector | Walking cadence (steps/min) to separate walking from road vibration. | Optional (`ACTIVITY_RECOGNITION`, already declared). Works without it. |
| Charging & battery | Plugged state (AC / USB / wireless) as a supporting prior for Sleeping or Car. | No permission required. |
| Time of day & weekday | Soft learned histogram prior. Never enough to lock an identity on its own. | No permission required. |
| Wi-Fi fingerprint | Connected AP and nearby scan RSSI similarity, reusing `spatial/SpatialMath.kt`'s `Fingerprints.similarity` directly. Never requires GPS. | Optional (`ACCESS_FINE_LOCATION` + edition's existing `ACCESS_WIFI_STATE` where declared). Immediately salted-hashed. |
| Bluetooth devices | Connected/bonded car audio/handsfree head units and paired place devices (and Spatial watch proximity when active). | Optional (`BLUETOOTH_CONNECT` where declared). Immediately salted-hashed. |
| Health Connect | Active sleep session, recent/resting heart rate, or active workout. | **Never prompted here** (follows the "launcher never asks" rule): reads only permissions you already allowed in the Health tool. |
| Mic spectrum bands | Overall dBFS + 4 coarse frequency-band ratios (rumble, speech, mid-high, high) during screen-on bursts only. | **Off by default** (`RECORD_AUDIO`, already declared). Temporary 128 ms PCM buffer is zeroed in-place in a `finally` block before returning. |
| Coarse GPS | ~550 m grid cell hash and coarse speed from passive/network last-known location. Never needed for Home or Work. | **Off by default** (`ACCESS_COARSE_LOCATION`, already declared). Rate-limited to at most once every 5 minutes during transitions. |

## What is stored — and what never leaves

Stored strictly in app-private storage (`filesDir/identities.json`, versioned JSON schema v1, atomic temp-file writes, corrupt-file recovery):

- **Learned places**: your chosen name (`Home`, `Work`, `Gym`, `Car`, or a custom name you enter), sample counts, salted SHA-256 Wi-Fi centroid & up to 5 exemplars, salted Bluetooth device hashes, optional salted ~550 m coarse cell hashes, running mean/variance of log-light, a 24-hour visit histogram, and stillness fraction.
- **Labeled examples** (up to 64): compact privacy-safe snapshots of your confirmations and corrections (salted radio hashes, motion regime, coarse light bucket, hour).
- **Install salt**: a random 256-bit per-install salt in private SharedPreferences (`identities_meta`). Hashes cannot be correlated across devices or reversed into router names or MAC addresses.

**What is NEVER stored, exported or transmitted:**
- Raw Wi-Fi addresses (BSSIDs), and network names, except the names in a blueprint you save yourself (below).
- Raw Bluetooth addresses, and device names, except in a blueprint you save yourself.
- Raw GPS coordinates or street addresses.
- Raw microphone audio buffers, waveforms or recordings.
- Anything over the network — zero network code exists in `app/src/main/java/app/ultimate/identities/`.

You can **Confirm**, **Rename**, **Correct** ("This is actually Gym"), **Forget** any place, **Export JSON** (hashed identifiers only), or **Delete all data** (which wipes the store and rotates the install salt) directly from the Identities screen.

## Scan, and a place's blueprint (3.44.0)

*Scan* (`identities/RadioScan.kt`, `ScanPage.kt`) listens for twelve seconds and shows every Wi-Fi network, cell tower and Bluetooth device the phone can hear, on a radar and in a list. Nearer the middle means stronger, which is not always closer; the direction means nothing, because a phone can't tell it, and the page says so. Nothing is joined, paired with or sent. It asks for permission only when you tap *Scan*, and leaving the page stops it.

*Save the blueprint* keeps what was heard as what that place looks like: names, strength, and how many scans each was in, in `filesDir/place-blueprints.json`. Addresses are kept only as salted codes, and a device that hides its name is never kept. The next scan says what is new, what is missing, and how much of the place's fixed networks and towers are there. *Keep it fresh* scans again for six seconds at most every six hours, only with Places on, the screen on, the place recognised, and the scan matching the blueprint. *Forget it*, forgetting the place, and *Delete all data* each delete it. It is not in the JSON export.

## How the scorer decides

`IdentityScorer` is pure Kotlin with no Android dependencies:

1. **Noisy-OR witnesses + multiplicative contradictions**: independent supporting witnesses combine as `1 - prod(1 - w_i)` (same philosophy as `SpatialMath` and `IntentEngine`), attenuated by contradicting witnesses `prod(1 - |w_j|)` and capped at `0.98` (never pretending 100% certainty).
2. **Honest degradation to `Unknown`**:
   - Clock time and charging state alone can **never** lock an identity; at least one real physical or radio witness is required.
   - Scores below `0.48` or close ties within `0.08` degrade to `Unknown` while still exposing runner-up candidate scores in the debug panel.
3. **Hysteresis & dwell (`IdentityTracker`)**: entering requires `>= 0.50`, staying holds down to `0.36`, switching requires beating the current identity by `>= 0.10` and holding across a dwell period (15 s for strong `>= 0.82` transitions, 30 s standard, 45 s before dropping to `Unknown`).
4. **Senses bus & Rules**: committed transitions publish `identity:left_<prev>` and `identity:<next>` (e.g. `identity:home`, `identity:car`, `identity:sleeping`, `identity:left_sleeping`) onto `app.senses`. Rules supports `undoWhenEnds` ("Put back when it ends") for paired `identity:*` / `identity:left_*` keys.

## Battery caps & measured self-cost (PLAN 5.3)

`DutyCycleScheduler` enforces strict power caps and `IdentityPowerMeter` measures actual burst durations rather than guessing:

- **Still idle**: 4 s sensing burst every **3 minutes** (screen on) or 2.5 s every **5 minutes** (screen off), stretching to every **10 minutes** while `Sleeping` with screen off.
- **Trigger burst**: accelerates to 20 s cadence (screen on) for 90 s after a step, significant motion, charger event, or radio change.
- **Hard screen-off caps**:
  - **0 active Wi-Fi scans** with screen off (passive OS-cached reads only).
  - **0 high-rate IMU bursts** with screen off (low-rate <= 10 Hz batched sampling only, minimum 60 s floor even after triggers).
  - **0 mic bursts** with screen off.
- **Measured budget on Tune**: `IdentityPowerMeter` integrates actual measured active milliseconds against Android's reported `Sensor.getPower()` currents and reports daily mAh (and %/day when `BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER` exposes real battery capacity) on both Identities' Privacy & Battery tab and Tune's **Ultimate's own footprint** card. Refuses to extrapolate until at least 2 bursts spanning 5 minutes are recorded.

## Permissions

**Zero new manifest permissions were added in any edition.**

- Both **Ultimate** and **Ultimate+** reuse permissions already declared for Sensors, Spatial, Footprint, Health and Recorder (`ACTIVITY_RECOGNITION`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `BLUETOOTH_SCAN`, `RECORD_AUDIO`, Health Connect read permissions).
- **Ultimate+** already declares `ACCESS_WIFI_STATE` and `BLUETOOTH_CONNECT`, so Wi-Fi fingerprints and bonded car Bluetooth work when opted in.
- Offline **Ultimate** keeps **no `INTERNET`**, **no `ACCESS_NETWORK_STATE`**, and **no `ACCESS_WIFI_STATE`** permissions; Wi-Fi/bonded-BT rows degrade honestly to `UNAVAIL` while the rest of the engine (IMU, light, proximity, barometer, steps, charging, time, Health Connect, optional mic bands, optional coarse GPS, learning, storage, Rules) runs in full.
- **No `ACCESS_BACKGROUND_LOCATION`** was added for this. (3.16.0 declares it in the two full editions for [Where did I leave it](LEFT.md) only, which is off until you turn it on.)

## Verification & what is not yet tried on a phone

Verified locally on Linux (JVM + Robolectric + Roborazzi):
- Pure JVM scorer tests against recorded Sensors-format CSV fixtures (`home_dim_evening.csv`, `work_bright_desk.csv`, `sleeping_dark_night.csv`, `walking_outdoor.csv`, `car_highway_vibration.csv`, `gym_active_workout.csv`, `rocking_gentle.csv`) and synthetic radio traces (`radio_traces.json`).
- Hysteresis / anti-flapping, ambiguous ties -> `Unknown`, permissions denied -> `Unknown`, GPS-off Wi-Fi Home/Work recognition.
- Incremental centroid learning, correction (`"this is actually Gym"`), rename, forget, versioned JSON round-trip, corrupt-file recovery, export, and Robolectric on-disk `deleteAll()`.
- Privacy tests proving salted per-install unlinkability, zero raw SSIDs/MACs/coordinates in JSON or bus signals, and immediate in-place PCM buffer zeroing in `MicBandAnalyzer`.
- Fake-clock duty-cycle timing, trigger acceleration, screen-off hard caps, and measured self-cost math.
- Sensed bus publishing and end-to-end Robolectric `RuleEngine` enter/leave + `undoWhenEnds` restoration.
- Roborazzi screenshots in Pulse, Paper and reduced-motion modes (`docs/screenshots/identity-*.png`).

**Not yet tried on a real phone:**
- Real-world accelerometer/gyroscope/magnetometer recordings inside different cars, buses, pockets and gym equipment (the CSV fixtures are synthetic waveforms in the Sensors CSV recorder format).
- Real Android Wi-Fi scan throttling, vendor Bluetooth `BluetoothClass` reporting for specific car head units, and bonded-device connection checks across Samsung/Pixel ROMs.
- Live `Sensor.getPower()` and `BATTERY_PROPERTY_CHARGE_COUNTER` readings over a 24-hour day to calibrate the measured mAh/day budget against Android's own battery stats.
- Long-running process survival when Android Doze puts the app to sleep (Phase 3 runs in-process while Ultimate is alive; persistent background scheduling and Phase 4 launcher card / Blueprint identity map / rule recipes are deferred).

## Opening a place (3.51.0)

Tap a place under **My places** to open it: where it is, what was picked up there, when you're usually there, and naming.

* **Codes or names.** The learner only ever needed salted codes, so that is all it kept. Codes can't be turned back into names. **Keep what it picks up** (off until it is switched on) also keeps each place's network, tower and Bluetooth names, their usual strength, and one spot on the map (last known location, at most 5 minutes old and good to 250 m). It fills in on the next visit: a look every 20 minutes until there are three, then every 6 hours, only while the screen is on.
* It is stored in the app's own files, never sent anywhere, and forgotten with the place. Devices that hide their name aren't kept.
* **Confirming** a place only teaches it the current surroundings when they fit that place. Before 3.51.0 it always did, which could mix two places.
* **Joining** makes an unnamed place part of a named one. Visits, hours and networks are added together.

## Your usual day (3.53.0)

Under My places: 24 hours, a colour for each named place. Slide along it. It uses the hour counts each place already had.

## 3.95.0: time to go

`LeaveSoon.kt`. Off until switched on under *Remember when I come and go*. `Stays.leaves` knows when you usually leave after coming at about this
time (four times or more, two thirds of them within 45 minutes). One inexact Android alarm waits for ten minutes before that, so nothing runs in
between and it can come a few minutes late. When it rings it looks again whether you are still there, and says it once per stay. Android passes
the notification on to a watch; the watch's globe also asks (`LeaveWire`) and shows it in the last two hours. It knows nothing about traffic or
about today being different.
