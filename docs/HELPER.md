# The floating helper

A small face over your apps and on home. Switch it on on **Alfie**'s page (All tools → Smart, or the hanger on his card), or on the voice card's settings (*Keep me on your screen*). Android asks for *Display over other apps*.

![Its three looks and all its moods](screenshots/buddy-faces.png)

- **Tap** to talk ([what it understands](VOICE.md)), **hold** for your tools; or the other way round.
- **Hide it**: push it into the side and it peeks, hold it still on the ✕ for about half a second, or say "hide". The ✕ only shows low on the screen, and a throw past it never counts. After that there are 8 seconds of "Bring back" and "Back in an hour" (home brings it back once the hour is up). Say "come back" to the microphone on home.
- **Throw it** and it falls, bounces and settles on the side it landed on, at the height it came from. Touch it in the air to catch it. A switch turns this off, and it doesn't fly when Android's animations are off.
- **It always looks at you.** Tilt the phone and it turns: the eyes first, the head after them, and its face slides round on a ball (`orb/Gaze.kt`). It takes you to be where you were before the phone turned, and that place slowly goes back to where people usually are, so it also works after you turn round yourself: right in front of a phone that is held up, and above the bottom edge of one that lies flatter. To the sides that takes about five seconds; above the top of the phone, where nobody is, about one. That is a good guess, not a measurement: no camera is used. It listens to the motion sensor only while its face is on a lit screen, and a hand's trembling draws nothing. Asleep, dizzy or splatted it doesn't look; flying, it looks where it goes. Switch: *Always looks at you*.
![Looking at you from every side](screenshots/helper-gaze.png)
- **Wave at it**: waggle the phone from side to side, small and quick (2 to 5 times a second, a few centimetres). It waves back and says hi. Harder than that is a jerk, and it flies. Walking, a rough road and one move don't count (`Waver` in `orb/Feel.kt`).
- **Swing it a bit and throw it hard** and it splats on the wall (at 2,600 dp a second or more, wound up to 40%, where you feel a click). Without swinging it takes 7,000 dp a second; a quick flick only bounces. *Easier* is 25% and 5,000, *Brutal* 70% and 10,000. A tap or a drag gets it off; after 7 seconds it comes off by itself. Flung at a side it splats, pushed into it, it peeks.
- **It is a game: the harder you throw, the more points.** The points rise from where it lands, small, and are gone after about a second: the speed in thousands, squared, times ten. Wound up first it is up to double. Best and times through are kept on the phone. Not counted while you drive, in a call or locked. Switch: *Power ring and points* (`orb/Power.kt`).
- **Wound up and then thrown it breaks through the edge** of the screen: a hole, cracks, pieces. Throwing hard alone never does that. Swing it round or shake it while you hold it (2,400 dp back and forth within three seconds) until the thin ring round it is closed and glows, and you feel a thump, then throw at 3,500 dp a second or more (over the last 0.05 seconds); it stays wound up for 0.7 seconds. *Easier* is 1,500 and 3,000, *Brutal* 3,600 and 5,500. Everything slows down as the glass breaks, and it is behind the screen: its light goes by under the glass, bumps into it, knocks, and it bursts in on the opposite side, further along the way it was going (`Smash.behind`). With another phone connected it goes there instead, by the same rule. The holes close by themselves; it is a drawing, nothing is broken (`orb/Smash.kt`).
- **It visits your other phones** (Ultimate+). Thrown through the edge while another of your phones is connected over Octopus Mesh and has its screen on, it bursts in there, through the opposite side at the same height, and here only a glowing hole stays. Tap the hole and it comes back, whether or not the other phone still answers. Over there it offers *Send me back*. "Go to my Flip", "go to my other phone" and "come back" work too, and so does *Send him* on its page. No other phone awake: it comes back up through the bottom as always. It only takes who and where along, sealed like everything else on the mesh; *Accept what my devices send* off keeps it out, and so do driving, a call or a locked screen. On a phone where it is switched off it is only a guest. After twelve hours it is home by itself. What you send to that phone it holds up with *Open*. Switch: *Visits my other phones* (`orb/Travel.kt`).
![The hole it leaves](screenshots/helper-hole.png)
- **Throw it three times in a row and it asks if you want to play.** *Pool*: your apps are the balls and it is the cue ball, pull back and let go; fewest shots to clear the table. *Hoops*: flick it up, every basket lights an app, 45 seconds. *Bowling*: your apps are the pins, five frames. The icons fly from the home screen into the game and back; the real home screen isn't changed, and hidden apps stay out. The X, *Done* or Back stops. *Not now* is quiet for ten minutes. Switch: *Offer a game after three throws in a row*; the games are on the helper's page too (`play/Games.kt`, `play/PlayActivity.kt`).
![Pool with your apps](screenshots/play-pool.png) ![Hoops](screenshots/play-hoops.png) ![Bowling](screenshots/play-bowling.png)

