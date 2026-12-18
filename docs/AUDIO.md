# Video to Audio: smaller files, and splitting (2.28.0)

Code: `audio/model/AudioModels.kt` (settings and planner), `audio/model/Mp3VbrTag.kt`, `audio/model/SplitPlan.kt`,
`audio/engine/AudioConverter.kt` (encoders, preview, quiet-moment finder), `audio/engine/AudioManager.kt` (the queue),
`audio/ui/AudioScreens.kt`.

## Smaller without sounding worse

The MP3 encoder is LAME (a Java port, jump3r 1.0.5). It used to run only at a **fixed** bit rate: 128 kbps costs 128 kbps for
every second, whether it is a symphony or a pause. Two things were wrong with that:

- Fixed-rate wastes bits on easy sound. **Smart sizes** use LAME's variable bit rate (VBR): Tiny (level 8), Small (6),
  Balanced (4), High (2). The encoder spends what each moment needs.
- **Mono saved nothing at a fixed rate**: 128 kbps is 128 kbps in mono or stereo. The old hint said it "halves the size", which was
  true only if you also halved the kbps. The text now says so, and under a Smart size mono really does take about half.

Measured here with the app's own encoder library on six minutes of synthetic speech at 48 kHz (synthetic, with a faint noise
floor; real recordings differ, so treat these as a guide, not a promise):

| Setting | Size | Against 128 kbps fixed (5.75 MB) |
| --- | --- | --- |
| VBR level 6, mono | 2.99 MB | -48% |
| VBR level 7, mono | 2.43 MB | -58% |
| VBR level 8, mono | 1.98 MB | -66% |
| (for comparison, not built: Opus 24 kbps voice) | 1.11 MB | -81% |

A clean recording with no background noise goes much smaller; a noisy one goes less small, because the encoder faithfully spends
bits on the noise.

### Variable-rate files need a Xing header (and the library doesn't write one)

Checked with `ffprobe`: a VBR file straight from the library has **no Xing/Info header**, so players guess the length from the first
frame. One test file showed 387 s for 359.5 s of sound; on an 8-hour recording that is a wrong length by tens of minutes and
seeking that lands in the wrong place. `Mp3VbrTag` fixes it: while encoding it follows the frames as they are written, a blank frame
with the right header goes in first, and at the end it is overwritten with the frame count, byte count and a 100-entry seek table.
Tested against real encoder output across 16, 24, 32, 44.1 and 48 kHz, mono and stereo (`Mp3VbrTagTest`), and the finished files
were read back by `ffprobe`/`ffmpeg`: lengths within 0.12 s of the truth, seeking works.

LAME also chooses its own output sample rate at the smaller levels (a 48 kHz file at level 7 came out at 32 kHz). That is its
decision about bandwidth and is fine; the result screen now reports the rate the file really has.

### Hear it before you commit

The preview's "Edited" side used to be a WAV, so it could not show what compression does. It is now encoded with the chosen
codec (MP3 or AAC) and the Original/Edited player flips between them.

## Splitting

Choose 5, 10, 15, 30 minutes, 1 or 2 hours: each file is cut into parts of that length, measured on the **original** recording
(before any speed change), after the trim if there is one. A leftover shorter than a quarter of a part joins the last part instead
of being a stray file. Parts are named `name - part 03 of 08` (numbers padded so they sort).

Implementation: one input becomes one queue job per part, each with its own start and end, so the queue, progress, results list,
rename and share all work unchanged. Parts are separate conversions, each seeking to its own start.

**Cut at quiet moments** (on by default): before converting, each planned cut is moved to the quietest pause within 30 seconds of
it. Only about a minute around each cut is decoded, so finding the cuts costs seconds even in an 8-hour file. The loudness is
measured in 100 ms slices and a pause must last 400 ms; of two equally quiet places the nearer one wins. A cut that can't be
looked at keeps its planned place (and says so in the log).

Limits: Normalize and fades are applied to each part on its own (the screen says so).

## Not yet verified

