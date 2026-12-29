# Recorder and transcripts

Code: `recorder/RecorderManager.kt` (capture, presets, microphones, bookmarks, live warnings, tags, favourites, search),
`recorder/RecorderScreen.kt` (record and the searchable list), `recorder/RecordingView.kt` (one recording: playback, waveform,
bookmarks, tags, transcript), `speech/Transcriber.kt` (on-device recognition), `speech/TranscriptDoc.kt` (lines, windowing plan,
corrections, exports), `speech/TranscriptStore.kt` (storage).

## 2.38.0: what is in

**Long transcription.** `AudioConverter.speechPcm` used to decode at most 20 minutes, so longer files were silently cut. `Transcriber.transcribeLines`
now decodes `TranscribePlan.WINDOW_MS` (5 minutes, about 10 MB of 16 kHz samples) at a time, plus `OVERLAP_MS` (20 s) so the last sentence can
end at a quiet moment. `TranscribePlan.keep` keeps the chunks that start inside the window, and the next window starts where the last kept one
ended: nothing is recognised twice, nothing skipped, and memory does not grow with the length of the file. Lines arrive through `onLine` as they
are recognised; the recording page saves every 15 lines, and on Stop it saves what was done with `complete = false` and `coveredMs`. Cancelling
stops between pieces. The Library's Transcribe, Studio's captions and routines use the same path.

**Transcript documents.** `TranscriptDoc` holds `Line`s (start, end, text, speaker index, confidence, edited) and speaker names. Speakers are
labels the owner gives; nothing infers who is speaking, and no voice profile is built or kept. Confidence is the recogniser's own
`CONFIDENCE_SCORES` when it gives one, otherwise unknown (never made up); below 0.5 a line is flagged "unsure". Each document is one JSON file
in `files/transcript-docs/` (name: SHA-256 of the uri), written atomically; the plain text also goes into `transcripts.json` so Library search
keeps working. Deleting a recording deletes its transcript.

**Corrections** (`TranscriptEdit`): set text (marked edited), set or cycle speaker, add and rename speakers, split at the cursor (time divided in
proportion to the text, because the recogniser gives no word times), join with the next line, speaking time per speaker, line at a playback time
(binary search), search.

**Exports** (`TranscriptExport`): TXT, Markdown (states the engine and an incomplete transcript), JSON (escaped by hand; read back by
`TranscriptCodec`), SRT, WebVTT (speaker as `<v Name>`), CSV (RFC 4180 quoting). Shared through the app's FileProvider from
`cache/transcripts/`, only when the owner chooses.

**Recording.** Presets map to real Android audio sources: Voice and Interview `MIC`, Meeting `VOICE_COMMUNICATION` (the phone's noise
suppression and level control, where it applies them), Music `UNPROCESSED` when `PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED` says the phone has it,
else `MIC`. Microphones come from `AudioManager.getDevices(GET_DEVICES_INPUTS)` and are chosen with `setPreferredDevice`; a Bluetooth headset only
records while Android routes its microphone (call quality). Live warnings: an amplitude at or over 32,000 is distortion ("Too loud", shown for
1.5 s, counted); 12 s below about -50 dB is "Very quiet". Bookmarks during recording and playback, merged within 1 s. Favourites, up to 12 tags,
and search over names, tags and transcript text. The recording is a foreground service with a notification the whole time; it never starts by itself.

## 2.39.0: crash recovery and clips

While recording, `MediaRecorder` writes **ADTS AAC** (`OutputFormat.AAC_ADTS`) to `files/recording-active/<id>.aac`, which stays readable up to its
last whole frame however the app stops. A note `<id>.aac.json` (start time, preset, bookmarks, waveform so far) is rewritten every 5 s and on each
bookmark, atomically. Stop turns the file into an M4A with `AacRemux.copy` (MediaExtractor to MediaMuxer, frames copied unchanged) and saves that;
if stopping reports an error, what was written is still kept. At start, `RecorderManager.recoverInterrupted` finds any leftover recording, turns
it into "Recovered …" with its note's bookmarks and waveform, and sets `notice`. Pausing is guarded: a phone that refuses it gets a message,
not a crash.

**Clips** (`ClipMath`, `RecorderManager.saveClip`): a selection of at least 1 s, edges moved by dragging (the nearer one), Start here / End
here, looped while playing; saved with `AacRemux.copy(start, end)` as a new recording. Bookmarks and the transcript inside it are carried over
and shifted (`TranscriptEdit.slice`). The original file and transcript are never changed.

