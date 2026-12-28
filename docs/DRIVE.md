# Drive mode and the dash cam (2.66.0)

Asked for: notice driving, make the phone easy to use in the car, and a dash cam that can start by itself; car detection next.
The first release is Drive mode and the dash cam. Car detection (cars, people and bikes, "too close" warnings) is planned for 2.67.

Both full editions (Ultimate+ and plain Ultimate) have it: the code is in `src/vision` (shared by the two) with the pure parts in
`main/drive/DriveLogic.kt`. It needs no internet. Plain Ultimate gained `BLUETOOTH_CONNECT` to list paired devices and recognise the car.

## 3.55: signs, your own lane, and parking

From a day drive recorded with the phone upright in its holder. None of this has been tried in a car yet.

- **Signs (Ultimate+, `SignReaders`, `RoadSigns.kt`).** PP-OCRv3's text finder and reader (Apache-2.0, 13 MB, fetched by
  `scripts/fetch-models.sh` with a checksum) on ONNX Runtime. Analysis frames are 1920×1080 when the camera allows it. While moving at 3 m/s
  or more and cool, it looks in turn at the band where signs stand and at the road strip, which is stretched 2.5 times taller because painted words
  lie flat. It rests at least as long as each read took. `SignText` only knows a short list of words. Everything else read, number plates
  included, is dropped in memory. A sign needs two reads within 3.5 s ("SIGNAL" then "AHEAD" confirm each other). A limit needs its label above
  it, and is forgotten after a sharp turn, 5 km or 10 minutes. Shown, never spoken. Not a safety system: far, small, dirty or
  electronic signs are missed.
- **Your own lane (`RoadAim`).** A box is in your lane by the lane lines when `RoadTrace` sees them, otherwise by the learned straight-ahead
  (where those lines meet on straight road) and the bend (turn rate from the gyroscope over speed).
- **Own bonnet.** While moving, a box over 55% of the width that reaches the bottom 12% is never a car. `BoxSteady` holds and eases the drawn boxes; warnings
  use the raw ones.
- **Parked (`ParkSense`).** Sure: stopped 4 s and the phone tilted 28° or more from how it was held (no red light or car right ahead in the last 15 s), or
  the car's Bluetooth dropped. Then 8 s to say "Still driving" before the spot is saved (a fix within 25 m), the trip ends and filming stops.
  Not sure: still for 45 s (4 min in traffic), it asks and changes nothing by itself. Alfie says it when he's on screen, otherwise a card.
- **Slip.** The same tilt while driving is a fall: warnings and sign reading wait until it has been steady for 2.5 s, and straight ahead is learned again.

## 2.70: night-drive fixes

From a night test drive (Galaxy Z Fold6):

- **Own-car false positives.** The detector put a box over the bottom of the picture (bonnet, dashboard, mount, glare) and
  `RoadWatch` read it as a car 2 m ahead. `RoadFilter` now drops (1) any box whose top is below the bonnet line
  (`DriveSettings.hoodLine`, default 0.68 of the height, slider in settings, drawn as a shaded band on the live view), and (2) boxes
  touching the bottom edge that stay put (IoU > 0.85) for 2 s while moving at 3 m/s or more; those places are remembered for the
  drive. `RoadWatch` also ignores leads under 3.5 m at 5 m/s or more, needs 3 consecutive frames (4 at night) of the same vehicle
  before it is the lead, and needs score 0.5 (0.6 at night). Night = mean luma under 60 on a 32×18 grid of the live frame.
- **Crash.** With the preview fallback, frames are 640×360; turned upright they are 360 wide, so
  `createScaledBitmap(upright, 360, …)` returned `upright` itself, which was then recycled while Compose drew it. The live frame is
  now always its own bitmap, and `LiveView` skips a recycled one.
- **Lag.** The live frame refreshes every 100 ms; detection runs on `detectRun` (its own thread) at most every 250 ms and is
  skipped while busy. The detector is created, used and closed only on that thread.
- **Recovery.** `DriveSignal.markDash` records when the dash cam started and is cleared on a proper stop; Home's
  `DriveResumeCard` offers "Resume Drive + dash cam" when a recording never stopped (under 6 h old), "Back to Drive" while
  recording, and "Drive mode" while the car is connected (`DriveResume.card`, tested).
- **Smaller clips.** `Recorder.setTargetVideoEncodingBitRate`: 5 Mbit/s at 720p, 9 at 1080p. Saved clips: Make smaller opens
  Squeeze with the clip.
