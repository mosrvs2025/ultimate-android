package app.ultimate.orb

import android.content.Context
import app.ultimate.BuildConfig
import app.ultimate.insights.KnownFixes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One new thing to try together. [id] is the same as in [Fresh], so it is known when it really happened. [to] as in `TryIt`. [need] is what has to be there besides this phone.
 * [wait]: how long after it happened he asks, in seconds, so there is time to see how it goes. [changed]: the version that last changed it; an answer from before that is asked again.
 */
data class Trial(val id: String, val title: String, val tool: String, val steps: List<String>, val ask: String, val need: String? = null, val to: String = tool, val wait: Int = 20, val changed: String? = null)

enum class Verdict(val label: String, val report: String) { Works("Yes", "works"), Partly("Sort of", "partly works"), No("No", "did not work") }

/** What you said about one. [seen]: the app saw it happen by itself. */
data class TryAnswer(val id: String, val verdict: Verdict, val version: String, val at: Long, val seen: Boolean, val note: String = "")

/** [now]: the one being tried. [seen]: it has happened. [later]: put off, the one put off longest ago first. */
data class TryState(val now: String? = null, val seen: Boolean = false, val answers: Map<String, TryAnswer> = emptyMap(), val later: List<String> = emptyList())

/** Going through the new things one at a time, on the phone they are for. Kept on this phone; the report only goes where you send it. */
object Tries {
    /** Easiest first: what needs only this phone, then a watch, then a second phone. */
    val all = listOf(
        Trial("talk", "Just keep talking", "orb", listOf("Tap Alfie and ask him something", "When he answers, keep talking without tapping", "Talk over him once, to cut him off"), "Did he keep up with you?", to = "alfie", wait = 40),
        Trial("episode", "Your day as a film", "episode", listOf("Tap the big play button and watch", "Tap a scene twice to leave it out", "Tap Save film"), "Did it tell your day right?", wait = 20),
        Trial("inner", "Your seven centers", "journal", listOf("Say how today was, then tap Breathe", "Follow the light to the top", "Tap how you feel"), "Did the light and your breath fit together?", wait = 150),
        Trial("journal", "Your journal", "journal", listOf("Tap Write, then Talk, and tell it about your day", "Tap My day and add something", "Go back and find your star"), "Did it write down what you said?", wait = 15),
        Trial("sight", "Look at things with him", "orb", listOf("Tap Alfie, then the eye beside Message", "Point the camera at something and ask what it is"), "Did he see it right?", need = "His brain, downloaded", to = "alfie", wait = 40),
        Trial("feel", "Count my runs", "shift", listOf("Scroll to Count my runs and pick Walking", "Put the phone in your pocket and walk for a minute", "It buzzes when it's done"), "Did it buzz and learn it?", wait = 5),
        Trial("smart", "Smallest size that looks the same", "squeeze", listOf("Pick a video, then Smart", "When it's done, compare the two"), "Is it smaller, and does it still look the same?", wait = 120),
        Trial("ghost", "Race your best", "health", listOf("Open Workouts, then Count a set with the camera", "Do one set, then tap Race my best and do another"), "Did the ghost line up and count right?", wait = 90),
        Trial("sixth", "Let him lead you to something", "roomscan", listOf("Open a room you scanned and tap a thing in it", "Tap Take me to it and follow him"), "Did he take you to the right spot?", need = "A room you have scanned", wait = 60),
        Trial("orbit", "The new watch app", "watch", listOf("Update the watch app at the top of the page", "Open Ultimate+ on your watch and turn the edge", "Open a few of the circles"), "Is it easy to use?", need = "Your watch", wait = 60),
        Trial("wand", "Magic wand", "watch", listOf("Turn on Magic wand on your watch", "Twist your wrist three times, then cast at your phone"), "Did the spell land?", need = "Your watch", wait = 20),
        Trial("taps", "Finger taps", "watch", listOf("Scroll to Finger taps, then Teach my watch", "Follow the camera until it says it's done", "Then tap two fingers on a table"), "Did your watch feel the right finger?", need = "Your watch", wait = 60),
        Trial("whisper", "Phones that find each other by sound", "whisper", listOf("Open Whisper on both phones, volume past half", "Tap Test it on both", "Tap Call out on one"), "Did the other phone answer?", need = "A second phone with this version", wait = 20),
        Trial("roomeyes", "Two phones that see you in 3D", "roomeyes", listOf("Open Room tracking on both phones and stand them apart", "Pick main on one and helper on the other", "Walk around until he says he can see you"), "Does it follow you around the room?", need = "A second phone with this version", wait = 40),
    )
    fun of(id: String?) = all.firstOrNull { it.id == id }

    /** Those this edition has. */
    fun here(tools: Set<String>, things: List<Trial> = all) = things.filter { it.tool in tools }
    private fun stale(t: Trial, a: TryAnswer) = a.verdict != Verdict.Works && t.changed != null && KnownFixes.compare(a.version, t.changed) < 0
    /** Those without an answer, or changed since you said it didn't work. The put off ones last. */
    fun open(s: TryState, tools: Set<String>, things: List<Trial> = all): List<Trial> = here(tools, things).filter { t -> s.answers[t.id]?.let { stale(t, it) } ?: true }.sortedBy { s.later.indexOf(it.id) }

    fun start(s: TryState, id: String) = s.copy(now = id, seen = false, later = s.later - id)
    fun happened(s: TryState, id: String) = if (s.now == id && !s.seen) s.copy(seen = true) else s
    fun later(s: TryState, id: String) = s.copy(now = s.now.takeIf { it != id }, seen = s.seen && s.now != id, later = s.later - id + id)
    fun answer(s: TryState, id: String, v: Verdict, version: String, at: Long) = s.copy(now = s.now.takeIf { it != id }, seen = s.seen && s.now != id, later = s.later - id,
        answers = s.answers + (id to TryAnswer(id, v, version, at, s.now == id && s.seen)))
    fun note(s: TryState, id: String, text: String): TryState { val a = s.answers[id] ?: return s; return s.copy(answers = s.answers + (id to a.copy(note = text.trim().take(400)))) }