- **It drips and stretches.** Three drips run down from it and let drops go, which fall to the floor. Pulled off, strings stretch between it and the wall and snap, and what stays on the wall fades in about two seconds. On Ultimate's home screen a hit and a landing drop make ripples, when water is on.
- **Its energy is the battery.** From 60% down its colours fade towards red, its eyes droop, it sags and now and then it yawns. On the charger it fills up to the real level, glows and sparks, in the colours of your charging animation; that runs at twenty steps a second and only while the screen is on.
- **It has feelings about the phone**: plugged in (and how empty it was, or how late it is), unplugged early or full, 50, 20, 10 and 5%, full, hot (43 °C), Wi-Fi gone or back, no internet, headphones. Only about what really happened, never the same line twice in a row, not while you drive, on a call or in Do Not Disturb, and not when *Check in on me* is Never. A Bluetooth speaker or car isn't taken for headphones. Switch: *Has feelings about your phone*.

![Its energy at 90, 50, 35, 20 and 8 percent, and the same on the charger](screenshots/helper-energy.png)

- **It feels the phone move.** Jerk the phone and it is pushed the other way, as anything loose in there would be: about a metre a second in a tenth of a second sets it off, and hard enough it splats. A second jerk shakes it off. Turn the screen and it hangs where it was on the glass, still the old way up, for about a second, then falls. It floats while the phone falls, and drops to the real floor when the phone is held upside down or on its side with the screen locked in place.
  Walking, running and a knock on the table don't add up to a jerk. It uses the motion sensors only while the screen is on and keeps nothing. Not while driving, in a call or locked; not when tucked away; and the screen turning is ignored while something plays. Switch: *Feels the phone move*.
- **It notices where the phone is** (3.53.0, `orb/Senses.kt`; same switch, only while the screen is on). A hand over the phone, seen by the proximity or the light sensor: it covers its eyes, and jumps when the hand is gone within five seconds. Dark for five seconds: it glows. Real sun (11,000 lux): sunglasses. Up or down faster than 0.8 m/s for two seconds, by air pressure: a lift. The fold: it feels it open and close, and sits on the crease when that lies across a half-open phone. No camera, no microphone, no permission, nothing kept.
- **Rub it** gently back and forth, four short strokes: hearts, and it purrs. Wide and fast still winds it up.
- **High five** (Ultimate+, `orb/HighFive.kt`): tap two of your phones together with both screens on and connected over Octopus Mesh. A tap is a spike of 7 m/s² out of stillness that is over within 130 ms. Each phone tells the other how hard it was; felt by both within a second, it is a high five, and he goes over from the one that felt it most. If he was already over there he comes home. Only who and how hard is sent.
- **It tries new things with you** (3.78.0, `orb/Tries.kt`): from What's new, or ask "what should I try?". It says the steps, notices when you did it, asks how it went, and puts it all in one report you send yourself.
- **It breathes with you** (3.80.0): "breathe with me" or "balance my chakras" opens two slow breaths for each of the seven centers.
- **It notices when today is different** (3.91.0): no alarm on a night that nearly always has one, a battery at least 20 points under what is usual at this hour, or the sound still off when it is usually on. It needs 8 days first, says each at most once a day, and follows "Check in on me". Turning the switch off forgets what it learned.
- **The question you often ask** (3.91.0): asked on three different days around this time, it is there to tap in the chat and on the watch. It comes from your saved chats, so with saving off there is none.
- **It starts your picture frame** (3.89.0): say "start the photo frame".
- **It learns from your chats** (3.88.0, off until you turn it on): behind the gear in the chat, with everything it picked up and your own words under it.
- **It finds what you meant in your journal** (3.87.0): with finding by meaning downloaded, a question in other words than you wrote still gets the right page. Not when the journal is locked.
- **It writes your journal with you** (3.79.0): say "dear journal, " and your words, or "open my journal". A locked journal is never told to its brain.
![The month as stars, and a page being written](screenshots/journal-sky.png) ![Tapping what you want to keep](screenshots/journal-write.png)
- **It misses you**: not used for two and a half hours, it is asleep when the screen comes on and wakes when you unlock.
- **It dresses up**: 18 to 26 December, 31 December and 1 January, 25 to 31 October. Switch: *Dresses up*.
- **It talks back** when you throw, catch or unstick it: a bubble, and out loud unless the phone is silenced, in a call or playing something. A plain throw gets a word every other time. Both can be turned off, and it says nothing at all in some places (driving, in a call, locked). You are playing with it, so Do Not Disturb, which also comes on when you record the screen, still lets a bubble through.
- **Its tail** grows with its speed. It is a window of its own that lets touches through, there only while it moves.
![Splats and tails](screenshots/helper-splat.png)
![The ring, the points, and through the edge and back](screenshots/helper-game.png)
- **The number** counts notifications waiting in the shade that you haven't looked at here: not silent ones, players, progress bars or apps you left out. It goes down when you clear or open them. Tap it to see them by app. They are held in memory only.
![Moving fast, and flat against a wall](screenshots/helper-moving.png) ![What the number stands for](screenshots/helper-news.png)

