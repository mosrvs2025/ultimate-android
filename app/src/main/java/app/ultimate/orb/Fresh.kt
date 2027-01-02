package app.ultimate.orb

import android.content.Context
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.home.Changelog
import app.ultimate.insights.KnownFixes

/** Something a version brought that is worth trying. [id] is marked done the first time you use it, by [Fresh.did]. */
data class FreshThing(val id: String, val version: String, val say: String, val tool: String, /** Only once this one is done. */ val after: String? = null, /** Only for people who have opened this tool. */ val uses: String? = null,
    /** What it is, in a few words, for when he talks about himself. */ val name: String? = null)

/** What is known about each thing: when it was last brought up, and whether it is done. */
data class FreshMemory(val done: Set<String> = emptySet(), val told: Map<String, Long> = emptyMap())

/** The new things he brings up now and then until you have tried them. Kept on the phone. */
object Fresh {
    /** Newest first. Every one has a `Fresh.did` where it is really used, so he never says it about something you just did. */
    val all = listOf(
        FreshThing("walkin", "4.15.0", "You can walk into a photo now. Photo editor, then Walk into a photo", "retouch", name = "walking into a photo"),
        FreshThing("retouch", "4.15.0", "There's a photo editor now. Try Enhance on a picture", "retouch", name = "the photo editor"),
        FreshThing("lanefall", "4.14.0", "Lanefall is a tower battle you can play against the computer or your friends", "lanefall", name = "Lanefall"),
        FreshThing("board", "4.13.0", "Board is a whiteboard with no edges, and it works on your computer too", "board", name = "Board"),
        FreshThing("touchbar", "4.12.0", "I can be a Touch Bar for your computer. Keyboard and mouse, then Touch Bar", "hid", name = "the Touch Bar"),
        FreshThing("ears", "4.11.0", "Get me my own ears under Models, and I'll write your recordings down on the phone", "models", name = "my new ears"),
        FreshThing("inner-light-tell", "4.10.0", "Close your eyes for a bit, then tell me what you saw. I'll paint it", "inner-light", name = "telling me what you saw"),
        FreshThing("inner-light", "4.9.0", "Close your eyes. I'll paint something on them with the flashlight, if it's safe for you", "inner-light", name = "Inner Light"),
        FreshThing("inner-light-draw", "4.9.0", "Draw what you saw behind your eyes, before it's gone", "inner-light", after = "inner-light", name = "drawing your inner light"),
        FreshThing("food", "4.9.0", "Tell me what you ate, or show me. I won't judge the cookie", "health", name = "saying what you ate"),
        FreshThing("zap", "4.9.0", "Plug me in, then throw me at the lightning. Actually, don't", "glow", name = "the electric walls"),
        FreshThing("zap-touch", "4.9.0", "While the lightning is up, hold both sides of the screen", "glow", name = "touching the lightning"),
        FreshThing("sessions", "4.9.0", "Put headphones on. I made a tone that breathes, and it can follow your pulse", "sound-session", name = "Sound sessions"),
        FreshThing("room-colour", "4.8.0", "Scan a room with me! It fills in with its real colors now", "roomscan", name = "scanning a room in color"),
        FreshThing("room-inside", "4.8.0", "Step inside a room you scanned. I'll wait at the door", "roomscan", after = "room-colour", name = "stepping inside a room"),
        FreshThing("walkie", "4.8.0", "Hold me and talk. Your other phone says it out loud!", "walkie", name = "Walkie-talkie"),
        FreshThing("walkie-wrist", "4.8.0", "Open Talk on your watch and speak into your wrist", "walkie", name = "Talk on the watch"),
        FreshThing("stir", "4.8.0", "Lay two phones down and walk between them. I can feel you move!", "stir", name = "Motion by radio"),
        FreshThing("morse", "4.8.0", "I can blink in Morse! Type a word and I'll send it with the flashlight", "morse", name = "Morse code"),
        FreshThing("morse-read", "4.8.0", "Let me read some Morse. I can hear it, and I can see it", "morse", name = "reading Morse"),
        FreshThing("morse-wrist", "4.8.0", "Tap a word in Morse on your watch and send it to your phones", "walkie", name = "Morse on the watch"),
        FreshThing("blades", "4.7.0", "Slice the beat with me! There's a song in it already", "blades", name = "Beat Blades"),
        FreshThing("blades-own", "4.7.0", "Put one of your own songs in Beat Blades. I'll find the beat", "blades", name = "your own song in Beat Blades"),
        FreshThing("blades-air", "4.7.0", "Lean the phone on something and slice with your bare hands", "blades", name = "Beat Blades with your hands"),
        FreshThing("blades-wrist", "4.7.0", "Open Blade on your watch and feel each cut", "blades", name = "Blade on the watch"),
        FreshThing("rain-now", "4.7.0", "If I ever get the rain wrong, tap the weather and tell me", "launcher", name = "putting the weather right"),
        FreshThing("alfie-draw", "4.7.0", "Draw something on me! It's in my dressing room", "orb", name = "drawing on him"),
        FreshThing("glass-grab", "4.7.0", "Take a photo off the screen with your fist, in One Glass", "glass", name = "grabbing a photo"),
        FreshThing("glass", "4.6.0", "Put two phones together and I can jump from one to the other!", "glass", name = "One Glass"),
        FreshThing("glass-two", "4.6.0", "Let a friend scan the code in One Glass. They don't need the app", "glass", name = "playing with a friend"),
        FreshThing("skate", "4.5.0", "Your phone is a skateboard now. Flick it and I do a kickflip!", "skate", name = "Skate"),
        FreshThing("skate-big", "4.5.0", "Put Skate on a computer or a TV, and steer me with your phone", "skate", name = "Skate on a big screen"),
        FreshThing("band", "4.4.0", "Draw a circle in the air. It's a drum now!", "air-strings", name = "Air Band"),
        FreshThing("loop", "4.4.0", "Play something in Air Band, close the loop, and play on top of yourself", "air-strings", name = "The loop"),
        FreshThing("strings", "4.3.0", "Pull a glowing string out of the air and flick it. It plays!", "air-strings", name = "Air Strings"),
        FreshThing("numbers", "4.2.0", "Ask me how long you slept last night. You get the exact number now.", "orb", name = "exact numbers about your days"),
        FreshThing("place", "4.2.0", "Pick the town for your weather. Tap the weather on home, then Change.", "launcher", uses = "launcher", name = "choosing the place for the weather"),
        FreshThing("say-space", "4.2.0", "Tell me: go to my work space. I change your home screen.", "launcher", after = "spaces", uses = "launcher", name = "changing home screens by saying it"),
        FreshThing("report", "4.1.0", "Say run a report. I test myself and you can send Claude what goes wrong.", "orb", name = "the report for Claude"),
        FreshThing("ear", "4.1.0", "Tap the ear on my card and I only listen when you tap me.", "orb", name = "the ear that turns listening off"),
        FreshThing("chain", "4.0.0", "Ask me for several things at once. Say: shrink my last video and send it to Discord.", "orb", name = "several things in one sentence"),
        FreshThing("wrist-made", "4.0.0", "Ask me on your watch to sum up your last recording. I tap your wrist when it's ready.", "watch", after = "brain", name = "asking for work from your watch"),
        FreshThing("cymatics", "4.0.0", "Hum a long note at Cymatics and watch the sand make a figure.", "cymatics", name = "Cymatics, sound as shapes"),
        FreshThing("dropterm", "3.99.0", "The terminal can drop down over any app. Give it one of your swipes in Edge gestures.", "terminal", uses = "terminal", name = "the drop-down terminal"),
        FreshThing("alfiepipe", "3.99.0", "I can read what a command says. In Terminal, type: storage, a bar, then alfie what takes the most.", "terminal", after = "brain", uses = "terminal", name = "piping a command to me"),
        FreshThing("wrist-commands", "3.99.0", "Your watch can run your own commands. Mark one in Terminal, then open Commands there.", "watch", uses = "terminal", name = "commands from your watch"),
        FreshThing("spaces", "3.98.0", "One home for work, one for the evening? Spread two fingers on home and make another.", "launcher", uses = "launcher", name = "Spaces"),
        FreshThing("wrist-spaces", "3.98.0", "Your watch can switch your phone's home screen. Open Spaces there.", "watch", uses = "watch", name = "Spaces from your watch"),
        FreshThing("past", "3.97.0", "Home not how you like it? I remember how it was. Hold an empty spot and go back.", "launcher", uses = "launcher", name = "How it was"),
        FreshThing("wrist-journal", "3.97.0", "Say something to your watch, and it's in your journal.", "journal", uses = "journal", name = "Journal on your watch"),
        FreshThing("models", "3.96.0", "Want to see how much space my brain takes? All the AI models are on one page now.", "models", uses = "models", name = "AI models"),
        FreshThing("wrist-code", "3.96.0", "Guests over? Your watch can hold the code for your Wi-Fi.", "qr", uses = "qr", name = "QR code on your watch"),
        FreshThing("voices", "3.95.0", "Recorded a talk? I can show you who said what.", "recorder", uses = "recorder", name = "Who said what"),
        FreshThing("leave", "3.95.0", "I can tap you when it's about time to go. Turn it on in Places.", "identities", uses = "identities", name = "Time to go"),
        FreshThing("cutout", "3.94.0", "Somebody walked through your photo? Touch them and I make them vanish.", "cutout", uses = "cutout", name = "Cut out and erase"),
        FreshThing("karaoke", "3.94.0", "Want to sing it yourself? I can take the voice out of a song.", "karaoke", uses = "karaoke", name = "Karaoke"),
        FreshThing("photofix", "3.94.0", "Got a small, blurry old picture? I can make it large and clear.", "photofix", uses = "photofix", name = "Old photo fixer"),
        FreshThing("gif", "3.94.0", "Two seconds of a video make a good GIF. Pick one.", "gif", uses = "gif", name = "GIFs and memes"),
        FreshThing("qr", "3.94.0", "Before you open a code, I can show you where it really goes.", "qr", uses = "qr", name = "QR codes"),
        FreshThing("tuner", "3.94.0", "Is your guitar still in tune? Play one string and I'll listen.", "tuner", uses = "tuner", name = "Tuner and metronome"),
        FreshThing("paper", "3.93.0", "Got a letter or a form? Hold me over it and I'll make a clean PDF.", "paper", uses = "paper", name = "Scan and PDF"),
        FreshThing("rewind", "3.93.0", "Something happened on your screen a moment ago? With Rewind on, I can still save it.", "capture", uses = "capture", name = "Rewind, the last 30 seconds of your screen"),
        FreshThing("quicktools", "3.92.0", "Swipe in from the right edge and hold. All your quick buttons come out by your thumb.", "launcher", uses = "launcher", name = "the quick tools by the thumb"),
        FreshThing("clean", "3.92.0", "I can take the wind and noise out of a recording now. Open one and look under Sound.", "recorder", uses = "recorder", name = "taking wind and noise out of recordings"),
        FreshThing("tape", "3.92.0", "Your watch can start a recording on your phone now, and mark the good bits.", "watch", uses = "watch", name = "recording from the watch"),
        FreshThing("hunch", "3.91.0", "I'm learning how your days usually go. If you forget an alarm you always set, I'll tell you.", "orb", name = "noticing when today is different"),
        FreshThing("often", "3.91.0", "Ask me the same thing a few evenings, and next time it's there to tap before you type it.", "orb", name = "the question you always ask"),
        FreshThing("awake", "3.90.0", "I can watch your eyes while you drive, and wake you if they fall shut. Try it while you're parked.", "drive", name = "watching that you stay awake"),
        FreshThing("frame", "3.89.0", "Got an old phone lying around? Put it on its charger and I'll make it a picture frame you can send photos to.", "frame", name = "the living picture frame"),
        FreshThing("learns", "3.88.0", "I can learn from our chats while you sleep. Open the gear in our chat and turn on Learn from our chats.", "orb", name = "learning from their chats overnight"),
        FreshThing("meaning", "3.87.0", "Your journal can find what you meant, not only the exact words. Tap Search in it and tell it what you're looking for.", "journal", name = "finding by meaning in the journal"),
        FreshThing("looks", "3.86.0", "Ask me if you need to leave early tomorrow. I check your calendar and the weather together.", "orb", name = "looking at the calendar and the weather together"),
        FreshThing("why", "3.85.0", "Ask me why you're tired. I look back through your days and tell you what probably led to it.", "orb", name = "finding out why, from their own days"),
        FreshThing("wrist", "3.84.0", "You can talk to me on your watch now. Open me there, hold me and ask.", "watch", uses = "watch", name = "talking with me on the watch"),
        FreshThing("selfnews", "3.84.0", "Ask me what you should try next. I keep track of what's new in me now.", "orb", after = "brain", name = "knowing what is new in myself"),
        FreshThing("weather", "3.83.0", "I can show the real weather on your home screen. Want it?", "launcher", name = "the real sky and weather on home"),
        FreshThing("episode", "3.83.0", "I made a film about your day. Want to watch it?", "episode", name = "Today's Episode, a film of their day"),
        FreshThing("stage", "3.82.0", "My dressing room is new. Want to push me through some outfits?", "orb", name = "my dressing room, with tricks and outfits"),
        FreshThing("inner", "3.80.0", "Want to breathe through your seven centers with me? It takes two minutes.", "journal", name = "breathing through seven centers of light"),
        FreshThing("journal", "3.79.0", "You have a journal now, and every day you write becomes a star. Want to light the first one?", "journal", name = "the journal, where every day is a star"),
        FreshThing("feel", "3.77.0", "I can learn what your work feels like and count your runs. Want to teach me?", "shift", name = "counting runs at work from the pocket"),
        FreshThing("whisper", "3.76.0", "Your phones can find each other by sound now, and each one has its own song. Want to hear them?", "whisper", name = "phones that find each other by sound"),
        FreshThing("roomeyes", "3.75.0", "Stand two phones in your room and I can see you in 3D. Then put a button in the air.", "roomeyes", name = "two phones that see you in 3D"),
        FreshThing("orbit", "3.74.0", "I moved into the middle of your watch, with everything circling me. Go spin it.", "watch", uses = "watch", name = "the globe of tools on the watch"),
        FreshThing("ghost", "3.73.0", "Want to race yourself? I'll stand your best set next to you and count for you both.", "health", uses = "health", name = "racing your own best set"),
        FreshThing("taps", "3.72.0", "Show me your fingers and your watch learns them. Then two taps on a table can change the song.", "watch", uses = "watch", name = "finger taps the watch understands"),
        FreshThing("stays", "3.71.0", "I can remember when you get places and when you leave. Open Places and say yes, then ask me anytime.", "identities"),
        FreshThing("smart", "3.70.0", "Squeeze can find the smallest size that still looks the same. Pick a video, then Smart.", "squeeze", name = "the smallest video size that looks the same"),
        FreshThing("week", "3.69.0", "Want the story of your last week? It's in my diary, behind the book in our chat.", "orb", after = "diary"),
        FreshThing("diary", "3.68.0", "Want me to think about your day at night? I'll keep a diary, and tell you if I notice something.", "orb", after = "brain"),
        FreshThing("talk", "3.67.0", "Ask me something, then just keep talking. You can cut me off, too.", "orb", name = "talking on without tapping, and cutting me off"),
        FreshThing("sight", "3.67.0", "Tap the eye on my card and I'll look at things with you while we talk.", "orb", after = "brain", name = "looking at things with me through the camera"),
        FreshThing("sixth", "3.66.0", "Lost something? If it was in a room you scanned, I'll walk you to it.", "roomscan", after = "whereis"),
        FreshThing("pin", "3.66.0", "Show me where your keys live. Scan the room, put the dot on them and tap the pin.", "roomscan", uses = "roomscan"),
        FreshThing("two", "3.65.0", "Ask me if you sleep better on days you walk more. I can compare any two things.", "orb", after = "brain"),
        FreshThing("cursor", "3.65.0", "Open the trackpad on your watch. You'll be driving me around.", "watch", uses = "watch"),
        FreshThing("chats", "3.65.0", "I keep our chats now, just on this phone. Tap the clock in our chat to look back.", "orb", after = "brain"),
        FreshThing("goal", "3.65.0", "Want a goal for today? Push-ups count too. I'll cheer when you get there.", "health", uses = "health"),
        FreshThing("aboutme", "3.64.0", "Ask me what I know about you. I might surprise you.", "orb", after = "brain"),
        FreshThing("lab", "3.64.0", "There's a Lab in our chat. You can line up your own routine in there.", "orb", after = "brain"),
        FreshThing("screens", "3.63.0", "I can come to your computer too. Get the link on my page and open it there.", "orb"),
        FreshThing("world", "3.63.0", "I drew a map of all your places. Open Places and tap See it all on a map.", "identities"),
        FreshThing("lens", "3.62.0", "Put something away? Show me where with my camera, and I'll find it for you later.", "orb"),
        FreshThing("park", "3.55.0", "Start the dash cam on your next drive. When you've parked, just take me out of the holder and I'll finish up.", "drive", uses = "drive"),
        FreshThing("airdial", "3.59.0", "Open Echo and pick Volume. You can turn me up with your hand in the air, without touching the phone.", "echo"),
        FreshThing("whereis", "3.59.0", "Scan a room once, then ask me where your backpack is. I'll show you.", "roomscan"),
        FreshThing("that", "3.58.0", "Take a photo, then tell me \u201csend that\u201d. I know which one you mean.", "orb"),
        FreshThing("glance", "3.58.0", "Open Who needs me on your watch. You feel how many matter, without looking.", "watch", uses = "watch"),
        FreshThing("notnow", "3.58.0", "Hold a suggestion above your favourites and say not now. I won't offer it at that time for two weeks.", "launcher"),
        FreshThing("brain", "3.61.0", "I could be a lot smarter. Give me a brain and we can talk about anything, even with no internet.", "orb"),
        FreshThing("dark", "3.60.0", "I can hear your walls. Open Echo, pick See in the dark, and turn once around with me.", "echo"),
        FreshThing("wardrobe", "3.60.0", "I have a wardrobe now. Want to dress me up?", "orb"),
        FreshThing("wand", "3.60.0", "Your watch can be a magic wand. Turn it on in Ultimate+ on your watch, then cast something at me.", "watch", uses = "watch"),
        FreshThing("start", "3.57.0", "Tap the round button in the bottom left of home. There's a whole Start menu in there now.", "launcher"),
        FreshThing("dig", "3.53.0", "Slide the clock on home, then pull down. You can go back through your last four weeks.", "launcher"),
        FreshThing("peek", "3.53.0", "Cover the top of your phone for a second, then take your hand away.", "orb"),
        FreshThing("five", "3.53.0", "Tap your two phones together, gently. High five!", "orb"),
        FreshThing("night", "3.52.0", "Tell me goodnight later. I'll get your alarm and tomorrow sorted, then fall asleep on your screen.", "orb"),
        FreshThing("details", "3.51.0", "Open one of your places. I can show you every network I heard there, and where it is.", "identities"),
        FreshThing("backup", "3.49.0", "Lock everything you'd miss into one file, so a new phone starts where this one was.", "backup"),
        FreshThing("make", "3.48.0", "Ask me to \u201cmake my last video fit Discord\u201d. I do it while you do something else.", "squeeze"),
        FreshThing("keep", "3.47.0", "Say \u201csave this moment\u201d and I keep the time, the place, the song and your heartbeat.", "keeps"),
        FreshThing("wave", "3.45.0", "Wave at me with your watch hand and I wave back. You turn it on in Ultimate+ on your watch.", "watch", uses = "watch"),
        FreshThing("scan", "3.44.0", "I can show you every Wi-Fi network, cell tower and Bluetooth thing around you. Want to look?", "identities"),
        FreshThing("blueprint", "3.44.0", "Save a scan as a place's blueprint, and next time I can say what's new there.", "identities", after = "scan"),
        FreshThing("film", "3.44.0", "Pick a few videos and photos and make a film out of them.", "studio"),
        FreshThing("transition", "3.44.0", "In a film, tap the little square between two clips. That's where the transitions are.", "studio", after = "film"),
        FreshThing("voice", "3.42.0", "I have five voices. Want to pick the one that's me?", "orb"),
        FreshThing("capture", "3.41.0", "I can record your screen with your voice and the phone's sound together.", "capture"),
    )

