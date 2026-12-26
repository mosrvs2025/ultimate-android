# Adaptive intelligence: what we planned, what happened, what is still open

First written at Ultimate+ 1.89.0 as research with one experiment. **Checked again, idea by idea, against the source at 3.58.0.**
"Built" below means the code is there and has unit tests. It does not mean it was measured on a phone; section 6 says what
was not. Research literature is still cited from memory: look a title up before quoting it.

## 0. In one paragraph

In 1.89.0 the phone had many senses that met in only two places. There was no picture of the situation, no memory of what you do
in it, and nothing learned from "no". All three exist now. Of the twenty-one ideas, **nine are built**, **two are built in part**,
**two were overtaken by something simpler**, **six are still open**, and **two stay rejected**. Of the five strongest
opportunities named then, four are in the app and the fifth ("put that there") is in without the pointing. The largest thing still missing is not a feature but evidence: until 3.58 the
habit model had only ever been measured on invented people.

## 1. The twenty-one ideas

| # | Idea | Now | Where, or why not |
| --- | --- | --- | --- |
| 1 | Situation layer | **Built** | `context/SituationReader`: part of day, weekday, charging, headphones, still or walking, what you opened before and, since 3.58, home, work, gym or car when Places is on and sure. Read when needed instead of published all the time, which costs no battery |
| 2 | Habit compass | **Built** | Tools: `context/HabitStore` (off until you turn it on). Apps: `launcher/NowSuggest`, with the reason in words |
| 3 | Quorum confirmation | Open | `IntentEngine` still decides only the pinch. Undo turned out to be the better answer almost everywhere, so this matters only for hands-free deletes |
| 4 | Receptive moments | **Built, changed** | 3.58, `inbox/Matters`: when you unlock after 20 minutes away, Alfie says who needs you and how many can wait. The 1.89.0 design *held notifications back*. That was dropped: nothing is ever delayed or hidden, so nothing urgent can be late |
| 5 | Noun-first orb | **Built** | `moments/` (a recording just ended, a big video, a drive), `make/` ("make my last video fit Discord") |
| 6 | Peripersonal orb | Open | Would need the microphone and an inaudible tone running all the time. The gain over a tap does not pay for that. Covering the proximity sensor (peekaboo) is the cheap version, and is built |
| 7 | Shake-to-trust | **Part** | Two phones tapped together recognise each other (`orb/HighFive`). Phone and watch shaken together as a step-up check is not built |
| 8 | Haptic glance | **Built** | 3.58, `wear/GlanceActivity`: "Who needs me" buzzes once for each. It is an app icon, so a watch button can open it |
| 9 | Acoustic placement | Open | Needs echo recordings from real phones on real tables. Cannot be done from a desk |
| 10 | Two-sonar touchpad | Rejected | Still a lab project |
| 11 | Bedside breathing | Open | Same limit as 9, and it must never sound like medical advice |
| 12 | Posture and gait morph | **Built** | `context/Motion` (`UiMorph`: bigger tiles while walking); one-handed reach came as `edge/` gestures |
| 13 | Outcome ledger | **Built** | Closing the same kind of thing three times rests it for a week (`orb/Thoughts`, `moments/`). "Not now" on a tool or, since 3.58, on a home suggestion. The score of its own guesses: `context/HabitScore`. Undoing a *Rule* is still not counted |
| 14 | Silent prefetch | Overtaken | No screen has been shown to be slow enough to need it, and warming things up costs battery |
| 15 | Blind controls | Open | False triggers in a pocket are the risk, and only a real pocket can measure them |
| 16 | Echo hover | Rejected | Sonar is too coarse for a finger over a button |
| 17 | Walk-away sealing | **Part** | A rule can react to "I leave Home" or "my watch goes out of range", with Do Not Disturb, for example. Rules have no action that locks something, so the sealing itself is not there |
| 18 | Rooms as modes | Overtaken | Places (`identities/`) knows home, work, gym and car. Rules react to it and, since 3.58, so do suggestions. Looks do not change by place |
| 19 | One-frame proxemics | **Built, changed** (was rejected) | Not a photo at every unlock, which is still a bad idea. Hologram follows your eyes while its own screen is open, with the camera indicator on |
| 20 | Magnetic air cursor | Open | Pulling the cursor to the nearest button means reading what is on your screen. The cursor service still deliberately cannot, so this needs its own clear yes first |
| 21 | Put that there | **Built, changed** | 3.58, `voice/That`: "send that to Discord", "make it smaller". "That" is the newest thing you took, recorded, made or copied in the last 20 minutes. It always says what it took "that" to be, and you press send. Pointing at something with a finger in the air is not part of it yet |

