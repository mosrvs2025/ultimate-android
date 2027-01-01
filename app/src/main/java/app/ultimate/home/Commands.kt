package app.ultimate.home

/** Something the app can do, offered for a file handed to it or for words typed into Home's bar. */
data class Action(val id: String, val label: String, val detail: String, val toolId: String? = null, val shareClean: Boolean = false, val target: YouTarget? = null)

/**
 * Turns "what is this" and "what do you want" into ranked actions. Pure, so the matching is tested and works offline;
 * actions for tools this edition lacks are dropped by [available].
 */
object Commands {
    private val video = listOf(
        Action("squeeze", "Make it smaller", "Squeeze · keeps it sharp", "squeeze"),
        Action("studio", "Edit it", "Studio · trim, captions, music", "studio"),
        Action("audio", "Pull the sound out", "Video to audio · MP3, M4A or WAV", "audio"),
        Action("clean", "Send without location", "Share clean · nothing re-encoded", shareClean = true),
        Action("send", "Send to my computer", "Over your Wi-Fi, no cloud", "send"),
    )
    private val image = listOf(
        Action("photos", "Resize or crop", "Photos · smaller files, no location", "photos"),
        Action("clean", "Send without location", "Share clean · same pixels", shareClean = true),
        Action("send", "Send to my computer", "Over your Wi-Fi, no cloud", "send"),
    )
    private val audio = listOf(
        Action("audio", "Convert, trim or clean up", "Video to audio · pitch, EQ, fades", "audio"),
        Action("studio", "Use as a soundtrack", "Studio", "studio"),
        Action("send", "Send to my computer", "Over your Wi-Fi, no cloud", "send"),
    )

    fun forMime(mime: String): List<Action> = when {
        mime.startsWith("video/") -> video
        mime.startsWith("image/") -> image
        mime.startsWith("audio/") -> audio
        else -> listOf(Action("send", "Send to my computer", "Over your Wi-Fi, no cloud", "send"))
    }

    private val shortcuts = listOf(
        listOf("chakra", "chakras", "energy centers") to Action("chakra", "Open Chakra", "You", YouTarget.TOOL_ID, target = YouTarget.Chakra),
        listOf("check-in", "mood", "journal") to Action("you", "Open You", "Mood and journal", YouTarget.TOOL_ID, target = YouTarget.Today),
        listOf("battery", "battery drain") to Action("tune", "Tune battery & speed", "Tune", "tune"),
        listOf("replace apps", "declutter", "unused apps") to Action("declutter", "Declutter unused & replaced apps", "Declutter", "declutter"),
    )

    /** Exact shortcuts take priority over incidental matches such as Android's Battery settings. */
    fun shortcut(query: String): Action? {
        val q = query.trim().lowercase()
        return shortcuts.firstOrNull { q in it.first }?.second
    }

