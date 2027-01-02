# Start here (any AI or person working on Ultimate)

Read this, then [docs/CURRENT_STATE.md](docs/CURRENT_STATE.md) (what works, what doesn't, what was never tried on a phone). Every feature has its own page: [docs/README.md](docs/README.md). Every version: [CHANGELOG.md](CHANGELOG.md).

## What it is

An Android launcher and toolbox in Kotlin and Compose, with Alfie, a small companion who lives on the phone, the watch and in a browser. One code base, seven editions. **Ultimate+** (`ultimateplus`) has the internet permission; **Ultimate** (`ultimate`) must never have it.

## Rules that are never traded away

- No ads, no analytics, no accounts, no automatic uploads. The cloud is never needed.
- Nothing records secretly. Camera and microphone always show it, and start from a tap or a switch the person turned on.
- No made-up data and no control that does nothing. What can't be known is left out, and said.
- Ask for a permission only on an explicit tap.
- A voice never proves who is speaking.
- Alfie's model can't act. It suggests; the app checks; the person taps.
- Tests, screenshots and docs use made-up people. Never commit anyone's real recordings, messages, places, names or addresses. This repository is public.
- Say what was tried on a real phone and what wasn't.

## Build and check

[docs/DEVELOPING.md](docs/DEVELOPING.md) has the details. Java 21, `scripts/fetch-models.sh` first.

```
gradle :wear:lintRelease :wear:testReleaseUnitTest                      # a minute, so first
gradle :app:testUltimateplusDebugUnitTest :app:testUltimateDebugUnitTest :app:testSqueezeDebugUnitTest
gradle :app:lintUltimateplusRelease :app:assembleRelease :wear:assembleRelease
```

- `src/main` has to compile for every edition. Shared phone and watch code is in `shared/java`.
- Lint is strict and blocks a release. Two builds at once don't fit in 16 GB.

## Working next to each other

- One branch per piece of work: `claude/...`, `codex/...`. Don't push to a branch someone else is on, and never force-push `main`.
- Open a pull request that says what was checked and what wasn't. Leave version numbers to whoever makes the release.
- Before starting: `git fetch`, look at the open pull requests and at "Being built" below.
- When two pieces do the same thing, compare them and keep the better one, not both.

## Before a release

The watch gets something new in every release that people install, too (Maurice asked for this). Say in the notes what it is.

1. Version in `app/build.gradle.kts` (and `wear/` if the watch changed), a note and a Try it for each new thing (`AboutInfo.kt`, `TryIt.kt`, `Fresh.kt`).
2. `python3 scripts/changelog-md.py`, and `python3 scripts/tools-md.py` after the tests ran.
3. The feature's page, `docs/CURRENT_STATE.md`, and the list below. `HandoffTest` fails when these still name an older version.
4. Every check green here and on GitHub, then merge, then run `release.yml`.

## Being built

As of **4.15.0**. Change this in the same pull request as the work.

| What | Where | State |
| --- | --- | --- |
| **Google Play**: Squeeze first (SDK 36, `.aab` from `release.yml`). Then a `play` edition of Ultimate+ | `claude/play-groundwork`, [PLAY_STORE.md](docs/PLAY_STORE.md) | Not tried on a phone on Android 16 |
| **Living Frame**: a spare phone shows pictures, the sky and your stars; other phones send pictures to it, the watch turns through them (`frame/`) | `claude/living-frame` | 3.89.0. Not tried on a phone yet |
| **Staying awake at the wheel**: Drive's front camera watches the driver's eyes and sounds an alarm, also on the watch (`drive/Awake.kt`) | `claude/awake` | 3.90.0. Not tried in a car or on a phone yet |
| **Hunches**: Alfie knows how the phone usually is at this hour and speaks up only when today differs; the question you often ask now is one tap away (`orb/Hunch.kt`, `alfie/Often.kt`) | `claude/ready-answers` | 3.91.0. Not tried on a phone yet |
| **Sound sessions** (Ultimate+ only, tool id `sound-session`, sessions/SessionTool.kt and SessionWave.java) | `codex/sound-sessions`, [Sound sessions](docs/SOUND_SESSIONS.md) | 4.9.0. Not tried on a phone yet |
| **Photo editor and Walk into a photo** (tool id `retouch`): `retouch/Look.kt`, `src/vision/.../retouch/`, `src/ultimateplus/.../retouch/` and `assets/walk.html`, wear `WalkActivity.kt`. No reshaping of faces or bodies. Next: what feels wrong on a phone, then more to do inside a photo | `claude/photo-editor`, [PHOTO_EDITOR.md](docs/PHOTO_EDITOR.md) | 4.15.0. Not tried on a phone yet |
| **Lanefall** (tool id `lanefall`): `assets/lanefall-*.js` and `lanefall.html`, `lanefall/`, wear `LanefallActivity.kt`, three.js by `scripts/fetch-three.sh`. Next: what feels wrong when played | `claude/next-414`, [LANEFALL.md](docs/LANEFALL.md) | 4.14.0. Not tried on a phone yet |
| **Board** (tool id `board`): Lumen (`mosrvs2025/excalidraw`) built by `scripts/fetch-board.sh` at a pinned commit, `board/BoardTool.kt`, `assets/board-bridge.js`, wear `BoardActivity.kt`. Change the canvas itself in Lumen's repository, not here. The computer view relays through `GlassServer` | `claude/next-413` | 4.13.0. Not tried on a phone yet |
| **Touch Bar** (`hid/TouchBar.kt` the layouts, `src/ultimateplus/.../hid/TouchBarFace.kt`). Next: layouts that follow the app in front, which needs a helper on the computer | `claude/next-412` | 4.12.0. Not tried with a computer yet |
| **Ears** (TinyASR: `speech/Ears.kt`, `src/vision/.../speech/TinyAsr.kt`, `cpp/tinyasr_jni.c`, `scripts/fetch-tinyasr.sh`). Next: live words in `VoiceEar`, other languages | `claude/next-411`, [EARS.md](docs/EARS.md) | 4.11.0. Recordings only. Not tried on a phone yet |
| **Inner Light** (tool id `inner-light`; `inlight/InnerLight.kt` rules, the run and motion, `Trips.kt` the experiences, `LightMusic.kt` the music, `Told.kt` what you said; `src/vision/.../inlight/` the flashlight, pages and art). The limits in `LightRules` are for safety: never loosen them. Next: your own songs with the light | `claude/inner-light`, [INNER_LIGHT.md](docs/INNER_LIGHT.md) | 4.9.0. Not tried on a phone yet |
| **Food** (`health/Foods.kt` the table and the reading, `FoodPage.kt` the page, `scripts/foods.py` makes the table). Next: barcodes, from the watch, how big a portion is by depth | `claude/inner-light`, [FOOD.md](docs/FOOD.md) | 4.9.0. Photos never tried with the real brain |
| **Electric walls** (`glow/Zap.kt`, `GlowShow.zapping`, `OrbService.zap`) | `claude/inner-light` | 4.9.0. Not tried on a phone yet |
| **Rooms in color** (`room/Surface.kt` the painted map, `ModelView.kt`, `RoomModel.kt` and `Glb.kt` to look at it and share it; `ArScan.kt` makes it while scanning). Next: real photos on the surfaces, filling small holes, the same for World Scan, standing in a saved room with the camera | `claude/real-scan`, [SPATIAL_SCAN.md](docs/SPATIAL_SCAN.md) | 4.8.0. Not tried on a phone yet |
| **Walkie-talkie and Morse** (tool ids `walkie`, Ultimate+ only, and `morse`; `shared/.../talk/Talk.kt`, `shared/.../morse/Morse.kt`, `talk/TalkHub.kt`, wear `TalkActivity.kt`). Next: Meshtastic radios over Bluetooth, friends without your pairing code, holding Alfie on home | `claude/walkie`, [WALKIE.md](docs/WALKIE.md) | 4.8.0. Not tried on two phones yet |
| **Motion by radio** (tool id `stir`, Ultimate+ only: `stir/Stir.kt` hears a line waver, `StirMap.kt` where, `stir/StirRadio.kt` the Bluetooth, `StirTool.kt` the page). Next: tune it on real readings from a real room, ESP32 boards that read Wi-Fi properly once Maurice has them, the glow inside a scanned room | `claude/walkie`, [STIR.md](docs/STIR.md) | 4.8.0. Never tried in a real room |
| **Beat Blades** (tool id `blades`, Ultimate+ only): slice blocks to any song (`assets/blades-core.js` hears the beat, makes the course and judges; `assets/blades.html` the picture and sound; `src/ultimateplus/.../blades/BladesTool.kt` songs, camera hands, watch; wear `BladeActivity.kt`). Next: two players through One Glass, a big screen, saving a run as a video | `claude/one-glass-2`, [BLADES.md](docs/BLADES.md) | 4.7.0. Not tried with real hands yet |
| **One Glass** (tool id `glass`, Ultimate+ only): several phones as one screen (`assets/glass-core.js` the rules, `assets/glass.html` the picture, `glass/GlassServer.kt` lets guests in, `src/ultimateplus/.../glass/GlassTool.kt` the page, wear `PulseActivity.kt`). All twelve ideas the owner asked for are in | `claude/one-glass`, [GLASS.md](docs/GLASS.md) | 4.6.0. Not tried on two phones yet |
| **Skate** (tool id `skate`): the phone as a skateboard (`shared/.../skate/`: `Grip` reads the hand, `Ride` is the game, `RideScene` look, `RideSound`; `src/vision/.../skate/SkateTool.kt`; `skate/BigScreen.kt` and `assets/skate.html` the big screen; wear `SkateActivity.kt`). Could follow: two phones racing, the watch or glasses as a second controller, more tricks, saving a run as a video | `claude/skate`, [SKATE.md](docs/SKATE.md) | 4.5.0. Not tried with a real hand yet |
| **Air Band** (was Air Strings, tool id `air-strings`): draw a shape in the air and play it (`shared/.../strings/`: `AirHarp` hands and hits, `Sketch` reads shapes, `PluckBox` sounds, `Looper` the loop, `StringScene` look, `WristStick` watch drums; `src/vision/.../strings/StringsTool.kt`, wear `StringsActivity.kt`, `DrumsActivity.kt`). Could follow: saving a song as a recording, several saved bands, Alfie playing along, the watch hitting the phone's drums | `claude/air-band`, [AIR_STRINGS.md](docs/AIR_STRINGS.md) | 4.4.0. 4.3.0 was tried on a phone, this one not yet |
| **Exact numbers**: `Lookup.lead` reads and says them, `BrainTalk.REMARK` has him add a word, `BrainTalk.settled` ends answers about you without a question. Changing spaces by voice (`Say.Space`). The watch measures its battery (`shared/.../air/Drain.kt`, wear `DrainLog.kt`) | `claude/plain-numbers`, [HELPER.md](docs/HELPER.md), [BATTERY.md](docs/BATTERY.md) | 4.2.0. Not tried on a phone yet |
| **Straight answers and the report for Claude**: guesses need your words and a tap (`BrainTalk.holds`, `VoiceHelper.maybe`), what was found shows first (`Conversation.looked`), his turns are timed (`insights/AlfieLog.kt`) and he can be tested (`Brain.checkup`). Next: read the first real report, then fix what is slow or wrong | `claude/straight-answers`, [HELPER.md](docs/HELPER.md) | 4.1.0. Not tried on a phone yet |
| **Background work**: `WhileHere` for every watch page that asks the phone, `Runs` for everything that goes on after the watch app closes | `claude/straight-answers`, [BATTERY.md](docs/BATTERY.md) | 4.1.0. Measured on the watch from 4.2.0 on, no numbers yet |
| **Several things in one sentence**: `make/Chain.kt` reads and checks it, `Maker.start` runs it, `VoiceHelper.chain` answers; from the watch the result comes back as `alfie:made:`. Rules read it, not the model. Could follow: his brain turning looser words into such a sentence, keeping one as a button, GIFs and cut-outs as steps | `claude/pipes`, [HELPER.md](docs/HELPER.md) | 4.0.0. Not tried on a phone yet |
| **Cymatics**: sound as sand, light or water (`shared/.../plate/`, `src/vision/.../plate/PlateTool.kt`, wear `PlateActivity.kt`). Could follow: saving a picture, a scene for charging and Living Frame | `claude/pipes`, [CYMATICS.md](docs/CYMATICS.md) | 4.0.0. Not tried on a phone yet |
| **Hidden layer**: art left at a place, seen through the camera there | `claude/hidden-layer` | Parked by Maurice. Written, never compiled |
| **Drop-down terminal**: `terminal/DropTerminal.kt`, saved commands and running them without a screen (`terminal/Saved.kt`, `sshclient/FarCommands.kt`), `alfie` and `last` in the shell (`TerminalBridge.kt`, `CommandTalk.kt`), from the watch (`air/CommandWire.kt`, `watch/WatchCommands.kt`, wear `CommandsActivity.kt`). Could follow: tools joined by saying it, asking before a command that deletes, a pull from the top edge | `claude/drop-terminal`, [TERMINAL.md](docs/TERMINAL.md) | 3.99.0. Not tried on a phone yet |
| **Spaces**: several homes, each a whole `pastState` (`launcher/HomeSpaces.kt`, `SpacesView.kt`, `LauncherRepo.goSpace`, `air/SpaceWire.kt`, wear `SpacesActivity.kt`). Could follow: a wallpaper picture each, turning straight from one home to the next | `claude/spaces`, [SPACES.md](docs/SPACES.md) | 3.98.0. Not tried on a phone yet |
| **How it was**: home as it was before each change, and back (`launcher/HomePast.kt`, `LauncherRepo.pastState`, `goBack`). A new home setting is covered once it is in `SettingsCodec.extras`; give it a name in `PastMath`. Also Journal on the watch (`air/PageWire.kt`, wear `JournalActivity.kt`) | `claude/home-back`, [LAUNCHER_LOOKS.md](docs/LAUNCHER_LOOKS.md) | 3.97.0. Not tried on a phone yet |
| **AI models**: every download on one page (`src/vision/.../models/Models.kt`, `ModelsTool.kt`, `ai/ModelUse.kt`). A new download gets a line in `Models.all` or `MoreModels.all`, and `ModelUse.mark` where it is loaded. Also a QR code on the watch (`air/CodeWire.kt`, wear `CodeActivity.kt`) | `claude/models-page`, [LOCAL_AI.md](docs/LOCAL_AI.md) | 3.96.0. Not tried on a phone yet |
| **Who said what**: voices told apart in a transcript (`voices/WhoSpoke.kt`, `VoicesUi.kt`), and **Time to go** (`identities/LeaveSoon.kt`, `air/LeaveWire.kt`). Could follow: transcripts without Android's recogniser, lines split where the voice changes | `claude/who-spoke`, [RECORDER.md](docs/RECORDER.md) | 3.95.0. Not tried on a phone yet |
| **Everyday tools**: cut out and erase (`cutout/`), karaoke (`karaoke/`), old photo fixer (`fix/`), GIFs and memes (`gif/`), QR codes (`qr/`), tuner and metronome (`pitch/`, wear `BeatActivity.kt`). Could follow: words that light up while you sing, drums and bass apart, more faces kept true | `claude/cutout`, [EVERYDAY_TOOLS.md](docs/EVERYDAY_TOOLS.md) | 3.94.0. Not tried on a phone yet |
| **Scan and PDF**: paper into PDF, and PDFs merged, split, signed, shrunk and locked (`src/vision/.../paper/`). Next: searchable scans, form fields | `claude/rewind`, [PAPER.md](docs/PAPER.md) | 3.93.0. Not tried on a phone yet |
| **Rewind**: the last 30 seconds to 2 minutes of the screen, kept in memory and saved after the fact, also from the watch (`capture/Rewind.kt`, `ScreenTape.save`) | `claude/rewind`, [CAPTURE.md](docs/CAPTURE.md) | 3.93.0. Not tried on a phone yet |
| **Quick tools by the thumb**: brightness, volume, music and 12 buttons you can swap, from a held swipe (`edge/QuickTools.kt`) | `claude/next-392` | 3.92.0. Not tried on a phone yet |
| **Clean speech**: wind and noise out of recordings, clips and Video to audio (`audio/engine/Hush.kt`), and the recorder on the watch (`watch/WatchTape.kt`) | `claude/next-392`, [RECORDER.md](docs/RECORDER.md) | 3.92.0. Not tried on a phone yet |
| **Live talk**: he listens again by himself, you can cut in, and he sees through the camera while you talk (`voice/Live.kt`, `voice/Sight.kt`) | `claude/live-alfie`, [HELPER.md](docs/HELPER.md) | 3.67.0. Not tried on a phone yet |
| **He thinks at night**: a diary page a day, one thing in the morning, the story of the week, and "why?" (`alfie/Night.kt`, `Weeks.kt`, `DiaryStore.kt`, `DiaryPage.kt`) | `claude/sunday-alfie`, [HELPER.md](docs/HELPER.md) | 3.69.0. Not tried on a phone yet |
| **Sixth sense**: he takes you to a thing in a scanned room. `room/Guide.kt` (`Aim`, `Floor`, `Ping`), `ObjectIdentity` (named things, where they were), `FindLayer`, `FindSense`, `find/FindWire` for the watch. Missing: Echo as a second opinion on what is ahead, one map over several rooms, carrying on for a moment when the camera loses its place, things found by any phone in the house | `claude/sixth-sense` | 3.66.0. Never tried in a real room yet |
| **The real sky and weather** over home, in his answers and round the watch's edge (`orb/SkyMath.kt`, `launcher/HomeSky.kt`, `weather/`) | `claude/weather` | Being tested |
| **Learning from chats** at night (`alfie/Picks.kt`) and **reading ahead**, so his first word comes sooner (`LmBridge.prepare`, `Brain.ahead`) | `claude/overnight-memory` | Tried on a computer, not on a phone |
| **Finding by meaning**: journal, chats and his answers (`alfie/Meaning.kt`, `src/vision/.../Meanings.kt`, `EmBridge.java`). Next: notes and recordings, photos by describing them | `claude/by-meaning` | Engine tried on a computer, not on a phone |
| **Today's Episode**: your day as a short film, live and as a Studio project (`episode/`). Next: his brain wording the lines, picking clips by meaning, glasses clips, an evening offer from him | `claude/episode` | Tested here, not on a phone |
| **His dressing room**: touch the part you want to change, clothes with weight, tricks, sun and moon (`shared/.../orb/Clothes.kt`, `Heaven.kt`, `orb/WardrobeCard.kt`) | `claude/wardrobe` | Written, being tested |
| **One set of controls** in every screen (`core/alive/Controls.kt`) | `claude/fluid` | Being tested |
| **One mood, seven centers**: journal, check-ins and chakras joined (`journal/Inner.kt`) | `claude/inner` | Tested here, not on a phone |
| **Journal**: a page a day or many, a sky of stars, exports that come back in (`journal/`). Next: the sound of what you said kept beside the words, a week put together by his brain | `claude/journal` | Tested here, not on a phone |
| **Try it with me**: leads you through what is new, asks how it went, one report (`orb/Tries.kt`, `home/TryPanel.kt`). Next: use what comes back to fix or cut | `claude/try-with-me` | Tested here, not on a phone |
| **Shift replay**: learns from one-minute lessons what work feels like in a pocket, counts runs and plays a shift back in 3D (`shift/Feel.kt`, `FeelService.kt`, `FeelPanel.kt`). Next: lessons from glasses clips filmed while the phone feels (clips never go into this repository), thoughts said out loud pinned to where and when, correcting a wrong guess on the ribbon, GPS outdoors to put the way on a map | `claude/shift-replay` | Tested with made-up pockets, not at work |
| Meta glasses | `claude/glasses` | Kotlin upgrade started, not compiled. See below |
| **The watch as an orbit**: Alfie in the middle, everything round him, Music with the song, Magic with moving pictures (wear `Orbit.kt`, `MusicActivity.kt`, `MagicActivity.kt`, `MoreActivity.kt`). Could follow: tiles | `claude/watch-orbit` | Drawn in tests, not on a watch |
| **Whisper**: devices recognise and message each other by near-ultrasound (`whisper/`: `WhisperCode`, `WhisperEar`, `WhisperTalk`, `Birdcall`, `Lower`, plus `WhisperEngine`, `WhisperTool`). Could follow: passing messages on from phone to phone, pairing by sound, distance with `PeerRange`, the watch, listening with a notification while the page is closed | `claude/whisper` | Tested with made-up rooms, noise and echoes, not with real phones |
| **Room tracking**: two phones see you from different sides, for buttons in the air and pointing at a phone (`room/RoomEyes.kt`, `EyeWire.kt`, `RoomView.kt`, plus `EyeCamera.kt`, `RoomTrack.kt`, `RoomEyesTool.kt`). Could follow: gestures with a direction, the ghost in 3D, running from the watch or headset, Echo filling in when nobody is seen | `claude/room-eyes` | Tested with made-up cameras, not with real phones |
| **Race your best**: a ghost of your best set beside you in the workout camera, and the watch counts (`health/Ghost.kt`, `GhostUi.kt`, `vision/WorkoutCamera.kt`, `shared/.../air/CoachBuzz.kt`). Could follow: the same for spells you teach the watch | `claude/ghost-coach` | Tested on made-up bodies only |
| **Finger taps**: the camera teaches the watch which finger tapped (`shared/java/app/ultimate/air/Knocks.kt`, `air/TapCourse.kt`, `watch/TeachTaps.kt`, wear `TapsService.kt`). Missing: a real wrist. How well it does is unknown until it is tried | Released in 3.72 | Tested on made-up hands and knocks only |
| **Stays**: when you came and went, on Places and for Alfie (`identities/Stays.kt`, `StaysCard.kt`). Telling you when it is about time to leave came in 3.95 | `claude/places-now` |
| **Smart sizes in Squeeze**: a few seconds tried on the phone's own encoder, then the smallest that still looks the same (`squeeze/model/SameLook.kt`, `engine/SameLookTrial.kt`). Missing: making it the default, once it is tried on phones | `claude/squeeze-same` | 3.70.0, in its checks |

Tried on a phone so far: his brain and his camera, on a closed Galaxy Z Fold6. A picture is answered in a couple of seconds.

## Next, in this order

1. **Glasses** (Ray-Ban Meta Gen 2), below.
2. **Keep looking**: he sees when asked since 3.67; next, he says what he sees as you move it. A phone from 2024 answers about one picture in a couple of seconds, so it is within reach.
3. **Fold to spin**: the hinge turns the cube, on a phone that folds. Everything also has to work on a narrow closed screen.
4. Alfie: he asks whether a pattern he noticed is right; the day as a few lines; search by meaning; rules made by talking.
5. **App pairs**: two apps side by side from one icon. Only worth it on a big screen.

## Glasses: what is known (read in Meta's docs on 27 December 2026, nothing built)

- `com.meta.wearable:mwdat-*` 1.2.0, on Maven Central. The app on the phone talks to the glasses through the Meta AI app. Needs **Kotlin 2.2**; this repository is on 2.0.21, so that upgrade comes first, alone.
- Only in **Ultimate+**, never in the offline edition. Set `com.meta.wearable.mwdat.ANALYTICS_OPT_OUT` to `true`. Never look without the person asking; the glasses' own light stays on.
- Stable: camera stream and photos, battery and worn state. The microphone and speakers are ordinary Bluetooth. Experimental, for testing channels only: "Hey Meta, start ...", speech to text on the glasses (stops after a minute), motion, buttons.
- The person needs a verified developer account and Developer Mode in Meta AI. `mwdat-mockdevice` stands in for glasses in tests.
- First: "start Alfie" and he looks and answers in your ear; remember where something is; read it out; the watch's wand to make him look. Later: nod and shake.
- [Setup](https://wearables.developer.meta.com/docs/develop/dat/getting-started-toolkit) · [voice](https://wearables.developer.meta.com/llms.txt?product=all&version=1.2&document=products/dat/sections/guides/voice-invocations) · [known issues](https://wearables.developer.meta.com/llms.txt?product=all&version=1.2&document=products/dat/sections/guides/knownissues)
