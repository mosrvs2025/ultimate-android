# A home that adapts (3.19.0)

![In the car](screenshots/scene-car.png)

Home sets itself up for the moment, says why, and one tap undoes it. At most one scene at a time, in this order:

| Scene | When | What changes |
|---|---|---|
| In the car | the drive Home already notices (car Bluetooth, or driving speed) | dial on Drive, maps and your music app first among the learned dock apps, favourites up to 18% bigger |
| Earphones in | they connected in the last 10 minutes and nothing has played on them yet | what you last played, with Play (its player is still there) or Open (it isn't) |
| Morning | first look at Home after 3 hours without one, between 4:00 and noon, for 2½ hours | sleep, the first event, when you usually drive off; dial on Next up |
| Winding down | from 22:00, or 9 hours before your next alarm (between 20:00 and 23:30), until 4:00 | a warm dark veil, tomorrow's first event, the alarm, a low battery |

- Rules: `launcher/HomeScenes.kt` (pure, `HomeScenesTest`). Reading: `SceneReader` in `launcher/SceneCard.kt`, only while Home is in front, every 20 seconds and when an audio device connects. It never asks for a permission; what it can't see is left out, and a morning with nothing known shows nothing.
- **Undo** hides this occasion only. A second undo of the same kind in a row switches that kind off (`SceneMemory`). One that runs its course in between starts the count again.
- **Yours stays yours.** Pinned dock apps don't move, an app you removed from the dock isn't brought back, and a card the dial turned to by itself isn't remembered as your choice. Favourites never grow so much that one no longer fits. Scenes pause while you arrange Home.
- **When you usually leave** comes from the trips Drive kept (`UsualDrive`): at least 4 mornings of the same sort (weekday or weekend) in six weeks, within 25 minutes of each other. It is not a route to the event: that would mean sending its address to a maps service.
- **Earphones or a speaker?** Android reports both the same way, so a Bluetooth name that says car or speaker is left out. One with an unusual name can be mistaken.
- Kept on the phone (`launcher` preferences): when Home was last looked at, the first look today, and what you undid.

## Tilt and unfolding
- `launcher/Tilt.kt`. The gravity sensor, only while Home is in front; off with animations off and in battery saver (looked at when Home comes back). The usual way you hold the phone is level, whatever it is. Moves under about a quarter of a degree draw nothing, so a still phone costs no redraws. The light is drawn only, never laid out.
- A change of width of more than 12% (opening, closing, turning) makes the parts travel for 450 ms from where they were (`Unfold`, `Glide`). `HomeActivity` now also handles a change of density itself, so Home isn't rebuilt when the two screens differ.

## Not checked on a phone
Real car and earphone connections, sleep arriving from a watch in the morning, how the tilt feels, battery use of the sensor, and the glide on a real Fold and Flip.

## In the car

- Two cards at most: the driving card (Drive mode, dash cam, maps, music) and one line with Undo. While Drive floats on top, or once you put the
  driving card away, the line gets the music and maps buttons instead.
- Music: Suno when it is installed (Prefer Suno in Drive's settings), then the app you play the most. What is playing is left out: it has its own card.
  A tap carries on in that app's player if it is still there, and opens the app if it isn't or doesn't answer within 2.5 seconds.
- Room: `HomeRoom` folds one thing at a time. The gap you left above the favourites goes first, your cards step aside, and if the names don't all
  fit, every favourite is a big icon (up to 64 dp, in up to three rows).