    /** Keyword families for typed requests; each family's first match wins, so order is ranking. */
    private val phrases: List<Pair<List<String>, Action>> = shortcuts.map { (words, action) ->
        val extra = when (action.id) {
            "tune" -> listOf("tune", "drain", "slow", "hot", "heat", "thermal", "cache", "refresh", "speed", "overheat")
            "declutter" -> listOf("uninstall", "remove apps", "apps to drop", "replaced apps")
            else -> emptyList()
        }
        (words + extra) to action
    } + listOf(
        listOf("back up", "backup", "restore", "new phone", "move to another phone") to Action("backup", "Back up or restore Ultimate", "Back up and restore", "backup"),
        listOf("charging animation", "charging", "plug in", "glow", "edge light", "pulse", "lightning") to Action("glow", "Pick a charging animation", "Charging animation", "glow"),
        listOf("keyboard", "keys", "typing", "swipe typing", "key sounds", "keys cafe") to Action("keys", "Make a keyboard of your own", "Keyboard", "keys"),
        listOf("orb", "floating button", "floating helper", "bubble", "helper", "buddy", "assistant", "alfie", "wardrobe", "outfit", "outfits", "clothes", "dress up", "customize", "hat", "personality") to Action("orb", "Dress ${app.ultimate.orb.Called.FIRST} up", "Outfits, name and personality", "orb"),
        listOf("smaller", "compress", "shrink", "squeeze", "size", "mb", "space", "storage") to Action("squeeze", "Make a video smaller", "Squeeze", "squeeze"),
        listOf("edit", "trim video", "cut video", "caption", "subtitle", "tiktok", "reel", "short", "montage", "film") to Action("studio", "Edit a video", "Studio", "studio"),
        listOf("mp3", "audio", "sound out", "music from", "ringtone", "podcast", "pitch", "bass", "wav", "m4a", "convert") to Action("audio", "Convert or edit audio", "Video to audio", "audio"),
        listOf("file", "folder", "browse", "download", "install", "apk file", "unzip", "move file", "rename") to Action("files", "Browse my files", "Files", "files"),
        listOf("clean", "duplicate", "free up", "cleanup", "wipe", "swipe", "storage full", "old photos", "similar") to Action("cleanup", "Clean up my phone", "Clean up", "cleanup"),
        listOf("notification", "unsent", "deleted message", "missed", "who messaged", "notif") to Action("inbox", "Find an old notification", "Notification history", "inbox"),
        listOf("clipboard", "copied", "paste", "clip") to Action("clips", "Find something I copied", "Clipboard", "clips"),
        listOf("record screen", "screen recorder", "screen recording", "record my screen", "film", "video camera", "background video", "capture") to Action("capture", "Record my screen or film", "Capture", "capture"),
        listOf("record", "voice", "memo", "dictate", "microphone") to Action("recorder", "Record something", "Recorder", "recorder"),
        listOf("qr", "qr code", "scan qr", "scan code", "make a qr code", "wifi code", "barcode") to Action("qr", "Read or make a QR code", "QR codes", "qr"),
        listOf("sound sessions", "sound session", "my sound mix", "binaural beats") to Action("sound-session", "Open your local stereo mix", "Sound sessions", "sound-session"),
        listOf("beat blades", "beat saber", "beat game", "rhythm game", "slice the beat", "play my song", "music game", "suno game", "blades") to Action("blades", "Slice the beat of your own songs", "Beat Blades", "blades"),
        listOf("one glass", "connect two phones", "play with a friend", "two phones", "multiplayer", "air hockey", "table hockey", "fireflies", "shockwave", "play together") to Action("glass", "Two phones become one screen", "One Glass", "glass"),
        listOf("skate", "skateboard", "let's skate", "go skating", "kickflip", "skate game", "play skate", "phone skateboard") to Action("skate", "Your phone is the board", "Skate", "skate"),
        listOf("air band", "air strings", "strings", "harp", "air drums", "draw an instrument", "play in the air", "guitar in the air", "air guitar", "theremin", "play music with my hands") to Action("air-strings", "Draw instruments in the air and play them", "Air Band", "air-strings"),
        listOf("cymatics", "chladni", "sound visualizer", "visualizer", "sand plate", "see sound", "tone generator") to Action("cymatics", "See sound as shapes in sand, light or water", "Cymatics", "cymatics"),
        listOf("walkie talkie", "walkie-talkie", "walkie", "talk to my other phone", "intercom", "push to talk", "radio") to Action("walkie", "Hold and talk to your other phones", "Walkie-talkie", "walkie"),
        listOf("inner light", "lumenate", "strobe", "closed eye patterns", "light meditation", "slow light") to Action("inner-light", "See patterns with your eyes closed", "Inner light", "inner-light"),
        listOf("motion by radio", "wifi motion", "wi-fi motion", "motion sensing", "motion sensor", "wifi camera", "is someone moving") to Action("stir", "Feel someone move between two phones", "Motion by radio", "stir"),
        listOf("lanefall", "tower defense", "tower defence", "line tower wars", "tower wars", "play a game with friends", "tower game") to Action("lanefall", "Build a maze, send creatures at your friends", "Lanefall", "lanefall"),
        listOf("board", "whiteboard", "white board", "miro", "mind map board", "sticky notes", "brainstorm", "new board", "open my board") to Action("board", "An endless whiteboard, also on your computer", "Board", "board"),
        listOf("morse", "morse code", "sos", "flashlight signal", "blink a message", "read morse") to Action("morse", "Send and read Morse with light, sound or taps", "Morse code", "morse"),
        listOf("tuner", "guitar tuner", "metronome", "bpm", "tempo", "beat") to Action("tuner", "Tune an instrument or keep the beat", "Tuner and metronome", "tuner"),
        listOf("old photo", "fix photo", "restore", "sharpen", "unblur", "blurry", "enlarge", "upscale", "faded", "enhance") to Action("photofix", "Fix an old or blurry picture", "Old photo fixer", "photofix"),
        listOf("gif", "make a gif", "meme", "memes", "boomerang", "video to gif", "words on a picture") to Action("gif", "Make a GIF or a meme", "GIFs and memes", "gif"),
        listOf("models", "ai models", "downloads", "manage models", "model storage", "gemma", "delete model", "brain size") to Action("models", "See and manage AI models", "AI models", "models"),
        listOf("who said what", "speakers", "diarization", "tell voices apart") to Action("recorder", "See who said what in a recording", "Recorder", "recorder"),
        listOf("karaoke", "remove vocals", "vocal remover", "instrumental", "stems", "acapella", "take the voice out") to Action("karaoke", "Take the voice out of a song", "Karaoke", "karaoke"),
        listOf("photo editor", "edit photo", "filters", "filter", "retouch", "enhance", "touch up", "blemish", "skin", "makeup", "blur background", "hypic") to Action("retouch", "Edit a photo: enhance, filters, touch-ups", "Photo editor", "retouch"),
        listOf("cut out", "cutout", "remove background", "background remover", "erase", "eraser", "magic eraser", "remove object", "remove person", "photo sticker") to Action("cutout", "Cut out or erase in a photo", "Cut out and erase", "cutout"),
        listOf("scan document", "scanner", "scan paper", "scan a page", "pdf", "merge pdf", "split pdf", "sign", "signature", "receipt", "letter", "form") to Action("paper", "Scan paper or work on a PDF", "Scan and PDF", "paper"),
        listOf("photo", "picture", "image", "crop", "resize", "jpeg", "webp", "exif") to Action("photos", "Fix up photos", "Photos", "photos"),
        listOf("location", "gps", "metadata", "private", "anonymous") to Action("photos-clean", "Remove location from photos", "Photos · or Share clean from any app", "photos"),
        listOf("script", "teleprompter", "prompter", "read while", "film myself") to Action("prompter", "Read a script on camera", "Teleprompter", "prompter"),
        listOf("scan", "check", "security", "privacy", "permission", "spy", "safe", "virus", "health") to Action("checkup", "Check my phone", "Phone checkup", "checkup"),
        listOf("apk", "extract", "backup app", "pluck", "tracker", "ads in") to Action("pluck", "Save or inspect an app", "Pluck", "pluck"),
        listOf("loud", "noise", "decibel", "db", "sound level") to Action("sound-meter", "Measure how loud it is", "Sound meter", "sound-meter"),
        listOf("compass", "level", "sensor", "tilt", "light", "pressure", "altitude", "magnet", "metal") to Action("sensors", "Use the phone's sensors", "Sensors", "sensors"),
        listOf("identity", "identities", "where am i", "places", "environment", "blueprint", "home", "work", "car", "gym", "sleeping") to Action("identities", "See where I am", "Places", "identities"),
        listOf("wifi", "network", "devices", "router", "who is on", "lan", "ip") to Action("lan", "See what's on my Wi-Fi", "Network scanner", "lan"),
        listOf("traffic", "tracking", "connections", "which servers", "data usage") to Action("traffic", "See what apps connect to", "Traffic inspector", "traffic"),
        listOf("screen time", "time spent", "addicted", "limit", "usage", "how long") to Action("screentime", "See where my time goes", "Screen time", "screentime"),
        listOf("computer", "pc", "laptop", "transfer", "send to", "mac") to Action("send", "Send files to my computer", "Send to computer", "send"),
        listOf("recipe", "automate", "automatic", "every time", "whenever", "chain") to Action("recipes", "Automate something", "Recipes", "recipes"),
    )

    /** Best matches for typed words, most relevant first. */
    fun search(query: String): List<Action> {
        val q = query.lowercase().trim()
        if (q.length < 2) return emptyList()
        return phrases.mapNotNull { (words, action) ->
            val score = words.sumOf { w -> if (q.contains(w)) w.length * 2 else if (w.startsWith(q) || action.label.lowercase().contains(q)) 1 else 0 }
            if (score > 0) action to score else null
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { it.toolId }
    }

    fun available(actions: List<Action>, toolIds: Set<String>, shareClean: Boolean) =
        actions.filter { (it.toolId == null || it.toolId in toolIds) && (!it.shareClean || shareClean) }
}
