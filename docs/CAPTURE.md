# Capture

Records the screen, or films with the camera while the screen is off or another app is open. Code: `app/src/main/java/app/ultimate/capture/`. In Ultimate and Ultimate+.

![Ready to record](screenshots/capture-screen.png) ![Recording](screenshots/capture-rolling.png) ![Camera](screenshots/capture-camera.png)

**One Record (3.54.0).** Voice, Video and Screen share one page (`RecordHub`, whichever tool opened it) and one card (`RecordActivity`). Record on the helper, the home dial, the shade, the widget and the app icon's menu all open that card; the next tap starts. While something records, the card says what and stops it. Editions without Capture keep going straight to the voice recorder.

![The Record card](screenshots/record-card.png)

**Start it** with the big button, with the *Record screen* or *Film* tile in Quick Settings (the page offers to add them), from the [floating helper](HELPER.md)'s tools, or by [saying](VOICE.md) "record my screen" or "record a video in the background". Android asks before every screen recording; that question can't be skipped.

## The screen

- **Sound:** none, your voice, the phone, or both mixed into one track, so every player plays both (`Mixer`). Apps may refuse to have their sound recorded, and calls always do.
- **Picture:** the short side at 1440, 1080 or 720, 30 or 60 pictures a second, in an mp4 (`ScreenTape`). Since 3.56.0 it is HEVC where the phone has a chip for it, else H.264, at a rate fit for a screen (`CaptureMath.bitrate`): about 14 MB a minute at Normal on a tall phone, about a quarter of before. It varies where the encoder can, so a still screen takes less. The page says what it aims for, the notification what it came to. Folding or turning the phone goes on in the same video, with borders.
- **Pause** is taken out of picture and sound alike (`PauseClock`).
- **My face in a bubble:** the front camera in a round window; drag it, tap it for its size. Its ring moves with the sound. Needs *display over other apps*.
- **Show my taps** (`Taps`): inside Ultimate a dot follows the finger. Android doesn't tell an app where you touch another one, so elsewhere the thing you pressed gets a ring, through the Edge gestures accessibility service, which hears presses only during such a recording. Apps built on Compose often don't report a touch, so there is no ring there. Android's own *Show taps* (developer options) puts a dot in every app; with it on, ours stay out of the way. Never on keyboards, passwords or private pages, and nothing is kept.
- **Pen on the screen** (`ScreenInk`): a small pen at the edge, which you can drag. A tap makes the screen paper: four colours, arrows, take one back, and the tick gives the screen back. Needs *display over other apps*.

![Drawing while it records](screenshots/capture-draw.png)
- **Clean ending:** stopping from the notification or the tile leaves out the last 1.8 seconds, where the shade came down (`HoldBack`).
- Locking the phone ends it and saves it.

## Rewind (3.93.0)

Saves the last 30 seconds, minute or two minutes of the screen after it happened. Turn it on from the page, the Record card, the Record swipe or by saying "turn on rewind". Android asks first, as for every recording.

![Rewind is on](screenshots/capture-rewind.png) ![On the card](screenshots/record-card-rewind.png)

- It is the same recorder (`ScreenTape` with `back`), but every piece goes into memory (`Rewind`) and the old ones are dropped. **Nothing is written until you save**, and saving writes an ordinary mp4 while it goes on.
- **Save it** from the notification, the *Record screen* tile, the line on home, the Record swipe, the watch's Recorder, or by saying "save that". A running dash cam gets "save that" first.
- A video can only begin at a whole picture. There is one every 2 seconds here, so a clip can be up to 2 seconds longer than asked.
- At most 48 MB of memory. The sharpest, smoothest setting then reaches less far back; the watch shows how far.
- Its notification stays the whole time, and Android shows its own sign. Locking the phone, or *Turn off*, ends it and forgets everything. It encodes all the time, so it uses battery while it is on. No face bubble and no pen.

## The camera

- Back or front, up to 4K, with or without sound. It goes on with the screen off and in other apps.
- **It can't be hidden.** Its notification shows from the first second to the last, also on the lock screen, with Pause and Stop. With notifications off it doesn't film. Android shows its own green dot. It never starts by itself.
- Not together with the dash cam: one app part has the camera at a time.

Videos go to `Movies/Screen recordings` and `Movies/Ultimate Camera`. Nothing is sent anywhere. Below 400 MB of free space it stops and keeps what it has.

## Not checked on a real phone yet

The size of real recordings, Rewind and its battery use, taps in other apps, the pen over other apps, the encoder, the mixed sound, 60 pictures a second and long filming with the screen off depend on the phone. The tests here cover the timing, the mixing, the ending and the page.
