package app.ultimate.home

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.ultimate.lens.Lens
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.core.orSay
import app.ultimate.launcher.HomeActivity
import app.ultimate.launcher.SettingsPage
import app.ultimate.orb.NightActivity
import app.ultimate.orb.OrbService

/** One tap from reading about a new thing to doing it. */
object TryIt {
    /** [to]: a tool's id, `home`, `alfie` (home while he is out, his settings while he isn't), `night`, or `set:` and a settings page. [hint] says what to do there. [fresh]: known to be done, see [app.ultimate.orb.Fresh]. */
    data class Go(val to: String, val hint: String? = null, val fresh: String? = null)

    /** For each version, one for each of its notes in the same order, as `to#fresh|hint`. Empty when there is nothing to try. New versions must be here; a test checks. */
    val links: Map<String, List<String>> = mapOf(
        "4.15.0" to listOf("retouch#retouch|Open Photo editor, choose a photo and tap Enhance", "retouch#walkin|Tap Walk into a photo, pick one, then tilt the phone", "watch|Update the watch app, open a photo that way, then Look around on the watch", "", ""),
        "4.14.0" to listOf("lanefall#lanefall|Open Lanefall, press Play and build a wall", "lanefall#lanefall|Tap Invite friends and scan it with another phone", "lanefall#lanefall|Fill the meteor ring, tap it, then tap a crowd", "watch|Start a game, then open Lanefall on the watch"),
        "4.13.0" to listOf("board#board|Open Board, draw a rough box, then try Tidy up on it", "board#board|Tap Computer at the bottom", "", "watch|Start Present on the board, then open Board on the watch"),
        "4.12.0" to listOf("hid#touchbar|Connect your computer, then tap Touch Bar", "", "watch|Update the watch app, open Trackpad and tap with two fingers"),
        "4.11.0" to listOf("models#ears|Find my ears in the list and get them over Wi-Fi", "", "watch|Update the watch app, open Breathe and start"),
        "4.10.0" to listOf("inner-light|Pick one and press Start", "", "", "inner-light|Try Temple with headphones", "inner-light|Choose Music and low tone", "inner-light#inner-light-tell|After a session, tap anywhere and talk", "", "watch|Update the watch app, open Breathe and turn the crown"),
        "4.9.0" to listOf("inner-light#inner-light|Sit or lie down, answer the questions, then hold the phone near your closed eyes", "", "inner-light#inner-light-draw|After a session, draw what you saw", "health#food|Scroll to Food and water, tap Add, and say what you had", "health|Open one thing on the plate and slide it", "glow#zap|Plug in, then throw Alfie at a side while the lightning is up", "glow#zap-touch|Plug in, then hold both sides of the screen", "sound-session#sessions|Put stereo headphones on, turn it down low, and tap Start", "watch|Update the watch app, open Breathe and tap"),
        "4.8.0" to listOf("roomscan#room-colour|Scan a room slowly, walls first, and watch the gray fill in", "roomscan#room-inside|Open a scanned room and tap Step inside", "", "walkie#walkie|Connect another phone, then hold Alfie and talk", "", "morse#morse|Type a word, choose Flashlight and tap Send", "stir#stir|Lay two connected phones a few steps apart, tap Start, wait, then walk between them", "watch#walkie-wrist|Update the watch app, open Talk, and hold it"),
        "4.7.0" to listOf("blades#blades-own|Tap Add your own song, pick one, then Play", "blades#blades-air|Choose Hands in the air, step back and hold both hands up", "watch#blades-wrist|Update the watch app, open Blade, and play Beat Blades on the phone", "glass|Tap the star and choose Relay, X-ray or Portal", "glass#glass-grab|Tap the star, choose Grab, pick a photo and tap Use my hand", "orb#alfie-draw|Tap Body and pick one, then tap Draw on him", "", ""),
        "4.6.0" to listOf("glass#glass-two|Scan the code with the other phone, then tap Join there", "glass|Start on one phone and draw right over onto the other", "glass|Tap the star, choose Hockey, and put a finger down", "glass|Tap the star, choose Shockwave, lay the phone down and thump the table", "watch|Update the watch app and open Heartbeat, then choose Heartbeat in One Glass"),
        "4.5.0" to listOf("skate#skate|Tap Start, then turn the phone over a little, quickly, like a page", "skate#skate-big|Tap Big screen, open the address there, then tap Start on the phone", "skate|Roll up the pink ramp, or jump and come down on a rail", "skate|Tap Start and swipe sideways across the screen", "watch|Update the watch app, open Skate there and tap to start"),
        "4.4.0" to listOf("air-strings#band|Pinch thumb and finger, draw a circle, let go. Then hit it", "air-strings|Draw a wavy line and trace it slowly with one finger", "air-strings#loop|Tap Band. Hold a finger in the ring at the top left, play four beats, hold it there again", "air-strings|Pull one string, then another right below it", "air-strings|Pinch a drum and move it, then pinch it with both hands and pull", "watch|Update the watch app, open Drums there and swing your wrist down"),
        "4.3.0" to listOf("air-strings#strings|Pinch with both hands close together, pull apart, let go. Then flick it", "air-strings|Hold one end with two fingers, move it, and flick with the other hand", "air-strings|Tap Glass, then Five strings", "air-strings|Tap Five strings and stroke across them with a finger", "watch|Update the watch app, open Strings there and stroke up"),
        "4.2.0" to listOf("", "alfie#numbers|Ask him: how long did I sleep last night?", "alfie|Ask him: what did I do yesterday?", "launcher#place|On home, tap the weather under the clock, then Change", "alfie|Ask him: what's the weather in Paris?", "launcher#say-space|Make a second home first: spread two fingers on home. Then tell him: next space", "watch|Update the watch app. On the watch open More, then Battery, and look again tomorrow", "alfie|Say: run a report"),
        "4.1.0" to listOf("", "alfie|Ask him: what did I do yesterday?", "alfie|Say: I have an easy way to do that. Nothing should open", "alfie#ear|Tap the ear beside the eye, then ask him something", "alfie#report|Say: run a report. Tap Test, then Copy", "", "watch|Update the watch app. On the watch open More, then Battery"),
        "4.0.0" to listOf("", "alfie#chain|Record a few words first. Then say: clean up my last recording and write it down", "alfie|Copy a long text, then say: sum that up and save it as a note", "watch|Update the watch app, open Watch face on it and tap Update it. Then pick your corners again", "watch#wrist-made|On your watch, ask Alfie to sum up your last recording, then lower your arm", "cymatics#cymatics|Tap Start listening and hum one long note, then slide it higher", "cymatics|Pick Play a tone here and step through the figures. Open Listen on another phone beside it", "alfie|Throw him hard at a wall so he sticks, then pull him off slowly", ""),
        "3.99.0" to listOf("", "set:EdgeGestures#dropterm|Pick Drop-down terminal for a swipe, then try it over any app", "terminal|Tap the plus above the keys and keep a command", "terminal#alfiepipe|Type: battery | alfie should I charge", "watch#wrist-commands|Update your watch, then open Commands there"),
        "3.98.0" to listOf("", "launcher#spaces|Go home, spread two fingers and turn to the plus", "launcher|Spread two fingers on home, tap Change under a space and pick when it comes", "watch#wrist-spaces|Update your watch, then open Spaces there"),
        "3.97.0" to listOf("", "set:Past#past|Change something on home, come back here after ten minutes and tap Go back to this", "", "journal#wrist-journal|Update your watch, open Journal there and say something, then look here"),
        "3.96.0" to listOf("", "models#models|See what takes the most space, and tap a model for who made it", "", "models|Scroll down and tap Inside the app", "qr#wrist-code|Update your watch, make a code for your guest Wi-Fi, then tap Show on my watch"),
        "3.95.0" to listOf("", "recorder#voices|Open a recording with two people, transcribe it, then tap Find who said what", "", "identities#leave|Under where you are, turn on Tell me when it's about time to go", ""),
        "3.94.0" to listOf("", "cutout#cutout|Pick a photo with somebody in it, touch them, and tap Cut out", "karaoke#karaoke|Get the download, pick a song from your phone, press play and move the slider", "photofix#photofix|Pick a small or old picture, tap Fix it, then drag across to compare", "gif#gif|Pick a video, choose two seconds, turn on There and back and make the GIF", "qr#qr|Tap Scan a code and hold your phone over any code, or make one for your Wi-Fi", "tuner#tuner|Tap Start listening and play one string", "watch|Update your watch, then open Metronome on the globe and tap it"),
        "3.93.0" to listOf("paper#paper|Tap Scan a page and hold your phone over a sheet of paper", "paper|Open a scan and tap Share or save to pick its size or a password", "paper|Open a page of a letter and tap Ask Alfie about it", "capture#rewind|Turn on Rewind, do something on your phone, then pull down and tap Save the last 30 seconds", "", "", "watch|Turn on Rewind on your phone, then open Recorder on your watch and tap the round arrow"),
        "3.92.0" to listOf("set:EdgeGestures#quicktools|Turn on Edge gestures, then swipe in from the middle of the right edge and keep holding", "", "recorder#clean|Open a recording made outside, scroll to Sound, tap Take out wind and noise", "", "studio#clean|Tap a clip with talking in it, tap Volume, turn on Take out wind and noise and press play", "audio|Pick a video with talking, turn on Take out wind and noise, and listen to the preview", "watch#tape|Update your watch, then open Recorder on the globe and tap the red button", "alfie|Rub Alfie back and forth with your finger, then let go"),
        "3.91.0" to listOf("orb#hunch|See Notice when today is different, under Check in on me", "", "", "orb#often|Ask him the same question on three evenings, then open his chat", "watch|Update your watch, then open him there"),
        "3.90.0" to listOf("drive#awake|Parked: turn on Watch that I stay awake in Drive's settings, start the dash cam, tap Try it, parked, and shut your eyes", "", "watch|Update your watch, then try it again, parked, with the watch on", "", ""),
        "3.89.0" to listOf("frame#frame|Add a few pictures, then tap Start", "frame|Pick your other phone under Send to another phone's frame, and choose a photo", "frame|Tap Start, and swipe until the sky comes", "frame|Tap Choose it as screen saver, pick Living Frame, and put the phone on its charger", "frame|Turn on Your month in stars", "watch|Update your watch, open Pictures on the globe and turn the crown"),
        "3.88.0" to listOf("alfie|Tap him, ask something, then ask another thing right after", "alfie#learns|Open the gear in his chat, turn on Learn from our chats, then Go over them now", "alfie|Open the gear in his chat and look at what he picked up", "alfie|Ask him: what did you learn about me?", "alfie|Tell him: my feet hurt", "watch|Update your watch, open him there, hold him and ask something"),
        "3.87.0" to listOf("journal#meaning|Tap Search and describe a day in other words than you wrote it", "alfie|Open your chats and search for something you talked about", "alfie|Ask him: when did I write about that?", "journal|Tap Search, type something, then Get it on Wi-Fi", "watch|Update your watch, ask him about your week and turn the crown"),
        "3.86.0" to listOf("alfie#looks|Ask him: do I need to leave early tomorrow?", "alfie#looks|Ask him: did I walk more yesterday than Friday?", "alfie|Ask him: is Friday a good day to go out?", "alfie|Ask him: how did I sleep last night?", "alfie|Open the gear in his chat and find Weather", "watch|Update your watch, open him there, hold him and ask: am I free tomorrow?"),
        "3.85.0" to listOf("alfie#why|Tap your helper and say: why am I so tired?", "", "alfie|Ask him why, then say: no, that's wrong", "alfie|Ask him why, then tap See what goes with what", "alfie|Ask him why, tap See what goes with what, then Remember my days for a year", "", "watch|Update your watch, open him there, hold him and ask why"),
        "3.84.0" to listOf("alfie#selfnews|Tap your helper and say: I'm testing new features", "alfie|Tap your helper and ask him anything", "alfie|Tap your helper and say: I'm eating pizza", "", "watch#wrist|Update your watch, open him there and hold him"),
        "3.83.0" to listOf("launcher#weather|Go home and look at the sky", "launcher|Go home and tap Weather here", "launcher|Go home and slide the clock sideways", "alfie|Tap your helper and say: do I need a jacket?", "", "watch|Update your watch, then open Ultimate+ on it", "episode#episode|Tap the big play button", "episode|Tap the big play button", "", "episode|Tap a scene, then tap it again", "episode|Tap Edit first"),
        "3.82.0" to listOf("orb#stage|Tap his head, then push him to the side", "orb|Tap his side, then Sun & moon", "orb|Pick Hero, then throw him", "orb|Tap the spark at the top", "orb|Change two things, then Outfits, Keep this", "watch|Update your watch, open him there and tap him"),
        "3.81.0" to listOf("journal|Press and hold any button", "alfie|Late at night, or after hours away, throw him while he sleeps", "launcher|Tonight, push the Winding down card to the side", "alfie|Turn a switch on and off", "journal|Tap the dots at the top", "", "watch|Update your watch, then open Ultimate+ on it and push the globe"),
        "3.80.0" to listOf("journal#inner|Tap how today was, then Breathe", "journal|Tap one of your seven centers", "journal|Tap how today was, then Breathe. The sound is top right", "journal|Tap a star", "", "journal|Tap the dots at the top, then Share this sky"),
        "3.79.0" to listOf("journal#journal|Tap Write, or say how today was", "journal|Tap how today was", "journal|Tap Write, then Talk or My day", "journal|Tap Write and put a #tag in it", "journal|Tap the dots at the top, then Export or bring in", "alfie|Tap your helper and say: dear diary, today was good"),
        "3.78.0" to listOf("", "", "", "alfie|Tap your helper and say: what should I try?"),
        "3.77.0" to listOf("shift#feel|Scroll to Count my runs", "shift|Pick Walking first, then Pushing carts", "shift|After a shift, tap it in Your shifts, then Play it back", "", ""),
        "3.76.0" to listOf("whisper#whisper|Open Whisper on another device too, turn both volumes up, then tap Call out", "whisper|Tap a device, or the dot in the middle", "whisper|Write something under Ghost messages and send it", "whisper|Put on headphones and tap Hear the invisible", "whisper|Hold the phone near a charger and wait a few seconds", "whisper|Scroll down to Can this phone do it?", ""),
        "3.75.0" to listOf("roomeyes#roomeyes|Open Room tracking on both phones. Pick main on one and helper on the other", "roomeyes|After the walk, tap Put a button in the air", "roomeyes|Stretch your arm out at one of the phones for a second", "", "", "", "orb#wardrobe|Pick an outfit, then try Color and Hat"),
        "3.74.0" to listOf("watch#orbit|Update the watch app at the top, then open Ultimate+ on your watch", "", "watch|Play something, then open Ultimate+ on your watch", "watch|On your watch, tap Magic and turn the edge", "watch|On your watch, open My devices and ring your phone", "watch|On your watch, open Cameras, then See through my phone", "watch|On your watch, open Magic, then Magic wand", ""),
        "3.73.0" to listOf("health#ghost|Workouts, Count a set with the camera, then Race my best", "", "health|Workouts, Count a set with the camera, then Count on my watch", "", ""),
        "3.72.0" to listOf("watch#taps|Scroll to Finger taps, then Teach my watch", "", "", "watch|Update the watch first, at the top"),
        "3.71.0" to listOf("identities#stays|Tap Yes, remember", "", "alfie|Ask: What did I do yesterday?", ""),
        "3.70.0" to listOf("squeeze#smart|Pick a video, then Smart", "", ""),
        "3.69.0" to listOf("alfie#week|Open the chat, tap the book, write yesterday, then Tell me about last week", "", "", ""),
        "3.68.0" to listOf("alfie#diary|Open the chat, tap the book, then turn it on", "", "alfie|Open the chat, tap the book, then tap a page", "", "alfie|Open the chat, tap the book, then Write yesterday now"),
        "3.67.0" to listOf("alfie#talk|Tap your helper and ask something, then just keep talking", "alfie|Ask for a story, then talk over it", "alfie#sight|Tap your helper, then the eye beside Message", "", "", "home|Open search and look around. It gets quicker after a night on the charger"),
        "3.66.0" to listOf("roomscan#sixth|Open a room, tap a thing in it, then Take me to it", "roomscan|Put earbuds in first, then Take me to it", "roomscan#pin|While scanning, put the dot on your keys and tap the pin", "", "watch|Update the watch app, then let him lead you to something", "", "alfie|Tap him, say something, then tap Message", "alfie|Throw him softly, then as hard as you can"),
        "3.65.0" to listOf("alfie#two|Tap your helper and say: do I sleep better on days I walk more?", "", "alfie#chats|Open the chat, then tap the clock at the top", "watch#cursor|On your watch, open the trackpad and move your finger", "health#goal|Open Workouts and set a goal", "", "identities|Under Where are you, tap Use my location too", "", "movement|Tap Start recording and take a short walk"),
        "3.64.0" to listOf("alfie#aboutme|Tap your helper and say: what do you know about me?", "", "alfie|Open the chat, then the settings button at the top right", "alfie#lab|Open the chat, then tap the flask", "alfie|Open the chat, tap the flask, then PC. It shows what your computer needs", "camera|Tap his face, then What is this?"),
        "3.63.0" to listOf("watch|Update the watch app first, then open Alfie on your watch", "watch|On your watch, throw him hard at the edge", "orb#screens|Find Visits my other screens, then Get the link", "identities#world|Tap See it all on a map", "identities|Open the map, then Map this place", "identities|Open the map, then Give it to an AI"),
        "3.62.0" to listOf("camera|Point it at a Wi-Fi code or any QR code", "camera#lens|Tap his face at the bottom right", "camera|Tap his face, then Remember where this is", "home|Tilt your phone and watch the edge of the dock", "home|Wait for the minute to turn", "watch|Turn on Magic wand, go home, wake the wand and draw a circle"),
        "3.61.0" to listOf("orb#brain|Tap Give him a brain. It needs Wi-Fi and 3 GB of free space", "alfie|Tap your helper and say: it's way too loud in here", "alfie|Tap your helper and say: remember that my favorite color is green", "home|Just watch it for a moment", "set:Effects|Find Drifting galaxy"),
        "3.60.0" to listOf("watch#wand|Update the watch app from here, turn on Magic wand on your watch, then twist your wrist three times and cast", "watch|Open Your spells under Magic wand and pick what each one does",
            "watch|Open Your spells and turn on Cast at the phone I'm nearest", "echo#dark|Open See in the dark, hold the phone out in front of you and turn once around. Clear the floor first", "echo", "orb#wardrobe|Pick an outfit, or tap the arrows for a surprise", "orb|Type a new name, then look under Personality", "home|Turn the dial beside your favourites slowly, up and down"),
        "3.59.0" to listOf("echo#airdial|Pick Volume, press Start, then hold your hand still about 20 cm over the bottom of the phone", "echo|Pick Play the air, press Start, then move your hand up and down", "echo",
            "roomscan#whereis|Scan a room, then ask home where one of the things in it is", "roomscan|Tap one of the things your rooms remember", "home", "", "home"),
        "3.58.0" to listOf("alfie|Leave your phone for 20 minutes, then unlock it", "watch#glance|Update the watch app from here, then open Who needs me on your watch", "alfie#that|Take a photo, then tell your helper \u201csend that\u201d",
            "home#notnow|Hold one of the suggestions above your favourites", "identities", "set:Home|Find Suggestions. The score is under it", ""),
        "3.57.0" to listOf("home|Tilt your phone, then touch an empty spot", "", "watch|Update the watch app from here, then open it on your watch", "watch|Get the watch face again from the watch app, then hold it and pick Galaxy", "home#start|Tap the round button in the bottom left",
            "set:Home|Turn on Taskbar", "set:Home|Find People, then add someone", "set:Home|Find People, then pick what a guest may open", "", ""),
        "3.56.0" to listOf("capture|Record a minute of your screen. The size is in the notification when it's done", "capture|Start a screen recording and tap around", "capture|Start a screen recording, then tap the pen at the edge", "watch|Update the watch, then open Alfie watch face on it and get the new one", "", "capture", "home|Play a video, go home, then tap its card", "set:EdgeGestures|The switch is at the top", "", ""),
        "3.55.0" to listOf("drive#park|Start the dash cam for your next drive. When you've parked, just take the phone out", "", "drive|The limit shows next to your speed on your next drive", "", "drive", "", "", ""),
        "3.54.0" to listOf("alfie|Swing your helper until he is wound up, then throw him at the side of the screen", "alfie|Swing your helper until he is wound up, then throw him at the side of the screen", "echo-teach|Pick a gesture, then tap Start teaching", "echo-teach|Pick a gesture, then tap Start teaching",
            "set:Gestures|Turn on Ultimate's shade, then swipe down on home", "set:EdgeGestures|Find Pull down from the top and pick Left half", "set:Gestures|Turn on Ultimate's shade, then tap the dots on a notification", "alfie|Tap your helper, then Record", "capture|Tap Video, then the big button", "home|Slide to the globe and tap his face", "", "", ""),
        "3.53.0" to listOf("home#dig|Slide the clock sideways, then pull down", "home|Slide the clock, then pull one of the lines sideways", "home|Slide the clock to the right to look ahead", "home|Hold any app",
            "alfie#peek|Cover the top of the phone for a second, then take your hand away", "alfie|Rub your helper back and forth", "alfie#five|Tap two of your phones together, gently", "home|Turn the lights off, then touch the screen",
            "home|Open an app, then go home", "identities"),
        "3.52.0" to listOf("night", "night", ""),
        "3.51.0" to listOf("identities#details", "identities", "movement", ""),
        "3.50.0" to listOf("", ""),
        "3.49.0" to listOf("backup#backup", "backup", ""),
        "3.48.0" to listOf("alfie#make|Tap your helper and say: make my last video fit Discord", "alfie|Tap your helper and say: shrink my last screen recording", "", ""),
        "3.47.0" to listOf("keeps#keep", "keeps", "", "keeps", "", ""),
        "3.46.0" to listOf("set:Updates", "", "", "", "", "orb"),
        "3.45.0" to listOf("watch#wave", "watch"),
        "3.44.0" to listOf("studio#film", "studio", "studio#transition", "studio", "studio", "studio", "", "identities#scan", "", "squeeze"),
        "3.43.0" to listOf("mesh", "alfie|Swing your helper round until it clicks, then throw him"),
        "3.42.0" to listOf("orb#voice", "orb", "inbox", "alfie|Tap your helper and ask: how many likes did I get today?", "inbox"),
        "3.41.0" to listOf("capture#capture", "capture", "capture", "", "identities", "set:EdgeGestures", "capture", "watch", "watch"),
        "3.40.0" to listOf("alfie|Swing your helper until he is wound up, then throw him through the edge", "", "mesh", "alfie|Flick your helper gently, then throw him hard", "alfie|Swing your helper round and round", "alfie|Tilt the phone and watch his eyes", "set:Effects"),
    )

