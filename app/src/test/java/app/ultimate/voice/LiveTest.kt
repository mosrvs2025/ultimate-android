package app.ultimate.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveTest {
    private fun told(whole: String, step: Int, final: String = whole): List<String> { val a = Aloud(); val l = ArrayList<String>(); for (n in step..whole.length step step) l += a.grown(whole.take(n)); return l + a.rest(final) }

    @Test fun everySentenceOnceInOrder() {
        val t = "You slept about 6.5 hours. That is less than usual! Dr. Lee would say go to bed early.\nWant a reminder?"
        for (step in listOf(1, 3, 7, 40, 500)) assertEquals("by $step", listOf("You slept about 6.5 hours.", "That is less than usual!", "Dr. Lee would say go to bed early.", "Want a reminder?"), told(t, step))
    }
    @Test fun theFirstOneDoesNotWaitForTheRest() { val a = Aloud(); assertTrue(a.grown("Good morning to you").isEmpty()); assertFalse(a.began); assertEquals(listOf("Good morning to you."), a.grown("Good morning to you. It is")); assertTrue(a.began) }
    @Test fun tidiedAtTheEnd() { assertEquals(listOf("It is a cat.", "It looks happy."), told("It is  a cat. It looks", 1, "It is a cat. It looks happy.").map { it.replace("  ", " ") }) }
    @Test fun notForever() { val s = "This is one more sentence. "; val a = Aloud(100); val first = a.grown(s.repeat(6)); assertTrue(first.isNotEmpty()); assertTrue(a.rest(s.repeat(40)).isEmpty()) }

    /** His own voice coming back at about [his], and you at [you] for [ms]. */
    private fun cuts(his: Float, you: Float, ms: Int): Boolean {
        val c = CutIn(); val r = java.util.Random(4); var got = false
        fun him() = his - 10f * r.nextFloat() * r.nextFloat() - if (r.nextInt(6) == 0) 20f else 0f
        repeat(100) { if (c.hear(him(), 50)) return true }
        repeat(ms / 50) { got = c.hear(maxOf(him(), you - 5f * r.nextFloat()), 50) || got }
        return got
    }
    @Test fun heDoesNotHearHimself() { for (his in listOf(-60f, -45f, -30f, -18f)) assertFalse("$his", cuts(his, -90f, 5_000)) }
    @Test fun norAfterAPauseToThink() {
        val c = CutIn(); val r = java.util.Random(4); var got = false
        repeat(60) { c.hear(-32f - 9f * r.nextFloat(), 50) }; repeat(160) { got = c.hear(-72f, 50) || got }; repeat(60) { got = c.hear(-32f - 9f * r.nextFloat(), 50) || got }
        assertFalse(got)
    }
    @Test fun youCutIn() { assertTrue(cuts(-50f, -28f, 700)); assertTrue(cuts(-34f, -16f, 700)); assertTrue("through earbuds", cuts(-75f, -38f, 700)) }
    @Test fun aCoughIsNotTalking() { assertFalse(cuts(-50f, -15f, 150)) }

    @Test fun whatIsAboutThePicture() {
        for (t in listOf("What is this?", "what's that", "how many carts are there", "Read this for me", "is it safe to eat", "what color is the car", "and what about the one on the left", "does this match my shirt", "Alfie, what do you see?", "which one is bigger, this or that")) assertTrue(t, Seeing.about(t))
        for (t in listOf("what song is this", "what time is it", "how did I sleep", "is it raining", "call mom", "open YouTube", "play it louder", "set a timer for ten minutes", "how are you", "who messaged me", "tell me a joke")) assertFalse(t, Seeing.about(t))
    }
    @Test fun askedToLook() { for (t in listOf("look at this", "Can you look at this?", "What do you see?", "let me show you something")) assertTrue(t, Seeing.starts(t)); for (t in listOf("look up pizza", "what is this", "see my calendar")) assertFalse(t, Seeing.starts(t)) }
}
