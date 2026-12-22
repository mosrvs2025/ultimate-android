# Dock and live line (3.6.0, 3.7.0)

![Home with the smart dock](screenshots/living-home.png)

## Smart dock
A scrollable glass row at the bottom of Home (Lists style). Code: `launcher/SmartDock.kt` (ranking, pure and tested), `launcher/LivingHome.kt` (UI).

- **Where opens come from.** Every launch from Home is logged on the phone (`dockLog`, last 300). If the person grants Usage access (Home settings → Home, only from a tap), `UsageStatsManager` resumes from the last 14 days are used instead, cached for 5 minutes. When usage history is empty, the dock uses its own log.
- **Ranking.** Each open decays with a 3-day half-life and counts 1.6× when it happened within an hour of the current time of day. Apps scoring under 1.5 are left out, as are favourites already on screen, hidden apps and apps removed from the dock. At most 12.
- **Long-press:** Pin to favourites, Don't show in the dock, App info. "Bring back N hidden" in settings undoes removals.
- The first "Now" suggestion that is in the dock gets a soft glow ring.

## Your dock (3.7.0)
![Slim dock](screenshots/living-home-slim.png)

- **Pinned apps** (prefs `dockPinned`, at most 12) come first, in your order, then a hairline, then the learned apps. The drop rules are in `DockOrder.drop`. A pinned app dragged within the pinned part is reordered, and dragged past it is unpinned. A learned app dropped among the pinned ones, or just after them, is pinned there.
- **Touch:** tap opens the app. Hold lifts the icon (haptic) and it follows the finger while its neighbours step aside. Dragging it more than 64 dp up removes it: unpinned, or hidden if it was learned. Holding and letting go in place opens the menu: Keep in the dock / Unpin, Replace with…, Don't show, App info. **+** opens a picker. Favourites have **Move to dock**.
- **Grow and shrink:** a vertical drag on the dock follows the finger. Letting go settles it in the direction of the last movement, and the choice is remembered (`dockOpen`). Grown, it has icons with names and a search bar with the Ultimate orb. Slim, it has the orb, small icons and a search button.
- The header (clock and live line) is full width. The letter rail runs between the header and the dock. Its bounds stay fixed while a letter is open, so it never moves under the finger.

## Playing card (3.7.0)
![Playing card](screenshots/music-card.png)

When music is playing, the live line becomes a card (bigger, with a bar you can drag, since 3.18.0: see [HOME_SPACE.md](HOME_SPACE.md)). It shows the cover (scaled to 360 px) and a tint taken from it (the cover scaled to 1×1, then brightened). It also shows the title, the artist, position / length, and a progress bar, plus previous, play/pause and next buttons. Swipe it more than 72 dp to skip. The position comes from `TrackTime.position`, and the bar only ticks once a second while the song is playing and Home is started.

## Live line
A pill under the clock: what's playing (tap to pause or play, long-press opens the player), then charging with a full-by time, then an alarm in the evening/night within 14 hours. It listens only while Home is started (`repeatOnLifecycle(STARTED)`): media sessions need the existing notification access, battery uses the sticky broadcast, and the alarm is read once a minute. No polling while the screen is off.

Both can be turned off in Home settings.
