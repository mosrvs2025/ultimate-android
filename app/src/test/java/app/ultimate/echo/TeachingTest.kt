package app.ultimate.echo

import app.ultimate.air.AirGestures
import app.ultimate.air.HandPose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is kept while teaching Echo, and that its score is what it really guessed. */
class TeachingTest {
    /** 0.7 seconds of a hand coming ([to] smaller than [from]) or going, or of nothing. */
    private fun play(h: SonarHistory, at: Long, from: Float?, to: Float = 0f, seed: Int = 1): Long { val r = java.util.Random(seed.toLong())
        for (i in 0..16) { val k = i / 16f; val range = from?.let { it + (to - it) * k + 0.01f * r.nextFloat() }
            h.add(at + i * 43L, SonarFeatures.frame(range?.toDouble() ?: Double.NaN, if (range == null) Double.NaN else (to - from!!) / 0.7, if (range == null) 1.0 else 20.0, null, FloatArray(280) { b -> if (range != null && kotlin.math.abs(b * 0.00357f - range) < 0.05f) 20f else r.nextFloat() * 2 })) }
        return at + 16 * 43L }

    @Test fun itKeepsWhatItHeardAndSaysWhenItDidNot() {
        val h = SonarHistory(); val t = Teaching(h, null)
        assertEquals(Teaching.Outcome.Starting, t.take("push", 1_000)); assertEquals(Teaching.Outcome.Unheard, t.take("push", play(h, 2_000, null))); assertTrue(t.takes.isEmpty())
        assertEquals(Teaching.Outcome.Kept, t.take("push", play(h, 10_000, 0.5f, 0.15f))); assertEquals(1, t.of("push").size); assertTrue(t.of("push")[0].picture.size >= 12)
        assertNull("nothing to guess from yet", t.of("push")[0].guess); assertNull(t.score("push")); t.undo("push"); assertTrue(t.takes.isEmpty())
    }

    @Test fun itGuessesBeforeItIsTold() {
        val h = SonarHistory(); val t = Teaching(h, null); var at = 0L
        repeat(6) { i -> at += 10_000; t.take("push", play(h, at, 0.5f, 0.15f, i)) }; repeat(6) { i -> at += 10_000; t.take("pull", play(h, at, 0.15f, 0.5f, 50 + i)) }
        assertTrue("the first pull can't be known", t.of("pull")[0].guess == null); val (right, of) = t.score("pull")!!; assertEquals(5, of); assertTrue("learned: $right", right in 2..5); assertTrue(t.of("pull").last().right)
        repeat(9) { at += 10_000; t.rest(play(h, at, null, seed = it), 4) }; assertEquals(16, t.samples.size); t.drop("push"); assertEquals(10, t.samples.size)
        assertEquals("the last 5 right by sound alone", learningWords(t, "pull").takeLast(12), "$right of the last 5 right".takeLast(12))
    }

    @Test fun whatToTeachNext() {
        fun m(vararg n: Pair<String, Int>) = GestureModel(n.flatMap { (l, c) -> List(c) { GestureModel.Sample(l, FloatArray(4) { i -> i + c.toFloat() }) } })
        assertEquals(LearnedNames.DEFAULT, Teaching.next(null)); assertEquals(listOf("swipe_left", "swipe_up"), Teaching.next(m("swipe_left" to 6, "pull" to 76, "swipe_up" to 3))); assertEquals(LearnedNames.DEFAULT, Teaching.next(m("pull" to 76)))
        val s = m("a" to 5, "b" to 5).shares(FloatArray(4) { it + 5f }); assertEquals(1f, s.values.sum(), 0.01f)
    }

    /** While a swipe left is being taught, only that counts, and a hand that also comes closer doesn't use it up. */
    @Test fun onlyTheOneBeingTaughtCounts() {
        fun hand(x: Float, size: Float, t: Long) = HandPose(List(21) { i -> x + (if (i == 17) size else if (i == 5) 0f else size / 2) to 0.5f }, null, 0f, t)
        fun run(wanting: String?, to: Float): List<String> { val d = AirGestures(mirrored = true); d.wanting = wanting; return (0..14).mapNotNull { i -> val k = i / 14f; val t = 1_000L + i * 33; d.feed(hand(0.3f + (to - 0.3f) * k, 0.1f + 0.05f * k, t), t)?.kind } }
        assertEquals(listOf("swipe_left"), run("swipe_left", 0.6f)); assertTrue("the way back is no swipe left", run("swipe_left", 0.0f).isEmpty()); assertEquals("a push is still a push when nothing is asked for", listOf("push"), run(null, 0.32f)); assertTrue(run("swipe_left", 0.32f).isEmpty())
    }
}
