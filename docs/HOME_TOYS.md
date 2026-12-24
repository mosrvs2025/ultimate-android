# Each home style's own toy

Lists has its dial. Every other style has something of its own too, and all of it is real: with a fact missing (no Health Connect, no
notification access), that piece isn't there. Nothing new is asked for. One switch: Launcher settings, Home, "Each style's own toy".

| Style | Toy | What touching it does |
|---|---|---|
| Pages | A cube: next up, battery, steps, music, note, torch | Swipe to spin, fling it round, tap the face in front |
| Hive | Cells filling with honey: battery, steps. An app with something waiting has honey in its cell | Tap a cell |
| Dial | A ring inside the ring of apps: the media volume | Turn it from inside the apps; further out turns the apps |
| Metro | Two live tiles, and app tiles that turn over to show what is waiting | Tap the side you see |
| Prompt | What is true now, and commands: `torch on`, `note ...`, `timer 10`, `volume 40`, `pause`, `resume`, `skip`, `help` | Enter runs a whole command; anything else still finds apps |
| Sketch | Your last five notes as paper | Flick for the next, tap to write. A letter it read bursts into sparks |
| Bubbles | Loose bubbles | Throw them; a tap pops one and opens it |
| Shelves | Lamp (torch), jar (battery), plant (steps against your goal, a flower at the goal), record player, tear-off calendar | Tap it |
| Desktop | A station board: next up, up to three apps waiting, music, battery, steps | Tap the line |

- Code: `launcher/Toys.kt` (facts, sums, bubbles, commands), `ToyViews.kt`, `ToyVolume.kt`. Tests: `ToysTest`, `ToysShotsTest`.
- Battery: liquid moves only when the tilt does, the bubbles' frames stop when they rest, and the tiles, the board and the record only
  turn while home is on screen. With animations off everything is still, and the tiles and the board stay on their first side.
- Notification text on Metro tiles is the text already in your shade, held in memory only.
- The style picker shows them at rest, with the same facts.