`RecordingView` prepares the player with `prepareAsync`, so opening a long recording never blocks the screen.

Checked: `ClipMathTest`, and `RecorderRemuxTest` on the CI emulator (a whole ADTS file, one truncated mid-frame as a crash leaves it, and a clip
all become playable M4A of the right length).

## 2.41.0: notes, asking, comparing

`speech/ConversationNotes.kt`, shown by `recorder/RecordingNotes.kt` under the transcript. **Nothing is generated**: every note is a line of the
transcript with its time. Key points and quotes: lines scored by the TF-IDF weight of their distinct words (normalised by length), at most one per
minute so they cover the conversation. Questions, decisions and actions: wording patterns ("?", "we decided", "I'll", "by Friday", "can you").
Chapters: a cut where a pause of 2.5 s or more meets a dip below 0.2 in the cosine similarity of the three lines either side, at least 2 minutes
apart, at most 10. Ask: lines ranked by the IDF of the question's words they (or their neighbours) contain. `TranscriptCompare` reads SRT, WebVTT
and "[m:ss] Name: text", lines up cues with our lines by time, and flags word similarity (word edit distance) under 70% or a different speaker
name where we have assigned one. Tested in `ConversationNotesTest`.

## 3.95.0: who said what (Ultimate+)

`voices/WhoSpoke.kt`. Two models, one 33 MB download: one hears when up to three people talk in ten seconds, one turns a voice into a direction.
A recording is heard in overlapping pieces of ten seconds, five minutes in memory at a time. Voices that point the same way are joined (average
linkage, up to 0.68 apart), never two from the same piece; anything heard for less than 2.5 s is counted with the nearest voice. Every line then
gets the voice heard most during it. The person can say how many people there were, which only sorts again. Names given before stay with their
voice, and *Undo the names* goes back.

- What it hears of a voice stays in memory while the page is open. Nothing is written down but "Speaker 1" on a line, and it never says who
  someone is.
- One line has one speaker, so a line where two people talk goes to the one who talks more. Split it by hand.
- Measured on a computer with made-up talks from three LibriSpeech readers, with and without hiss: the right number of people in 15 of 15 while
  choosing the limit, and in four new ones all 56 lines right. 45 seconds took about 1.5. Real rooms and a phone's own speed are unknown.
- Tests: `VoicesTest`. The real models run when `VOICES` points at a folder with them.

## 2.40.0: around the phone, and sound tools

- **Widget** (`home/QuickActions.kt`): the microphone opens the Recorder with `EXTRA_SOURCE = "start"`, which starts recording (asking for the
  microphone if needed). `RecorderManager` tells the widget when recording starts or stops (`QuickActionsWidget.setRecording`); while recording
  the button sends `ACTION_STOP_RECORDING`, which stops and saves.
- **Orb**: the Record petal opens the Recorder with the same "start".
- **Rules**: action `Record` (value 1 start, 0 stop and save, 2 bookmark), sentences "start/stop recording", "bookmark the recording". Start
  goes through `RuleEngine.open`, which opens the Recorder (or posts a notification to tap), so a rule never records unseen.
- **Take out silences** (`SilencePlan`, `RecorderManager.removeSilences`): levels per 100 ms from 5-minute decoded windows; silences of 1.5 s
  or more become 0.4 s (removed at the very start and end); `AacRemux.copyRanges` joins the kept stretches frame for frame. Bookmarks and
  transcript lines are mapped through the cuts (`SilencePlan.map`, `mapSpan`).
- **Take out wind and noise** (3.92.0, Ultimate+; `audio/engine/Hush.kt`, `HushNets`, `RecorderManager.clean`): GTCRN (MIT, 0.5 MB, in the app)
  on ONNX Runtime cleans 16 ms at a time, up to 8 kHz. Everything above is turned down as much as the model turned down the band just below it, so
  voices keep their brightness. As many samples come out as went in, so marks and the transcript keep their times. Measured on a computer with six
  short clips of read speech: equally loud wind left the speech 6 dB above what remained, hiss 10, hum 7, rattle 15; clean speech came out almost
  the same. Real wind over a phone's microphone has not been measured. Not for music. The same switch is in Video to audio and in the video
  editor's Volume panel, where the preview plays it live (`HushProcessor`).
