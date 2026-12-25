# Capture

Records the screen, or films with the camera while the screen is off or another app is open. Code: `app/src/main/java/app/ultimate/capture/`. In Ultimate and Ultimate+.

![Ready to record](screenshots/capture-screen.png) ![Recording](screenshots/capture-rolling.png) ![Camera](screenshots/capture-camera.png)

**One Record (3.54.0).** Voice, Video and Screen share one page (`RecordHub`, whichever tool opened it) and one card (`RecordActivity`). Record on the helper, the home dial, the shade, the widget and the app icon's menu all open that card; the next tap starts. While something records, the card says what and stops it. Editions without Capture keep going straight to the voice recorder.

![The Record card](screenshots/record-card.png)

**Start it** with the big button, with the *Record screen* or *Film* tile in Quick Settings (the page offers to add them), from the [floating helper](HELPER.md)'s tools, or by [saying](VOICE.md) "record my screen" or "record a video in the background". Android asks before every screen recording; that question can't be skipped.

## The screen

- **Sound:** none, your voice, the phone, or both mixed into one track, so every player plays both (`Mixer`). Apps may refuse to have their sound recorded, and calls always do.
- **Picture:** the short side at 1440, 1080 or 720, 30 or 60 pictures a second. H.264 and AAC in an mp4 (`ScreenTape`). Folding or turning the phone goes on in the same video, with borders.
- **Pause** is taken out of picture and sound alike (`PauseClock`).
- **My face in a bubble:** the front camera in a round window; drag it, tap it for its size. Its ring moves with the sound. Needs *display over other apps*.
- **Clean ending:** stopping from the notification or the tile leaves out the last 1.8 seconds, where the shade came down (`HoldBack`).
- Locking the phone ends it and saves it.

## The camera

- Back or front, up to 4K, with or without sound. It goes on with the screen off and in other apps.
- **It can't be hidden.** Its notification shows from the first second to the last, also on the lock screen, with Pause and Stop. With notifications off it doesn't film. Android shows its own green dot. It never starts by itself.
- Not together with the dash cam: one app part has the camera at a time.

Videos go to `Movies/Screen recordings` and `Movies/Ultimate Camera`. Nothing is sent anywhere. Below 400 MB of free space it stops and keeps what it has.

## Not checked on a real phone yet

The encoder, the mixed sound, 60 pictures a second and long filming with the screen off depend on the phone. The tests here cover the timing, the mixing, the ending and the page.
