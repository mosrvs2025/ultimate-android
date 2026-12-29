# Spaces (3.98)

More than one home screen on a phone. Each space is a whole home: style, favourites, dock, dial, cards, widgets and pages, colours, clock, gestures, hidden apps and effects, and its own [past to go back to](LAUNCHER_LOOKS.md#how-it-was-397).

- **Spread two fingers** on home, hold an empty spot and tap Your spaces, or open it in Settings, Home screen. A gesture can also open them or go to the next one.
- They stand on the sides of a cube. Turn it, and tap the one in front to step in. Its name shows for a few seconds, with Back.
- A new one starts as a copy of the home you are in, without its widgets: one widget can't sit in two places. Six at most.
- Removing one asks twice, and lets go of its widgets. The one you are in can't be removed.

## Coming by itself

Off until you choose it, for each space: in the car, at a place you named in Places, or between two hours. The car goes before a place, and a place before an hour.

It comes once, when its moment begins, never while you are doing something on home. When that is over you go back to where you were, unless you picked another space in between; then you stay. Whether you are in a car or at a place is only what Drive and Places already know. Nothing new is listened to.

## From the watch (1.46.0)

Spaces on the watch shows them round the edge in their own colours. Turn the crown and tap. Looking always works; stepping in needs "Watch controls the phone".

## How it works

`SpaceMath` is plain logic: adding, going, and what should happen when a moment begins or ends. `LauncherRepo.goSpace` writes home down as it is, and puts on the other one, with the same strings How it was uses.

## Saying it (4.2)

"Go to my work space", "switch to the evening home screen", "next space". `SpaceMath.named` finds the one you mean: its name, or the only one with that word in it. When it could be two, he asks. From the watch it needs "Watch controls the phone", like tapping one there.

## Not there

- The wallpaper picture is Android's and the same everywhere. Each space has its own background and colours.
- Nothing of this was tried on a real phone or watch.
