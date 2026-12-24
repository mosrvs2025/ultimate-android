package app.ultimate.launcher

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.health.ActivityRepo
import app.ultimate.inbox.LiveNotifications
import app.ultimate.inbox.Waiting
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** What a home style's own toy can show. */
enum class ToyKind(val label: String) { Next("Next up"), Battery("Battery"), Steps("Steps"), Music("Music"), Note("Note"), Torch("Torch"), News("Waiting") }

/** One real thing: [fill] is how full it is (battery, steps against the goal), [lit] that it is on right now. */
internal data class ToyThing(val kind: ToyKind, val title: String, val line: String, val fill: Float? = null, val lit: Boolean = false, val pkg: String? = null) {
    val icon: ImageVector get() = when (kind) {
        ToyKind.Next -> Icons.Rounded.CalendarToday; ToyKind.Battery -> Icons.Rounded.BatteryStd; ToyKind.Steps -> Icons.AutoMirrored.Rounded.DirectionsWalk
        ToyKind.Music -> Icons.Rounded.MusicNote; ToyKind.Note -> Icons.Rounded.EditNote; ToyKind.Torch -> Icons.Rounded.FlashlightOn; ToyKind.News -> Icons.Rounded.Notifications
    }
    val says: String get() = "${kind.label}: $title${if (line.isBlank()) "" else ", $line"}"
}

/** Everything the toys show, all from this phone. Null is unknown, and then the toy simply doesn't have that piece. */
internal data class ToyFacts(
    val side: SideFacts = SideFacts(), val steps: Int? = null, val goal: Int = 8_000,
    val song: String? = null, val by: String? = null, val playing: Boolean = false, val waiting: List<Waiting> = emptyList(), val notes: List<String> = emptyList(),
) {
    val battery: Float? get() = side.battery?.let { it / 100f }
    val growth: Float? get() = steps?.let { (it / goal.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) }
}

/** The facts and what touching them does. */
internal class Toys(val facts: ToyFacts, val touch: (ToyThing) -> Unit = {}, val transport: (Transport) -> Unit = {}, val news: (Waiting) -> Unit = {}) {
    val things = ToyMath.things(facts)
    fun of(kind: ToyKind) = things.firstOrNull { it.kind == kind }
    fun waiting(pkg: String) = facts.waiting.firstOrNull { it.pkg == pkg }
}

/** The toys for the style on screen; null when they are switched off. */
internal val LocalToys = compositionLocalOf<Toys?> { null }

/** The sums behind the toys, apart from drawing. */
internal object ToyMath {
    fun things(f: ToyFacts): List<ToyThing> = buildList {
        val s = f.side
        s.next?.let { add(ToyThing(ToyKind.Next, it.first, it.second)) } ?: add(ToyThing(ToyKind.Next, if (s.calendar) "Nothing next" else "Your day", if (s.calendar) "Today" else "Tap to see it"))
        s.battery?.let { add(ToyThing(ToyKind.Battery, "$it%", if (s.charging) "Charging" else "Battery", it / 100f, s.charging)) }
        f.steps?.let { add(ToyThing(ToyKind.Steps, "%,d".format(it), if (it >= f.goal) "Goal reached" else "steps of %,d".format(f.goal), f.growth, it >= f.goal)) }
        f.song?.let { add(ToyThing(ToyKind.Music, it, f.by.orEmpty(), lit = f.playing)) }
        add(ToyThing(ToyKind.Note, s.note?.takeIf { it.isNotBlank() } ?: "Write a note", if (s.note.isNullOrBlank()) "" else "Note"))
        s.torch?.let { add(ToyThing(ToyKind.Torch, "Torch", if (it) "On" else "Off", lit = it)) }
    }

    /** What the flap board goes through: what's next, who is waiting (three at most), then the numbers. */
    fun board(f: ToyFacts): List<ToyThing> {
        val t = things(f)
        val news = f.waiting.groupBy { it.pkg }.values.sortedByDescending { g -> g.maxOf { it.at } }.take(3)
            .map { g -> ToyThing(ToyKind.News, g[0].app, "${g.size} waiting", pkg = g[0].pkg) }
        return t.filter { it.kind == ToyKind.Next && f.side.next != null } + news + t.filter { it.kind == ToyKind.Music && it.lit || it.kind == ToyKind.Battery || it.kind == ToyKind.Steps }
    }

