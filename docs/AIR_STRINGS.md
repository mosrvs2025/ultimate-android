# Air Band

Instruments you draw in the air, in front of the camera. Under Senses. It was called Air Strings in 4.3.0. The watch has a small harp and drums.

## Make one

Lean the phone on something, pinch thumb and finger, draw a shape, let go. You see what it will be while you draw.

| Draw | It becomes | |
| --- | --- | --- |
| a line | a string | longer is lower, half the length is an octave higher |
| a circle | a drum | bigger is deeper |
| a box | piano keys | wider has more of them, up to ten |
| a triangle | a bell | smaller is brighter |
| a zigzag | a marimba | each stroke is a bar, low on the left |
| a curve | a singing line | trace it and it sings; higher up is higher |

- **With both hands:** pinch close together and pull apart for a string, as before.
- **Ready-made:** Five strings, Drum kit, Band. Tap a shape's name to see how it's drawn. Up to twelve instruments.
- **With a finger on the screen:** Finger draws makes them, Finger plays plays them. Works without the camera.

## Play and change

- **Play:** open your hand and flick a finger through it. Faster is louder. Slow movement plays nothing, except on a singing line.
- **Move:** pinch it and move. **Bigger or smaller:** pinch it with both hands. **Throw away:** drag it out of the picture. A string's end can be pinched to retune it while it rings.
- **Undo** takes the last one away. After Clear, it brings everything back. The band is kept for next time, on the phone.
- **Always fits** allows five notes of which any two go together. Major, Every note and Glide are the others.

## The loop

Hold a finger in the ring at the top left for half a second, or tap it. The loop begins with your first note, so there is no count-in. Hold it there again to close it, and it goes round while you play on top; that stays in, too. Once more stops it.

It looks for a beat between 60 and 150 a minute in what you played and moves each note onto it. When nothing fits, the notes stay as they were. A singing line is kept as it was sung. The loop isn't saved: leaving the page ends it.

## On the watch

- **Strings:** stroke up or down. Each string taps your wrist, the crown moves the notes.
- **Drums:** swing down and stop. Watch up is Boom, sideways Snap, down Ding. Lifting the arm plays nothing. A tap on a drum works, too. The sensors run only while the page is open.

The camera's pictures are looked at on the phone and dropped. Nothing is recorded or sent. Camera and sound stop when you leave.

## How it reads a hand

- A pinch counts once it is nearly still for about a tenth of a second and the hand isn't a fist (fingertip in the palm). The gap between the fingers is smoothed, because it jumps about in a real picture, and letting go means opening them a good bit.
- One hand alone has to pinch for a fifth of a second, and clearly. In a relaxed hand thumb and finger touch, too, but the finger points away from the wrist; in a pinch that is meant it bends back.
- A hand found twice counts once. A hand that is lost for half a second while it holds something still holds it.
- One pinch on something takes hold of it, on nothing it draws. Two pinches close together always pull a new string, even at the end of an old one, unless each is right on an end of the same string.
- A new string that would sound like one that is there takes the next note, up when it is the shorter one.
- A shape is closed when its ends nearly meet. How much of the smallest box around it is filled tells a triangle (half) from a circle (79 percent) and a box (all). Sharp turns back and forth are a zigzag, soft ones a curve.

## What was tried

- 4.3.0 on a phone by Maurice, with a screen recording (not in this repository). Strings played and several could be made, but it took a few tries: a wobbling pinch was missed or let go too early, a relaxed hand dragged strings about, and long strings all had the same note. The hand movements were read back out of that recording and played through this version: four strings, each where both hands really pulled, nothing drawn or dragged by mistake.
- Tests with made-up shaky drawings: every shape is read right at least 93 times in 100, in practice 99. Made-up hands draw, play, move and throw away. Every sound's pitch is measured.
- Hand movements taken from a short video of someone playing a similar instrument (not in this repository): 23 notes in four seconds where the video has about 21, and nothing drawn by mistake.

**Not tried:** this version with a phone's camera, drawing shapes with a real hand, poor light, how late a note is heard, and the drums on a real wrist.

Code: `shared/java/app/ultimate/strings/`, `app/src/vision/java/app/ultimate/strings/StringsTool.kt`, `wear/.../StringsActivity.kt`, `wear/.../DrumsActivity.kt`.
