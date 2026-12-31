# Beat Blades

Blocks fly at you with the beat of a song and you slice them the way their arrow points. Under Senses, in Ultimate+.

## Songs

One is inside, made by code. **Add your own song** opens the file picker: anything the phone can play, a song saved from Suno too. Sharing an audio
file to Ultimate+ works as well. Songs stay where they are and are heard on the phone; nothing is sent anywhere.

`Blades.hear` listens for what is new in the sound a hundred times a second in 17 bands, finds the pace people would tap, and follows it through the
song, also when it bends. `Blades.course` puts blocks on the strongest moments, fewer where it is quiet. Hands take turns and each swings down, then
up. The same song always gives the same course. Easy, Normal, Hard and Wild.

## Blades

- **Fingers**: swipe through the block. A finger has no colour, so either hand may.
- **Hands in the air**: lean the phone or put it in a mount, upright or sideways, and step back until both hands are in the small mirror. The left
  hand is pink, the right one blue. Hold both up for a moment to start. The front camera is on only in this mode, after you allowed it, and its
  pictures stay in memory. How old a picture is gets measured and taken off, so a late camera doesn't make you late.
- **Watch**: with the page Blade open, the wrist feels each cut of its hand. Tap to say which hand.

Points: half for being on time, 30 for cutting through the middle, 20 for the direction. 2, 6 and 14 in a row double, times 4, times 8.
Nobody is thrown out of a song.

## Tried

- `node scripts/blades-test.js`: nine paces from 78 to 170, a song that speeds up and slows down, noise, silence, whether a course can be played at
  all, robots that play well, badly and wrongly.
- In a browser, a robot with pretend hands (30 pictures a second, 110 ms late, shaky, one in eight lost) cut about nine in ten.

**Not tried:** real songs, real hands in front of a real camera, a real wrist, speakers over Bluetooth (their delay isn't always known to the page).
