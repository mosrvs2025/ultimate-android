# Air Strings

An instrument in the air, in front of the camera. Under Senses, and a small harp on the watch.

- **Make one:** lean the phone on something, pinch thumb and finger of both hands close together, pull apart, let go. You see the note while you pull. Up to eight strings.
- **Play it:** flick a finger through it. Faster is louder. Slow movement plays nothing.
- **Change it:** pinch an end and move it. Longer is lower: half the length is an octave higher, as with a real string. It bends while it rings.
- **Take it away:** push the ends together, or Undo and Clear.
- **Five strings** lays out a small harp for one free hand. A finger on the screen plays too, also without the camera.
- **Always fits** allows five notes of which any two go together. Major, Every note, and Glide (no steps) are the others.
- **Harp, Guitar, Glass:** the sound is made on the phone as you play. No recordings are used.
- **Watch:** open Strings and stroke up or down. Each string taps your wrist, the crown moves the notes. Without a speaker you only feel it.

The camera's pictures are looked at on the phone and dropped. Nothing is recorded, saved or sent. Camera and sound stop when you leave.

## How it tells a pinch from a flick

A hand that flicks curls up for a moment, and thumb and finger meet. A pinch counts only once it is nearly still for about a tenth of a second and the hand isn't a fist. A hand that holds an end plays nothing. A finger plays a string when its way from one picture to the next crosses it.

## What was tried

Made-up hands in tests. The hand model was also run on a computer on a short video of someone playing a similar instrument (not in this repository): over four seconds in which one hand plucked and the other tuned, it played 23 notes where the video has about 21. The pitch of every sound is measured in tests and is within 12 cents.

**Not tried:** a phone's own camera, two hands on a narrow upright picture, poor light, and how late a note is heard. A camera shows about 30 pictures a second, so a note always comes a little after the flick.

Code: `shared/java/app/ultimate/strings/`, `app/src/vision/java/app/ultimate/strings/StringsTool.kt`, `wear/.../StringsActivity.kt`.
