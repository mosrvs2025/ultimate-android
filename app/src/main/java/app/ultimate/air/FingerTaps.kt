package app.ultimate.air

import app.ultimate.echo.GestureModel
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Finger taps felt at the wrist, taught by the camera. The phone looks at your hand and says which finger came down and when ([TapEye]); the watch
 * feels the knock run up through the hand ([Knocks], in `shared`); [TapLesson] puts the two together. After that the watch is enough. Pure. Nothing is kept as pictures.
 *
 * This one sees which finger is lifted and put down again, from the 21 points of a hand. A lifted finger looks longer from above, or shorter from the front: either way it leaves its place and comes back.
 */
class TapEye {
    data class Tap(val finger: Finger, /** When it came down. */ val at: Long, /** How far it had moved, in palms. */ val lift: Float)
    private val rest = arrayOfNulls<Pair<Float, Float>>(5); private val top = FloatArray(5); private val upAt = LongArray(5); private var last = 0L; private var before = FloatArray(5)

    /** One look at the hand at [t] ms, or null when it is out of sight. A tap once a finger is back down. */
    fun feed(points: List<Pair<Float, Float>>?, t: Long): Tap? {
        if (points == null || points.size < 21 || t - last > 400) { reset(); last = t; if (points == null || points.size < 21) return null }
        val dt = (t - last).coerceAtLeast(1); last = t
        val wrist = points[0]; val mid = points[9]; val palm = hypot(mid.first - wrist.first, mid.second - wrist.second); if (palm < 1e-4f) return null
        val ux = (mid.first - wrist.first) / palm; val uy = (mid.second - wrist.second) / palm; val away = FloatArray(5); val now = arrayOfNulls<Pair<Float, Float>>(5)
        for (f in Finger.entries) { val i = f.ordinal; val dx = (points[f.tip].first - points[f.knuckle].first) / palm; val dy = (points[f.tip].second - points[f.knuckle].second) / palm
            // Along the hand and across it, so turning the hand or the phone changes nothing.
            val p = (dx * ux + dy * uy) to (dy * ux - dx * uy); now[i] = p; val r = rest[i] ?: p.also { rest[i] = it }; away[i] = hypot(p.first - r.first, p.second - r.second) }
        var tap: Tap? = null; val far = away.indices.maxBy { away[it] }
        for (i in 0 until 5) {
            val r = rest[i]!!; val p = now[i]!!
            if (upAt[i] == 0L) {
                // The finger that leads is the one you lift: the ones beside it are only pulled along.
                if (i == far && away[i] > UP) { upAt[i] = t; top[i] = away[i] } else if (away[i] < UP) { val k = (dt / SETTLE).coerceAtMost(1f); rest[i] = (r.first + (p.first - r.first) * k) to (r.second + (p.second - r.second) * k) }
            } else {
                top[i] = maxOf(top[i], away[i])
                if (away[i] < top[i] * DOWN) { val leads = Finger.entries.none { it.ordinal != i && upAt[it.ordinal] != 0L && top[it.ordinal] > top[i] }
                    // Between this look and the one before is where it landed.
                    val was = before[i]; val share = if (was > away[i]) ((was - top[i] * DOWN) / (was - away[i])).coerceIn(0f, 1f) else 1f
                    if (leads && t - upAt[i] < LONG) tap = Tap(Finger.entries[i], t - dt + (dt * share).toLong(), top[i]); upAt[i] = 0; top[i] = 0f }
                else if (t - upAt[i] > LONG) { rest[i] = p; upAt[i] = 0; top[i] = 0f }
            }
        }
        before = away; return tap
    }
    fun reset() { rest.fill(null); top.fill(0f); upAt.fill(0L); before = FloatArray(5) }
    private companion object { const val UP = 0.16f; const val DOWN = 0.35f; const val LONG = 2_500L; const val SETTLE = 900f }
}

/** The wrist as the rest of the app knows it, for [Knocks]. */
fun Knocks.feed(s: WristCalibration.Sample) = feed(WristFeel(s.t, s.gx, s.gy, s.gz, s.ax, s.ay, s.az))

