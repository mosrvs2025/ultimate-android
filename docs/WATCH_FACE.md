# The Alfie watch face

It comes with the watch app: **Ultimate+ on the watch → Alfie watch face → Get the watch face**. Android asks before installing. Then hold your finger on the watch face, swipe to the end, tap Add and pick Alfie.
It needs Wear OS 5 or newer.

![Alfie, Orbit and Neon on a Wear OS emulator](screenshots/watch-face.png)

| Style | What moves |
|---|---|
| Alfie | Blinks, looks around, and his eyes follow the tilt of your wrist. Asleep from 11 at night, droopy at 15% battery, happy when you reach your step goal. He stands above the time |
| Orbit | Hours, minutes and seconds circle as three lights |
| Rings | Steps, battery and seconds, with your heart rate |
| Liquid | Stands as high as the watch's battery |
| Neon | Big digits that breathe |

Every style has five places, one in each corner and one under the time:

| Place | Left alone, it shows |
|---|---|
| Top left | Your heart rate, on an arc from 40 to 180 |
| Top right | The watch's battery |
| Bottom left | The date, the sky now, and today's highest and lowest. Without weather, the date alone |
| Bottom right | Your next event |
| Under the time | Steps |

Hold the face and tap the pencil to change the style, one of eight sets of colours, and any of the five: recent apps, sunrise, the timer, whatever your watch offers. What has a scale becomes an arc, words run along the edge, and a picture stands in the corner. To get what the face shows by itself back, choose Empty.

Since 1.4.0 the corners reach the edge of the screen. Before that, a real watch showed nothing in a corner you had filled yourself.

When the wrist is down it is a thin clock on black, and nothing moves.

## How it is made

A Galaxy Watch Ultra only takes faces in Google's Watch Face Format: drawings and rules, no code. `scripts/watch-face.py` writes `face/src/main/res/raw/watchface.xml`; change the script, not the file.
A slot's `BoundingArc` is measured at its outer edge, and a Galaxy Watch cuts off what is drawn outside it. The emulator doesn't, so its pictures can't show such a mistake: the script checks it instead (`within`).
`.github/workflows/watch-face.yml` puts every style on a Wear OS emulator and takes its picture.