- Its moods follow what is really going on: listening, thinking, talking, a job at work, new notifications, music, a low battery, or a late hour with nobody using it.
- It draws nothing while it holds still; it blinks every few seconds, and not at all when Android's animations are off.

## Thoughts

![Thought bubbles](screenshots/buddy-thoughts.png)

While the screen is on it looks at your day once a minute, and speaks up when there is a reason to:

| When | What it says |
|---|---|
| Something on your calendar starts within 30 minutes | What, and Directions if it has a place |
| In the morning | The first thing today, and how many reminders |
| In the evening | Tomorrow's first thing, if no alarm goes off before it |
| 20% battery or less, not charging | To plug in |
| An hour on the screen without a break | To stretch |
| In the afternoon | How's your day going? Your answers are kept on the phone for two weeks, and you can clear them |

*Now and then* is up to 4 a day, at least 90 minutes apart. *Often* is up to 10, at least 35 minutes apart. Calendar events don't wait for that. *Never* leaves only your reminders.
Close the same kind three times in a row and it stops for a week. By itself it says nothing while a car is connected or directions are running, in a call, sideways, locked or in Do Not Disturb.
It uses what Ultimate may already read, and never asks for a permission by itself.

## Reminders

"Remind me to call Mom at 5", "in 20 minutes to check the oven", "every Monday at 6 pm to do laundry". Without a time it keeps a note and asks when.
With no "am" or "pm", it takes the next one that comes; for another day, 7 to 11 is morning and the rest is after noon.

Android's alarm clock sets them off, so nothing runs in between. They come back after a restart. One you don't answer is asked about again, twice at most.

## What it doesn't do

It doesn't listen by itself: the microphone is on only while the voice card is open.

## His own updates

![New versions and new things](screenshots/buddy-updates.png)

- **A new version**: once a day, in the daytime, he says one is ready. *Update* opens Android's installer, which asks you once more. On the new version he says so, once.
- **Where it comes from**: a file you put in Downloads, or, in Ultimate+ and only after you say yes, GitHub. He asks GitHub which release is newest, about every six hours on Wi-Fi with a
  battery that isn't low, and sends nothing about you or the phone (GitHub sees a request from your internet address, as with any website). A download is kept only when its size and fingerprint are the published ones and it is a newer
  version of this app signed with the same key. Plain Ultimate has no internet permission and never looks.
- **New things** (`Fresh`): up to once a day he brings up something a recent version added. Each marks itself done where it is really used. *Did it* ends it too. The same thing comes back after three days at the earliest.
- *Check in on me* set to *Never* stops all of this; the notification about an update stays.

## Walks and runs

![Asking to record a walk](screenshots/buddy-walk.png)

When your watch notices a walk or a run (Ultimate+, with location allowed), he asks if you want it recorded, instead of the card on home and the watch's notification. At most every two hours, and not for six after *Not now*. On home he also asks
in Do Not Disturb, silently, because the card would have been there anyway. He says when it is recording, when it is saved, and why if it couldn't start. The switch in Movement for the watch's offer turns this off too. When he isn't out, home shows
the card as before.

## His brain (3.61.0)

