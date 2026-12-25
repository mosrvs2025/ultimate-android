# Keepsakes (3.47.0, watch app 1.19.0)

"Save this moment" keeps it as a living picture. Only when you ask, and only on the phone.

![Keepsakes](screenshots/keeps.png) ![One of them](screenshots/keeps-page.png)

## Ways to keep one

- Say "save this moment", with words after it if you like: "save this moment, first snow". "Show my moments" opens them.
- The helper's fan: *Save moment*.
- The watch: *Save this moment* in Ultimate+, or its own icon *Save moment*, which can be put on a watch button. It says *Kept* only after the phone wrote it down.
- The *Save moment* quick settings tile.
- Any wrist or Air control gesture: choose *Save this moment* for it. None has it to begin with.

## What is in it

The time, the place, what is playing, your heart rate, whether you're walking, and your job during a shift, each only if the phone knows it. A heart rate older than five and a half minutes is left out. The
watch measures a few seconds for the moment you kept there. The place is one rough look; with the phone locked it needs location *all the time*, and without it there is just no place.

You can add words, name the place (known again within 150 m), and record ten seconds of sound in the first ten minutes. Photos taken within ten minutes of it, before or after, are looked up each time you open it, not copied, so
pictures that reach the gallery later, from glasses for example, join when their own time says so. Screenshots are left out.

## The picture

`keepFrame` draws it. The sky's colours follow how high the sun stood at that place and minute (`SkyMath.sun`, within half a degree). The moon has the shape it had (`SkyMath.moon`, within about half a day); where it hangs is not real, and neither are the stars and
hills, which only differ from moment to moment. With no place, the sky follows the clock. The orb beats at the heart rate kept; without one it breathes. Holding it plays that heartbeat on the phone's motor.

## Coming back

On the same date a week, a month, six months or whole years later, the helper brings it up once, within his usual limits.

## Kept where

`files/keepsakes.json` and `files/keepsakes/*.m4a` in the app's private storage. *Share* makes a picture and opens Android's share sheet; the place is on it only by the name you gave it, never as coordinates.

Not yet tried on a real phone or watch.
