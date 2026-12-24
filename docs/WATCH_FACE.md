# The Alfie watch face

It comes with the watch app: **Ultimate+ on the watch → Alfie watch face → Get the watch face**. Android asks before installing. Then hold your finger on the watch face, swipe to the end, tap Add and pick Alfie.
It needs Wear OS 5 or newer.

![Alfie, Orbit and Neon on a Wear OS emulator](screenshots/watch-face.png)

| Style | What moves |
|---|---|
| Info | Heart rate top left, battery top right, steps bottom right, date and weather bottom left, each with its own arc. Tap the heart, the battery or the date to open it. The weather is the watch's own; without it, the day stands there alone |
| Alfie | Blinks, looks around, and his eyes follow the tilt of your wrist. Asleep from 11 at night, droopy at 15% battery, happy when you reach your step goal. The ring is the battery |
| Orbit | Hours, minutes and seconds circle as three lights |
| Rings | Steps, battery and seconds, with your heart rate |
| Liquid | Stands as high as the watch's battery |
| Neon | Big digits that breathe |

Hold the face and tap the pencil to change the style, one of eight sets of colours, and what the two small places show: your next event, sunrise, recent apps, whatever your watch offers.

When the wrist is down it is a thin clock on black, and nothing moves.

## How it is made

A Galaxy Watch Ultra only takes faces in Google's Watch Face Format: drawings and rules, no code. `scripts/watch-face.py` writes `face/src/main/res/raw/watchface.xml`; change the script, not the file.
`.github/workflows/watch-face.yml` puts every style on a Wear OS emulator and takes its picture.