    const val REST = 3 * 86_400_000L

    /** The next one to bring up: not done, not in the last three days, the one you heard about longest ago first, then the newest. */
    fun next(now: Long, current: String, tools: Set<String>, opened: Set<String>, m: FreshMemory, things: List<FreshThing> = all): FreshThing? = things
        .filter { it.id !in m.done && it.tool in tools && KnownFixes.compare(it.version, current) <= 0 && (it.after == null || it.after in m.done) && (it.uses == null || it.uses in opened) && now - (m.told[it.id] ?: 0L) >= REST }
        .minByOrNull { m.told[it.id] ?: 0L }

    fun line(t: FreshThing, current: String) = (if (t.version == current) "From the newest update: " else "New since ${t.version}: ") + t.say

    private fun prefs(c: Context) = c.getSharedPreferences("fresh", Context.MODE_PRIVATE)
    fun memory(c: Context) = prefs(c).let { p -> FreshMemory(p.getStringSet("done", emptySet()).orEmpty().toSet(), p.all.mapNotNull { (k, v) -> if (k.startsWith("told.") && v is Long) k.removePrefix("told.") to v else null }.toMap()) }
    @Synchronized fun did(c: Context, id: String) { val d = memory(c).done; if (id !in d) prefs(c).edit().putStringSet("done", d + id).apply(); Tries.happened(c, id) }
    fun told(c: Context, id: String, now: Long) = prefs(c).edit().putLong("told.$id", now).apply()
    fun next(c: Context, now: Long): FreshThing? {
        val app = c.applicationContext as? UltimateApp ?: return null; val ids = app.tools.mapTo(HashSet()) { it.id }
        return next(now, BuildConfig.VERSION_NAME, ids, ids.filterTo(HashSet()) { app.insights.opens(it) > 0 }, memory(c))
    }
}

