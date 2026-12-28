package app.ultimate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.ultimate.orb.*
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Trying new things together: which comes next, what is kept, and what the report says. */
@RunWith(AndroidJUnit4::class)
class TriesTest {
    private val a = Trial("a", "Thing A", "orb", listOf("Do a"), "Good?"); private val b = Trial("b", "Thing B", "watch", listOf("Do b"), "Good?"); private val c = Trial("c", "Thing C", "orb", listOf("Do c"), "Good?")
    private val all = listOf(a, b, c); private val tools = setOf("orb", "watch")
    private fun ids(s: TryState, t: Set<String> = tools, l: List<Trial> = all) = Tries.open(s, t, l).map { it.id }

    @Test fun `one at a time, in order, and only what this edition has`() {
        assertEquals(listOf("a", "b", "c"), ids(TryState())); assertEquals(listOf("a", "c"), ids(TryState(), setOf("orb")))
        assertEquals(listOf("b", "c"), ids(Tries.answer(TryState(), "a", Verdict.Works, "3.78.0", 1)))
        // Put off goes to the end, and the one put off first comes back first.
        val l = Tries.later(Tries.later(TryState(), "a"), "b"); assertEquals(listOf("c", "a", "b"), ids(l)); assertEquals(listOf("b", "c", "a"), ids(Tries.start(l, "b")).sortedBy { listOf("b", "c", "a").indexOf(it) })
    }

    @Test fun `it only counts as seen while it is being tried`() {
        assertFalse(Tries.happened(TryState(), "a").seen); assertFalse(Tries.happened(Tries.start(TryState(), "b"), "a").seen)
        val s = Tries.answer(Tries.happened(Tries.start(TryState(), "a"), "a"), "a", Verdict.No, "3.78.0", 1); assertTrue(s.answers["a"]!!.seen); assertNull(s.now); assertFalse(s.seen)
        // An answer about something else leaves the one being tried alone.
        val o = Tries.answer(Tries.start(TryState(), "a"), "b", Verdict.Works, "3.78.0", 1); assertEquals("a", o.now); assertFalse(o.answers["b"]!!.seen)
    }

    @Test fun `what did not work is asked again once it changed`() {
        val s = Tries.answer(Tries.answer(TryState(), "a", Verdict.No, "3.78.0", 1), "b", Verdict.Works, "3.78.0", 1); val changed = listOf(a.copy(changed = "3.79.0"), b.copy(changed = "3.79.0"), c)
        assertEquals(listOf("c"), ids(s)); assertEquals(listOf("a", "c"), ids(s, l = changed)); assertEquals(listOf("c"), ids(Tries.answer(s, "a", Verdict.No, "3.79.0", 2), l = changed))
    }

    @Test fun `it comes back the way it was kept`() {
        val s = Tries.later(Tries.note(Tries.answer(Tries.start(TryState(), "a"), "b", Verdict.Partly, "3.78.0", 7), "b", "Twice\tthen\nnothing"), "c")
        assertEquals("Twice then nothing", Tries.read(Tries.write(s)).answers["b"]!!.note); assertEquals(s.copy(answers = s.answers.mapValues { it.value.copy(note = "Twice then nothing") }), Tries.read(Tries.write(s)))
        assertEquals(TryState(), Tries.read(emptyMap())); assertEquals(TryState(), Tries.read(mapOf("answers" to "nonsense\nb\tMaybe\t1\t2\ttrue\t")))
    }

    @Test fun `the report says what went wrong first, and what was never seen to run`() {
        var s = Tries.answer(Tries.happened(Tries.start(TryState(), "a"), "a"), "a", Verdict.Works, "3.78.0", 1); s = Tries.note(Tries.answer(s, "b", Verdict.No, "3.78.0", 2), "b", "Nothing happened")
        assertEquals("Tried on Test phone, Android 16, Ultimate+ 3.79.0\n\n- Thing B: did not work (in 3.78.0), and the app never saw it run. \"Nothing happened\"\n- Thing A: works (in 3.78.0)\n\nNot tried yet: Thing C", Tries.report(s, tools, "Test phone", "16", "Ultimate+", "3.79.0", all))
    }

    @Test fun `everything on the list is known to happen`() {
        val fresh = Fresh.all.associateBy { it.id }; Tries.all.forEach { t -> assertTrue(t.id, t.id in fresh); assertEquals(t.id, fresh[t.id]!!.tool, t.tool); assertTrue(t.id, t.steps.size in 2..3) }
        assertEquals(Tries.all.size, Tries.all.map { it.id }.toSet().size)
    }

    @Test fun `using the thing marks it on the phone`() {
        val x = ApplicationProvider.getApplicationContext<Context>(); Tries.clear(x); val t = Tries.of("whisper")!!
        Tries.start(x, t); Fresh.did(x, "feel"); assertFalse(Tries.state(x).value!!.seen); Fresh.did(x, "whisper"); assertTrue(Tries.state(x).value!!.seen)
        // Even when it was done long before.
        Tries.start(x, t); assertFalse(Tries.state(x).value!!.seen); Fresh.did(x, "whisper"); assertTrue(Tries.state(x).value!!.seen)
        Tries.answer(x, "whisper", Verdict.Works); assertNull(Tries.state(x).value!!.now); Tries.clear(x)
    }

    @Test fun `asking what to try`() {
        val p = VoiceParser(emptyList()); listOf("What should I try?", "Try it with me", "test the new features with me", "What haven't I tried yet?").forEach { assertEquals(it, Say.Try, p.parse(it)) }
        listOf("try Spotify", "what's new?", "what should I eat").forEach { assertNotEquals(it, Say.Try, p.parse(it)) }
    }
}