- Heading (`DriveText.heading`, 8 points) next to the speed and in the stamp; "Save last 60 s"; Maps tile label.

Not built yet: street names (needs a geocoder, which sends your position to a server, so it would be opt-in), traffic lights and
speed-limit signs (needs a model trained for them), front + rear at once (concurrent cameras, few phones), multi-phone 360°.
None of 2.70 has been tried in a car yet.

## Noticing a drive

- **The car's Bluetooth** (`CarLink`, a receiver for `ACL_CONNECTED` / `ACL_DISCONNECTED`, which Android delivers to any app). It acts
  only for devices you marked as your car in Drive settings (`CarGuess` puts likely cars first: car-audio or hands-free device class, or a
  car-ish name). On connect, following *When you start driving*:
  - **Open Drive mode**: opens it straight away, only if Ultimate may "Display over other apps" (Android blocks opening activities from
    the background otherwise); else it asks.
  - **Ask me**: a notification with *Drive mode* and, if the dash cam is not Off, *Drive mode + dash cam*.
  - On disconnect: a dash cam that a drive started is stopped, and Do Not Disturb is put back.
- **GPS speed** (`DriveDetector`) while Drive mode or the dash cam runs: 15 mph (6.7 m/s) for 20 s is a drive; a gap of over 15 s
  between fixes starts the count again; a drive noticed from speed ends after 5 minutes under 1.5 m/s. While the car is connected,
  standing still never ends a drive. There is no all-day background location watching.

## Drive mode

Big tiles: Home and Work (addresses typed in settings), Say where (the phone's voice typing, then the route), Phone (the dialer), music
previous / play-pause / next (media keys, so whatever is playing), Open maps, and up to five recent places. Routes go to Google Maps
(`google.navigation:q=`), Waze (`waze.com/ul?...&navigate=yes`) or any maps app (`geo:0,0?q=`). Speed in mph or km/h (default from the
country), the time, and the drive status. Keeps the screen on; optional Do Not Disturb (priority only) while open, restored after.

## Dash cam (`DashCamService`)

- A foreground service (camera, plus location when allowed, plus microphone only with sound on), not exported, `START_NOT_STICKY`. It
  starts only from Drive mode on screen (Record, or *Start automatically* once Drive mode can tell you are driving) or from a tap on the
  car notification. It will not record if Ultimate's notifications are off: the notification (Recording, chronometer, loop size,
  *Keep last minute*, *Stop*) always shows while it runs.
- CameraX `VideoCapture` with a `Recorder` (1080p or 720p, falling back), one-minute clips (`setDurationLimitMillis`), each next clip
  started when the last finalises (a gap of well under a second). Clips go to the app's own `Movies/dashcam` folder.
- The loop (`DashLoop.toDelete`): before each clip, the oldest clips go until the loop fits its size (2, 4, 8 or 16 GB) and the phone
  has 1 GB free; never the clip being written.
- Keeping (`DashLoop.around`): a bump (`Impact.Bump`: linear acceleration of 2.5 g in two readings in a row, 10 s cool-down), a sudden
  stop (`Impact.SuddenStop`: 7 m/s lost within 2.5 s from GPS) or *Keep last minute* keeps the clip recording then, and the one before
  if the moment was in its first 30 s. Kept clips are copied to the gallery (`Movies/Ultimate Dash Cam`) and removed from the loop;
  Drive lists them (Kept clips) and so does the Library.
- The stamp (`OverlayEffect` from camera-effects): date and time, speed and coordinates, bottom left, white with a dark edge, drawn
  turned back by the buffer's rotation so it is upright in the video.
- A drive-started dash cam stops when the car disconnects, or after 10 minutes stopped with no car connected.

## Home screen (2.67, a moment since 3.12)

While Ultimate's home screen shows (`rememberDrive`), it notices a drive from your car's Bluetooth (`DriveSignal.car`, set by
`CarLink`) or GPS speed through `DriveDetector`, only when Ultimate already has location (it never asks there). Then "When you start
driving" decides: *Open Drive mode* opens it (with the dash cam when the dash cam is set to start automatically), *Ask me* leaves it to
the driving moment (see [MOMENTS.md](MOMENTS.md)), *Do nothing* shows nothing. A Bluetooth device whose class says car audio counts
even when it isn't marked; Drive mode then asks "Is this your car?" and remembers it. A drive noticed from speed ends when home comes
back after longer than a stop takes to count (`DriveDetector.expire`).

