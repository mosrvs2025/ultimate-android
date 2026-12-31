# Walkie-talkie and Morse code

<img src="screenshots/walkie-talking.png" width="260" alt="Hold Alfie and talk"> <img src="screenshots/morse-send.png" width="260" alt="Sending ON MY WAY in Morse with the flashlight">

From 4.8.0, watch 1.56.0.

## Walkie-talkie (`walkie`, Ultimate+ only)

Hold Alfie and talk; let go and it's their turn. The voice comes out of every phone of yours that is connected through [Octopus Mesh](MESH.md), or only the one you pick. That works on one Wi-Fi, on the network one phone makes for the other, and over Tailscale. With the Talk page open on the watch, the watch talks and listens too.

| Part | What it does |
| --- | --- |
| `shared/.../talk/Talk.kt` | `Adpcm`: speech at a quarter of its size, each fifth of a second readable by itself. `TalkWire`: a piece as a mesh command or a watch message. `TalkQueue`: puts pieces in order, waits a moment at the start, skips one that never comes. |
| `talk/TalkHub.kt` | Records only while the button is held, a minute at most. Every phone gets its own line, so a slow one doesn't hold up the rest. Plays what comes in over quieter music, with a short beep at the end. |
| `MeshHost`, `Cmd.TALK` | Follows "Accept what my devices send". Sealed with the pairing code like everything on the mesh. |
| wear `TalkActivity.kt` | The same on the wrist. What you say goes to the other phones; when there are none, it comes out of the phone the watch belongs to. |

A phone that is on silent, on vibrate or in Do not disturb doesn't speak. It buzzes, keeps what was said and tells the sender so. The last eight are kept in memory and gone when the app is; nothing is written to a file.

An older Ultimate+ on the other phone can't take it, and the page says so.

## Morse code (`morse`, both full editions)

**Send** with the flashlight, sound, buzzes or the screen, once or over and over. The whole screen never flashes more than three times a second, whatever the speed says, because faster can harm some people. In Ultimate+ a message can also go to another phone, which shows it and beeps or buzzes it.

**Read** what another phone or person sends: Listen finds a beeping tone at any pitch from 400 to 1,700 hertz, Look finds the spot in the camera's picture that blinks. **Tap** makes dots and dashes by hand. The watch has a key too (`MorseActivity`).

Nobody has to say how fast they send. `MorseRead` tries every speed and keeps the one the dots, dashes and pauses fit best, and reads everything again as more comes in.

## What was checked

With made-up sound, light and hands, on a computer: every speed from 4 to 25 words a minute; a hand that is 14% off each time, 96 of 100 messages read without a mistake; a faint tone in noise, and one in an echoing room; 20 seconds of noise alone, read as nothing; a light in a shaky picture with a bright window beside it. Speech comes back with the difference 31 dB below it, and in order when pieces arrive mixed up or get lost.

**Never tried:** two real phones, a real watch, a real flashlight (some phones switch it slowly, so try a lower speed if it's misread), the camera's automatic brightness, how long it takes until the other phone speaks.

Radios (Meshtastic over Bluetooth, or a handheld radio with an audio cable) aren't supported yet. Sending on most handheld radios needs a licence.