    const val FLAPS = " ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789:.,%&'/-"
    /** A line for [cells] flaps: capitals, nothing a flap doesn't have, what it is on the left and the number or time on the right. */
    fun flapText(t: ToyThing, cells: Int): String {
        fun clean(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).uppercase(java.util.Locale.ROOT).map { c -> if (c in FLAPS) c else if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) null else ' ' }.filterNotNull().joinToString("").replace(Regex(" +"), " ").trim()
        val (left, right) = when (t.kind) {
            ToyKind.Battery -> clean(t.line) to clean(t.title); ToyKind.Steps -> "STEPS" to clean(t.title); ToyKind.Music -> clean(t.title) to ""
            else -> clean(t.title) to clean(t.line)
        }
        if (cells <= 0) return ""
        val r = right.take(cells); val room = cells - r.length - if (r.isEmpty()) 0 else 1
        return if (room <= 0) r.padEnd(cells) else left.take(room).padEnd(cells - r.length) + r
    }
    /** What a flap shows [p] (0..1) of the way from one letter to the next: at most six letters go by, each cell starting a little after the one before. */
    fun flap(from: Char, to: Char, p: Float, cell: Int, cells: Int): Char {
        if (from == to) return to
        val start = 0.4f * cell / max(1, cells); val q = ((p - start) / 0.6f).coerceIn(0f, 1f)
        if (q <= 0f) return from; if (q >= 1f) return to
        val b = FLAPS.indexOf(to).coerceAtLeast(0); val left = ((1f - q) * 6).toInt() + 1
        return FLAPS[Math.floorMod(b - left, FLAPS.length)]
    }

    /** How open leaf [i] of [n] is on a plant grown to [growth]. */
    fun leaf(i: Int, n: Int, growth: Float) = (growth * (n + 1) - i - 0.3f).coerceIn(0f, 1f)

    /** The cube at rest is a touch turned, so you see that it is one. */
    const val REST = 0.20f
    fun cubeRest(at: Float, speed: Float) = Math.round(at - REST + (speed * 0.12f).coerceIn(-3f, 3f)) + REST

    /** The volume after turning by [deg] of the ring's quarter circle. */
    fun turned(volume: Float, deg: Float) = (volume + deg / 90f).coerceIn(0f, 1f)
}

/** Loose bubbles: they float to their places at the top, bounce off the sides and each other, and come to rest. Pixels and seconds. */
internal class BubblePool(n: Int, val r: Float) {
    class B(var x: Float, var y: Float, var vx: Float = 0f, var vy: Float = 0f)
    val all = List(n) { B(0f, 0f) }
    var held = -1
    private var w = 0f; private var h = 0f; private var placed = false

    fun home(i: Int): Pair<Float, Float> { val gap = w / all.size; return gap * (i + 0.5f) to r * (if (i % 2 == 0) 1.15f else 1.45f) }
    fun size(w: Float, h: Float) { this.w = w; this.h = h; if (!placed && w > 0) { placed = true; all.forEachIndexed { i, b -> home(i).let { b.x = it.first; b.y = it.second } } } }
    /** [tx], [ty]: how the phone is tilted (-1..1). True while anything still moves. */
    fun step(dtRaw: Float, tx: Float = 0f, ty: Float = 0f): Boolean {
        val dt = dtRaw.coerceIn(0f, 0.032f); if (w <= 0) return false
        var moving = held >= 0
        all.forEachIndexed { i, b ->
            if (i == held) return@forEachIndexed
            val (hx, hy) = home(i); val gx = hx - tx * r * 0.5f; val gy = hy + ty * r * 0.3f
            b.vx += ((gx - b.x) * 9f - b.vx * 1.9f) * dt; b.vy += ((gy - b.y) * 9f - b.vy * 1.9f) * dt
            b.x += b.vx * dt; b.y += b.vy * dt
            if (b.x < r) { b.x = r; b.vx = abs(b.vx) * 0.8f } else if (b.x > w - r) { b.x = w - r; b.vx = -abs(b.vx) * 0.8f }
            if (b.y < r) { b.y = r; b.vy = abs(b.vy) * 0.8f } else if (b.y > h - r) { b.y = h - r; b.vy = -abs(b.vy) * 0.8f }
            if (hypot(b.vx, b.vy) > r * 0.05f || hypot(gx - b.x, gy - b.y) > r * 0.03f) moving = true
        }
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]; val dx = b.x - a.x; val dy = b.y - a.y; val d = hypot(dx, dy).coerceAtLeast(0.01f); val gap = min(2f * r, w / all.size * 0.98f)
            if (d >= gap) continue
            val nx = dx / d; val ny = dy / d; val push = (gap - d) / 2f
            if (i != held) { a.x -= nx * push; a.y -= ny * push }; if (j != held) { b.x += nx * push; b.y += ny * push }
            val rel = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny
            if (rel < 0) { val k = rel * 0.9f; if (i != held) { a.vx += k * nx; a.vy += k * ny }; if (j != held) { b.vx -= k * nx; b.vy -= k * ny } }
        }
        return moving
    }
}