    /** What went well and what didn't, to send to whoever builds the app. Only what you see on the page, and which phone it was. */
    fun report(s: TryState, tools: Set<String>, device: String, android: String, edition: String, version: String, things: List<Trial> = all): String = buildString {
        appendLine("Tried on $device, Android $android, $edition $version"); appendLine()
        val got = here(tools, things).mapNotNull { t -> s.answers[t.id]?.let { t to it } }
        listOf(Verdict.No, Verdict.Partly, Verdict.Works).forEach { v -> got.filter { it.second.verdict == v }.forEach { (t, a) ->
            append("- ${t.title}: ${v.report}"); if (a.version != version) append(" (in ${a.version})")
            // Said not to work and never seen to run: a different problem from running and being wrong.
            if (!a.seen) append(if (v == Verdict.Works) "" else ", and the app never saw it run"); if (a.note.isNotEmpty()) append(". \"${a.note.replace('\n', ' ')}\""); appendLine()
        } }
        val left = here(tools, things).filter { it.id !in s.answers }; if (left.isNotEmpty()) { appendLine(); append("Not tried yet: " + left.joinToString(", ") { it.title }) }
    }.trim()

    fun write(s: TryState): Map<String, String> = buildMap {
        put("now", s.now.orEmpty()); put("seen", s.seen.toString()); put("later", s.later.joinToString(","))
        put("answers", s.answers.values.joinToString("\n") { a -> listOf(a.id, a.verdict.name, a.version, a.at.toString(), a.seen.toString(), a.note.replace('\t', ' ').replace('\n', ' ')).joinToString("\t") })
    }
    fun read(m: Map<String, String?>): TryState = TryState(m["now"]?.ifEmpty { null }, m["seen"] == "true",
        m["answers"].orEmpty().lines().mapNotNull { l -> val p = l.split('\t'); val v = Verdict.entries.firstOrNull { it.name == p.getOrNull(1) }
            if (p.size < 6 || v == null) null else TryAnswer(p[0], v, p[2], p[3].toLongOrNull() ?: 0L, p[4] == "true", p[5]) }.associateBy { it.id },
        m["later"].orEmpty().split(',').filter { it.isNotEmpty() })

    // ---- On the phone ----

    private val _state = MutableStateFlow<TryState?>(null)
    private val _say = MutableSharedFlow<Thought>(extraBufferCapacity = 4)
    /** What he says along the way, when he is on the screen. */
    val say = _say.asSharedFlow()
    private val scope = CoroutineScope(Dispatchers.Default); private var asking: Job? = null
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("tries", Context.MODE_PRIVATE)
    private fun load(c: Context) { if (_state.value == null) prefs(c).let { p -> _state.value = read(listOf("now", "seen", "later", "answers").associateWith { p.getString(it, null) }) } }
    @Synchronized fun state(c: Context) = load(c).let { _state.asStateFlow() }
    @Synchronized private fun change(c: Context, f: (TryState) -> TryState): TryState {
        load(c); val was = _state.value ?: TryState(); val s = f(was)
        if (s != was) { _state.value = s; prefs(c).edit().also { e -> write(s).forEach { (k, v) -> e.putString(k, v) } }.apply() }
        return s
    }

    /** Off to it. He says the steps on the way. */
    fun start(c: Context, t: Trial) { asking?.cancel(); change(c) { start(it, t.id) }; scope.launch { delay(1_800); _say.emit(TryTalk.steps(t)) } }
    fun later(c: Context, t: Trial) { asking?.cancel(); change(c) { later(it, t.id) } }
    fun answer(c: Context, id: String, v: Verdict) { asking?.cancel(); change(c) { answer(it, id, v, BuildConfig.VERSION_NAME, System.currentTimeMillis()) } }
    fun note(c: Context, id: String, text: String) { change(c) { note(it, id, text) } }
    fun clear(c: Context) { asking?.cancel(); change(c) { TryState() } }
    /** From [Fresh.did]: it was really used. A little later he asks how it went. */
    @Synchronized fun happened(c: Context, id: String) {
        load(c); val s = _state.value ?: return; if (s.now != id || s.seen) return
        change(c) { happened(it, id) }; val t = of(id) ?: return
        asking = scope.launch { delay(t.wait * 1_000L); if (_state.value?.now == id) _say.emit(TryTalk.ask(t)) }
    }
}

/** What he says while you try things. */
object TryTalk {
    fun steps(t: Trial) = Thought(ThoughtKind.Fresh, "try:${t.id}", t.steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n"), listOf(Choice("Got it", ThoughtDo.Close)), Mood.Happy)
    fun ask(t: Trial) = Thought(ThoughtKind.Fresh, "tried:${t.id}", t.ask, Verdict.entries.map { Choice(it.label, ThoughtDo.Verdict, "${t.id}:${it.name}") }, Mood.Curious)
    fun after(id: String, v: Verdict) = if (v == Verdict.Works) Thought(ThoughtKind.Fresh, "tried:$id:ok", "Yes! Ready for the next one?", listOf(Choice("Next", ThoughtDo.WhatsNew), Choice("Later", ThoughtDo.Close)), Mood.Happy)
        else Thought(ThoughtKind.Fresh, "tried:$id:ok", "Good to know. Want to say what went wrong?", listOf(Choice("Tell you", ThoughtDo.WhatsNew), Choice("Later", ThoughtDo.Close)), Mood.Calm)
}
