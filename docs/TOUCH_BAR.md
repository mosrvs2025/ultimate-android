# Touch Bar

Ultimate+ only, since 4.12.0. **Not tried with a computer yet.**

Open **Keyboard & mouse**, connect your computer, then tap **Touch Bar**. The phone turns sideways and stays on.

![The Windows shortcuts](screenshots/touch-bar.png)

- Tabs: Edit, Windows, Web, Video, Calls, F keys and Mine.
- Sliders for volume, brightness and scrolling: drag up or down.
- Previous, play or pause, next and mute along the bottom.
- **Mine**: your own buttons (Ctrl, Shift, Alt, Win and a key). Hold one to remove it.

## Limits

- The shortcuts are Windows ones. Video keys follow what most editors use (J, K, L, I, O); split differs between editors, so both common keys are there.
- Brightness works only where the computer listens to it, usually a laptop's own screen.
- A computer paired before 4.12.0 has the old description of the keyboard: remove it on the computer and pair again for brightness.
- The bar does not follow the app in front. That would need a helper program on the computer.

Nothing is installed on the computer and nothing is read from it: the phone is an ordinary Bluetooth keyboard and mouse.

Code: `hid/TouchBar.kt` (layouts, tested), `src/ultimateplus/java/app/ultimate/hid/TouchBarFace.kt` (the screen).
