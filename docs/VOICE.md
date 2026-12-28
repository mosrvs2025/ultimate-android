# The voice helper

A small card over whatever is on screen. Say what you want; it does it and goes away.

**Open it** with the microphone in home's search bar, the microphone in Drive, **Talk** in the dash cam's pop-up, a tap on the [floating helper](HELPER.md),
or the phone's side button (its settings → *Open it with the side button* → choose Ultimate as the assistant app). *Car or headset talk button*
is a switch, off to begin with; not every car sends that button to the phone.

| Say | What happens |
|---|---|
| "Play Suno", "put on Spotify", "next song", "turn it up" | Your player, without leaving the screen when it's already running |
| "Play Drake on Spotify" | Asked for by name where the app allows it. Suno can't be asked for a certain song from outside, so it carries on where you were and says so |
| "Take me home", "find a gas station" | Your maps app starts. Home and work come from Drive's settings, else your maps app's own |
| "Start the dash cam", "keep that", "stop recording" | The dash cam |
| "Set a timer for ten minutes", "volume 40", "flashlight on" | The phone. Wi-Fi and Bluetooth open Android's own switch: apps may not flip them |
| "Call mom" | The dialler, with the number in it. You press call |
| "Make a note to buy milk" | A note on home |
| "Remind me to call Mom at 5", "every weekday at 8 to clock in" | A [reminder](HELPER.md) |
| "Record my screen", "record a video in the background", "stop filming" | [Capture](CAPTURE.md) |
| "What's new?" | The newest version, in the words of its own notes, with a way to try it |
| "Where do I customize you?" | His wardrobe |
| "Hide", "come back" | The floating helper |
| "Where did I park?", "how was my last drive?", "did Sam text me?" | Answered from the phone's own records, the same as [Ask](ASK.md) |
| Anything about the world | It says it doesn't know, and passes your words to an AI app or the web when you tap |

## Your AI apps

The AI apps you have sit in a small row under the helper: tap one and it opens. If you had already said something, your words are ready in it when that app takes shared
text, and nothing is sent until you send it there. When the phone has no answer the row grows, with names. Hold the row, or open the card's settings, to choose which ones and in which order; choose none and it is gone.
It starts with the ones among your home favourites.

![Your AI apps](screenshots/voice-ais.png)

## His voice

Five voices, plus the phone's own (`AlfieVoice`). A tap in the helper's settings, or behind the gear on this card, says hello in one and keeps it.

- **What he says most** is recorded in every voice (`src/speech/assets/voice/lines.pack`, made by `scripts/voice-lines.py`). It plays at once, in both full editions. A line without a recording is simply said the next way down.
- **Everything else**, in Ultimate+ after one download (92 MB, from Hugging Face, checked against its exact fingerprint): Kokoro 82M, run by ONNX Runtime on the phone.
  `SpeechSounds` turns words into sounds with misaki's word list. After the download the phone times itself: up to 1.3 seconds of work for a second of speech it is on by itself, else it is your switch.
- **Otherwise** the phone's own voice, as before.

New lines for `PlayTalk` or `VibeTalk` work without a recording. To record them, run the script again with all the lines.

## Who liked your stuff

`Cheers` reads likes, comments, new followers and shares out of the notification history, from about 20 apps where people post, in English, and only from what a notification says word for word.
The same person counts once for a thing, an update isn't added to what it replaces, and a running total ("your video has 100 likes") is never added to anything. It can't see likes an app doesn't notify about, nor which video is
the latest unless the notification says so. The helper mentions what is new by the rules of *Check in on me*; a switch in his settings turns it off.

## What stays on the phone

- It listens only while the card is open, and stops when the card closes. What you say isn't kept.
- Speech is recognised by Android's on-device recogniser. Where a phone has none, it asks before using the phone's usual voice typing, which may use the internet.
- Music waits while you talk. On Android 13 and newer the helper records by itself and hands that to the recogniser, meant to let the dash cam keep its sound.
  If a phone's recogniser doesn't take it, the helper notices, asks you to repeat, and from then on lets the recogniser listen directly.

## How well it understands

Rules read the sentence first. When they don't know it, a small model learned from about 350 example phrases gives a second opinion, only among things that need no name,
and only when it's sure. A sentence that starts like a question is never treated as an order on a word or two.

Each list below was written after the version it measured, and scored before anything was changed:

| List | Right the first time |
|---|---|
| 1, rules only | 35 of 39 |
| 2, rules only | 41 of 50 |
| 3, rules and key words | 39 of 50 |
| 4, rules and the learned part | 45 of 55 |
| 5, with stricter guards | 52 of 57 |

All of them are part of the tests now and must stay right. They are written by the developer, as text: they say nothing about how well speech is heard in a moving car.
Nothing here was measured against another assistant.
