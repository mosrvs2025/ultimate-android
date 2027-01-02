# Ultimate: current state

> Written against real source, builds and measurements, not from memory. Where something could not be verified without a
> physical device, it says so. Start with [AGENTS.md](../AGENTS.md), then this; `README.md` describes the product, `docs/ARCHITECTURE.md` the original
> module design, and `CHANGELOG.md` every version.

> **How old each part is.** Sections 1 to 4 are current. Sections 5 to 8 were written between 1.89.0 and 4.15.0 and say so where it matters.
> For anything newer, [CHANGELOG.md](../CHANGELOG.md) and the page for that feature ([list](README.md)) are right and this page is not.

## 1. Identity

| | |
| --- | --- |
| Version | **4.15.0**, versionCode **323** (`app/build.gradle.kts`) |
| Watch app | **1.63.0**, versionCode **64** (`wear/build.gradle.kts`) |
| Package | `app.ultimate.plus` (Ultimate+), `app.ultimate` (Ultimate, offline); other editions below |
| SDK | minSdk 29 (Android 10), targetSdk 36, compileSdk 36 |
| Signing certificate (SHA-256, public) | `d2143ab20357ef4678fe3e4f87197860b3e6121fc1342591993bf7b8086bfd7d` |
| Tools | Counted from the app: [TOOLS.md](TOOLS.md) |
| Language and size | Kotlin and Compose, about 58,000 lines in `app/` and `wear/`, plus Java (SSH) and a small C bridge (`app/src/main/cpp/needle_jni.c`) |

## 2. Check it yourself

```
git log --oneline -3 main
grep -nE 'versionName|versionCode' app/build.gradle.kts wear/build.gradle.kts
gradle :app:testUltimateplusDebugUnitTest --tests '*ToolInventoryTest'   # writes app/build/tool-inventory-ultimateplus.txt
```

Needs `scripts/fetch-models.sh` first (hand and face models and the Local AI engine are binaries and are never committed).

## 3. Editions

One code base builds seven apps (`productFlavors` in `app/build.gradle.kts`); `BuildConfig.HAS_*` flags decide which tools
and permissions each gets.

| Edition | Package | What it is |
| --- | --- | --- |
| **Ultimate+** (`ultimateplus`) | `app.ultimate.plus` | Everything, including SSH client and server, send to computer, network tools, the watch link, Octopus Mesh. Has the internet permission |
| **Ultimate** (`ultimate`) | `app.ultimate` | The same tools without those, and **no internet permission** (checked in CI). Local AI imports its model from a file instead of downloading |
| Studio, Traffic Inspector, Squeeze, Video to audio, Pluck | `app.ultimate.studio`, `.traffic`, `app.squeeze`, `.audio`, `app.pluck` | Single-purpose apps from the same code |
| Wear OS watch app (`wear` module) | `app.ultimate.plus` | Installed on the watch; same package and key as Ultimate+ |

## 4. Tools

[TOOLS.md](TOOLS.md) lists every tool with what it says about itself. It is made from what the app really registers (`ToolInventoryTest`, then
`scripts/tools-md.py`), so it can't remember a tool that is gone.

Not tools but part of the product: the Home screen (search bar, body pulse, live cards, tools), Settings (one screen since
2.45.0, see below), the Library and Activity tabs, the Open-with player (`PlayerActivity`, section 6.11), and background services.

### Settings (one screen since 2.45.0)

Until 2.44.0 there were two settings screens: the launcher's (gear on the home screen) and the app's "About and settings"
dialog. Since 2.45.0 there is one: `launcher/LauncherSettingsSheet.kt` (`LauncherSettingsSheet`) is the only settings
composable, with the page model in `launcher/LauncherSettings.kt` (`enum class SettingsPage`, `launcherOnly`,
`available(launcher, updates)`, `matching(query, pages)`).
- Pages: the launcher's seven (Themes, Wallpaper, Home screen, Favourites, App list, Gestures, Search) and the app's seven
  (What's new & version, Permissions & setup, Updates where the edition has Files, App and AI, Crashes & reports, Open-source
  notices). The app's pages are drawn by `home/SettingsSections.kt` (`appSectionItems`), which holds everything the old
  About screen did.
- Entry points: the home screen gear and the edit-home panel (`LauncherHome`, which owns page, draft, Peek and Back there);
  the settings button on Home and the info button of single-tool editions (`Shell.showAbout()` -> `UltimateRoot` ->
  `home/AboutScreen.kt` `AppSettings`, which owns page, draft and Back there and lands on About). Both draw the same
  composable on the same settings: `LauncherRepo.shared(context)` is one repo per process, used by `HomeActivity` and
  `AppSettings`, so a look applied from inside the app is on the home screen at once.
- Editions without the launcher (`HomeActivity.inThisEdition(context)` false) list only the app's pages. From inside the
  app there is no Peek (nothing to peek at); preview, Apply, Undo and the "Apply your changes?" question work as on the
  home screen.
- Back: page -> list -> where it was opened (home screen, or the tool / Home in the app), one Back handler per host.
- What's new lives behind the version number (3.54.0): `SettingsPage.About` is titled "What's new & version" and shows the version, every
  version since you last looked (`NewsState`), the whole history with a search box, then the phone's facts. Each note of a version has a
  Try it from `home/TryIt.kt` `links` (one entry per note, `NewsTest` fails a release without them); a link this edition can't open isn't
  drawn. There is no pop-up after an update: the version badge says New, Home has a card and the helper's "What's new" opens the page
  (`MainActivity.EXTRA_NEWS`). The dialog is only the welcome on a fresh install.
- Hub status lines and About layout (2.46.0 follow-up): app pages on the hub draw live one-line subtitles via
  `hubSubtitle` in `launcher/LauncherSettingsSheet.kt` (static `SettingsPage.subtitle` strings stay unchanged for search
  and tests), refreshing permissions (`setupCounts`), downloaded updates (`UpdateWatcher.find`), and crash counts
  (`app.insights.crashes()`) on resume; launcher pages keep their static subtitles. `AboutHero` in `home/SettingsSections.kt`
  draws a circular accent `AutoAwesome` icon beside the edition and accent-coloured version, a compact Device / System /
  Internet permission table (`AboutFactRow`, with `AboutInfo.deviceLine` avoiding repeated manufacturer names and offline
  editions showing `No (offline)`), side-by-side `Copy details` and `Report for Claude` (`InsightsSheet`) chips, and places
  `Privacy` directly under the hero before "What is …?" and the tools card.
- Tests: `launcher/SettingsUnifiedTest` (Robolectric, both entry points, Back, search, no-launcher edition),
  `launcher/SettingsPagesTest` (page model), `launcher/SettingsHubStatusTest` (JVM, `AboutInfo.deviceLine` and
  `hubSubtitle` fixtures), `launcher/SettingsFollowupTest` (Robolectric, hub live status lines, crash count, About hero
  facts and Report for Claude dialog), screenshots `shots/SettingsUnifiedShotsTest`
  (`docs/screenshots/settings-unified-*.png`). Verified on the build machine (Linux, Robolectric, no device): Ultimate+
  unit tests 1,348 total (1,252 executed, 96 skipped screenshot-only and hardware tests, 0 failures, 0 errors); watch 20
  run, 0 failures; lint (Ultimate+, watch) clean; Ultimate+, Ultimate and watch release builds; Ultimate's merged and
  packaged release manifests have no `android.permission.INTERNET`.