- **From the watch** (`watch/WatchTape.kt`, `TapeWire`): needs "Watch controls the phone". Starting opens a screen on the phone that says it is
  recording, over the lock screen too; without "Display over other apps" a notification asks for a tap. It never records unseen.

  ![The recorder on the watch](screenshots/watch-tape-on.png)
- **Spectrogram** (`Spectro`, `SoundTools`): 30 s around the playhead at 16 kHz, Hann-windowed 512-point FFT every 256 samples, -90 to -10 dB.
- **Speed, loudness, format** opens the recording in Video to audio, which already does speed, normalise, fades, filters and formats.

Checked: `SoundEditTest`, `QrLumaTest`, recording sentences in `RulesTest`, and `RecorderRemuxTest.stretchesAreJoinedInOrderAsOneFile` on the CI emulator.

## 2.51.0: doing things with recordings

- **Row actions.** Every row has ▶ (plays inline through one shared `MediaPlayer`, so starting another stops the first; progress is drawn
  on the button ring and the mini waveform) and ⋮, a bottom sheet with Open, Share (the M4A as it is, `ACTION_SEND` with a read grant),
  Share as MP3 and Save as WAV (through `AudioConverter`, saved in Music/Ultimate), Save a copy to… (`ACTION_CREATE_DOCUMENT`, a byte copy
  of the original), Rename (the file itself, via `renameTyped`), favourite and Delete. Nothing is sent anywhere unless you pick an app.
- **Swipes.** Right toggles favourite and springs back; left deletes. Deletes hide the row at once and only remove the file when the
  Undo snackbar times out (or the screen closes); a file Ultimate no longer owns goes through `MediaStore.createDeleteRequest`, so Android
  asks you, and the row comes back if you say no.
- **Choosing several.** A long press starts choosing; the bottom bar shares (`ACTION_SEND_MULTIPLE`), favourites, deletes (with Undo),
  shares as MP3s, or joins them into one new M4A, oldest first (`RecorderManager.adopt` lists it as a recording). Originals stay as they are.
- **The list.** Grouped Today / Yesterday / This week / by month when sorted by date; sorts Newest, Oldest, Longest, A–Z; shows size and
  time. `RecordingListMath` holds the sorting, grouping, safe file names, selection and join order (tested in `RecordingListMathTest`).
- **Checked:** unit tests and Robolectric renderings (`RecorderListShotsTest`, with `-Pscreenshots`) of the list, the ⋮ sheet and choosing
  several. Not yet checked on a phone: sharing into specific apps, the delete prompt after a reinstall, joining long recordings.

## Checked (2.38.0)

Unit tests: `TranscriptDocTest` (a synthetic three-hour talk is covered whole, nothing heard twice or skipped, 30 to 45 windows; speech after
20 minutes kept; a short file is one window; silence gives nothing; the window always moves on; corrections, splits, joins, speaking time,
line lookup, search, SRT/VTT times, CSV/JSON escaping, Markdown notes), `TranscriptCodecTest` (round trip, damaged files), `RecorderMathTest`
(warnings, bookmarks, tags, search, presets). A rendering of the recording page with made-up data (`RecorderShotsTest`, synthetic only).

**Not measured on a phone in this version.** No physical-device or emulator test of real transcription speed, accuracy, the Bluetooth or USB
microphones, or the Meeting and Music presets was run for 2.38.0. The desktop Whisper benchmark mentioned in planning (a 30 min 20 s recording,
Whisper tiny.en quantised, about 31 MB, 697 segments in 52.4 s on a desktop CPU) was measured elsewhere and is not a claim about this app.

## Next (not in 2.38.0)

- **Whisper.cpp models** (optional, imported or downloaded in Ultimate+): needs the native build in `app/src/main/cpp` and a model manager;
  word timestamps and multilingual come from it.
- **Automatic speaker detection** with Sherpa-ONNX (segmentation plus embedding models, clustering), with uncertain assignments flagged and
  overlap marked. Still labels only, never identities, and no saved voice profiles.
- **Written summaries** by a language model. The Local AI (Cactus Needle, 35 MB) is made for turning requests into app actions, not for writing
  summaries, so 2.41.0 picks notes out of the transcript instead (below); a summarising model would be an optional download.
- **Waveform editor** beyond clips: zoom, split, join, rearrange, silence removal, normalisation, spectrogram.
- **Octopus Mesh**: offering a transcription to a trusted, more powerful device, with approval before a recording leaves the phone, encrypted
  transfer, and progress and recovery when the peer goes away.
- Watch, Orb, Rules and Activity hooks for recording.
