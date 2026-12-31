# Skate

The phone is the board, Alfie rides it. Under Senses. A run is 90 seconds (60 on the watch).

## Ride

| In your hand | On the board |
| --- | --- |
| tilt left or right | steer |
| flick it over its long side | kickflip (left), heelflip (right) |
| flick it round, flat | shuvit |
| flick the top up, or jerk it up | ollie |
| flick the top down | front flip |
| hold the top up while rolling | manual |

A hard flick turns twice. On the glass: tap to jump, swipe down to push, sideways to flip, up to spin. That works without the sensors, too.
**Hold on to the phone. A small flick is enough, and the page says so.**

However the phone is held when a run starts is level. While the page is open the screen doesn't turn.

Tricks since the last calm second add up and are multiplied by how many there were. Falling loses them. The same trick again is worth less.
Pink ramps throw you up, a jump over a rail that comes down on it grinds, boxes can be ridden on top. Running into one hurts.

## Big screen (Ultimate+)

**Big screen** turns on the same small web server as Send to computer and shows its address. `/skate` there is the page. The phone works out the
whole ride and sends about 60 small lines a second (`/skate/live`, server-sent events: where he is, what's ahead, the score). The browser only
draws them, in WebGL 2, and rolls on by itself for up to 0.08 s when one is late. Nothing goes through the internet. If Skate turned sharing on, it
turns off when you leave.

## How a flick is told from steering

`Grip`: faster than 4.5 radians a second about one axis, for at least 0.42 radians (24°). Then nothing counts until 0.3 s have passed and the
hand has been slow for 0.06 s, so the way back isn't a second trick. These numbers were chosen for made-up movements.

## Tried

- `SkateTest`: every flick 3 times, 12 hands, 2 ways of holding, with sensor noise; steering and walking about do nothing; 60 whole runs by a
  made-up player.
- The page in desktop Chromium, wide and tall, with a made-up ride.

**Not tried:** a real hand, a real Wi-Fi (how late the big screen is), a TV's browser, a wrist.