/** What you can tell the Prompt style to do, besides opening apps. */
internal sealed interface PromptJob {
    /** What Enter will do, in words. */
    val says: String
    data class Torch(val on: Boolean?) : PromptJob { override val says get() = when (on) { true -> "turn the torch on"; false -> "turn the torch off"; null -> "switch the torch" } }
    data class Note(val text: String) : PromptJob { override val says get() = "keep the note \"$text\"" }
    data class Timer(val minutes: Int) : PromptJob { override val says get() = "start a $minutes minute timer" }
    data class Volume(val pct: Int) : PromptJob { override val says get() = "set the volume to $pct%" }
    /** [play] null skips. */
    data class Music(val play: Boolean?) : PromptJob { override val says get() = when (play) { true -> "play the music"; false -> "pause the music"; null -> "skip this song" } }
    data object Help : PromptJob { override val says get() = "show what you can type" }
}

internal object PromptJobs {
    val help = listOf("torch on", "note buy milk", "timer 10", "volume 40", "pause, resume, skip")
    /** Only a whole command counts, so typing an app's name still finds the app. */
    fun read(typed: String): PromptJob? {
        val q = typed.trim(); val l = q.lowercase()
        Regex("(torch|flashlight)( on| off)?").matchEntire(l)?.let { return PromptJob.Torch(when (it.groupValues[2]) { " on" -> true; " off" -> false; else -> null }) }
        Regex("note\\s+(.+)", RegexOption.IGNORE_CASE).matchEntire(q)?.let { return PromptJob.Note(it.groupValues[1].trim()) }
        Regex("timer\\s+(\\d{1,4})\\s*(m|min|mins|minutes?|h|hours?)?").matchEntire(l)?.let { m -> val n = m.groupValues[1].toInt() * if (m.groupValues[2].startsWith("h")) 60 else 1; return if (n in 1..1440) PromptJob.Timer(n) else null }
        Regex("vol(ume)?\\s+(\\d{1,3})\\s*%?").matchEntire(l)?.let { m -> val n = m.groupValues[2].toInt(); return if (n <= 100) PromptJob.Volume(n) else null }
        return when (l) { "pause" -> PromptJob.Music(false); "resume" -> PromptJob.Music(true); "skip" -> PromptJob.Music(null); "help", "?" -> PromptJob.Help; else -> null }
    }
    /** [####------] for a part of a whole. */
    fun bar(part: Float, cells: Int = 10): String { val n = Math.round(part.coerceIn(0f, 1f) * cells); return "[" + "#".repeat(n) + "-".repeat(cells - n) + "]" }

    fun startTimer(c: Context, minutes: Int): Boolean = runCatching {
        c.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)
}

/** Reads what the toys show while home is on screen. Nothing is asked for: without a permission its piece just isn't there. */
@Composable
internal fun rememberToys(repo: LauncherRepo, homePresses: Int, open: (SideFace) -> Unit, openTool: (String, String?) -> Unit): Toys {
    val context = LocalContext.current.applicationContext
    val fixed = repo.toysFixed
    val facts: ToyFacts; var track: Track? = null
    if (fixed != null) facts = fixed else {
        val side = rememberSideFacts(repo, FACES, homePresses)
        track = rememberTrack()
        val waiting by LiveNotifications.waiting.collectAsState()
        val notes by HomeNotes.get(context).all.collectAsState()
        val owner = LocalLifecycleOwner.current
        var steps by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        LaunchedEffect(owner, homePresses) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) { steps = runCatching { ActivityRepo.load(context, history = false).let { a -> a.day?.let { it.steps.toInt() to a.goals.steps } } }.getOrNull(); delay(60_000) }
            }
        }
        facts = ToyFacts(side, steps?.first, steps?.second ?: 8_000, track?.title, track?.artist, track?.playing == true, waiting.values.sortedByDescending { it.at }, notes.take(5).map { it.text })
    }
    val playing = track
    return Toys(facts, touch = { t ->
        when (t.kind) {
            ToyKind.Next -> open(SideFace.Next); ToyKind.Note -> open(SideFace.Note); ToyKind.Battery -> open(SideFace.Battery)
            ToyKind.Torch -> runSide(context, SideCard(SideFace.Torch, t.icon, "", "", t.lit))
            ToyKind.Steps -> openTool("timeline", "activity"); ToyKind.Music -> sendTransport(context, playing, Transport.Toggle)
            ToyKind.News -> t.pkg?.let { repo.launch(it) }
        }
    }, transport = { to -> sendTransport(context, playing, to) }, news = { repo.launch(it.pkg) })
}

private val FACES = setOf(SideFace.Next, SideFace.Note, SideFace.Battery, SideFace.Torch)
