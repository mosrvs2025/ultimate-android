# Ask your phone

Search on the home screen also answers questions about the phone, from what the phone already keeps. No AI service, no download, nothing sent.

![Bumps on the last drive, with made-up data](screenshots/ask_bumps.png)

## What happens as you type

```
words ─┬─ QuickAsk ──► a control (slider, switch), a sum, a timer or an alarm            at once
       ├─ apps by name                                                                   at once
       └─ 160 ms after you stop ─► AskParser ─► sure ≥ 0.55 ─► AskReader ─► the answer
                                             └► not sure ─► "Is this about" chips, contacts, files, settings, copied text…
```

- **`ask/Ask.kt`** (pure). `AskTime` finds "yesterday" or "last Friday". `AskParser` takes out the time, the app and the person. `AskModel` says
  what kind of question it is.
- **`AskModel`** is a softmax regression over words and word pairs, trained on the phone from `assets/ask_phrases.json` when search is first used.
- **Correcting it.** "Not what you meant?" offers the other likely kinds. Tapping one answers that instead and is learned. Only the shape of the
  question is kept (`what zperson text ztopic`), never the names, topics or times. It lives in the private prefs file `ask`.
- **`ask/AskReader.kt`** looks the answer up: notifications kept, app use, copied text, photos, files, storage, battery, apps, what you played,
  health, calendar, recordings (with transcripts), contacts, drives, the parking spot, and [where things last disconnected](LEFT.md).
- **`launcher/AskView.kt`** draws it.

## Rules it keeps

- A permission is asked for only when you tap the button in the answer that needs it.
- Apps hidden from the home screen are left out of answers. Health stays locked while You is locked.
- "Call Mom" opens the dialler with the number in it. You press call.
- A question about the world offers the AI apps you already have, with the question filled in. Nothing is sent until you send it there.
- The light sensor is read once when search opens, for the suggestion above the box, and then switched off.

## How well it reads questions

Measured in `AskTest`, on questions that are not in the training phrases:

| Set | Right kind | Answered wrongly |
| --- | --- | --- |
| 82 questions, some used to improve the phrases | 82 | 0 |
| 24 fresh questions, never used for tuning | 19 | 1 |

Of the 5 it missed in the fresh set, 4 still showed the right choice as a chip. Both sets were written by the developer, so real use will differ.
[Needle](LOCAL_AI.md) was tried for this first: 27 of 60 at best when picking between tools, 31 of 60 by comparing embeddings.

## Android's limits

- Android keeps app use for about a week.
- An app cannot switch Wi-Fi or Bluetooth itself, so those open Android's own panel. Brightness and Do Not Disturb need to be allowed once.
- Copied text is only seen while Ultimate is open, or when you save it.
