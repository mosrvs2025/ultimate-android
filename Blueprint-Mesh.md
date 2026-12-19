# Blueprint Mesh 3.1 preview

Use matching Ultimate+ builds. On the recording phone open Blueprint → Link devices. On the second phone pair in Octopus Mesh, enable lending, open Blueprint → Link devices and choose Share here under the recorder. On Wear OS open Blueprint and tap the nearby recorder's name. On the recorder tap Receive for each source. Tap numbered dots to inspect live readings. Collapse the panel to reach Record audio + signals. Review the audio capture, then export the .ubp for individual mesh rows. Choose sources before starting.

The center is the recording phone. Mint marks phones, violet marks a watch and gray means there is no recent reply. The moving dots indicate link freshness, not individual packets. Positions are schematic. RTT is the measured request round trip. The graph is not a distance measurement.

## Current limits

- Foreground only. The watch stops after five minutes or when its activity pauses. Tap Stop sharing on the sending phone to withdraw. Closing the recorder stops polling. Recent pre-roll may include earlier received readings.
- Two polls per second at most per source, plus transport latency. Phone values are accelerometer magnitude including gravity, magnetic magnitude, pressure and light where fresh. The watch offers acceleration magnitude only. No remote mic, camera, GPS, health or device identifiers in the sampled rows.
- Slots identify sources for this screen lifetime. Export includes source class, reading, units, source sample age and measured round trip. Midpoint timing assumes symmetric latency. It is unsuitable for acoustic localization. Slow replies and stale values are discarded. A missing value can be an on-change sensor that has not fired recently. No offline backfill.
- The host displays up to five peers. The watch picker shows up to two nearby nodes. Network connectivity, account pairing and installed counterparts need device verification.

## Hardware acceptance

1. Check consent denial with lending off, an unselected third phone, and watch UI closed. Verify no samples reach the recorder.
2. Exercise simultaneous host audio, two senders and wrist motion. Move each source separately. Inspect peak labels and compare sample timestamps and round-trip values with exported rows.
3. Disconnect a source, then reconnect while both screens stay open. Expect a gap and new samples only. Pause each screen. Confirm the microphone stops on host pause and every sender requires a new opt-in on resume.
4. Check long labels, large text, reduced motion, rotation, talkback and battery/thermal behavior. Check older editions and local-only captures before release.