    fun parse(s: String): Go? { if (s.isEmpty()) return null; val head = s.substringBefore('|'); return Go(head.substringBefore('#'), s.substringAfter('|', "").ifEmpty { null }, head.substringAfter('#', "").ifEmpty { null }) }
    fun of(e: Changelog.Entry): List<Go?> = links[e.version].orEmpty().map(::parse)

    /** Whether this edition has it: a button that goes nowhere is never shown. */
    fun can(g: Go, tools: Set<String>, pages: List<SettingsPage>, home: Boolean): Boolean = when {
        g.to == "home" -> home
        g.to == "alfie" || g.to == "night" || g.to == "camera" -> "orb" in tools
        g.to.startsWith("set:") -> pages.any { it.name == g.to.removePrefix("set:") }
        else -> g.to in tools
    }

    fun open(c: Context, app: UltimateApp, g: Go, onPage: (SettingsPage) -> Unit) {
        if (g.to.startsWith("set:")) { SettingsPage.entries.firstOrNull { it.name == g.to.removePrefix("set:") }?.let(onPage); return }
        val out = g.to == "alfie" && OrbService.running
        val i = when {
            g.to == "camera" -> Lens.page(c)
            g.to == "night" -> { runCatching { NightActivity.open(c) }.orSay(c); return }
            g.to == "home" || (out && HomeActivity.inThisEdition(c)) -> Intent(c, HomeActivity::class.java)
            else -> Intent(c, MainActivity::class.java).putExtra(MainActivity.EXTRA_TOOL, if (g.to == "alfie") "orb" else g.to)
        }
        app.shell.hideAbout()
        // What to do there, said on the way. Without him on the screen, his settings come first.
        val hint = if (g.to == "alfie" && !out) "Switch your helper on first" else g.hint
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)); hint?.let { Toast.makeText(c.applicationContext, it, Toast.LENGTH_LONG).show() } }.orSay(c)
    }
}

