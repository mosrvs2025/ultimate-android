# The space on Home (3.18.0)

![Home with the dial](screenshots/home-dial.png)

## The dial beside your favourites
Code: `launcher/SideDial.kt`. Rules: `DialMath`, `SideCards`, `SideRoom` (pure, tested in `HomeSpaceTest`).

- A wheel of small cards in the room between the favourites and the letters. A vertical drag turns it, a fling carries it at most three cards further, and it always rests on a card with a light tick. A tap on the card above or below brings that one round.
- Cards: Note, Next up, Battery, Torch, Timer, Record, Last drive. Each only shows what is really known. With no reading there is no Battery, Torch or Last drive card.
- It listens only while Home is on screen: battery and torch by Android's own events, the calendar and last trip once a minute. The calendar is read only if you already allowed it.
- It needs about 290 dp of shared width and 170 dp of height, the Lists style, and favourites that aren't centred. Otherwise it isn't drawn.
- Setting: `dial` (`LauncherSettings.dial`), chosen in Settings, Home screen. All off means no dial. The card it was left on is kept in `dialAt`.

## Notes
Code: `launcher/HomeNotes.kt`. One JSON file in the app's private storage (`home_notes.json`), written to a temporary file and renamed. It is left out of Android backups like everything else, and never sent anywhere. A file that can't be read is renamed, never overwritten. Notes save half a second after you stop typing, and when you leave. Both searches find them (`Kind.Note`).

## The clock
![The month](screenshots/home-clock-open.png)

Code: `launcher/ClockPanel.kt`, `MonthMath`. A tap opens the month under the clock, and everything else on Home makes way. A second tap, Back or Home closes it. A hold still arranges Home, which a tap also used to do. Android's calendar question is only asked from **Show my events**.

## The dock
Code: `launcher/DockLens.kt`. The icon under the finger grows by up to 28% and its neighbours a little less. An icon shrinks and fades over the last place at an end that has more beyond it, and is full size when the row can't scroll further that way. It is all in `graphicsLayer`, so nothing is laid out again while it moves, and it is off with reduced motion and while an icon is being moved.

## What's playing
The card had no width under the clock: the clock is measured without a limit so that a big one can be shrunk to fit, and the card was inside that. Only the clock is measured that way now.

## Not checked on a phone
How the dial and dock feel under a real thumb, seeking inside real players, and whether each phone's clock and calendar apps answer the two buttons.
