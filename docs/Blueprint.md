# Blueprint

![Around you](screenshots/blueprint-around-you.png)

## Around you (3.9.0)
The live screen opens on plain-language tiles. `BlueprintSense` (pure, tested) turns each reading into a label, a value and one sentence of meaning.
- **Motion** is the standard deviation of total acceleration over about the last second: under 0.06 still, under 0.35 held, under 2 moving, above that shaking.
- **Light** bands are under 1, 100, 400, 1 000 and 10 000 lux.
- **Heading** comes from the rotation vector's azimuth, named to 8 compass points.
- **Tilt** comes from the gravity vector.
- **Air pressure** gives height using the standard atmosphere. The change over about a minute is read at 0.12 hPa per metre, and it only reports up or down from 0.30 hPa.
- **Magnetic field** reads 25–65 µT as the Earth's field, and calls metal or a magnet above that.
- **Location** gives accuracy and movement from speed.
- **Bluetooth** counts the devices heard in the last 12 s. It uses an in-memory hash of each address, kept only for the count and never saved.
- **Wi-Fi** shows networks from the recent scan cache, with bands and the strongest signal.
- Optional sources show their state and what they found, with a breathing dot while they're still searching.

The review screen's **What happened** uses `BlueprintAnalysis.highlights()`. It sorts movement peaks into nudge, jolt, knock or impact, and light into where it started and ended up. It reports pressure as steady or as a height change, and the strongest Bluetooth signal by distance band. The sensor list uses friendly names and rates.


Open Blueprint from the tool list or Drive while parked. The live trace is acceleration magnitude, including gravity. Tap **Save signals** for up to ten seconds of recent readings. **Moment** collects ten more seconds after the tap. Keep the screen open. Backgrounding pauses sensors. Changing radio or GPS selection clears the recent buffer.

**Open camera** adds a photo or up to one minute of video. Microphone recording is an explicit choice in video mode. Camera media starts at capture, with no media pre-roll. GPS and Bluetooth are independent opt-ins. Bluetooth captures at most ten signal observations per second across all advertising devices. Wi-Fi uses only a requested snapshot of recent cached channels and strengths. Neither stores names or addresses. The optional sources depend on permissions, settings and hardware.

**Review** lets you see the capture, scrub acceleration and jump to the largest absolute difference from standard gravity. This is not an impact detector. Video seek is approximate. No inference of vehicle speed from phone movement.

## Drive

Switch on Keep a Blueprint, under Blueprint on the Drive page or in Drive settings, before the next drive. On manual or automatic Keep, a separate private timeline is saved, with up to sixty seconds before the event. A clip hint links the event to the current loop clip, which is saved separately by Drive. Drive does not start Bluetooth scans or Wi-Fi sampling for this feature. The phone can record a GPS reading even when the overlay is off if Drive has location access. Disable location access to exclude location in Drive. The camera preview contributes brightness and detail samples when available. Near-black and near-white percentages use thresholds of 15 and 245 on a 32 by 18 grid. Horizontal detail is mean absolute neighbour difference, not focus distance.

## Export

A .ubp file is a ZIP archive. Exports are unencrypted. Use a trusted destination. Private copies live under noBackupFilesDir until explicitly removed. Deleting a Blueprint does not delete gallery media or previous exports.

- manifest.json holds schema, session trigger, clock anchor, sensor registrations, counts and SHA-256 hashes of the payload files. Checksums detect changes but do not authenticate authorship.
- timeline.jsonl has one observation per line in arrival order. eventNs is acquisition time when supplied by Android and arrivalNs is receipt time, in elapsed realtime nanoseconds. Preview and callback markers are app measurements. Cached Wi-Fi samples can predate the selected window. Trigger and wall clock are approximate anchors, not hardware frame sync.
- Sensor values follow Android SensorEvent conventions in the device frame. Acceleration is m/s², gyro rad/s, magnetometer µT, pressure hPa and light lux. Location uses degrees and m/s, radio strength dBm and Wi-Fi frequency MHz. A missing source means no observations. It never implies a zero reading.
- capture.jpg or capture.mp4 appears for successful camera sessions only.

## Device verification

Exercise denial, revocation, Bluetooth off, rotation, screen lock, interrupted camera, audio disabled, expired GPS, storage pressure and export to a document provider. Check for clean handoff between Drive and Blueprint. Test replay with a visible motion cue and compare the exported trigger to camera startup before relying on timing.

## Audio with the readings

**Record audio + signals** records sound and every reading together, for as long as you stay on the screen. Stop & save, or leaving the screen,
ends it. A take that is cut off by the phone closing the app can be lost. The sound is `capture.m4a` in the same `.ubp` file. If the readings
come faster than they can be written, recording stops rather than leaving holes without saying so: `streamDropped`, `audioSaved` and `reason` in
`manifest.json` tell. Loudness is relative, not calibrated, and the replay shows the highest value in each of 360 equal steps.

## Other devices' sensors (Ultimate+)

**Use another device's sensors** adds the readings of up to five phones on your [mesh](MESH.md), and of a watch nearby. Each one has to choose
Share there first, and nothing is shared after either screen closes. The watch stops by itself after five minutes.

- Up to two readings a second each. Late or stale ones are thrown away, so a gap means nothing arrived. The time shown is the measured round trip,
  not a distance, and the dots in the picture don't show where the devices are.
- Never another device's microphone, camera, location, health or identity.
- **Spectrum** compares each phone's Wi-Fi strength with its own a little earlier. A change of 8 dB is called a change, which is a rule of thumb:
  moving to another access point does it too. It can't tell whether someone is in the room.
