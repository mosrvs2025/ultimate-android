package app.ultimate.echo

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A dial made of nothing but the air above the phone. Hold a hand still to take hold of it, raise or lower it to turn, hold still again
 * to let go. Pulling the hand away also lets go, and then the level is what it was just before the hand left, because leaving isn't turning.
 * Pure: feed it distances and a clock.
 */
class AirDial(
    /** How much hand travel is the whole range, in metres. */ private val span: Double = 0.28,
    private val holdMs: Long = 700, private val holdSpanM: Double = 0.025, private val setMs: Long = 1_100, private val goneMs: Long = 450,
    /** The level never goes under this. */ private val least: Double = 0.0,
) {
    enum class Phase { /** No hand, or one just passing. */ Idle, /** The hand has hold of it. */ Held, /** Let go: nothing happens until the hand has left. */ Set }
    data class State(val phase: Phase = Phase.Idle, val level: Double = 0.0, /** How far along the holding still is, 0 to 1. */ val hold: Float = 0f)

    private val track = ArrayDeque<Pair<Long, Double>>()   // time, smoothed distance
    private val levels = ArrayDeque<Pair<Long, Double>>()
    private val raw = ArrayDeque<Double>()
    private var from = 0.0; private var base = 0.0; private var seen = 0L; private var moved = false
    var state = State(); private set

    /** [rangeM]: the hand, or NaN for none. [now]: ms. [current]: what the level is at the moment, from 0 to 1; where the turning starts from. */
    fun feed(rangeM: Double, now: Long, current: Double): State {
        if (rangeM.isNaN()) {
            if (seen != 0L && now - seen > goneMs) {
                if (state.phase == Phase.Held) state = state.copy(level = levels.lastOrNull { it.first <= seen - BEFORE_LEAVING }?.second ?: base)
                track.clear(); raw.clear(); levels.clear(); seen = 0L; moved = false; state = State(Phase.Idle, state.level)
            }
            return state
        }
        seen = now
        raw.addLast(rangeM); while (raw.size > 5) raw.removeFirst()
        val d = raw.sorted()[raw.size / 2]
        track.addLast(now to d); while (now - track.first().first > setMs + 400) track.removeFirst()
        fun still(ms: Long): Float {
            // How long, up to now, it has stayed within the span.
            var lo = d; var hi = d; var since = now
            for ((t, x) in track.asReversed()) { lo = minOf(lo, x); hi = maxOf(hi, x); if (hi - lo > holdSpanM) break; since = t }
            return ((now - since).toFloat() / ms).coerceIn(0f, 1f)
        }
        when (state.phase) {
            Phase.Idle -> { val h = still(holdMs)
                state = if (h >= 1f) { from = d; base = current.coerceIn(least, 1.0); moved = false; track.clear(); levels.clear(); levels.addLast(now to base); State(Phase.Held, base) } else State(Phase.Idle, current, h) }
            Phase.Held -> {
                if (abs(d - from) > holdSpanM) moved = true
                val level = (base + (d - from) / span).coerceIn(least, 1.0)
                levels.addLast(now to level); while (now - levels.first().first > 1_500) levels.removeFirst()
                // Only once it has been turned: taking hold and thinking for a moment isn't letting go.
                val h = if (moved) still(setMs) else 0f
                state = if (h >= 1f) State(Phase.Set, level) else State(Phase.Held, level, h)
            }
            Phase.Set -> Unit
        }
        return state
    }

    fun reset() { track.clear(); raw.clear(); levels.clear(); seen = 0L; moved = false; state = State() }

    companion object { const val BEFORE_LEAVING = 350L }
}

/** Which note a hand plays: five notes to the octave, so nothing you do sounds wrong. Nearer is higher. Pure. */
object AirNotes {
    const val NEAR = 0.09; const val FAR = 0.60
    private val steps = intArrayOf(0, 2, 4, 7, 9)
    private val names = listOf("C", "D", "E", "G", "A")
    const val COUNT = 13

    /** The note at [rangeM], or null out of reach. A note is kept a little past its edge ([last]), so a trembling hand doesn't flutter between two. */
    fun at(rangeM: Double, last: Int? = null): Int? {
        if (rangeM.isNaN() || rangeM > FAR + 0.05) return null
        val x = ((FAR - rangeM) / (FAR - NEAR) * COUNT).coerceIn(0.0, COUNT - 0.001)
        if (last != null && x > last - 0.25 && x < last + 1.25) return last
        return x.toInt()
    }
    fun hz(note: Int): Double = 261.6256 * Math.pow(2.0, note / steps.size + steps[note % steps.size] / 12.0)
    fun name(note: Int) = names[note % names.size]
    /** The middle of a note's band, in metres. */
    fun middle(note: Int): Double = FAR - (note + 0.5) / COUNT * (FAR - NEAR)
}

/** What a hand over the phone does on Echo's screen. */
enum class HandJob(val label: String, val how: String) {
    See("Just look", "Move a hand above the phone and watch it appear"),
    Volume("Volume", "Hold a hand still above the phone to take hold, raise or lower it, then hold still to let go"),
    Light("Brightness", "Hold a hand still above the phone to take hold, raise or lower it, then hold still to let go"),
    Play("Play the air", "Raise and lower your hand: every height is a note")
}

/** "64%". */
internal fun percent(level: Double) = "${(level * 100).roundToInt()}%"
