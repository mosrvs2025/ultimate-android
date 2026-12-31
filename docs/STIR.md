# Motion by radio

<img src="screenshots/stir-map.png" width="260" alt="Four phones and a glow where something moves">

From 4.8.0, Ultimate+ only, tool id `stir`. **An experiment.** Phones that lie still notice someone moving between them, without a camera or a microphone.

## How

A body soaks up and mirrors radio waves, so the strength of a signal that passes it wavers while it moves.

Android gives an app a new Wi-Fi strength only about [every three seconds, and every six when the phone lies still](https://source.android.com/docs/core/connect/wifi-network-selection), so Wi-Fi alone is slow. Two phones can hear each other's Bluetooth many times a second, on the same frequencies. So the phone that watches asks your other phones over Octopus Mesh for a signal. They send one for as long as they are asked, show a notification with Stop, and end by themselves after 90 seconds without a new request. The signal carries a random number and nothing about you.

| Part | What it does |
| --- | --- |
| `Stir.kt` | Learns how a line wavers while nobody moves, then notices more than that. It takes channel jumps out first and leaves out the worst piece. |
| `StirMap.kt` | With three phones or more, each pair is a line. A place is likely when the lines that pass it waver and the others don't. |
| `StirRadio.kt` | `StirBeacon` on the helpers (they also listen to each other), `StirRadio` on the phone that watches. If that phone is moved, it learns again. |
| `StirTool.kt` | The page, and the room from above. You drag the phones to where they lie. |

It runs only while its page is open. Nothing is recorded; the times something moved are kept in memory.

## What was checked, all in made-up rooms on a computer

- Someone who makes the signal swing by 4 dB for 15 seconds: noticed 83 of 100 times on phones that change channel ten times a second, 100 of 100 on phones that do every four seconds. At 2 dB: 35 and 90.
- False alarms in 10 quiet hours: 5 and 7.
- Wi-Fi alone, 45 seconds of walking: 56 of 60.
- The map with four phones in the corners: half of all guesses within 0.19 of the room's width, 80% within 0.24. Always guessing the middle would be about 0.29 off, so it is rough.

**Never tried in a real room.** How far a real body makes the signal swing depends on the room, the distance and the phones, so the numbers above say that the arithmetic works, not that it works at home.

## What it can't do

Tell a person from a dog, count people, show a shape, or feel someone who sits still. It isn't an alarm system. Use it in your own home and tell the people who live there.

## Later

Small boards (ESP32) can read far more of a Wi-Fi signal than a phone may. Not built yet.