## 2. The eight gaps listed in 1.89.0

| Gap then | Now |
| --- | --- |
| Nobody asks "what is true now" | Closed: `SituationReader` |
| Opens and senses never joined | Closed: the habit model, for tools and apps |
| Hand distance thrown away as an event | Open (idea 6) |
| Only the pinch uses evidence fusion | Places does too (`identities/IdentityScorer`) |
| Voice and pointer never share a sentence | Half: "that" works for recent things, not for pointing |
| The watch only buzzes for its own features | Closed: who needs you, moments kept, waves, updates |
| Undo is never a signal | Closed for suggestions, moments and Alfie. Open for Rules |
| Notification timing ignores you | Closed, by when it is *said*, never by when it *arrives* |

## 3. A flaw found while checking

When the habit model met a new kind of clue, it favoured apps you rarely open. An app with a hundred opens looked "a hundred times
without this clue", one with three hardly at all. Motion had this when it was added, and place would have been worse. Only opens that recorded
a clue are counted for it now (`HabitModel.logLik`, `HabitLearnTest`).

## 4. How we know whether it works

**On invented people** (`HabitModelTest.benchmarkAgainstWhatHomeDoesToday`, JVM unit test, report written to
`app/build/habit-benchmark.txt`). Synthetic users, 70 days, ten opens per day over twelve tools, online evaluation: each
open is predicted *before* the model learns from it, after a 14-day warm-up (560 scored opens). The comparison baseline is
the real `HomeLayout.constellation` (time of day, last 48 hours).

| User | Method | Top-1 | Top-3 |
| --- | --- | --- | --- |
| Routine user (routines in headphones/charging/part of day/previous tool, plus 25% random opens) | Most opened overall | 18.0% | 49.5% |
| | **Home today** | 25.2% | 48.4% |
| | **Habit model** | **59.8%** | **68.4%** |
| Random user (no structure; chance is 8.3% / 25%) | Most opened overall | 7.1% | 25.0% |
| | Home today | 8.2% | 24.6% |
| | Habit model | 9.5% | 25.9% |

For the routine user the silent suggestion fired on 72.9% of opens and was right 76.0% of the time it fired. For the random
user it fired on 0.0% of opens (so it stays quiet when there is nothing to learn, which is the calm-technology requirement).

**What this does and does not show.** The routine user is *invented by me* with exactly the kind of structure the model
reads, so the numbers prove the model learns routines quickly and does not hallucinate habits in noise. They do **not** prove
real people have such routines or that this beats Home on a real phone. The 72.9% fire rate is too high for a real
interface; a rate limit and a per-tool cooldown belong in the UI layer. The first honest measurement is on real opens, which
needs the collection step above and your consent.

**On you.** Since 3.58 every app you open from home is first guessed and then compared. One letter is kept for each of the last 200:
said nothing, right, or wrong, and whether your two most opened apps would have been right anyway. No app names, and nothing leaves the
phone. After 30 opens the result is in Settings, Home, under Suggestions, whichever way it turned out. If the plain guess wins, the model should go.

## 5. What to do next

1. **Read the score** after a few weeks of real use, then keep, tune or remove the model.
2. **Undo teaches Rules**: a rule undone three times asks whether to stay.
3. **Pointing joins "that"**: the finger in Air mode names the thing, the voice names the verb.
4. **A rule that locks**, so walking away can seal the SSH vault and hide notification words.
5. **Phone and watch shaken together** before the SSH vault opens. A convenience, never the lock itself.
6. **Echo experiments** (placement, breathing), in Echo's own bench, once there are recordings from real phones.

## 6. What is not known

- None of the 3.58 pieces has been used on a phone or a watch by us. They have unit tests.
- Who "matters" is learned from what you tap and what you swipe away. Opening a chat from its own icon tells us nothing, so someone you always answer that way is
  treated as new, and new people count.
- Android shows the clipboard only to the window in front, so "that" can miss something copied when you talk to Alfie over another app.
- Many phones filter ultrasound. Distance by radio (UWB) is absent on the watch. A camera in the background is always visible to you. These limits have not moved.

## 7. The research behind it

