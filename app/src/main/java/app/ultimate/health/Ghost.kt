package app.ultimate.health

import app.ultimate.air.BodyPose
import app.ultimate.air.CoachBuzz
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot

/** The points of a body from the shoulders to the ankles, x and y from 0 to 1 across the picture; null where it wasn't seen. */
typealias GhostBody = List<Pair<Float, Float>?>

/** Your best set of one exercise, to race: when each rep was done and how deep it went, and where your joints were. No picture, no sound. */
data class Ghost(val id: String, val exercise: Exercise, val at: Long, val ms: Long, val reps: List<Rep>, val frames: String) {
    data class Rep(val at: Long, val depth: Float)
    /** What it is measured by: reps, or whole seconds held. */
    val score get() = if (exercise.timed) (ms / 1000).toInt() else reps.size
    val depth get() = reps.takeIf { it.isNotEmpty() }?.map { it.depth }?.average()?.toFloat()
    fun repsAt(t: Long) = if (exercise.timed) (t.coerceAtMost(ms) / 1000).toInt() else reps.count { it.at <= t }
    private val count = frames.length / MotionStrip.WIDTH

    private fun frame(n: Int): GhostBody? { if (n !in 0 until count) return null
        val b = List(POINTS) { i -> val k = n * MotionStrip.WIDTH + i * 2; val x = MotionStrip.decode(frames[k]); val y = MotionStrip.decode(frames[k + 1]); if (x != null && y != null) x to y else null }; return b.takeIf { p -> p.any { it != null } } }
    /** Where the body was [t] ms into the set, moving smoothly from one look to the next. Null once the set is over. */
    fun bodyAt(t: Long): GhostBody? { if (t < 0 || t > ms || count == 0) return null
        val n = (t / STEP).toInt(); val f = (t % STEP) / STEP.toFloat(); val a = frame(n) ?: return null; val b = frame(n + 1) ?: return a
        return a.indices.map { i -> val p = a[i]; val q = b[i]; if (p == null || q == null) p else p.first + (q.first - p.first) * f to p.second + (q.second - p.second) * f } }
    /** How it stood at the start, which is what it is lined up by. */
    val start: Stand? by lazy { (0 until minOf(count, 12)).firstNotNullOfOrNull { frame(it)?.let(Stand::of) } }

    fun text() = listOf(VERSION, id, exercise.name, at, ms, reps.joinToString(",") { "${it.at}/${(it.depth * 100).toInt()}" }, frames).joinToString("\n")

    companion object {
        const val STEP = 125L; const val POINTS = BodyPose.R_ANKLE - BodyPose.L_SHOULDER + 1; private const val VERSION = "1"
        /** Three minutes of joints. Longer sets are still raced to the end, only the figure stops. */
        const val MOST = 1_440
        fun read(t: String): Ghost? = runCatching { val l = t.split("\n", limit = 7); require(l[0] == VERSION && l[6].length % MotionStrip.WIDTH == 0)
            Ghost(l[1], Exercise.valueOf(l[2]), l[3].toLong(), l[4].toLong(), l[5].split(',').filter { it.isNotEmpty() }.map { r -> val (a, d) = r.split('/'); Rep(a.toLong(), d.toInt() / 100f) }, l[6]) }.getOrNull()
        /** More reps wins, or longer held. The same number done faster wins too. */
        fun better(new: Ghost, old: Ghost?) = new.score > 0 && (old == null || new.score > old.score || !new.exercise.timed && new.score == old.score && new.reps.last().at < old.reps.last().at)
    }
}

/** Where a body is and how large, from its hips and shoulders. The picture is three wide for four high. */
data class Stand(val x: Float, val y: Float, val torso: Float, val lying: Boolean) {
    companion object {
        const val WIDE = 0.75f
        fun of(b: GhostBody): Stand? { fun mid(l: Int, r: Int): Pair<Float, Float>? { val p = b.getOrNull(l - BodyPose.L_SHOULDER); val q = b.getOrNull(r - BodyPose.L_SHOULDER); return if (p != null && q != null) (p.first + q.first) / 2 to (p.second + q.second) / 2 else p ?: q }
            val s = mid(BodyPose.L_SHOULDER, BodyPose.R_SHOULDER) ?: return null; val h = mid(BodyPose.L_HIP, BodyPose.R_HIP) ?: return null; val dx = (s.first - h.first) * WIDE; val dy = s.second - h.second
            val t = hypot(dx, dy); return if (t < 0.03f) null else Stand(h.first, h.second, t, abs(dx) > abs(dy)) }
        fun of(p: BodyPose, mirror: Boolean) = of(body(p, mirror))
        fun body(p: BodyPose, mirror: Boolean): GhostBody = (BodyPose.L_SHOULDER..BodyPose.R_ANKLE).map { p.at(it, mirror) }
    }
}