## Road watch (2.67)

While the dash cam records, an `ImageAnalysis` use case hands a 640×360 copy of the picture (the same shape as the video) to
`DashCamService.look` at most four times a second. It is turned upright, shown small in Drive mode (`LiveView`, in memory only), and,
with road watch on, given to `RoadDetector`: MediaPipe's object detector with EfficientDet-Lite0 (Apache-2.0, COCO), the model
Room scan uses, limited to car, truck, bus, motorcycle, bicycle and person. Nothing leaves the phone.

`RoadWatch` (pure, in `main`) turns boxes into readings. Ideas from openpilot (MIT, Copyright (c) 2018 Comma.ai, Inc.):

- The lead is the nearest vehicle in your path: centred within half a lane (1.75 m at its own distance) of the middle of the picture.
- Distance from box width: typical width (car 1.8 m, truck 2.5 m, bus 2.55 m, motorbike 0.8 m, bike 0.6 m) × focal length in pixels
  ÷ box width in pixels. The focal length comes from the lens and sensor size (Camera2), else a 70° field of view is assumed.
- Smoothed distance, closing speed from the slope over the last 1.5 s, gap = distance ÷ your GPS speed, time to collision = distance
  ÷ closing speed. A new vehicle (or a jump no car makes) starts the history again.
- Too close: gap under 1 s at 8 m/s or more, for 3 s; at most every 30 s. Brake: you at 5 m/s or more, lead under 40 m, closing at
  2.5 m/s or more with under 2 s left, on two frames in a row; at most every 10 s, and it keeps the clip (switchable). Traffic moved:
  stopped for 3 s within 12 m of a car, which then gets 3 m further away while you're still stopped; once per stop.
- Every warning needs your speed, so a parked phone never warns. Warnings are a tone, then words (navigation-prompt audio) if on.

If the camera can't record and hand out frames together (first a 16:9 copy is tried, then any size), it records only and says
road watch is off.

## Traffic lights, stop signs and trips (2.72)

Road watch also asks the detector for COCO's "traffic light" and "stop sign" (`RoadKind`). A light's colour is worked out from about
400 pixels inside its box (`TrafficLights.classify`, in `drive/Trips.kt`): a pixel counts as lit when its brightest channel is at least
150 and at least 70 above its dimmest; its hue then votes red (under 18° or 335° and up), amber (under 55°) or green (85° to 200°). It
needs at least max(3, n/120) lit pixels, and the runner-up colour must have no more than 60% of the winner's votes, else the light is
unknown. `SignalWatch` picks the most confident light, needs a colour to hold for a few frames, counts waits at red (once per stop)
and stop signs passed, and raises "Light's green" only when you are stopped and the light you waited at goes from red to green.

`TripLog` builds a `Trip` from the GPS fixes of a recording, when location is allowed and "Keep trip reports" is on. It covers
distance (haversine), moving time, average and top speed, stops, hard brakes (3.5 m/s² over 2 s) and hard starts (3.0 m/s²), and the
route cut down to 300 points. The trip also takes the counts from road watch, plus a smoothness score: 100, minus 6 per hard brake, 4 per
hard start, 5 per too-close moment and 8 per brake warning. Trips under 300 m are dropped. The last 200 trips are kept as tab-separated text in the app's private `files/trips.txt`;
nothing is uploaded, and the route sketch is drawn from the points themselves, without map tiles.

## Seat belt reminder (3.0.1)