/** The last version whose news you looked at. */
object NewsSeen {
    private fun prefs(c: Context) = c.getSharedPreferences("whats_new", Context.MODE_PRIVATE)
    fun last(c: Context): String? = prefs(c).getString("seen", null)
    /** True after an update, until the news were opened. */
    fun waiting(c: Context) = last(c).let { it != null && it != BuildConfig.VERSION_NAME }
    fun saw(c: Context) = prefs(c).edit().putString("seen", BuildConfig.VERSION_NAME).apply()
}

/** What is open on the version page: the news since you last looked, and the history below it. */
class NewsState(last: String?, private val entries: List<Changelog.Entry> = Changelog.entries, current: String = BuildConfig.VERSION_NAME) {
    val news: List<Changelog.Entry> = WhatsNew.since(last, current, entries) ?: Changelog.recent(current, 1)
    val older: List<Changelog.Entry> = entries.drop(entries.indexOf(news.last()) + 1)
    var all by mutableStateOf(false)
    var words by mutableStateOf("")
    var open by mutableStateOf(emptySet<String>())
    fun toggle(v: String) { open = if (v in open) open - v else open + v }
    /** The versions to list: a few until you ask for all, or those with every word you typed. */
    fun shown(): List<Changelog.Entry> { val w = words.trim().split(' ').filter { it.isNotEmpty() }
        return if (!all) older.take(FEW) else if (w.isEmpty()) older else older.filter { e -> w.all { x -> e.version.startsWith(x) || e.notes.any { it.contains(x, ignoreCase = true) } } } }
    companion object { const val FEW = 6 }
}
