# Drive mode and the dash cam (2.66.0)

Asked for: notice driving, make the phone easy to use in the car, and a dash cam that can start by itself; car detection next.
The first release is Drive mode and the dash cam. Car detection (cars, people and bikes, "too close" warnings) is planned for 2.67.

Both full editions (Ultimate+ and plain Ultimate) have it: the code is in `src/vision` (shared by the two) with the pure parts in
`main/drive/DriveLogic.kt`. It needs no internet. Plain Ultimate gained `BLUETOOTH_CONNECT` to list paired devices and recognise the car.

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

## Checked

- `DriveLogicTest`: drive detection (car, speed, gaps, long stops, nonsense fixes), bumps and sudden stops, the loop's deletions,
  which clips a Keep takes, clip names, speed/size/stamp text, navigation links and recent places, car guessing.
- `DashCamTest` on the CI emulator (emulated back camera): records, Keep puts a clip of several seconds with video in the gallery,
  Stop ends the service. A frame from the kept clip is saved with the test results to look at the stamp.

Not yet tried on a phone: everything in a real car (Bluetooth connect and disconnect, opening over other apps, GPS speed, bumps,
the stamp's orientation on a mounted phone, recording with the screen off for a whole drive, battery and heat).
