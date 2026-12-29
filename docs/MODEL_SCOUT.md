# Models worth adding · December 28, 2026

From Hugging Face's `litert-community` (589 models then) and searches per job. Sizes and licences are from the repositories. Speeds are the publishers' own, on a Galaxy S26. **The first one is in the app since 3.87.0 (journal and chats; photos not yet). Nothing here has been timed on our phones yet.**

| Order | Model | Size, licence | For | Today | What it takes |
|---|---|---|---|---|---|
| 1 | `embeddinggemma-2-text-270m-litert-lm`; `…-text-vision-440m` for pictures too | 165 MB; 388 MB. Apache-2.0 | Finding by meaning: journal, notes, transcripts, and photos by describing them | Matching words | `litertlm-android` 0.19.1, which we ship, already has `EmbeddingEngine`. There are builds for SM8650 and SM8550 |
| 2 | `Nemotron-3-Diarization-LiteRT` | 199 MB + 2 MB. OpenMDW-1.1 | Who spoke when in recordings, up to 8 people | **In the app since 3.95.0 with smaller models**: pyannote segmentation 3.0 (6 MB, MIT) and WeSpeaker ResNet34-LM (27 MB, CC BY 4.0). Worth comparing on real rooms | LiteRT itself, plus their streaming state code. Label people "Speaker 1", never guess who someone is |
| 3 | `parakeet-redux` | about 366 MB (10 s windows). CC-BY-4.0, needs credit | Transcripts without the phone's own recogniser, so also below Android 13 | Android's on-device recogniser | LiteRT itself. Compare with today's on the same clips first |
| 4 | `MediaPipe-MaskTracker-EdgeTAM` | 37 MB (512). Apache-2.0 | Tap something in a video and have it followed: blur a plate or a face, cut someone out | Nothing | MediaPipe 1.5.0 or later; we are on 0.10.20, so every camera feature needs checking again |
| 5 | GTCRN instead of `dtln-denoiser` | 0.5 MB. MIT | Cleaning wind and noise from speech | **In the app since 3.92.0** | Runs on the ONNX Runtime we already have. 16 kHz, so for speech, not music |

Looked at and left: `voice-isolator` (slower than the audio itself on their CPU test), `RIFE-4.25-Lite` (fixed at 512 x 256, too small for our video), `phonon-31m-en` and `pocket-tts` (we have Kokoro; only if a listening test says otherwise), `GLiNER2.5-Decide` and `Laya` (660 MB and up to pick a command, which Needle does in 35 MB), `LFM3-Omni-2B` (2.7 GB or more, and its licence needs reading). No usable open model turned up for movement from phone or watch sensors, Wi-Fi sensing or echo mapping. The Inertia-1 paper (arXiv 2607.06617) describes one for movement; no weights were found on Hugging Face.