The calculations are unit-tested, the header against real decoders, but **none of this has run on a phone**: the encoder's
speed on an 8-hour file, the quiet-moment search on real recordings, and how the Tiny/Small levels actually sound (use the preview).

## Opus (2.29.0)

`.opus` (Opus in an Ogg file) for speech. The phone's own encoder and Ogg writer do the work: `MediaCodec` `audio/opus` into a
`MediaMuxer` with `MUXER_OUTPUT_OGG`, both from Android 10 (our minimum). `CodecSink` is the old AAC writer made general, so AAC
and Opus share one code path. Opus takes only 8, 12, 16, 24 and 48 kHz, so other rates are resampled to 48 kHz (plain linear
interpolation, fine for speech; upsampling needs no anti-alias filter).

Size, from the same synthetic-speech measurement as above: 24 kbps mono ≈ 1.1 MB for six minutes, about a fifth of 128 kbps MP3.
Steps: 16 (Tiny voice), 24, 32, 48, 64, 96, 128 kbps. For voice, mono at 16 to 32 is plenty.

**Availability.** `OpusSupport.available` asks `MediaCodecList` for an Opus encoder. Where there is none the Opus tab is not
shown, a template that asks for Opus (and anything submitted that way) becomes MP3 at VBR level 6 with the rest of the settings
kept (`AudioPlanner.withoutOpus`), and the job log says so. `.opus` plays on Android 10 and later and in most modern players but
not everywhere MP3 does.

**Verified how.** `OpusRoundTripTest` is an instrumented test that CI runs on an API 35 emulator (the `terminal` job, class list in
`terminal-smoke.yml`): it writes a speech-like WAV, runs the app's converter to Opus, and checks the file is Ogg with an OpusHead
packet, that a `MediaExtractor` sees one `audio/opus` track of the right length, that it decodes back with the speech present and
the pause quiet, and that the preview path produces one too. Robolectric can't do any of this (no media codecs). It says nothing
about a particular phone's encoder; that still needs a real device.

## Smaller in 2.60.0

**Squeeze copied the sound track as recorded.** Media3's Transformer transmuxes audio unless something forces a re-encode (an audio
processor, a different MIME type, an encoder factory that asks). Squeeze only changed the picture, so a phone's 256 kbps AAC passed
through untouched: in a 2-minute clip squeezed to about 10 MB that is about 3.8 MB. Now `Planner.shrinksAudio` re-encodes sound above
160 kbps to 128 kbps stereo AAC (`SHARE_AUDIO_BPS`), unless Remove audio or Keep original sound is on; anything at or under 160 kbps
is still copied. The re-encode is forced with a pass-through `SonicAudioProcessor` (speed 1) and the rate set through
`DefaultEncoderFactory.setRequestedAudioEncoderSettings`. Target-size mode spends the saved bits on the picture. 128 kbps AAC-LC
stereo is transparent to nearly everyone; it never goes lower on its own.

**Smallest that still sounds right** (`SoundCheck`). Six 20-second stretches spread through the file (or the whole file when it is
shorter) are decoded and measured in 20 ms windows:
- *Talking or music*: the share of windows quieter than half their second's average energy (the low-energy ratio). Talking keeps
  dropping between syllables and words; music mostly doesn't. Over 0.32 counts as talking. On synthetic speech it is 0.43 and on a
  held chord 0.0; on real recordings it is a heuristic, which is why the result is a suggestion you can hear in the preview.
- *Stereo that is really mono*: what differs between the channels (side) against what they share (mid); under -35 dB, mono loses
  nothing.
- *Long pauses*: windows under a quiet level a little above the file's own noise floor (the quietest tenth plus 9 dB, clamped to
  -55..-30 dBFS), in runs of 1.5 s or more.

Suggestion: talking as Opus 24 kbps mono (32 kbps for real stereo), or MP3 level 7 without an Opus encoder; music as MP3 level 2
(about 190 kbps, plays everywhere); mono whenever the channels are the same sound. Trim, speed, tone and splitting are kept.

