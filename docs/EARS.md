# Ears: writing recordings down on the phone

With its download on the phone, Alfie writes recordings down himself with [TinyASR](https://github.com/dkaraush/tinyasr) by Telegram (Apache 2.0), instead of asking the phone's recognizer. It covers the recorder, journal recordings and what you tell him after Inner Light. In both full editions; in the offline one you bring the two files yourself.

- **Get it** under Models ("Alfie's ears"): a 33 MB model (English, Russian, Ukrainian) and a 2 MB voice detector (Silero VAD, MIT). Both are pinned to one revision and checked against their checksums.
- **When it is used:** the files are there, the phone is 64-bit ARM with about 4 GB of memory or more, and its language is English, Russian or Ukrainian. Otherwise recordings go to Android's own recognizer, as before (Android 13 and newer).
- **Built from source** by `scripts/fetch-tinyasr.sh` at one pinned commit, needing Rust. Without it the app builds without the engine. The release checks the library is in both full editions.
- **Live talking** (holding Alfie and speaking) still uses the phone's recognizer.

## How well it did

80 LibriSpeech test clips (people reading aloud), with noise and echo added by us, on an x86 server, 4 threads. Words wrong:

| | model | clean | noise | far |
|---|---|---|---|---|
| TinyASR | 33 MB | 4.4% | 6.2% | 5.8% |
| Whisper tiny.en | ~75 MB | 6.2% | 7.7% | 10.2% |
| Whisper base.en | ~145 MB | 4.9% | 6.3% | 7.5% |
| Whisper small.en | ~480 MB | 3.4% | 4.4% | 4.4% |

Peak memory 125 MB. It says nothing about how it compares with the phone's own recognizer, or about speed on a phone. **Not tried on a phone yet.**