/** Puts the ghost next to you, as large as you are: at the side with more room when you stand, just above you when you're on the floor. Pure. */
object GhostPlace {
    fun beside(g: GhostBody, from: Stand, you: Stand): GhostBody { val k = you.torso / from.torso
        val x = if (you.lying) you.x else (if (you.x > 0.5f) you.x - SIDE * you.torso / Stand.WIDE else you.x + SIDE * you.torso / Stand.WIDE).coerceIn(0.12f, 0.88f); val y = if (you.lying) you.y - ABOVE * you.torso else you.y
        return g.map { p -> p?.let { x + (it.first - from.x) * k to y + (it.second - from.y) * k } } }
    private const val SIDE = 1.1f; private const val ABOVE = 0.9f
}

/** Writes down a set as it is done. */
class GhostRecorder(private val exercise: Exercise, private val from: Long) {
    private val frames = StringBuilder(); private var n = 0; private val reps = ArrayList<Ghost.Rep>()
    fun sample(t: Long, p: BodyPose?, mirror: Boolean) { val want = ((t - from) / Ghost.STEP).toInt(); if (want < n || n >= Ghost.MOST) return
        val line = CharArray(MotionStrip.WIDTH) { '!' }; if (p != null) Stand.body(p, mirror).forEachIndexed { i, at -> if (at != null) { line[i * 2] = MotionStrip.encode(at.first); line[i * 2 + 1] = MotionStrip.encode(at.second) } }
        // A look that came late stands for the ones it missed, so the ghost keeps your pace.
        while (n <= want && n < Ghost.MOST) { frames.append(line); n++ } }
    fun rep(t: Long, depth: Float) { reps += Ghost.Rep(t - from, depth.coerceIn(0f, 1f)) }
    fun done(id: String, at: Long, ms: Long) = Ghost(id, exercise, at, ms, reps.toList(), frames.toString())
}

/** Runs against the ghost and says the few things worth hearing: when you pass it, when it gets away, when it went deeper, and when it is beaten. Pure. */
class GhostRace(val ghost: Ghost) {
    data class Said(val words: String, val buzz: CoachBuzz?)
    /** Your reps (or seconds) less the ghost's, right now. */
    var lead = 0; private set
    private var told = 0; private var toldAt = -QUIET; private var shallow = 0; private var deeperSaid = false; private var last = 0; private var matched = false; private var beaten = false

    /** [mine] so far, [t] ms into the set, and how deep the newest rep went. */
    fun feed(mine: Int, t: Long, depth: Float?): Said? {
        lead = mine - ghost.repsAt(t); val rep = mine > last; last = mine
        if (!beaten && mine > ghost.score) { beaten = true; toldAt = t; return Said("New best!", CoachBuzz.Best) }
        if (!matched && mine == ghost.score) { matched = true; toldAt = t; return if (ghost.exercise.timed) null else Said("That's your best. One more.", null) }
        if (beaten || ghost.exercise.timed) return null
        if (rep) { val g = ghost.depth; shallow = if (depth != null && g != null && depth < g - 0.1f) shallow + 1 else 0; if (shallow >= 3 && !deeperSaid) { deeperSaid = true; toldAt = t; return Said("You went further last time.", null) } }
        if (t - toldAt < QUIET || mine < 2) return null
        // Two behind before it says so: one apart is only the rhythm.
        if (rep && lead >= 1 && told <= 0) { told = 1; toldAt = t; return Said("You're ahead.", CoachBuzz.Ahead) }
        if (lead <= -2 && told >= 0) { told = -1; toldAt = t; return Said("${words(-lead)} behind.", CoachBuzz.Behind) }
        if (rep && lead == 0 && told < 0) { told = 0; toldAt = t; return Said("You caught up.", CoachBuzz.Ahead) }
        return null
    }
    /** For the screen, all the time. */
    fun gap() = when { ghost.exercise.timed -> (ghost.score - last).let { if (it > 0) "$it s to your best" else "Past your best" }; last > ghost.score -> "Past your best"; lead > 0 -> "$lead ahead"; lead < 0 -> "${-lead} behind"; else -> "Level" }
    companion object { const val QUIET = 6_000L; private fun words(n: Int) = listOf("Two", "Three", "Four", "Five").getOrNull(n - 2) ?: "$n" }
}

/** One ghost for each exercise, in the app's own files and nowhere else. */
class GhostStore(private val dir: File) {
    private fun file(ex: Exercise) = File(dir, ex.name + ".txt")
    fun of(ex: Exercise): Ghost? = runCatching { Ghost.read(file(ex).readText()) }.getOrNull()?.takeIf { it.exercise == ex }
    /** Keeps it if it beats the one there. True when it did. */
    fun offer(g: Ghost): Boolean { if (!Ghost.better(g, of(g.exercise))) return false; return runCatching { dir.mkdirs(); file(g.exercise).writeText(g.text()) }.isSuccess }
    fun forget(ex: Exercise) { file(ex).delete() }
    /** The set it came from was deleted. */
    fun forget(id: String) { Exercise.entries.forEach { if (of(it)?.id == id) forget(it) } }
    fun clear() { dir.deleteRecursively() }
}
