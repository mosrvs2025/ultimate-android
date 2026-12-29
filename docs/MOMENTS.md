# Moments (3.12)

One card on the home screen for what you're in the middle of. It says what is going on, why it knows, and has the buttons you need
next. At most one shows, and none when nothing is going on.

| Moment | Shows when | Buttons |
|---|---|---|
| Driving | your car's Bluetooth is connected, you move at driving speed, or the dash cam runs | Drive mode, dash cam, maps, music, another phone's camera |
| Dash cam stopped | the dash cam ended without Stop | Resume, Drive mode, maps, music |
| Recording | you finished one of 10 s or more in the last 45 minutes | transcript, name it, share |
| Big video | the camera or screen recorder made one of 50 MB or more in the last 45 minutes | make it smaller, fit for Discord |
| Smaller video | Squeeze finished one in the last 45 minutes | send in Discord (if it is under 10 MB), share |

## How it picks

`Moments.pick` is pure: `MomentFacts` and `MomentMemory` in, one `Moment` or null out. A drive comes first, then the newest thing you
made. A big video goes away once something was squeezed after it.

`MomentReader` reads the facts every 15 seconds, only while the home screen is in front. It uses what Ultimate may already see and
never asks for a permission: without access to videos there is no big video moment. Nothing it reads is stored or sent.

## How it learns

- Putting a card away hides that one occasion for good, and not the next.
- Putting away three of a kind in a row, without using one in between, rests that kind for 14 days. Home settings lists what rests and
  has *Show them again*.
- "Dash cam stopped" never rests.
- Using a recording or video card finishes it. Naming a recording doesn't, since you may still want the transcript.

`MomentStore` keeps only the keys of cards you used or put away, in a private file on the phone.

## Sharing

Share buttons open the other app's own screen with the file attached. You pick the chat and press send there.

## Seeing whether it helps

The on-phone usage counts (Report for Claude) have `moment.<kind>.shown`, `.dismissed` and one per button, so a report shows which moments
get used.
