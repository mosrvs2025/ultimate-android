# Effects and room on home

Settings, Effects has a main switch (off keeps your choices), a choice for each effect, and a small stage that plays what you pick. Changes count right away.

| Effect | What it does | Where |
|---|---|---|
| Water | Ripples from a tap, and softly when you come home | Home |
| Wobble | What you carry bends like jelly | Arranging home |
| Cube, Cards | How pages turn | Months; Grid and Desktop pages |
| Night sky | With the room dark for five seconds (light sensor, only while home is in front): stars, and fireflies that come to your finger and go to rest after 20 seconds. Homes with dark writing get only the fireflies | Home |
| Magic lamp, Burn, Shatter | How things close | Month, notes, settings, an undone card, and apps you leave |

- A launcher can only animate its own screen. Android doesn't let it touch other apps' windows, or see them. For an app you leave, home plays only the effect: flames run up the screen, or the app's icon breaks or pours into its place in the dock, or off the bottom. It needs Usage access to know which app it was, and doesn't play after unlocking. **The real screen** (off until you turn it on) plays the app's real screen, only for your own edge swipe Home; see [Edge gestures](EDGE_GESTURES.md).
- The real thing is gone at once; only a picture of it plays (`Leaving`), so nothing waits for an effect.
- With animations off on the phone, all of it is off. At rest nothing runs.
- Bending water and Burn need Android 13. Before that, or if the phone's graphics refuse the shader, water is drawn as rings and Burn becomes the lamp.
- Checked on a computer: lamp, shatter, cube, wobble, rings (`FxShotsTest`). The shaders only run on Android: `FxDeviceTest`, on the emulator.

![Maps poured back into its place in the dock, and shattered](screenshots/fx-app-lamp.png) ![](screenshots/fx-app-shatter.png)

An app's icon goes home whole with the magic lamp (3.53.0): it waits in the middle for 0.2 s while Android still settles home, swings over in one bow, and lands in its place in the dock, which was empty until then. The place is looked up on every frame, because the dock sorts itself when you come home; one scrolled out of sight doesn't count, and then it goes down off the screen. Home only asks Android for the wallpaper when that is its background, so it no longer shows for a moment.

## Making room (`HomeRoom`)

When the favourites don't fit above the dock, things give way in this order until they do: the scene card folds to its title, the player becomes one line, cards become one line (suggestions go), the favourites become icons. A tap opens a folded one again and the next gives way instead. How far it folded is remembered for each set of things on home. If there is still no room, no favourite is drawn rather than one under the dock.
