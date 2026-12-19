# Schedule (2.75)

Your work hours on the home screen, from the phone's own calendar.

**What it reads.** `ScheduleReader` (in `schedule/Schedule.kt`) queries Android's `CalendarContract.Instances` for today and
tomorrow, plus a day of slack on each side for all-day events, which are stored in UTC. Repeating events count once per
occurrence. Cancelled events, events you declined and calendars hidden in the calendar app are skipped. Anything that syncs to the
phone's calendar provider shows up: Samsung Calendar, Google Calendar, Outlook, or a shift app that writes to the calendar. A
scheduling app that keeps its shifts to itself can't be read. Nothing is stored except the "what counts as work" setting (private
preferences), and nothing is sent anywhere. Plain Ultimate keeps its no-internet guarantee.

**Permission.** `READ_CALENDAR` in the two full editions only. The launcher never asks for it. Without it, the Schedule card says
"Tap to show your work hours", and the tap opens the Schedule page, where Android asks only when you press **Show my schedule**.
If Android stops asking, the page offers the app's settings.

**What counts as work** (`ScheduleMath.isWork`): a title containing one of the words, matched as whole words (default "work" and
"shift", so "Homework" and "Networking" don't count), or any event in a calendar you ticked. All-day events are never taken as
work hours.

**What the card says** (`ScheduleMath.headline`), with work today:
- before it starts: "Work 9 am – 5:30 pm · starts in 2 h 10 min"
- during it: "At work until 5:30 pm · 1 h 15 min to go"
- after it: "Work done for today · Tomorrow 7 am – 3 pm"

A split shift runs from the first start to the last end, and an overnight shift counts on both days. With no work today, the card
shows the next thing on the calendar, and tomorrow's work hours if there are some. Up to two more of today's events follow
underneath. Times follow the phone's 12/24-hour setting. The card refreshes with the other home cards, about once a minute.

**Tests.** `ScheduleMathTest`: whole-word and calendar matching, before / during / after work, split and overnight shifts, a day off,
all-day events in another time zone, the saved setting, the "in 2 h 10 min" words.