/** What he says about new versions. Pure, so it is tested. */
object UpdateTalk {
    private val hey = listOf("Hey, there's a new me! %s is ready. Want it?", "Ooh, a new version: %s. Shall we?", "I've got an upgrade waiting: %s. Ready when you are.")
    private val thanks = listOf("Whoa, thanks! I'm on %s now.", "Ooh, new me! This is %s.", "That feels good. %s, all yours.")
    fun ready(version: String) = hey[pick(version, hey.size)].format(version)
    /** The first note of this version, up to its first full stop, so it fits his bubble. */
    fun thanks(version: String, notes: List<String>): String = thanks[pick(version, thanks.size)].format(version) + (notes.firstOrNull()?.substringBefore(". ")?.trimEnd('.')?.takeIf { it.length <= 150 }?.let { " $it." } ?: "")
    const val ASK = "Want me to look for new versions myself? I'd check GitHub over Wi-Fi and download them. Nothing installs until you say yes."
    private fun pick(s: String, n: Int) = Math.floorMod(s.hashCode(), n)

    fun found(version: String, date: String) = Thought(ThoughtKind.Update, "update:$version:$date", ready(version), listOf(Choice("Update", ThoughtDo.Update), Choice("Later", ThoughtDo.Close)), Mood.Happy)
    fun installed(version: String, notes: List<String>) = Thought(ThoughtKind.Update, "updated:$version", thanks(version, notes), listOf(Choice("What's new", ThoughtDo.WhatsNew), Choice("Nice!", ThoughtDo.Close)), Mood.Happy)
    fun ask() = Thought(ThoughtKind.Update, "update:ask", ASK, listOf(Choice("Yes please", ThoughtDo.Watch, "yes"), Choice("No thanks", ThoughtDo.Watch, "no")))
    fun fresh(t: FreshThing, current: String, date: String) = Thought(ThoughtKind.Fresh, "fresh:$date", Fresh.line(t, current), listOf(Choice("Show me", ThoughtDo.Try, t.tool), Choice("Did it", ThoughtDo.Tried, t.id)), Mood.Curious)
}

/** Remembers the last version he ran as, so the first look after an update can say so once. */
object VersionSeen {
    private fun prefs(c: Context) = c.getSharedPreferences("fresh", Context.MODE_PRIVATE)
    /** The version he woke up on after an update, once. Null on a first install. */
    fun arrived(c: Context): String? {
        val now = BuildConfig.VERSION_NAME; val was = prefs(c).getString("version", null)
        if (was == now) return null
        val upgraded = was != null || runCatching { c.packageManager.getPackageInfo(c.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } }.getOrDefault(false)
        if (!upgraded) seen(c)
        return now.takeIf { upgraded }
    }
    fun seen(c: Context) = prefs(c).edit().putString("version", BuildConfig.VERSION_NAME).apply()
    fun notes() = Changelog.entries.firstOrNull { it.version == BuildConfig.VERSION_NAME }?.notes.orEmpty()
}
