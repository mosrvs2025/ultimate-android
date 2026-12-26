package app.ultimate.echo

import androidx.compose.runtime.mutableStateListOf
import kotlin.math.ln

/**
 * One go at teaching Echo. The camera says when a gesture was done; what is kept is the sound around it. Before each new example is added Echo has to
 * guess it by its sound alone from what it had until then, so how well it is learning is measured, not promised.
 */
class Teaching(private val history: SonarHistory, private val known: GestureModel?) {
    /** An example: what it sounded like ([picture]: for each moment how much moved at each distance, near first), and what Echo thought it was. */
    data class Take(val label: String, val sample: GestureModel.Sample, val picture: List<FloatArray>, val guess: String?) { val right get() = guess == label }
    enum class Outcome { Kept, /** The camera saw it, but no sound of a hand came with it. */ Unheard, /** Too little sound so far. */ Starting }

    val takes = mutableStateListOf<Take>()
    private val quiet = ArrayList<GestureModel.Sample>()
    val samples: List<GestureModel.Sample> get() = takes.map { it.sample } + quiet
    fun of(label: String) = takes.filter { it.label == label }

    /** The camera saw [label] just now; [now] is a moment later, when its sound is in. */
    fun take(label: String, now: Long): Outcome {
        val frames = history.span(now); val x = history.window(now) ?: return Outcome.Starting
        if (!heard(frames)) return Outcome.Unheard
        // Judged against the other gestures it knew already, and what this go has taught it so far.
        val before = known?.samples.orEmpty() + samples; val guess = if (before.any { it.label == label }) GestureModel(before).predict(x)?.label else null
        takes += Take(label, GestureModel.Sample(label, x), frames.map { f -> FloatArray(SonarFeatures.BINS) { f[5 + it] } }, guess); return Outcome.Kept
    }
    /** Nothing in particular is going on. At most [most] of these. */
    fun rest(now: Long, most: Int) { if (quiet.size < most) history.window(now)?.let { quiet += GestureModel.Sample(GestureModel.NONE, it) } }
    fun undo(label: String) { takes.indexOfLast { it.label == label }.takeIf { it >= 0 }?.let { takes.removeAt(it) } }
    fun drop(label: String) { takes.removeAll { it.label == label } }
    /** How many of its last guesses were right, and how many there were. Null before it could guess. */
    fun score(label: String, last: Int = 5): Pair<Int, Int>? = of(label).filter { it.guess != null }.takeLast(last).takeIf { it.isNotEmpty() }?.let { g -> g.count { it.right } to g.size }

    companion object {
        /** A hand was in it: something was tracked, or some distance changed well more than it usually does. */
        fun heard(frames: List<FloatArray>) = frames.any { f -> f[0] > 0.5f || (0 until SonarFeatures.BINS).any { f[5 + it] > LOUD } }
        private val LOUD = ln(1 + 4f)
        /** Which gestures to teach next: the ones it knows, but not well enough yet. Else the usual four. */
        fun next(known: GestureModel?): List<String> = LearnedNames.TEACHABLE.map { it.first }.filter { known != null && known.count(it) in 1 until GestureBrain.MIN_PER_GESTURE }.ifEmpty { LearnedNames.DEFAULT }
    }
}