/**
 * One go at teaching. The camera names each tap, the watch gives what it felt like, and before it is kept the watch has to guess it from what it knew:
 * so how well it does is measured, not promised. The two clocks are lined up by the taps themselves.
 */
class TapLesson(private val known: GestureModel? = null) {
    data class Take(val finger: Finger, val x: FloatArray, val guess: Finger?) { val right get() = guess == finger }
    private val seen = ArrayList<TapEye.Tap>(); private val felt = ArrayList<Pair<Knocks.Knock, FloatArray>>(); private val used = HashSet<Long>(); private val gone = HashSet<Long>()
    val takes = ArrayList<Take>(); private val nothing = ArrayList<GestureModel.Sample>()
    /** How far the watch's time is ahead of the camera's, in ms, once a few taps agree. */
    var ahead: Long? = null; private set
    val samples get() = takes.map { GestureModel.Sample(it.finger.label, it.x) } + nothing

    fun saw(t: TapEye.Tap) { seen += t; pair() }
    fun felt(k: Knocks.Knock, print: FloatArray) { felt += k to print; pair() }
    /** How many knocks it knows that were no finger. */
    val idle get() = nothing.size
    /** Knocks nobody's finger made (the table, the arm) by [now], the watch's time, become "nothing": that is what keeps it from firing by itself. Only those after [since], when taps the camera missed can't be among them. */
    fun settle(now: Long, since: Long = Long.MIN_VALUE) { val off = ahead ?: return; for ((k, p) in felt) if (k.at > since && now - k.at > 1_500 && k.at !in used && k.at !in gone && seen.none { abs(it.at + off - k.at) < 250 }) { gone += k.at; if (nothing.size < 40) nothing += GestureModel.Sample(GestureModel.NONE, p) } }

    private fun pair() {
        val off = offset() ?: return; ahead = off
        for (t in seen) { val best = felt.filter { it.first.at !in used && it.first.at !in gone }.minByOrNull { abs(it.first.at - off - t.at) } ?: continue; if (abs(best.first.at - off - t.at) > NEAR || -t.at - 1 in used) continue
            used += best.first.at; used += -t.at - 1; val before = known?.samples.orEmpty() + samples
            val guess = if (before.any { it.label == t.finger.label } && before.map { it.label }.distinct().size > 1) Finger.of(GestureModel(before).predict(best.second)?.label) else null
            val can = before.any { it.label == t.finger.label }; takes += Take(t.finger, best.second, guess); if (can) scored += guess == t.finger }
    }
    private val scored = ArrayList<Boolean>()
    /** Of its last guesses, how many were right. Null before it could guess at all. */
    fun score(last: Int = 20): Pair<Int, Int>? = scored.takeLast(last).takeIf { it.isNotEmpty() }?.let { s -> s.count { it } to s.size }

    /** The shift that makes the most taps meet a knock. It needs [AGREE] that agree, and clearly more than any other shift. */
    private fun offset(): Long? {
        val s = seen.takeLast(12); val f = felt.takeLast(24); if (s.size < AGREE || f.size < AGREE) return ahead
        val all = s.flatMap { a -> f.map { it.first.at - a.at } }.filter { abs(it) < FAR }; fun fits(o: Long) = s.count { a -> f.any { abs(it.first.at - o - a.at) <= TIGHT } }
        val best = all.maxByOrNull { fits(it) } ?: return ahead; val n = fits(best); if (n < AGREE || n * 10 < s.size * 6) return ahead
        if (all.any { abs(it - best) > 2 * NEAR && fits(it) >= n }) return ahead
        val near = s.mapNotNull { a -> f.map { it.first.at - a.at }.filter { abs(it - best) <= TIGHT }.minByOrNull { abs(it - best) } }.sorted(); return near[near.size / 2]
    }
    companion object { const val AGREE = 4; const val NEAR = 120L; const val TIGHT = 70L; const val FAR = 3_000L }
}
