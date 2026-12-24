# The keyboard

An Android keyboard (input method) in the two full editions, `app/src/main/java/app/ultimate/keys/`. The tool is **Keyboard** (`keys`).

| File | What |
|---|---|
| `WordBook.kt` | The words in a tree; what taps meant, what a swipe draws; `Fixing` (when to correct); `Sums` |
| `Learned.kt` | Your words and what follows what: `files/keys/words.json` |
| `KeyLayout.kt` | Pages, rows, your changes to keys, split and one-handed |
| `KeySettings.kt` | Settings (`keys` preferences), the photo, and the colours (`KeyPaint`) |
| `Typist.kt` | Everything done to the text, through the app's InputConnection |
| `KeysView.kt` | Draws the board, reads fingers, the helper on the strip, TalkBack |
| `KeysService.kt` | The service: shift, panels, talking, asking the helper (`VoiceHelper`) |
| `KeySounds.kt`, `KeysPanel.kt`, `KeysTool.kt` | Sounds made from sums, emoji and clipboard, the page |

## Promises
- Nothing typed is stored, except plain words you use (three times, or picked by hand). Never in passwords, nor where an app asks keyboards
  not to learn. Never numbers. "Forget all" deletes the file. The package has no way to send anything (`KeysTest` checks).
- A request to the helper is typed apart from the app's text, and only what you touch is written into it. He can't be asked in a password field.
- The clipboard is read when you open the clipboard panel, not before.
- Android keeps its own keyboard for unlocking after a restart.

## Words
`app/src/keys/assets/keys/words_en.txt`: the 70,000 commonest of the Android Open Source Project's English list (LatinIME, `en_wordlist.combined`,
version 54), copyright The Android Open Source Project, Apache License 2.0. Changed: wrong spellings that are meant to be corrected (dont, im) and
anything but letters and apostrophes are left out. Words marked offensive have 0: known, so never corrected, but never offered.
`words_more.txt` is ours. English only, for now.

## How well it reads (made-up fingers, not real thumbs)
400 commonest words, a random miss of about a third of a key: about 4 in 10 are typed exactly right, over 9 in 10 after fixing. Swipes that miss
each letter by a quarter of a key: the first word is right about 9 times in 10. `KeysTest` prints and holds these.

## Not checked on a phone
Speed while typing, how the buzz feels, the room above the phone's own buttons, apps with unusual text boxes, and talking with it.
