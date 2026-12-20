# Smart dock and live line (3.6.0)

![Home with the smart dock](screenshots/living-home.png)

## Smart dock
A scrollable glass row at the bottom of Home (Lists style). Code: `launcher/SmartDock.kt` (ranking, pure and tested), `launcher/LivingHome.kt` (UI).

- **Where opens come from.** Every launch from Home is logged on the phone (`dockLog`, last 300). If the person grants Usage access (Home settings → Home, only from a tap), `UsageStatsManager` resumes from the last 14 days are used instead, cached for 5 minutes. When usage history is empty, the dock uses its own log.
- **Ranking.** Each open decays with a 3-day half-life and counts 1.6× when it happened within an hour of the current time of day. Apps scoring under 1.5 are left out, as are favourites already on screen, hidden apps and apps removed from the dock. At most 12.
- **Long-press:** Pin to favourites, Don't show in the dock, App info. "Bring back N hidden" in settings undoes removals.
- The first "Now" suggestion that is in the dock gets a soft glow ring.

## Live line
A pill under the clock: what's playing (tap to pause or play, long-press opens the player), then charging with a full-by time, then an alarm in the evening/night within 14 hours. It listens only while Home is started (`repeatOnLifecycle(STARTED)`): media sessions need the existing notification access, battery uses the sticky broadcast, and the alarm is read once a minute. No polling while the screen is off.

Both can be turned off in Home settings.
