# One Glass

Two phones, up to four, that act as one screen. Under Senses, in Ultimate+.

![The code a friend scans](screenshots/glass-invite.png) ![Heartbeat on the watch](screenshots/watch-pulse.png)

## Joining

One phone opens One Glass and shows a code. The others scan it with their camera and tap Join in the browser: any phone, tablet or computer, no app.
Both need the same Wi-Fi. Without one, the first phone can make its own network (the car network) and shows two codes, one for the network and one to play.

They begin tops together, as two people sit across from each other. If they lie another way, **draw one line across both**. From where the
line leaves one and comes in on the other, and how fast, `Core.line` works out the turn (in quarters), the shift and the gap between the glass.
Drawing it in two strokes works too. Everything that happens then passes behind the edges and comes out where it should.

## What there is

| | |
| --- | --- |
| Space | Alfie and drops of liquid float over all screens. Take and throw them. Liquid closes the seam |
| Pour | tip the first phone, and it runs into the others |
| Hockey | two play, each on their own phone, Alfie is the puck. First to 7 |
| Shockwave | tap, or thump the table by the first phone. The wave throws what it reaches |
| Fireflies | each blinks at its own pace and gives way a little to the others; in about half a minute they agree. A finger upsets them |
| Surround | drums, bass, chords and melody, each from its own phone. Tap to swap |
| Relay | Alfie skates along a track that runs over all screens. Tap to jump; whoever holds the phone he is on has to |
| X-ray | hold one phone over the other: it is a lens, and shows what is hidden there |
| Portal | each screen is a window into one 3D world. Turn the first phone and the view turns |
| Grab | choose a photo. With the camera on, a fist takes it and an open hand drops it, on whichever screen you hold it to. Or swipe |
| Heartbeat | the watch page Heartbeat sends your pulse. Others tap theirs. Only the rate is known, not the moment of each beat |

## How it works

- Every length is in the first phone's own units (about 160 to an inch on every phone), on one table.
- The first phone works everything out (`World`) and sends where things are about 60 times a second. All screens, the first one too, show the
  moment 0.07 s ago, so an uneven Wi-Fi isn't seen at the seam. Clocks are compared with questions and answers.
- What sounds, sounds only on the screen where it happens.

## What a guest can reach

`GlassServer` is its own small server, apart from Send to computer. Its code is new each time, it stops when you leave, and it serves the page, his
picture and his name, and in Grab the one photo you chose, made smaller and without where and when it was taken. Nothing else of the phone. Texts from guests are checked before use. Another website can't connect. Three guests at most.

## Tried

- `node scripts/glass-test.js`: finding six ways of lying from one crooked swipe, crossing, walls, whole games between robots, people leaving,
  uneven Wi-Fi, clocks.
- `GlassServerTest`: joining, the code, a full table, rubbish.
- Two real browsers through the real server on one computer: every game, lining up, a third one, reloading, wrong messages.

**Not tried:** two real phones, an iPhone, how it feels over a real Wi-Fi, the gap on real glass, thumping a real table, the pulse of a real wrist.
In a browser the page doesn't reach the edge of the glass unless it's full screen, which an iPhone doesn't allow; there the picture jumps a little more at the seam.
