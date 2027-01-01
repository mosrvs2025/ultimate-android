# Lanefall

A lane tower-wars game, since 4.14.0, in Ultimate and Ultimate+. An original game. **Not tried on a phone yet.**

Each player has a lane. Put towers in it to make the creatures walk a long way (a lane may bend, never close). Buy creatures and send them to the next player: every send raises your income, paid every 12 seconds. One that gets through takes a heart from the defender and gives it to the sender. Last one standing wins.

- **Towers:** Bolt, Boom (a bunch at once, not flyers), Frost (slows), Zap (long reach, best on flyers). Three levels each; selling returns 70%.
- **Creatures:** Mite, Skitter, Gnats, Shell, Moth (flies over the maze), Mender (heals), Ox, Titan. They unlock as the game goes on and get tougher.
- **Powers:** killing creatures charges Meteor (aim it) and Freeze.
- **Computers:** Easy, Normal, Hard. `node scripts/lanefall-balance.js` has them play many matches.

## Friends (Ultimate+)

Tap **Invite friends**; up to three scan the code and play in a browser on the same Wi-Fi, your hotspot or Tailscale. Your phone runs the game, so stay on it. Nothing goes through the internet; playing over the open internet is not possible. The address has a new code each time, and anyone who has it and can reach the phone can join. Plain HTTP: use networks you trust.

## Looks and sound

3D (three.js, built by `scripts/fetch-three.sh` at a pinned version) or pixel art, chosen in the lobby; if 3D cannot start, pixel art is used. Sound and music are made in the page; 🔊 turns them off.

## Code

`assets/lanefall-core.js` the rules (no screen), `lanefall.html` the screens and the network, `lanefall-3d.js`, `lanefall-pixel.js`, `lanefall-sound.js`; `lanefall/LanefallTool.kt`; wear `LanefallActivity.kt`.