**Shorten long pauses** (`SilenceShortener`). Streams through the sound in 10 ms blocks after the tone and level stages (so fades
stay at the real ends; the quiet level moves with the normalize gain). A quiet run of at least 1.5 s keeps 0.35 s from its start and
0.35 s from its end and the rest is left out; shorter pauses are untouched. Memory stays small however long the pause. The written
length is reported, not the planned one. With a checked file the size estimate counts the pauses taken out.

Verified: `SqueezeSoundTest`, `SoundCheckTest` (synthetic speech, chord, fake and real stereo, the shortener against the check's
estimate, a ten-minute pause), and `ShorterAudioTest` on the CI emulator: a 12 s file with a 6 s pause comes out 6.7 s long, and a
256 kbps AAC track is re-encoded to under 70% of its size by Squeeze while the copy path keeps it whole. Not yet tried on a phone or
on real recordings: how the talking/music call does on them, and how shortened pauses sound.

## Next

A lower sample rate for voice (needs a proper anti-alias filter first: the resampler is plain linear interpolation). A newer Opus
(1.5, whose machine-learning features help speech at 6 to 12 kbps) built into the app instead of the phone's encoder.

## Audio editor (2.71)

A separate tool, **Audio editor** (`audioedit`, in every edition that has Video to audio), for changing a sound rather than
converting it.

**How it works.** Opening a file decodes it once into a private working copy in the app's cache: 16-bit samples, at most two
channels (one past an hour, so the copy stays a sensible size), plus the loudest sample in every 10 ms for drawing. The opened file
is only ever read. An edit is a list of clips, each a stretch of the original with a volume that runs in a straight line from its
start to its end (`audio/edit/EditModel.kt`). Every action makes a new list, so undo and redo are just moving through the history.
Playback works the sound out from the list a few milliseconds at a time through an `AudioTrack`, so every change is heard at once.
Cut edges get a 3 ms fade so a cut never clicks. Saving renders the list through the same encoders as Video to audio (LAME MP3,
AAC, Opus, WAV) into a new file in Music/Ultimate, and adds it to the Library (it shows under Audio editor).

**Loading fast (2.71.1).** The decoder is kept fed: every free input buffer is filled at once and the loop waits for output only
when it had nothing new to give (before, one compressed frame went in per round with a 5 ms wait each way, which held long files to
a few times real time; Video to audio shares this decoder). Files of 90 s or more in a format whose seeking is exact (AAC in M4A/MP4,
FLAC, WAV) are read in 2 to 4 parts at once (half the cores), each on its own decoder starting half a second early and dropping
what comes before its start by timestamp; the parts are joined with `PcmCache.merge`, which also works out the peaks across the
joins (`EditLoad`). MP3 is always read in one go: without a frame index its seeking is an estimate, so parts could overlap or leave
gaps. If reading in parts fails, the file is read again in one go. While it reads, the loading screen draws the wave filling in from
each part's peaks so far, with the percentage and the speed.

**Actions.** Keep (trim to the pick), Delete, Fade in / Fade out (the pick, or the first / last 3 s with no pick; a gentle curve,
not a straight line), Louder / Quieter (3 dB), Silence (keeps the length), Repeat, Even out (the loudest moment just under the top),
Cut pauses (silences over 0.7 s shortened to 0.3 s, measured from the edited sound). Start over is itself an undo step.

**Touch.** Tap places the playhead; drag picks a part; the two handles move its ends; two fingers zoom and pan; the strip under
the wave shows the whole file and the part in view. Play plays the pick when there is one; Loop repeats the pick (or everything).

**Tests.** `EditModelTest` (every operation on the edited timeline, fades, pauses, history, rendering, the wave) and, on the CI
emulator, `AudioEditorTest`: decode a synthetic file, take out its pause, trim, fade, save as MP3 and WAV with the right lengths,
and check the original is byte for byte unchanged; and a 100 s AAC file read in four parts matches reading it in one go (same
length within 16 frames, the same sound at every join). `EditLoadTest` covers the part count, the loading wave and `merge`.
