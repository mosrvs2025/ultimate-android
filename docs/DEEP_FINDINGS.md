# What your records say together

You, Days shows these at the top, and You, For your AI writes them into the report. `timeline/DeepFindings.kt` works them out on the phone. It is
plain arithmetic, no AI, and pure, so it is tested with a made-up month.

| Part | What it looks for |
| --- | --- |
| What goes together | Late nights, sleep, steps, resting heart rate, watching, screenshots, photos, notifications, smooth driving |
| What's changing | The last half of the month against the first, channels that arrived or went, the most unusual day |
| Your nights | The last thing you play, who belongs to the small hours, what arrives while you sleep, recorded sleep |
| Your attention | Who sends the most, one notification that keeps coming back, the longest runs, weekday habits |
| What you make | What was playing when you took screenshots, pictures saved by apps, bursts of copying |
| On the road | Distance, usual time, the same destination (never where), what you play, whether you drive more smoothly |
| Your body | Steps, best day, most and least active weekday, resting heart rate |

## How it avoids nonsense

- **Links.** Days are split at the middle value of one thing, and the other is compared, with at least 7 days on each side and a 12% difference.
  Then the days are shuffled 4,000 times. A link is only said if shuffling matches it in under 0.4% of tries. In a test with 30 months of pure
  chance, that let one through.
- Each thing begins one sentence and ends one at most, so one story isn't told six ways.
- **Changes** need records going back over both halves, a 25% difference and the same kind of test, at 1%.
- Today is left out of comparisons, because it isn't over.
- It never says one thing causes another.

## What goes in the report

Health comes only from what you allowed in Health Connect, and never while You is locked. The Health and Drives buttons leave those out. Drives
never say where. Nothing is sent unless you copy or share it.