- **Not tried on a phone**: the whole screen from inside the app over a real tool, edge-to-edge insets and status bar icon
  colour over a light Material theme, the Allow buttons on Permissions & setup and live permission-count refresh on resume
  after granting/revoking on Samsung/Pixel, Install on Updates and live update-ready hub subtitle with a real downloaded
  APK, real OEM `Build.MANUFACTURER`/`Build.MODEL` strings and non-zero install dates on About, and a single-tool edition
  (only simulated by switching `HomeActivity` off in Robolectric; Squeeze, Audio, Studio, Traffic and Pluck were not built
  or run here).

## 5. Architecture

- **A tool** implements `core/Tool.kt` (`id`, `title`, `tagline`, `icon`, `headline`, `library`, a Compose `Screen`). All
  tools are listed in `UltimateApp.tools` and gated by `BuildConfig.HAS_*`. Tools in the `vision` and `ultimateplus` source
  sets are created by reflection (`Class.forName`) so smaller editions compile without them.
- **Source sets**: `main` (shared), `vision` (MediaPipe camera tools; Ultimate and Ultimate+), `ultimateplus` (SSH, mesh,
  watch link, checkup), one folder per single-purpose edition.
- **The senses bus**: `core/Senses.kt`. Anything that senses publishes `Signal(source, kind, label)`; its key is
  `source:kind`. `UltimateApp` forwards every signal to the Rules engine as `Event.Sensed`. Sources in use: `echo`,
  `watch`, `air`, `studio`, `body`, `spatial`.
- **Work and notifications**: `core/Work.kt` (`WorkHub`, `WorkService`) runs long jobs with progress and a notification.
- **Storage**: SharedPreferences, small JSON files and SQLite (notification log). Nothing is uploaded. Local-first is a
  design rule, and each opt-in sensor has a Stop.
- **Pure logic is separated and tested**: the maths for each subsystem lives in plain Kotlin files with no Android
  dependencies (`SpatialMath.kt`, `AirPointer.kt`, `IntentEngine.kt`, `MindCheck.kt`, ...), covered by unit tests.

## 6. Subsystems

### 6.0 Octopus Home: reliable cameras (2.48.0, Ultimate+ only)
Camera mode turns a phone into an explicitly armed home camera: a `camera` foreground service (`microphone` type only while sound is on) with
a visible notification that names who is watching and has Stop; persistent settings but never persistent arming (no boot arming, no sticky
restart, "Camera was stopped — tap to re-arm" after a crash or reboot); bounded-backoff recovery with Live / Reconnecting / Offline / Stopped /
Error states; health (battery, charging, temperature, link, uptime, last error) with thermal throttling; per-viewer ECDSA identities that the
camera's owner approves and can revoke; a Local Only network policy (default; no STUN, LAN peers only); wire hardening in `MeshWire` /
`MeshNode` (age-based replay guard, bounded pre-auth reads, reply correlation, persistent node id). Pure logic in
`app/src/main/java/app/ultimate/mesh/home/`, Android parts in `app/src/ultimateplus/java/app/ultimate/mesh/`. Full description, security
audit table, known limits and the two-phone hardware procedure: `docs/OCTOPUS_HOME.md`. **Not validated on a phone.**

### 6.1 Sensor fusion (what is and is not fused)
Fusion is done **per feature**, not in one global model:
- `air/IntentEngine.kt`: `IntentEngine` combines evidence from several senses as independent witnesses (noisy-OR with a
  fading window). `PinchFusion` uses it so the camera's thumb-to-finger gap plus a tap felt by the watch (`WristTap`)
  close a pinch the camera alone would not. Used by `AirModeService`.
- `spatial/SpatialMath.kt`: `SpatialModel` keeps each spatial sense's value, confidence and age, fades stale senses and
  drops them after 15 s; overall confidence is noisy-OR. Fed by `SpatialEngine` (Wi-Fi, watch beacon, place, motion).
- `senselab/SenseHub.kt` (Gesture Studio): puts phone proximity, light, gyroscope, linear acceleration, microphone
  loudness, the watch's motion and Echo's range on one timeline; `StudioMath` learns gestures across them.
- Echo with the camera: `echo/CameraRange.kt` and `vision/HandCalibrationTool.kt` pair the camera's distance (from palm
  size) with Echo's raw sonar range to fit a correction (`EchoCalibration`).
- **Not fused**: Echo, the camera and the watch's motion are not fed into `SpatialModel`; there is no single position
  estimate of you or your devices.

### 6.2 Echo (sonar)
`echo/`: `EchoEngine` (Motion mode: a steady near-ultrasonic tone, movement from the Doppler shift; `EchoDetector`,
`EchoMath`), `SonarEngine` and `Sonar.kt` (Distance mode: chirps, FFT, range and bearing; `SonarTracker`), `EchoCalibration`
and `CameraRange` (camera-assisted calibration), `LearnedGestures.kt` and `NeuralGestures.kt` (`SonarFeatures`,
`GestureModel` k-nearest, `TinyNet` a small neural network, `GestureBrain` which uses the network only when it beats example
matching on held-back examples; trained on the phone from examples the camera labels), `VoiceGate` (ignores your voice on
phones whose microphone is always processed), `EchoService` (foreground service), `EchoBench` (hardware probe).
UI (3.59.0): one picture (`EchoScene`) of your hand among measured distances, one button, and what the hand does (`EchoHands`): just look, volume,
brightness, or play notes. `AirDial` takes hold of a hand that stays still, turns with it and lets go when it stays still again or leaves; both are pure and
tested. The echogram, space map, spectrum, bench and camera calibration are under The lab. Leaving stops the microphone unless a rule listens for
Echo or you keep a dial on. "See in the dark" (3.60.0, `DarkSight`, `DarkScreen`): you turn once around with the phone held out, and the way each wall's echo
comes and goes places it; tested on made-up rooms only. "Camera calibration" (`vision/HandCalibrationTool`) and "Teach Echo" (`vision/TeachEchoTool`) are separate tools. Teaching (`echo/Teaching.kt`, `echo/EchoSight.kt`): the
camera says when the gesture was done, the 0.6 s of sound before that is kept, and only if a hand was heard in it. Echo guesses each
one from what it knew before it is told, which is the score on the screen. New examples are added to the old ones (150 each at most). Research notes: `docs/ECHO_RESEARCH.md`.

