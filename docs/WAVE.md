# Wave: your arm as the cursor

On the watch: **Ultimate+, Air pointer** (called *Wave* before 3.45.0). Point your arm and the phone's cursor goes there, over any app.

| Do this | It does |
|---|---|
| Point your arm | Moves the cursor |
| Twist your wrist quickly, out and back | Taps |
| Turn the bezel | Scrolls |
| Let your arm hang | Rests. Nothing moves |
| Tap the top of the watch | Puts the cursor back in the middle |
| Hold the top of the watch | Teaches it your arm again |
| Bottom of the watch | Back, Home, Recents |

The first time it learns your arm: let it hang, sweep across the phone, sweep up the phone. It is saved.

On the phone it needs *Watch controls the phone* (Ultimate+, Watch) and *Ultimate Air mode* (Settings, Accessibility), the same as the trackpad.

It measures turning against gravity, so it works however your wrist is rolled. Compass directions are not used, so after a while the cursor can drift from where you point; pushing it against an edge of the screen, or tapping the top of the watch, lines it up again.

Blueprint's *Air drawing* test is something else: it records this phone's own sensors to see whether shapes can be told apart. It controls nothing.

## Wave at Alfie (3.45.0, watch app 1.18.0)

Lift your watch hand and wave: the helper on the phone waves back, and the watch gives a double tap when he really did. Code: `wear/…/WristWave.kt`, `WaveService.kt`; `ultimateplus/watch/WatchWave.kt`; `OrbService.waved`.

- **Off until you turn it on**, with a switch on the watch's main page. A notification with *Stop* shows while it is on. Turning it on looks for a first wave for 25 seconds, which also teaches it which wrist it is on.
- **What counts**: the forearm upright, and five quick pushes side to side. Walking, typing and a hanging arm don't (`WristWaveTest`, with simulated arms).
- **Battery**: the accelerometer runs only while the phone says its screen is on and the helper is out (`wave:listen` every 30 s, good for 60 s; `wave:rest` when the screen goes off). Nothing keeps the watch awake for it: lifting the arm does, so with *Raise to wake* off on the watch, a wave may be missed.
- **What is sent**: only that you waved. It never brings the helper out, and controls nothing, so it doesn't need *Watch controls the phone*.

Not yet tried on a real watch.
