# Blueprint 3.0 preview

Open Today → Blueprint while stationary. Ask before recording people. Choose GPS or Bluetooth first if desired. Tap Record audio + signals. After the first Android permission prompt tap Record again. Stay on the capture screen. Stop & save ends the session. Leaving the screen also requests a save. A killed process or storage failure can lose a session.

Review audio and readings together. The sensor journal uses acquisition timestamps where provided. The microphone start marker is taken after MediaRecorder starts. Peak samples are relative amplitude over approximately 200 ms, without acoustic calibration. Replay uses 360 equal time intervals per channel. Each displays its maximum. Gaps have no reading. Axes with three components use vector length, including gravity in accelerometer readings. Bluetooth combines sampled advertisements without identifying the source. Tapping a peak seeks to the original sample time. Timing can shift with device latency.

Audio captures use the existing .ubp ZIP format. capture.m4a contains AAC. The timeline streams to disk with a bounded queue. If the queue overflows, recording stops on the next meter tick. Check streamDropped, audioSaved and reason in manifest.json. An audio failure can leave signals only. Exported files are unencrypted. Camera clips retain the separate 60 second limit with optional mic.

## Before release

- Verify the shortcut on Ultimate and Ultimate+ and its absence in editions without Blueprint.
- Test mic denial, recording, very short takes, calls, lock, rotation, backgrounding, playback interruption and Drive contention.
- Record for five minutes. Compare first and last motion cues with audio, inspect gaps and confirm rows match the journal beyond the rolling buffer.
- Simulate low space and slow writes. Inspect the failure notice and private files. Check archive hashes and legacy photo, video and Drive replay.
- Capture fresh screenshots on an Android test device using synthetic data. Review the website candidate after merge and replace preview graphics only after verifying the release.

For opt-in simulated Android captures, run gradle :app:testUltimateplusDebugUnitTest --tests "*BlueprintScreensTest" -Pscreenshots. Inspect docs/screenshots/blueprint-today.png and blueprint-capture.png before publishing.