Optional: Gemma 4 E2B by Google (Apache 2.0, 2.6 GB), run on the phone by LiteRT-LM. Ultimate+ downloads it when you tap, on Wi-Fi unless you say otherwise, and checks it against a fixed SHA-256 before it is used. Ultimate has no
internet, so there you pick the file yourself. It needs a 64-bit phone with about 6 GB of memory. It loads when you talk to him and leaves memory after two and a half quiet minutes.

What you say goes through three steps:

1. The ordinary commands, as before. Fast, and the only thing that ever acts.
2. If none fits, the model turns your words into one of those commands, or says it is just chat (`BrainTalk.ROUTE`). The app then checks that the answer really is a command it knows (`BrainTalk.command`). The model itself can do nothing.
   Typed in the chat, it is offered as a button first.
3. Otherwise he answers, in the personality you picked, knowing the time, the battery and what you asked him to remember.

"Remember that my dog is called Rex" is kept on the phone (`Known`); the settings button in the chat shows all of it. Chats are saved on the phone (`ChatStore`, one file in the app's own storage, in no backup, nothing written while the phone is locked): the clock at the top of the chat opens them, to read, search, star, carry on with or delete, and to switch saving off. What you ask him by voice after five quiet minutes starts a new one.

**Two things at once** ("Do I sleep better on days I walk more?"). `TwoTalk` notices the question, the model only names the two things, `DaysReader` makes one row for each of the last 30 finished days, and `TwoThings` does the comparing: at least five days on each side, and a check that days dealt out at random wouldn't show the same. If it can't tell, he says so. Kinds of records you switched off for him are left out. Android forgets screen time after about a week, so `ScreenDays` writes down one number a day from now on.

Measured on a computer, not on a phone (`scripts/brain/route.py`): 19 of 22 loosely worded requests understood, 2 of 21 chatty lines mistaken for a command. `scripts/brain/talk.py` prints how he talks. He can be wrong.

## Goodnight (3.52.0)

"Goodnight, Alfie", the button on his page, or his question late in the evening when the phone is charging (once a night at most).

* **The best bit of today** is a moment you kept since five this morning, one with words first. With none, it asks, and keeps what you type as a moment.
* **First thing in the morning** comes from the calendar. If it can't be read, it says so.
* **Alarm**: the clock app sets it, and the page then shows what the clock really has. An alarm after your first thing is pointed out.
* **Quiet** uses Do Not Disturb with your own exceptions, or alarms only when those would silence alarms. It ends with your alarm, else at eight, never after more than 14 hours, and again whenever the app starts or the phone restarts. Quiet you set yourself isn't touched. It is never switched on without the permission Android asks for.
* **Asleep**: a dim clock and Alfie, over the lock screen. Nothing of yours is on it. The screen stays on only on a charger, and what is on it moves about.

## His name, clothes and manners (3.60.0)

**Making your own** (`shared/.../orb/Making.kt`, from 4.7.0): a body (20 besides his own), a pattern on it, eyes, a mouth, an aura, any color for his top, bottom and eyes, and up to 1,500 points drawn on him with a finger. It is all one line of text at the end of `Style.encode`, so it goes wherever his clothes go: the watch, One Glass, the web page. An older watch app leaves out what it doesn't know. His moods still show: a happy, sleepy or dizzy face wins from the eyes you chose. Pages in a browser draw his body and drawing as they are, but still give him his own eyes and mouth.

![Ten ready-made characters](screenshots/alfie-characters.png) ![Drawing on him](screenshots/alfie-draw.png)

His page has a wardrobe, one tap away with the hanger on his card, by asking "where do I customize you?", or by searching for "outfit": 14 outfits, or mix 9 colors, 14 hats, 9 things for his face and 8 for his neck (`Style`, `Wardrobe.kt`). He wears it everywhere he is shown. The day's own hat
(Santa, party, witch) shows only when you gave him none, and sunglasses still come out in the sun.

His name is yours to choose (`Called`, 14 letters at most, Alfie until you change it), and he has six ways of talking (`Temper`) for when you play with him. You can say all of it too:
"your name is Max", "wear a wizard hat", "dress up as a pirate", "take off your hat", "be grumpy", "change your outfit" (`DressTalk`). The recorded voice lines were made for the name Alfie and the
cheeky manner; other lines are spoken by the voice model if you downloaded it, else by the phone's own voice.

## His camera (3.62.0)

Opens from his menu (Camera), his page, or "look at this". It runs only while it is on the screen and never films. The shutter saves an ordinary photo to the gallery. Codes are read on
the phone as you point; each one becomes a button and nothing happens until you tap it. Tapping his face holds one picture, which is not saved: with his brain in you can ask about it or
have it read, and what it reads becomes buttons too (call, email, open, add to calendar, copy). "Remember where this is" keeps a small picture and your words in the app's private storage,
left out of backups; asking "where's my ..." finds it again, and Forget this deletes it. He can be wrong about what he sees. The camera itself has not been tried on a phone yet.

"Open the camera" still opens the phone's own, and "what is this" still names the song that is playing.

## The story of your week, and "why?" (3.69.0)

With the diary on, he also tells the week once it is over, Sunday to Saturday, on the first night on the charger after it. It needs four known days. **Tell me about last week** does it at once. The numbers are worked out by the phone and his words are checked the same way as a page's. The photos are thumbnails from your camera folder, looked up each time; without permission for photos the story has none.

When one day stands out and he can't tell why, he asks, at most every third day. What you say is kept on that page only. When a day stands out the same way again he brings it up instead of asking.

## His diary (3.68.0)

The book at the top of the chat. **Think about my day at night** is off until you turn it on. Then, on the charger and while the screen is off, he goes over the day before: steps, sleep, screen time, calendar, music, drives, photos, and who wrote, as far as each is switched on under what he knows. If **You** is locked he leaves that out.

The phone does all the counting. He only words it, and a page with a number or a name that isn't in the facts is thrown out for the plain facts. The check can't catch everything, like a feeling he adds, so a tap on a page shows what it is from. Rewrite a page and he leaves it alone; throw it away and he doesn't write that day again.

In the morning he says one thing, if something stood out: a day beyond nine in ten of the last thirty, four or more days in a row on one side of your usual, or two things that go together. It takes ten known days. Each is said once.

## Talk back and forth, and let him see (3.67.0)

After an answer he listens again for five seconds, with the answer still on the card. Say nothing and he stops. While he talks you can cut in: the phone takes his own voice out of the microphone as well as it can, and only a voice clearly over what is left counts. If that goes wrong twice in a row, he stops trying until the card is opened again. **Keep the talk going** in his voice settings turns both off.

The eye beside **Message** opens the camera in the card, and so does "look at this". A question about what is in front of you ("what is this", "how many are there", "read that") goes to his brain with one picture taken at that moment; the picture is deleted as soon as he has answered. What was said stays in the saved chat, like any other. Everything else you say works as before. The camera and the microphone are off when the card is closed.

## He takes you to your things (3.66.0, watch app 1.25.0)

Ask "where's my backpack?" about a room you scanned and tap **Take me to it**. Look slowly around until he recognises the room (walls and furniture; the picture stays on the phone). Then he stands on the thing in the camera, a trail
of light shows a way round the furniture the scan saw, and the words say which way and about how many steps. With earbuds the ping comes from its side and hurries as you get closer. The watch gives one long buzz for right, two short for
left, a tap for straight on. In the dark the phone's own light comes on: without light the camera can't know where it is, and you shouldn't walk without it either. The scan can't see a new chair or a bag on the floor, so look where you walk.

Keys, a wallet or medicine are not things the camera can recognise. During a scan, put the dot on them, tap the pin and say what they are. They stay where you showed them until you show them somewhere else.

After another scan he says what moved, and where it was before. Everything is in the app's private storage, on this phone only.

## Tap him: talk, with the chat right there (3.66.0)

A tap opens his card, already listening. If you talked or typed in the last half hour, the end of that chat is on the card and he goes on from it. **Message** opens the whole chat with the same conversation in it; the chat has a microphone too. Your other AI apps
are in the row under him. Behind the lock screen the card shows nothing from before. Commands he just carries out, like "take me home", are on the card but not in the saved chats.

## On your watch and your computer (3.63.0, watch app 1.24.0)

There is one of him. When he is on the watch or in a browser, the phone shows the hole he left through; tap it to call him back.

* **Watch**: opening Alfie there calls him over, closing it sends him home. He has the phone's look, clothes, name and temper (`AlfieFace` in `shared/`, `WatchAlfie`). The wrist's tilt is his gravity
  (`Bowl`), the crown winds him up, and a hard throw goes through the edge to the phone. The sensor listens only while his page is up. What he would have said on the phone he says there.
* **Computer**: the phone serves `/alfie` with "Send to computer", on your own Wi-Fi (`AlfieWeb`, `alfie.html`). The newest page has him. Typed questions are answered by his brain on the phone, so
  he needs one. A dropped file goes to Downloads; a dropped link waits for a tap on the phone. Reminders and messages are never sent to that page. The connection is not encrypted, so use a network you trust.

The page was tried in a browser here against a stand-in for the phone. Neither has been tried with a real phone and watch yet.

## What he knows about you (3.64.0)

Ask "what do you know about me?" or "have I been sleeping worse?". `NotesReader` turns what the phone already keeps (places, calendar, health, phone use, music, who writes most, drives, focus) into
at most 14 short notes, and `Notes.pick` chooses the ones that fit. He answers from those, says which he used, and each opens the records. A note already says which way things went, because the
model compares numbers badly. Ask about a day and he also uses the facts of its diary page, and when you came and went if Places remembers that (3.71.0). Every kind has a switch behind the settings button in his chat. He gets none of it on the lock screen or for his page in a browser. Nothing is stored for this.

**Plans in messages** (`PlanCatch`, `PlanTalk`): a message that names a day wakes the model, at most a few together, and not when memory or battery is short. It copies the plan out; a time or
place that isn't in the message is dropped. He asks, and "Add it" opens your calendar app filled in. The messages aren't kept for this.

Measured on a computer with made-up messages (`scripts/brain/plan.py`, `know.py`): 10 of 10 read right. Not tried on a phone.

## Several things in one sentence (4.0.0)

"Shrink my last video and send it to Discord." "Clean up my last recording, write it down and put it in my journal." "Sum that up and save it as a note."

- **What it starts from:** your newest video, screen recording, recording or photo, or "that": what you took, made or copied in the last 20 minutes.
- **Steps:** smaller, to a size or a place it has to fit, the sound out, the noise out, into words, the short version. Words are written down first where a step needs them.
- **Where it goes:** an app you name, your computer, the clipboard, your journal, your notes.
- He says the steps, then starts; Stop is on the card. If one part of the sentence is nothing he can do, none of it runs. If a step fails he says which one.
- The original is never changed. A file only leaves the phone after your tap on Send, in the app you named.
- The short version comes from his brain on the phone. It reads the first 9,000 characters and says so when there was more. It can get things wrong, so the words themselves stay under the recording.
- **From the watch:** the same, for what ends on the phone or in his answer. He taps your wrist when it is ready. Sending needs your tap on the phone, so it is asked for there.

Rules read the sentence (`make/Chain.kt`), not the model.

## Straight answers, and a report (4.1.0)

- **Talk is not an order.** "I have an easy way to turn that off" once opened Maps. Now a guess by his brain only counts when your own words hold it up, and one that would take you to a place, an app or a call is offered as a button.
- **He shows what he found first.** For a question about your days, up to three facts from the phone appear while he words the answer. They stay under it.
- **The ear** beside the eye: on, he listens again after each answer; off, only when you tap him. Off also stops the microphone right then.
- **Your screen:** he can't see it, and says so. The eye is for the camera.
- **"Not what I meant"** under an answer marks it for the report.

**Report for Claude** (say "run a report", or Settings, where the version is): Test asks him six made-up questions and times them. The report has what is installed, how long his last turns took, what you marked, crashes, tools you use and battery use. What was said to him is left out unless you switch it on, and is never kept when chats aren't kept or the phone was locked. It is only sent if you copy or share it yourself.

## Exact numbers (4.2.0)

Tried with his real brain on a computer, eleven made-up questions with the notes in front of him: he answered four of the number questions around the number or wrong ("nine thousand twelve hundred steps"). Telling him to start with the number didn't help. So:

- **The phone says the number.** `Lookup.lead` takes a question that asks for one measure and names one or two stretches of time, and nothing else. A name, a place or "why" in it goes to him as before. The answer has the number and how it compares with your usual. Today is never compared, because it isn't over.
- **He adds a few words**, at most 15, from a short instruction (`BrainTalk.REMARK`). `BrainTalk.remark` drops anything with a number, a question or too much in it, and after six seconds the answer goes without. On the computer that took about a second.
- **Answers about you end when they are said.** A question hung on the end is taken off. In ordinary talk he still asks.
- **"Note"** as a guess by his brain needs a word that asks for one. "I accidentally hit something" is no note.