| Idea | Source (verify before citing) | What it means for Ultimate |
| --- | --- | --- |
| Ubiquitous computing, calm technology | Weiser, "The Computer for the 21st Century" (1991); Weiser & Brown, "Designing Calm Technology" (1995) | Information should live in the periphery and move to the centre only when needed. Alfie and his number are peripheral; he steps forward when you come back, plug in, arrive or finish something |
| Context-aware computing | Schilit, Adams & Want (1994); Dey & Abowd, "Towards a Better Understanding of Context and Context-Awareness" (1999) | Context = anything characterising the situation of a user or entity. `context/SituationReader` now says what is true, in a few coarse words |
| Mixed-initiative interaction | Horvitz, "Principles of Mixed-Initiative User Interfaces" (CHI 1999; the Lumiere project) | Act only when expected utility beats the cost of a wrong guess; always allow cheap dismissal; learn from dismissal. Moments, home suggestions and Alfie's bubbles all work this way now, and all of them learn from being closed |
| Interruptibility and receptivity | Horvitz et al., BusyBody (CSCW 2004); Pielot et al., in-situ notification study (MobileHCI 2014); Mehrotra et al., receptivity to notifications (CHI 2016) | Deliver at breakpoints (stopped walking, picked up the phone), not at random moments. Used now for one breakpoint, picking the phone up again; never by holding a notification back |
| Adaptive UIs and their danger | Sears & Shneiderman, split menus (1994); Findlater & McGrenere, adaptive menus (CHI 2004); Gajos & Weld, SUPPLE (2004) | Adaptation helps only if it is predictable and does not move things under the finger. `HomeLayout.constellation` already freezes the order for a visit, for this reason |
| Ability-based design | Wobbrock et al. (TACCESS 2011) | Adapt the system to the user's current ability, not the reverse. Relevant to Air, face navigation and one-handed use |
| Multimodal fusion, "put that there" | Bolt (SIGGRAPH 1980); Oviatt on multimodal interfaces | Speech plus pointing resolves "that" and "there". Ultimate has voice commands (`AirCommands`, `LocalAi`), a pointer (`AirPointer`) and a tap witness (`WristTap`) ; since 3.58 "that" is resolved from what you just took, made or copied, though not yet from pointing |
| Proxemic interaction | Greenberg, Marquardt et al., "Proxemic Interactions: The New Ubicomp?" (2011) | Distance, orientation and movement between people and devices as input. Echo measures hand distance; the Spatial module measures watch distance. Phones side by side now use it (high five, flinging, Alfie crossing over); hand distance still is not an interface |
| Active acoustic sensing | Nandakumar et al., FingerIO (CHI 2016) and ApneaApp (MobiSys 2015); Tung & Shin, EchoTag (MobiSys 2015); Gupta et al., SoundWave (CHI 2012); Google Soli, Lien et al. (SIGGRAPH 2016) | A phone speaker and microphone can sense motion, finger-scale movement, breathing and the *place* a phone lies. Echo is a research-grade subset of this |
| Wrist sensing | Laput & Harrison, ViBand (UIST 2016) and fine-grained hand activity from smartwatches (CHI 2019) | A watch's inertial sensor reads taps, hand activity and what you are holding. `WristTap` is the first slice |
| Shake-to-pair co-location | Mayrhofer & Gellersen, "Shake well before use" (2007) | Two devices shaken together prove they are in one hand with no setup. Phone IMU and watch IMU are both available |
| Predicting pointing targets | Murata (1998); Lank et al. endpoint prediction (2007) | The end of a movement can be predicted from its first half. Air pointing is noisy and could use it |
| Just-in-time adaptive interventions | Nahum-Shani et al. (2018) | Intervene when state and need coincide; otherwise do nothing. Same logic as a "calm" suggestion gate |
| Human-computer symbiosis | Licklider (1960); Clark & Chalmers, extended mind (1998) | A tool becomes part of thinking when it is reliable, fast and predictable. Surprise breaks that |
| Dynamic difficulty | Hunicke (2005) | Games adapt invisibly to the player. The lesson for UI: adapt the *effort* (targets, thresholds), not the layout |

## 8. Where this goes

A toolbox waits to be opened. The direction is still a phone that keeps a quiet idea of **situation, object and habit**, offers the next step only when it is
sure, and says why. Every automatic act can be read, undone and turned off, and "no" teaches it.

The measure of success is not how many things it can do. It is how often it does nothing, and is right when it does.

## Finding combinations nobody designed

`context/ComboMiner.kt` looks through what happened and what was done, and reports "X and Y, shortly before Z" only when it happened at least five
times on more than one day, at least four times as often as chance, and in at least 60% of cases. Two things count as a combination only when together they
foretell Z 25 points better than either alone. It is counting, with no model.

On twelve made-up months of 220 events a day it found the planted pair 12 times of 12 and the planted single 11 of 12, and found nothing in twelve months of pure
noise. That shows it doesn't invent things. It doesn't show that a real phone has such pairs. Nothing feeds it yet: that would need a record of what
was sensed and opened, with a switch and Forget.