A slim "Seat belt on?" bar at the top of Drive mode, once per drive. A drive is the dash cam's start, or when Drive first saw you
moving. It goes away with Yes, the x, or a swipe either way, and stays gone for that drive (kept while the app runs, so leaving
Drive mode doesn't bring it back). It also fades by itself after 3 minutes. If the opt-in chime check (2.74) hears a repeating chime
after you dismissed it, it comes back once as "That chime · seat belt on?". It never claims to know whether a belt is fastened. The
rules are in `SeatbeltNudge` (main, tested in `SeatbeltNudgeTest`), with a switch in Drive settings (on by default).

## Dash cam clip handover and interruption reports (3.5)

Reports said recording was interrupted near 2:06, early in the third 60-second clip, and it hasn't been reproduced off the phone.
3.5 hardens what changes at that moment and makes the next interruption report its own cause:

- At each Finalize the finished `Recording` is closed, and the next clip starts on the next main-loop turn (`main.post`), not
  inside the recorder's callback. CameraX allows one recording at a time and wants the last one stopped or closed first.
- Copying a kept clip to the gallery runs entirely inside `runCatching` on the io thread. An uncaught exception there (for example
  from `ContentResolver.update`) used to end the whole process.
- The 360-px live frame goes to `DashCam.frame` only while the Drive screen collects it. Otherwise it is recycled once measured.
- At `THERMAL_STATUS_SEVERE` and above, road watch skips detection while recording continues. From moderate up, preview and analysis
  already slowed down (3.4.x).
- The 2-second checkpoint records native heap too. When Android reports the exit, the Drive note adds its description, PSS, and
  for a Java crash the app's own crash record (type and first Ultimate stack frame) when it is within 10 s of the exit
  (`DriveCheckpoint.sameCrash`). Everything stays in app-private storage.

The belt check's MediaPipe input image is now closed after each look.

## Front camera belt check (3.2, experiment)

Off by default; a switch under the seat belt reminder in Drive settings. When the dash cam starts with it on, it asks CameraX
for a front and back pair that can run at once (`availableConcurrentCameraInfos`) and binds the usual back camera recording plus a
small front analysis stream together. If the phone has no such pair, or refuses recording plus the front stream, it unbinds and falls
back to the normal back-only binding, and the switch says why. Recording is never given up for the check.

The front stream is dropped frame by frame except while Drive mode shows the reminder (`DashCam.beltWanted`). Then, at most every
1.5 s, MediaPipe Pose finds the shoulders and hips (a hip out of view is guessed below its shoulder) and `BeltStrap` (main, tested in
`BeltStrapTest` with synthetic pictures only) measures the edges in a corridor along each shoulder-to-opposite-hip diagonal. A strap
makes edges that run across one diagonal and not the other; plain, striped and checked shirts don't. Two of the last three looks
must agree before it says "Belt strap seen" (the reminder then hides after 4 s); three misses in a row say "No strap seen". Too
dark, too far, or no shoulders is "can't tell" and leaves the reminder as it was. It never says the belt is buckled. Front frames are
looked at in memory and dropped; nothing from the front camera is saved or sent. It hasn't been tested on a physical device yet; the
Z Fold6 is the first to try.

## Next turn and chats (2.67)

With notification access (the same as Inbox), the navigation notification of Google Maps, Waze, HERE, OsmAnd, Organic Maps, Sygic,
MapQuest or TomTom is shown big at the top of Drive mode (`DriveSignal.turn`, in memory only, never logged). The map itself stays in
the navigation app. A row of one-tap apps holds your dialer, your SMS app and whichever of Discord, WhatsApp, Telegram, Signal,
Messenger, Slack, Teams and Meet are installed.

## Checked

- `DriveLogicTest`: drive detection (car, speed, gaps, long stops, nonsense fixes), bumps and sudden stops, the loop's deletions,
  which clips a Keep takes, clip names, speed/size/stamp text, navigation links and recent places, car guessing.
- `RoadWatchTest`: focal length, distance from box width (landscape and portrait), choosing the lead, too-close timing and
  cool-down, brake warnings from a hard stop ahead (and none when following steadily), no warnings without speed, traffic moved
  (and not when a car stops in front), switching warnings off, a car cutting in, the words shown.
- `RoadDetectorTest`: the real detector must find the bicycle and the pickup in a public-domain photo
  (`androidTest/assets/road_sample.jpg`). MediaPipe ships no x86_64 library, so on the CI emulator it is skipped; it runs on a phone.
- `DashCamTest` on the CI emulator (emulated back camera): records, Keep puts a clip of several seconds with video in the gallery,
  Stop ends the service, and live-view frames arrive alongside the recording (the emulator's camera refuses recording plus
  analysis frames, so there they come from a preview). A frame from the kept clip is saved with the test results to look at the stamp.

- `TripsTest`: light colours from pixels (red, amber, green, unlit, mixed), the green alert only after a red wait while stopped,
  waits and stop signs counted once, trip distance, stops, hard brakes and starts, route thinning, the smoothness score, and a trip
  that survives being saved and read back.

- `PhonesStripTest`: Drive mode's "Your phones" shows each phone's live picture, or exactly one button (Watch, or Start its camera).
- `YuvTest`: preview frames (padded rows, interleaved colour) turn into the right colours. When the camera refuses recording plus
  analysis frames, road watch takes frames from a preview into a small `ImageReader`. `DashCamTest` checks this path on the emulator.

Not yet tried on a phone: the car network and starting another phone's camera from Drive mode, and everything in a real car (Bluetooth connect and disconnect, opening over other apps, GPS speed, bumps,
the stamp's orientation on a mounted phone, recording with the screen off for a whole drive, battery and heat), road watch's
distances and warnings on real roads, the home screen card while driving, and next turns from Maps and Waze.

## Pop-out dash cam

While the dash cam records, leaving Ultimate (Home, or switching to maps) turns Drive into a small floating window (Android's picture-in-picture): the live picture, a REC timer, and a red edge when the car ahead is under a second away. Its buttons are **Keep this** and **Stop**, the same as the notification. Tap it to come back, drag it anywhere, or flick it to the edge to tuck it away. **Pop out** in the dash cam card does it at once. Nothing pops out unless the dash cam is recording, and the window only shows the picture already on the screen: nothing extra is saved or sent.

![The floating dash cam window](screenshots/dashcam-popout.png)

## Keep this

The dash cam records one-minute clips into a loop that keeps only the newest few GB (Settings), recording over the oldest. **Keep this** (formerly "Save last 60 s") copies the clip you are in to your gallery when it ends, plus the one before it if you tap in its first 30 s, so you always have at least 30 s before the tap. Bumps and sudden stops do the same by themselves.

## Where the road was bad (3.13.0)

While the dash cam records with "Keep trip reports" on and location allowed, `drive/RoadLog.kt` also notes what was felt and where:
bumps, hard braking and starts, sudden stops and warnings. Ask for it from the home screen, or see Trips. The file is the private `files/road.txt`.

- **Bumps** (`RoadBump`): only the push along gravity counts, so turning and braking don't. It must reach 0.45 g and stand 3.2 times above the
  usual shaking of the holder, at 4 m/s or faster. "Big" is 1 g. These numbers were chosen by reasoning and tested with synthetic motion; they
  have not been tuned on real roads yet.
- **Bad spots**: bumps within 30 m of each other are the same one, over every drive kept. GPS is good to about 20 m at speed.
- **A report** shares only the spots, as text with map links. It never says where a drive began or ended.
- **Wi-Fi**: every 20 s it reads the names the phone already hears. Only the number of networks, and the names of any that came along for
  1.5 km or more, are saved. Those are in your car, or in one going your way.
- **The Wi-Fi list (3.17.0)**: off until you turn on "Keep the Wi-Fi list". Then `drive/WifiLog.kt` keeps each network's name, channel, whether it
  asks for a password, and where the phone was when it heard it best, one file per drive in the private no-backup folder. The router's address is
  kept only scrambled with a secret made on the phone, to tell "passed before". Trips shows a list and a map drawn from the route itself.
  A dot is where the phone was, not the router. A network heard with no GPS fix within five seconds is left out. Android limits how often a
  phone may scan, so some networks are missed at speed.
- **Deleting a trip** deletes what was felt on it and its Wi-Fi list. Drives from before 3.13.0 have no bumps.

## Watching that you stay awake (3.90.0)

Off by default; "Watch that I stay awake" in Drive's settings. It needs the dash cam running and a phone that can run the front and back
cameras at once, the same way the belt check does; otherwise the setting says why it can't. `DashCamService.awakeLook` gives a front
picture to MediaPipe's face landmarker about six times a second while the car moves (about 11 km/h and up; it pauses when you stop) and
passes how shut each eye is and how open the mouth is to `Awake` (main, pure, `AwakeTest`). The picture is then dropped: nothing from
this camera is saved or sent, and the dash cam's own notification shows the whole time.

- **Wake up**: both eyes shut for 1.5 s, or a face that left the picture with its eyes already shut. The alarm sounds at the alarm
  volume, the phone buzzes, the watch buzzes three times, long (`CoachBuzz.Wake`), and it repeats every 2.5 s while they stay shut.
- **Take a break**: over the last minute the eyes were shut more than 15% of the time, or three yawns in ten minutes. Said at most
  every 15 minutes.
- **Can't tell**: no face in view, or no blink in 90 s (dark glasses). Drive mode shows it in orange. It never guesses.

How shut your open eyes look is learned slowly, so narrow eyes don't count as shut. In a tunnel, without a speed, it goes on for two
minutes. "Try it, parked" makes it watch for 20 s while the car stands. The limits come from general knowledge about blinks and tired
driving, not from tests with drivers, and it has not been tried in a car. It is a help, not a safety system: someone tired should stop.
