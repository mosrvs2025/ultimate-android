# Everyday tools (3.94.0)

Things people usually do on websites full of ads, or in apps that want a subscription. Here they run on the phone: no ads, no watermark, no account, and nothing is uploaded.

![Cut out](screenshots/cutout-piece.png) ![Karaoke](screenshots/karaoke.png) ![Tuner](screenshots/tuner-in-tune.png) ![QR](screenshots/qr-read.png)

| Tool | What it does | Editions | Code |
| --- | --- | --- | --- |
| **Cut out and erase** | Touch a thing in a photo to lift it out, or to make it vanish. Rub to correct. The piece goes on white, black, a blur or another photo, or on a film in Studio | Ultimate+ and Ultimate | `cutout/` |
| **Karaoke** | One slider from only the music to only the voice. Saves the mix, or both apart | Ultimate+ | `karaoke/` |
| **Old photo fixer** | Up to four times larger and clearer, faded colors back, a photographed print cut out and laid flat | Ultimate+ | `fix/` |
| **GIFs and memes** | A few seconds of video as a GIF, there and back, faster or slower, with words. Words on pictures too | both | `gif/` |
| **QR codes** | Shows where a code goes before anything opens. Makes codes for links, Wi-Fi and contacts | both | `qr/` |
| **Tuner and metronome** | Guitar, bass, ukulele, violin or any note. The beat also on the watch, felt on the wrist | both, wrist with Ultimate+ | `pitch/`, wear `BeatActivity.kt` |

## The models

| For | Model | License | How it gets there |
| --- | --- | --- | --- |
| Finding what you touch | MediaPipe Magic Touch, 6 MB | Apache-2.0 | In the app |
| Erasing | A patch-by-patch filler of our own. In Ultimate+ also LaMa, 92 MB | Apache-2.0 | Download, on a tap |
| Karaoke | Spleeter by Deezer, two files, 39 MB | MIT, code and models ([JOSS paper](https://github.com/deezer/spleeter/blob/master/paper.md)) | Download, on a tap |
| Old photos | Real-ESRGAN general x4v3, 2.4 MB | BSD-3-Clause | In the app |

MI-GAN was tried for erasing and left out: its weights come from work that is for research only.

## What to know

- Karaoke's music is the song minus the voice, so with the slider in the middle you hear exactly the original. On two made-up mixes of speech and music the voice came out about 12 to 13 dB cleaner than it went in. Backing singers, and instruments that sound like a voice, can go along with it. Songs up to half an hour.
- The photo fixer fills in detail that fits. It can't know what was there, so a very small face can look a little different from the person.
- "See where it ends" in QR codes (Ultimate+ only) asks each website in turn where it sends you, without opening the page, and stops at addresses inside your own network. The app never says that a link is safe, because it can't know.
- A code you make is only shown once it reads back exactly.
- Show on my watch (Ultimate+) sends the squares of the code, not what it says, to QR code on the watch. It stays there and works without the phone. A code with a lot in it is refused, because the squares would be too small to scan.
- The tuner listens only while you see it. Nothing is recorded.
- The metronome is counted in sound samples, so it doesn't drift. On the wrist the beat depends on the watch's motor, and the two don't start together.

Tested with made-up pictures, songs and strings, and the models with a few openly licensed photos and recordings on a computer. None of it was tried on a phone or a watch yet.
