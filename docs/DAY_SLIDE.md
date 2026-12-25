# Slide through your day (3.20.0)

![This evening](screenshots/day-evening.png)

Slide the clock sideways: right is later, left is earlier. The clock, the sky behind home and a panel under the clock show that moment. A tap (the month) and a hold (arranging) do what they did.

- **How far.** From midnight to midnight; from midday on, up to tomorrow noon; before 6:00, back into last evening. Each side reaches its end before the finger runs out of screen, gently at first (`DayRide.at`).
- **It settles** on an event, alarm, drive, usual leaving time or something you played within 10 minutes, else on five minutes. Notifications are too common to settle on, and an app's within half an hour of each other are one line.
- **Letting go** waits 4.5 seconds, so a line can be tapped, then returns to now. With a screen reader it stays until sent back, and the clock has the actions "An hour later", "An hour earlier" and "Back to now".
- **An empty hour** offers the next thing further the same way.

## Where it comes from
Only what is already on the phone, read when you start sliding: the calendar if Ultimate may see it (it never asks here), the next alarm, trips Drive kept, what played if that log is on, and the notification history. Android tells only the *next* alarm. The usual leaving time is learned from your trips (`UsualDrive`), not a live route. Nothing is sent or newly stored, except which tips are done.

The sky follows the hour, not the real sunrise where you are.

## Anything with a past can be slid (3.53.0)

* **Other days.** While the clock is slid, down digs into the days before (28), up looks ahead (7), at the same time of day. The first day takes 60 dp, each one after it 22 dp (`DayDig.days`). Arrows in the panel do the same. Away from today it waits 12 seconds after you let go.
* **Threads.** A line pulled sideways goes to the same thing at another time: right for the next, left for the one before (`Threads`, `traceDay`). The same song by title, the same person in the same app, an event of the same name, drives, moments, photos. What was said shows only then. Alarms and usual leaving times can't be followed.
* **What it was like.** Battery comes from the readings Tune keeps (7 days, within 40 minutes). Ahead of now it is an estimate from the measured drain, to the nearest 5%, for 12 hours at most, and never while charging or when no rate was measured. "Usually at" needs five sightings at that hour, six in ten of them at one named place.
* **Hold an app** for its week in pieces of three hours: time open (with usage access) and notifications. Nothing kept means nothing shown.
* **Places** has the usual day as one bar.

Photos show only with photo access. Nothing new is stored and nothing is asked for.

## Tips
`HomeHints`: one at a time, at most one a day, over for good once you do it or close it.

## Not checked on a phone
How far a slide should reach, how the ticks feel, and whether a slide on the clock is ever mistaken for a tap or a swipe.