### 6.3 Air control (camera)
`vision/AirTool.kt` (screen: Hand, Face and Both modes, the gesture-to-action list, practice, watch strip, Record for
training), `HolisticCamera.kt` (one camera running the gesture recogniser and the face landmarker together; dark-room
detection and ring light), `AirMode.kt` (`AirModeService`: a foreground camera service that turns your hand into a
cursor in any app) with `AirCursorService.kt` (accessibility overlay that draws the cursor and performs taps, drags and
Back/Home/Recents; reads no screen content). Pure logic in `air/`: `AirPointer` (One-Euro smoothing, pinch with
hysteresis, tap/long-press/drag, drift rewind), `ShortcutHold` (hand-shape shortcuts need a still hold with a ring),
`ShapeLearner` (a `TinyNet` that learns your confirmed and abandoned holds), `FingerShapes` (per-finger shapes),
`FaceExpressions`, `AirGestures`/`AirActions`/`PhoneActions` (swipes, push/pull, signs and what they trigger),
`AirCommands` (the Ask pill's spoken commands), `PhoneContext` (pauses Air mode while the phone is held), `SenseRecorder`
(opt-in recording of hand points, pinch, sign, watch motion and events for training; no images; 50 MB cap; zip export).
MediaPipe models (`gesture_recognizer.task`, `face_landmarker.task`) are fetched at build time. The hand landmarker comes out of the gesture recognizer (`HandModel`). Release builds carry no x86 libraries; debug builds do, for the emulator.
**Playground** (`vision/PlaygroundTool.kt`): desk piano (`DeskPiano`: fingertip strikes need a lift then a downward tap;
finger pads or keyboard), air draw (`AirCanvas`), face fun (stickers and paint kept in face coordinates, `FaceFrame`),
hands-free calling by face (`FaceNavigator`: eyebrows, eye-look, head pitch, mouth/tongue, with live meters;
`TongueDetector` reads the picture below the lower lip because the face tracker has no tongue).

### 6.4 Watch integration
Watch app (`wear/`): `MainActivity` (Wear Compose; toggles for gestures, Share heart rate, Proximity beacon, wrist),
`PhoneLink` (Wearable MessageClient to the phone), `WristGestures` (flick, twist, shake from gyroscope and linear
acceleration; refractory time and rebound absorption), `HeartService` (foreground service: a measurement burst about every
5 minutes, closely only while heart rate is 110 or more), `BeaconService` (BLE advertisement carrying only Ultimate's
UUID), `Wand` and `WandService` (3.60.0: nine moves, asleep until three quick twists wake it, listening only while the watch's screen is lit), `WatchUpdate` (receives an updated watch APK from the phone).
Phone (`ultimateplus/.../watch/`): `WatchLink` (receives messages; publishes `watch:*` signals; debounces flick
rebounds), `WatchWand` (what each spell does; `Cmd.WAND` sends one to the phone `WhereAmI` is sure you stand at), `WatchTool`, `WatchSensors` (live graph, pause and scrub, Pattern Studio), `WatchInstaller` (pairs and installs
the watch app over wireless debugging with an embedded `libadb`), `WatchUpdater` (updates it over the Data Layer).
Shared in `main/.../air/`: `WatchFeed` (live motion for other tools), `WatchMessages`, `WristCalibration` (learns which
axis a flick turns about on this watch), `WatchPatterns` (teach-your-own motion patterns).

### 6.5 Intent engine
See 6.1: `air/IntentEngine.kt` (`IntentEngine`, `WristTap`, `PinchFusion`). It is the only place senses vote on one
decision today (the pinch).

### 6.6 Rules
`rules/`: `RuleModel` (`TriggerType`: Charging, Wifi, Headphones, BatteryBelow, AtTime, Notification, Copied, Sensed;
`SenseNames` lists the pickable signals), `RuleParser` (plain sentences such as "when my heart rate stays high, turn on Do
Not Disturb"; body, Echo, watch and spatial phrases), `RuleEngine`, `RulesService`/`LiveTriggers` (live triggers),
`RulesTool` (UI, history). Sensed triggers match `source:kind` signals from the senses bus.

### 6.7 Local AI
`ai/`: `LocalAi` (Cactus Needle 3 running on the phone through `NeedleNative` and `app/src/main/cpp/needle_jni.c`; the
35 MB model is downloaded once in Ultimate+ or imported in Ultimate), `AiTools` (11 actions and the JSON parsing, minimum
confidence 0.5), `AiActions` (carries them out, with Undo for volume and brightness), `PhoneCommands` (brightness, volume
and flashlight are read directly, without the model, and a model answer that does not fit the sentence is dropped).
The engine is a binary fetched by `scripts/fetch-needle.sh` at a pinned revision with SHA-256 checks; **without it the
build still succeeds but Local AI is a stub**, which is why the release workflow now checks the finished APKs. Notes:
`docs/LOCAL_AI.md`. It only proposes; you confirm (spoken commands with 80% confidence or more run directly).

### 6.8 Orb
`orb/OrbService.kt` (overlay service: the floating orb, bloom of actions, peek notes, drop target, glance badge),
`OrbMath.kt`, `OrbTool`. Spatial can open and close it when your watch comes close to or moves away from the phone
(`OrbService.BLOOM`/`CLOSE`, opt-in). More: [HELPER.md](HELPER.md).

**His brain** (3.61.0): Gemma 4 E2B on the phone through LiteRT-LM, 2.6 GB, downloaded once or picked from a file. `alfie/Brain.kt`, `LmBridge.java`, `Conversation`. It chats, reads
pictures and turns loose words into something to tap; it never acts. The editions without it have the stubs in `src/noai`. Needle (6.7) stays for quick commands.
**What it is told**: `NotesReader` and `Notes` (what you keep, one switch per kind), `PlanCatch` (plans in messages), `Known` (what you told him).
**His Lab** (3.64.0): [ALFIE_LAB.md](ALFIE_LAB.md). **His camera** (3.62.0): `src/vision/lens`. **Your places on a map** (3.63.0): `src/ultimateplus/world`.
**He looks things up first** (3.86.0): `alfie/Lookup.kt` finds up to three days in a question (ahead or back, by how it is asked), compares your numbers of those days, and joins plans, free hours and rain at the start of each thing, all without the model. `Lookup.COMING` tells him to start with what is on that day; without it he said he didn't know with the answer in front of him (`scripts/brain/looks.py`, 11 made-up questions). Planning by the model (`planner.py`) was left out: the phone does it at once and he would take seconds.

**Why, and what goes with what** (3.85.0): `alfie/Links.kt` links things in the finished days of `DaysReader` (measures in outer thirds, tags, shifts and their jobs) with Fisher's exact test and a limit on false finds (Benjamini and Hochberg), because a month with sixty songs always has one that fits. `Why` walks back from what you ask to what really was there; it stops at a tag. The phone says it, not the model: tried in `scripts/brain/why.py`, the model left steps out. `LinkMemory` keeps only the links you crossed out. `MindPage` draws the web. On made-up days: the real cause in 20 of 20 lives of 60 days, 16 of 20 of 30 days, 5 false links among the 20. The records give about 30 days, and apps only a week. `DayBook` keeps up to 400 days when you ask for it on that page (off by default, `noBackupFilesDir/days.json`, thrown away when switched off): the last week is taken as it is now, so deleted things go there too; older days are only filled in. A record says nothing about days before it first named something, or an app would be blamed for last week.

**He knows himself** (3.84.0): `alfie/AppTalk.kt` tells the model which version he is, when it was installed, and which of the new things (`Fresh`, `Tries`) you used, haven't, or said were broken. Only when the talk is about that, or he brings it up when you are tired. Give every new `FreshThing` a `name`. Measured with `scripts/brain/news.py`. `orb/InTurn.kt` lets one bubble wait for the other, and `ThoughtBubble` keeps its window one size while it grows, because a window resized every frame flickers.

**Finding by meaning** (3.87.0): `alfie/Meaning.kt` has the rules (pages cut in pieces, vectors in one byte each, what stands out near the best) and `MeaningIndex`, one file per source in `noBackupFilesDir/meanings`, keyed by a hash of each piece, so only new text is read and deleted text is forgotten. The model is EmbeddingGemma 2 Text 270M (165 MB, pinned by hash, downloaded only after a tap, Ultimate+), run by `src/vision/.../Meanings.kt` through `EmBridge.java`, closed 30 seconds after its last use. Something is always closest, also when you never wrote about it, so it is shown as "Close in meaning" and never called the answer. Tried with `scripts/brain/meaning.py`: 21 of 23 questions right first and 23 in the top three, where matching words found none. Not timed on our phones yet.

**Photo editor** (4.15.0, both full editions): filters, adjustments, touch-ups, erasing, backgrounds, crop, batch. **Walk into a photo** (Ultimate+): Depth Anything V2 Small on the phone, a 3D view, saved as a video; the watch can steer it. The editor is tested here without a phone; the walk-in page was run and filmed in a desktop browser with the real model. Neither was tried on a phone or watch.

**Lanefall** (4.14.0, both full editions; friends need Ultimate+): a lane tower-wars game in 3D or pixel art. Played in browsers here, including a second one joining over the network; not on a phone or watch yet.

**Board** (4.13.0, both full editions; the computer view is Ultimate+): Lumen, a canvas on Excalidraw, inside the app and offline. Tried with the real build in two browsers against a stand-in for the phone; not on a phone yet.

**Touch Bar** (4.12.0, Ultimate+): Keyboard & mouse has a sideways bar of Windows shortcuts, sliders and your own buttons. Not tried with a computer yet.

**Ears** (4.11.0, both full editions): TinyASR writes recordings down when its download is on the phone ([EARS.md](EARS.md)). Not tried on a phone yet. **Inner Light** (4.10.0, both full editions; nine experiences, music made on the phone, you tell what you saw): the flashlight on closed eyes, never faster than 12 flashes a second, after health questions, with a version that never flashes ([INNER_LIGHT.md](INNER_LIGHT.md)). **Food** (4.9.0, both full editions): say or photograph a meal, and a table on the phone works out about how much it is ([FOOD.md](FOOD.md)). **Electric walls** (4.9.0): the charging lightning zaps Alfie when he is thrown into it, and follows fingers on the sides. **Sound sessions** (4.9.0, Ultimate+ only, by Codex): [SOUND_SESSIONS.md](SOUND_SESSIONS.md). **Breathe** (watch 1.57.0). All tested with made-up sessions, meals and throws. None of it was tried on a phone or watch: not how the light looks, not how well his brain names a real plate, not how a zap feels.

**Rooms in color** (4.8.0, Ultimate+ only): a scan paints real surfaces instead of dots, a saved room can be turned like a doll's house or stood in, and it leaves as a `.glb` file. Tried on a real depth recording on a computer; never on a phone. [SPATIAL_SCAN.md](SPATIAL_SCAN.md).

**Walkie-talkie** (4.8.0, watch 1.56.0, Ultimate+ only): hold Alfie and your voice plays on your other phones over Octopus Mesh. **Morse code** (4.8.0, both full editions): sent with the flashlight, sound, buzzes or the screen, read from the microphone, the camera or taps. The reading and the voice pieces are tested with made-up sound and light; two real phones, a real watch and a real flashlight were never tried. [WALKIE.md](WALKIE.md).

**Motion by radio** (4.8.0, Ultimate+ only, an experiment): two phones that lie still notice someone moving by how a Bluetooth signal between them wavers; three or four show roughly where on a map. The Wi-Fi reading alone is the slow stand-in when there is one phone. Tested only with made-up rooms: how well it does in a real one is unknown. [STIR.md](STIR.md).

**Beat Blades** (4.7.0, watch 1.55.0, Ultimate+ only): a slicing game to any song. The phone finds the beat and makes the course itself; fingers, or both hands in front of the camera, are the blades; the watch page Blade buzzes with each cut. The beat finder is tested on made songs in `scripts/blades-test.js`, and robots played it in a browser. Not tried with real songs, real hands or a real wrist. [BLADES.md](BLADES.md). One Glass got Relay, X-ray, Portal and Grab.

**One Glass** (4.6.0, watch 1.54.0, Ultimate+ only): up to four screens lie on one table and show one picture; guests need only a browser. The rules are tested in `scripts/glass-test.js`, the server in `GlassServerTest`, and two real browsers played through the real server on one computer. Not tried on two phones. [GLASS.md](GLASS.md).

**Skate** (4.5.0, watch 1.53.0): the phone is a skateboard and Alfie rides it, on the phone, in a browser on a big screen (Ultimate+) or on the watch. Reading the hand is tested with made-up movements, whole runs with a made-up player, the big screen in a desktop browser with a made-up ride. Not tried with a real hand. [SKATE.md](SKATE.md).

**Air Band** (4.4.0, watch 1.52.0; was Air Strings): draw a shape in the air with one hand and it is an instrument, play it with the other, and loop it. Drums for the wrist on the watch. Reading shapes, hands, sounds and the loop are tested with made-up drawings and hands. 4.3.0 was tried on a phone by Maurice; what went wrong in that recording is fixed and was checked against the same hand movements. This version hasn't been tried on a phone or a watch. [AIR_STRINGS.md](AIR_STRINGS.md).

**Air Strings** (4.3.0, watch 1.51.0): strings pulled and played in front of the camera with both hands, and a small harp on the watch. The hand logic is tested with made-up hands and was tried on hand movements taken from a video; the sound's pitch is measured. Not tried with a phone's camera, and how late a note comes there is not known. [AIR_STRINGS.md](AIR_STRINGS.md).

**Exact numbers** (4.2.0): a plain question for one number about your days is answered by the phone, and his brain adds a few words. The words were tried with the real model on a computer, the rest with made-up days; not on a phone. [HELPER.md](HELPER.md).

**Rain as it is** (4.7.0): the forecast is asked for every 15 minutes instead of 45, again at once when you are some kilometres on, and also when home has no sky to draw. In the lower 48 states `weather/Radar.kt` (pure) reads NOAA's radar every 4 minutes while home is in front: always one of the same two-degree squares, so it doesn't say where you are. Radar and forecast settle together what falls (`Radar.air`); an echo with the sun out is not rain, and forecast rain goes only when the radar is clear and nothing was measured. Three pictures say when it starts or stops; on real pictures 81% of the rain it promised within half an hour came (13% by chance), and it says nothing when they don't agree. "Not what you see?" on the weather card puts it right for an hour. The map plays the last 90 minutes with towns from `towns.txt`. Outside the US it is the forecast alone.

**A place for the weather** (4.2.0): the card says which town the weather is for and lets you pick another; the sun, moon and Alfie follow it. Towns are 64,816 from GeoNames in `towns.txt` (`scripts/towns.py` makes it), so naming where you are asks nobody; a search online for a village or postal code sends what you typed to Open-Meteo. "What's the weather in Paris?" looks there. `weather/Towns.kt`, `launcher/PlacePicker.kt`. Tested with made-up places, not on a phone.

**Changing spaces by saying it** (4.2.0), also from the watch if it may control the phone. Not tried on a phone. [SPACES.md](SPACES.md).

**What the watch uses, measured** (watch 1.50.0): the battery noted about every half hour without waking the watch, and compared with and without each background part. Tested with made-up days, not on a watch. [BATTERY.md](BATTERY.md).

**Straight answers** (4.1.0): talk that only sounds like an order opens nothing, his guesses at a place, an app or a call wait for a tap, what the phone found shows before his words, and the ear on his card turns listening off. Tested with made-up sentences, not on a phone. [HELPER.md](HELPER.md).

**Report for Claude** (4.1.0): the old usage report plus how Alfie does here: what is installed, his last 60 turns with times, what you marked as wrong, a test with six made-up questions, battery use. The test itself has not run on a phone yet.

**Less work in the background** (4.1.0, watch 1.49.0): what was changed is in [BATTERY.md](BATTERY.md). How much it saves was not measured.

**Several things in one sentence** (4.0.0): one file through up to five steps (smaller, sound, noise out, words, short version), then an app, your computer, the clipboard, your journal or your notes; also asked from the watch (1.48.0). Reading the sentences is tested; the work itself was not tried on a phone. [HELPER.md](HELPER.md).

**Watch face corners** (face 1.4.0): on a real Galaxy Watch Ultra anything picked for a corner stayed invisible, because the watch reads a slot's width as its outer edge and cuts off the rest. Redrawn at the edge; the generator refuses to draw outside a slot. The emulator doesn't cut, so only a real watch can confirm it. [WATCH_FACE.md](WATCH_FACE.md).

**Cymatics** (4.0.0, watch 1.48.0): sound drawn as sand, light or water on a plate. The maths and the pictures are tested with made-up tones; hearing real sound through a microphone was not tried. [CYMATICS.md](CYMATICS.md).

**Peeling Alfie off a wall** and **sensors that say when they are unsure** (4.0.0, by Codex): he stretches before he lets go; Echo shows no side when two echoes compete, Movement marks steps where the phone was tilted, World Scan moves a piece only in directions the walls support. Tested here, not on a phone.

**Drop-down terminal** (3.99.0): your shells over any app from an edge swipe, commands kept as buttons (on this phone or a saved SSH host), a command's output piped to Alfie's brain, and your marked commands run from the watch (1.47.0). The startup script was tried in Android's own shell and the panel on an emulator; the swipe, the keyboard over other apps, his answers and the watch were not tried on a phone. [TERMINAL.md](TERMINAL.md).

**Spaces** (3.98.0): up to six home screens, each with its own everything except the wallpaper picture, on a cube you turn; one can come by itself in the car, at a place or at an hour, and the watch can switch (1.46.0). Tested with made-up homes; the spreading fingers, the car and the places were not tried on a phone. [SPACES.md](SPACES.md).

**How it was** (3.97.0): home remembers how it was before each change and goes back in one tap, with Undo. Tested with made-up homes; widgets that were taken off can't come back. **Journal on the watch** (1.45.0): speech becomes a page, and waits on the watch until the phone has it. The sending was tested piece by piece, not between a real watch and phone. [LAUNCHER_LOOKS.md](LAUNCHER_LOOKS.md), [JOURNAL.md](JOURNAL.md).

**AI models** (3.96.0): one page with every download, what it takes and what stops without it, and getting, stopping and removing it. Tested with made-up files and drawn in tests; no real download was started from it on a phone. **QR code on the watch** (1.44.0): drawn at watch size and read back on a computer, not scanned off a real watch. [LOCAL_AI.md](LOCAL_AI.md), [EVERYDAY_TOOLS.md](EVERYDAY_TOOLS.md).

**Who said what** (3.95.0): a transcript shows which lines are the same voice, never who that is. On a computer, four made-up talks between one, two and three real readers came out right on all 56 lines; real rooms, phones on a table and people talking at once were not tried. [RECORDER.md](RECORDER.md).

**Time to go** (3.95.0): a notification about ten minutes before you usually leave, which Android passes on to the watch, and a line on the watch's globe. Tested with made-up weeks. [IDENTITIES.md](IDENTITIES.md).

**Six everyday tools** (3.94.0): cut out and erase in photos, karaoke, an old photo fixer, GIFs and memes, QR codes, and a tuner with a metronome (also on the watch). All on the phone. Tested with made-up songs and pictures and a few openly licensed ones, not on a phone. [EVERYDAY_TOOLS.md](EVERYDAY_TOOLS.md).

**Scan and PDF** (3.93.0): the camera finds a page and takes it by itself; PDFs are merged, split, signed, shrunk and locked on the phone (PDFBox). [PAPER.md](PAPER.md).

**Rewind** (3.93.0): the last 30 seconds to 2 minutes of the screen wait in memory and are written only when you save them, on the phone, by voice or from the watch. [CAPTURE.md](CAPTURE.md).

**Clean speech** (3.92.0): wind, hum and rattle out of recordings, clips and Video to audio with GTCRN on the phone, Ultimate+ only; the watch can start, mark and stop a recording. [RECORDER.md](RECORDER.md).

**Hunches** (3.91.0): while the phone is awake and Alfie is out, `HunchStore` notes the battery and whether the sound is on for each hour, and in the evening the next morning's alarm: a few numbers a day, 45 days, in `noBackupFilesDir/hunch.txt`. `Hunch.tell` (pure) compares now with at least 8 such days, of which 85% agree (or 4 of the same weekday, all of them), and gives one thought with the numbers it rests on. A switch under "Check in on me" turns it off and forgets it. `Often` finds what you asked on three or more days around this hour in the saved chats; the chat's empty page and the watch show it.

**Staying awake at the wheel** (3.90.0, off by default): `drive/Awake.kt` decides from each look at the face whether to sound the alarm or suggest a break (pure). `DashCamService.awakeLook` runs the face landmarker on the front camera beside the dash cam, on phones that allow both cameras at once; pictures are looked at and dropped. The alarm uses the alarm volume, the phone's motor and `CoachBuzz.Wake` on the watch. See `docs/DRIVE.md`.

**Living Frame** (3.89.0): `frame/FrameModel.kt` decides what comes when and what stands under it (pure), `FrameStore` keeps up to 300 small copies in `files/frame` without where they were taken, `FrameShow` draws pictures, the real sky (`homeSky`) and, only when switched on and the journal isn't locked, the month's stars. `FrameActivity` starts it, `FrameDream` is the same as Android's screen saver. Pictures from another phone come over the mesh as a file with `to=frame` (`DeviceFling.frame`, `FlingHost`) and are decoded and made anew before they are kept; an older version there saves them to Downloads and the sender is told. The watch's `PicsActivity` asks `WatchPics` for one picture at a time (`WristPic`). Not in backups.
**Learning from chats** (3.88.0, off until turned on): `alfie/Picks.kt` has him pick lasting facts out of what you said, at night in `NightWorker` or with "Go over them now", and the phone checks them: every word must be yours, most of them from one message that says something (no question, no play, no secret; those with a password or a long number are never shown to him). `PickStore` keeps them with your own words in `noBackupFilesDir/picks.json`; what you take out stays out, and deleting a chat takes them along. Tried with `scripts/brain/recall.py`: 22 of 24 found, nothing wrong kept, half of it never looked at while tuning.
**Reading ahead** (3.88.0): `LmBridge.prepare` keeps two talks that have read their instructions, one for "is this a command" and one for the talk so far, each good for one question. `Brain.ahead` makes them when he is woken and after each answer, not in power save, and never again on a phone where the app went down doing it. On a computer the first word came after 1.0 s instead of 3.2 s. Questions about you still read their notes fresh: putting the notes beside the question was quicker, but he then left out numbers.

**Next for his brain, not built yet:** likely answers made before you ask, such as in the morning.

**Talking on the watch** (3.84.0, watch 1.32.0): held, he opens the watch's own voice typing (which may use the internet, like any typing there) and sends `alfie:ask:<words>`; the phone says `alfie:hm`, thinks in `WatchAlfie.asked` with a `VoiceHelper` that is `afar`, and sends `alfie:told:<answer>`. `voice/FromAfar.kt` holds what works from a wrist: nothing that opens or calls, also not when his brain turns your words into a command.

**The real sky** (3.83.0): `shared/.../orb/SkyMath.kt` works out where the sun and moon stand (pure, on the device), `launcher/HomeSky.kt` draws light, sun, moon and weather over home's background and moves only when the galaxy moves, `launcher/WeatherView.kt` is the line under the clock and its page, `weather/WeatherStore.kt` asks Open-Meteo in Ultimate+ only, after a yes, while home is in front, at most every 45 minutes. `SkyFixed` gives pictures in tests a fixed moment; without it tests draw no sky.
**Today's Episode** (3.83.0, both full editions): `episode/Episode.kt` turns a day into scenes and lines (pure; everything said is counted, nothing guessed), `EpisodeArt` draws a scene at any second and size, so the screen plays it live with nothing rendered, and `EpisodeMaker` films each scene with Media3 (`BitmapOverlay` per frame, the voice as a wave file) into its own clip of a Studio project. A locked journal stays out. `EpisodeFilmTest` films a scene on the CI emulator.
**His clothes and tricks** (3.82.0, phone and watch): `shared/.../orb/Clothes.kt` has `Sway` (how clothes lag, swing and rest; it asks for frames only while something moves), `Trick`/`Pose`/`Act` (one trick per outfit) and what is on his back. `Heaven.kt` is the sun and moon: the time of day by the season without knowing where you are, the moon's phase for real. `WardrobeCard.kt` is the dressing room; `Racks` is its pure part.

**One set of controls** (3.81.0, every edition): `core/alive/Controls.kt` and `Parts.kt` have Material's buttons, icon buttons, chips, switches, sliders, checks, progress and menus under the same names. Import them from `app.ultimate.core.alive`, never from `androidx.compose.material3`; `ControlsTest` fails otherwise. In the phone's own look they are Material's. Dialogs, sheets and text fields are still Material's, in the app's colours and corners.
**One mood, seven centers** (3.80.0, both full editions): `journal/Inner.kt` joins the journal's pages with the encrypted check-ins in You (pure). A page's mood is also a check-in with the id `page-<id>`; check-ins are also stars. Words never cross over. While You is locked nothing is read from it. `InnerArt` draws the centers, `RiseScreen` is the breathing (times and sound in the pure `Rise`), `Poster` the shared picture. Center levels come only from what you say; heart rate is shown beside them, never mixed in.
**Journal** (3.79.0, both full editions): `journal/Journal.kt` is everything pure (marks, search, memories, Markdown out and in), `JournalStore` keeps a file per page with photos beside them in `files/journal`, `JournalExport` writes the book (PDF), notes (zip), web page and text and reads notes back, `JournalSky` draws the month as a constellation, `JournalTool` and `JournalPageScreen` are the screens. It is in the locked backup. His brain only gets pages when *Your journal* is switched on in what he knows (off at first) and never while the journal is locked. The lock is on the screen; the files are in the app's private storage, not encrypted by us.
**Try it with me** (3.78.0, both full editions, top of What's new): `orb/Tries.kt` has the list of things to try with their steps, what was answered and the report; `home/TryPanel.kt` draws it. `Fresh.did` tells it that a thing really happened, and he asks a little later. When a release changes something that was said not to work, set `changed` on its `Trial` and it is asked again. New features worth a real test get a `Trial`.
**Count my runs** (3.77.0, both full editions, on the shift page): `shift/Feel.kt` turns accelerometer and gyroscope into looks of four seconds that are the same whichever way the phone lies, learns named things from one-minute lessons, tells the likeliest story of a shift and counts runs, with "unknown" for what is unlike every lesson. `FeelService` listens only for a lesson or, after your switch, while a shift runs, with its notification; the sensors keep their readings and wake the phone every 20 seconds where they can. `FeelStore` keeps the last 30 shifts. `FeelPanel` teaches and plays back. Tested with made-up pockets, not yet at work.

**Whisper** (3.76.0, Ultimate+ only): `WhisperCode` turns up to 96 bytes into tones between 17 and 19.8 kHz with error correction, `WhisperEar` listens on and on, `WhisperTalk` proves who is speaking with the Octopus Mesh code (a challenge and an answer, so a recording of an old answer is worthless) and seals private messages, `Birdcall` gives every device its song, `Lower` brings high sounds down and `Hums` knows steady sounds by what you named them. `WhisperEngine` has the microphone and speaker, only while `WhisperTool` is showing. Tested with made-up rooms, noise and echoes, not yet on real phones: range depends on each phone's speaker and microphone.

**Room tracking** (3.75.0, Ultimate+ only): `RoomEyesTool` has a main phone and helpers. `EyeCamera` reads joints with MediaPipe pose (seen and body joints), the lens from Camera2 and up from gravity. A helper answers `Cmd.EYES` from `EyeHelp`, only while its page is showing, with joints in `EyeWire` and never a picture. `RoomTrack` on the main phone asks about nine times a second, solves where the phones stand with `RoomFit` (walk about 20 seconds, places kept per phone), meets joints with `RoomMeet`, and notices a moved phone with `EyeDrift`. `SpotTouch` is a hand resting in a spot, `PointAt` an arm at a phone, which the wand then prefers (`RoomTrack.pointed`). Drawn by `RoomView`. Tested with made-up cameras, not yet with real phones.

**The watch app** (watch 1.28.0, 3.74.0): `Orbit.kt` is the first screen, Alfie with `Planet`s round him; `Ring` is its geometry, `Front` and `Habit` (kept on the watch) choose what comes first. `MusicActivity` asks the phone with `NowWire` ("now?", answered by `WatchNow`) while it is showing. `MagicActivity` has the hand tricks, one to a page. `MoreActivity` has the switches. `WristEngine` reads flicks and the live stream for whichever page shows. `WatchPagesTest` draws the real pages; run with `-Pscreenshots` to look at them. My devices always starts with the linked phone (`WatchDevices.phone`), mesh or not. `WatchEyeActivity` is that phone's camera for the watch: a visible screen, never a service, open only while the watch asks. `WandActivity` teaches the wand, with `SpellBook` saying what each spell does. A new watch feature is a `Planet`, a `Trick` or a row in `MoreList`, never a new list.

**Race your best** (3.73.0, watch 1.27.0): Health → Workouts → camera → Race my best. `health/Ghost.kt`: `GhostRecorder` writes the joints eight times a second and when each rep was done, `GhostStore` keeps one per exercise (`files/ghosts`, only a better set replaces it), `GhostPlace` sizes it to you and puts it at your side (above you on the floor), `GhostRace` says the few things worth hearing. `GhostUi.kt` draws it. `CoachBuzz` (shared) is what the watch feels. Tried on made-up bodies only.

**Finger taps** (3.72.0, watch 1.26.0): Watch → Finger taps. `shared/.../air/Knocks.kt` is on both: the watch finds each knock (`Knocks`), sends its 72 numbers and time (`TapWire`), never the movement around it. `TeachTaps` (camera) names the finger with `TapEye`; `TapCourse` runs the lesson: ten taps a finger, ten ordinary knocks, then every tap guessed from the rest, and fingers under 7 in 10 are left out. The watch keeps the result (`TapModel`, five nearest) and `TapsService` works alone while its screen is lit; two taps of one finger (`TapTwice`) send its name. Tried on made-up knocks only.

**Stays** (3.71.0): when you came and went, off until you say yes on Places → Now. `identities/Stays.kt` is pure: each look adds to the list (a walk under 45 min or 9 quiet hours stay one stay, a drive over 10 min ends it), and says when you usually leave (four alike days) and where to. `StaysStore` keeps 90 days in `stays.txt` under the place's code, not its name. `StaysCard` shows it; `NotesReader` gives it to Alfie, and `Notes.recall` adds the diary page of a day you ask about.

**Smart sizes** (3.70.0): Squeeze's `Preset.Smart` starts from Balanced's plan. `SameLookTrial` encodes three 1.5 s pieces on the phone's own encoder, once at a very high bitrate and then at up to four lower ones, and compares nine frames of each (SSIM of 8x8 blocks, `model/SameLook.kt`, pure). The smallest passes when it loses under 2.2%, or at most 1.3 times and 1.2 points more than Balanced does. Down to 30% of Balanced, never above it. 90 s at most, and anything that fails means Balanced. `SameLookDeviceTest` runs it on the CI emulator. How long it takes on a phone isn't measured; the job's log says it.

**Weeks** (3.69.0): `alfie/Weeks.kt` is pure: `Weeks.facts` (Sunday to Saturday, compared a day at a time, at least four known days), `Weeks.songs`, `Weeks.spread` for the photos, and `Wonder`, which decides when he asks "why?" (a day that stood out, not a run, at most every third day, never when an earlier answer fits). `Nights.week` tells it, `DiaryStore` keeps weeks in a second file, `WeekPhotos` shows thumbnails of `DCIM/Camera` without copying. Your answer is `Page.why`.

**Diary** (3.68.0): `alfie/Night.kt` is pure: `Night.clues` (an unusual day, a run of days), `Night.links` (a few fixed pairs, at a much stricter chance than a question you ask) and `Night.checked`, which throws out his words when they hold a number or a name the facts don't. `NightWorker` runs on the charger with the screen off, once a day; `Nights.write` makes the page; `DiaryStore` keeps it in `noBackupFilesDir`. Off until turned on. `DaysReader.rows(alone = true)` reads while the phone is locked, for this only; pages are never shown behind the lock.

**Live talk** (3.67.0): `voice/Live.kt` has the pure parts, `Aloud` (which sentences can be said while the answer is still being made) and `CutIn` (your voice over his own echo), and `Listener`, which has the microphone only while he can be heard and the card is open. `VoiceMouth.Flow` speaks a growing answer, `VoiceEar.start(lead)` gets the second you spoke over him. `voice/Sight.kt` is the camera in the card: one picture a question, deleted after it; `Seeing` decides which words are about it. Not tried on a phone yet: how well he hears you over a loud speaker is the open question.

**Sixth sense** (3.66.0): Room scan leads you to a thing. A saved room is recognised by its shape (`Aligner`), so what is saved can be placed in the live camera: `Guide.aim` says where from the view matrix, `Floor.way` goes round what the scan saw as solid, `Ping` makes the sound for each ear with the first bounce off each known wall, and `FindWire` is what the watch plays. `RoomObject.pin` is something you named: no scan can call it missing. `RoomObject.was` is where it stood before, with from and to. ARCore needs light, so the phone's light comes on in the dark; with no light at all it can't find its place.

**A cart is not a car** (3.65.0): `IdentityScorer.scoreCar` needs car Bluetooth or speed; shaking and magnetics only support it, `SignalFrame.onFoot` (the watch) rules it out, and what stays connected on walks (`personalBluetoothHashes`) counts for no place. **A recording cut off by an update comes back**: `MovementStore.rescue`, `fusion/WalkStory.kt` (also the review's headline, with the watch's steps in it).

**Two things at once, and saved chats** (3.65.0): `alfie/TwoThings.kt`, `DaysReader.kt`, `ChatStore.kt`; HELPER.md has how. **He is the cursor** (3.65.0): `air/Rider.kt`, `src/vision/vision/AlfieCursor.kt`. **Workout goals, the replay and the sky** (3.65.0): `health/Training.kt`, `orb/LivingSky.kt`.
**On other screens** (3.63.0): the watch (`wear/`, `shared/java/orb`) and a page your phone serves to your computer's browser (`web/AlfieWeb.kt`). He never gets your notes there.

### 6.9 Spatial
`spatial/`: `SpatialEngine` (Wi-Fi RSSI of the connected network and a scan list, the watch's BLE beacon through a service
UUID scan, steps and heading, capability detection for BLE, UWB, Wi-Fi RTT, Bluetooth channel sounding),
`SpatialMath.kt` (`RssiFilter` Kalman filter, `ProximityZones` Near/Mid/Far/Gone with hysteresis and dwell and a two-step
calibration, `StepPath`, `Heatmap`, `Fingerprints` for place recognition, `SpatialModel`), `SpatialService` ("Keep sensing"
foreground service with Stop), `SpatialTool` (dashboard: fused senses with confidence, watch rings, Wi-Fi, walked signal
map, places, capabilities). Output is zones and similarities, never metres.

### 6.10 Contextual intelligence already implemented
- **You** (`timeline/YouTool.kt`): Today (`health/YouToday.kt`: mood check-in `MoodLog`, an explainable day read
  `MindCheck`, body, phone life, money and health facts read from notifications `NotificationFacts`, learned
  patterns), Days (search every record), Patterns and Privacy (`footprint/`), "About me" for any AI.
- **Health** (`health/`): Health Connect reader, `HealthInsights` (correlations between health data and phone use),
  `HeartWatch` (high/calm heart-rate moments published as `body:*` signals), `LiveHeart`.
  Daily activity (2.27.0): `ActivityMath` (pure: active minutes, walks, usual day, pace, week), `ActivityData` (Health Connect reads and an on-phone cache of finished days), `ActivityScreen` (You → Activity and the Home card); design notes in `docs/ACTIVITY.md`.
- **Home** (`home/`): Body pulse strip, time-of-day tool ranking (`HomeLayout`), insight cards.
- **Notifications and clipboard**: logs with fate and sender analysis (`inbox/`, `insights/`), `Focus`, `Screen time`.
- **Search** (`search/`): command palette across apps, people, messages, files and tools; verbs like "play" and "open"
  are understood; "YouTube notifications" opens Notification history already searching.
- **Learning on the phone**: `ShapeLearner` (your hand shapes), `GestureBrain` (Echo gestures), `WatchPatterns` (your
  motion patterns), `PhoneContext`, `VoiceGate`. Nothing leaves the phone.

### 6.11 Player
`player/PlayerActivity.kt` and `PlaybackService.kt` (Media3 session): Ultimate+ appears under "Open with" for audio,
video and pictures; album art, seek, skip, folder queue, repeat, speed, sleep timer, background playback.

## 7. Release and CI

- `.github/workflows/android.yml` (tests, lint and minified release builds on pushes to `main` and pull requests, as two jobs side by side: `android` for Ultimate+, `plain-and-watch` for the rest),
  `terminal-smoke.yml` (emulator test on pull requests), `ultimate-companion.yml` (separate companion preview build),
  `release.yml` (**Release APKs**, run manually from Actions).
- `release.yml` fetches the models and engine, runs every edition's unit tests, builds and signs every edition and the
  watch APK with the permanent key from the `ULTIMATE_KEYSTORE_BASE64` and `ULTIMATE_KEYSTORE_PASSWORD` repository
  secrets (alias `ultimate`; secrets never appear in logs or files), writes `SHA256SUMS.txt`, and publishes release
  `v<versionName>` with notes taken from the in-app changelog.
- Guards (new): refuses to publish when a newer release already exists, or when the version was already released from a
  different commit; refuses to publish unless every APK carries the signing certificate in section 1, the right
  versionName and versionCode, the three MediaPipe models and a real (not stub) Local AI engine, and unless the offline
  edition has no INTERNET permission.
- Updating over an installed build only works with the same signing key. A build signed with another key installs fresh
  but cannot update (this happened to two local test builds in this project's history; they were replaced).

## 8. Known limitations, bugs and unfinished work

Verified by tests (pure logic) versus **not verifiable without hardware**:
- **Not validated on real hardware by automated tests** and reported only anecdotally: Spatial's BLE beacon on a Galaxy
  Watch Ultra (SM-L705U) and its zones, Wi-Fi scanning limits (Android throttles scans to a few per minute), the walked
  map's drift, the watch heart-rate bursts and the beacon service on Wear OS, Air mode and Playground tracking quality,
  Echo accuracy on different phones (many filter ultrasound), the new media player's folder queue.
- **Identities (2.44.0) not yet validated on a phone**: built by Gemini and independently re-verified on the build
  machine (1,323 Ultimate+ unit tests, 0 failures, 90 skipped incl. screenshot-only tests; lint clean; release builds;
  Ultimate merged manifest has no INTERNET). Its motion/light/sleep fixtures are synthetic CSVs, not real recordings, so
  classification thresholds (car vs bus, gym vs walking) are untuned. Unverified on hardware: Wi-Fi scan throttling, car
  Bluetooth class detection, Health Connect reads, the optional mic-bands burst, survival under Doze (the engine runs
  in-process while Ultimate is alive). The "measured self-cost" figure multiplies measured sensor-on time by the
  manufacturer-declared `Sensor.getPower()` currents, so it is an estimate, not a battery-gauge measurement.
- **Hardware limits**: Bluetooth channel sounding (true distance) needs Android 16 on phone and watch and supporting
  chips; the build SDK is 35, so the app only detects it. The Galaxy Watch Ultra has no UWB. Wi-Fi RTT needs 802.11mc
  routers. Wear OS 5 and Health Services give no live HRV or SpO2 to this app yet.
- **Not built**: fusing the watch's motion, the camera and Echo into `SpatialModel`; pinch and fist-clench detection on the
  watch; wrist-rotation menu navigation; combined hand-plus-watch gestures; counting taught watch patterns all day (they
  are matched only while the Watch screen streams); automatic anomaly bookmarks; routing Echo's sound through the
  earpiece; a camera view inside Echo; 3D piano keyboard and AR pinning (needs ARCore); a larger "Smarter Local AI" model
  (Gemma or Qwen); deep links from History records into the exact YouTube video; two-hand tracking.
- **Known behaviour to be aware of**: Local AI is a small model and only proposes; brightness needs the "Modify system
  settings" permission once. A phone call from the Call tab needs the call permission (otherwise the dialer opens). On
  devices without telephony the Call tab is hidden. Tablet layouts exist for Home, Air control and Files only.
- **Build environment**: the build is memory hungry (lint across seven editions); on small machines run Gradle tasks one at
  a time (`--max-workers=2`). Robolectric prints a harmless `DirectoryNotEmptyException` at test-JVM exit. The emulator
  workflow occasionally fails while downloading the NDK on GitHub's runners; re-run it.
- **Git-ignored binaries**: `app/src/vision/assets/*.task` and `app/src/main/cpp/needle/` are fetched by
  `scripts/fetch-models.sh`. A checkout without them builds a degraded app silently; CI and the release workflow now
  check for that.

## 9. How it is checked

Every version runs the unit tests of Ultimate+, Ultimate, Squeeze and the watch app, lint, and minified builds of every edition, on a computer and
again on GitHub before it is published. `terminal-smoke.yml` and `watch-face.yml` run the terminal and the watch app on emulators. `release.yml` then
refuses to publish an APK with the wrong key, version, models or permissions (section 7).

None of that has a camera, microphone, speaker or radio in it. What only a phone can show is listed in section 8 and in each feature's page.

## 10. What is next

What is being built now, by whom and on which branch, and the order of what comes after: [AGENTS.md](../AGENTS.md). What it learns about you, planned and built:
[ADAPTIVE_INTELLIGENCE_RESEARCH.md](ADAPTIVE_INTELLIGENCE_RESEARCH.md).
