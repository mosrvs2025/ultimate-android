package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.shift.*
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import app.ultimate.voice.WorkDo
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ShiftTest {
    private val m = ShiftMath.MIN; private val t0 = 1_700_000_000_000L
    private val c = ApplicationProvider.getApplicationContext<android.app.Application>()
    /** [n] minutes of [pace] steps from minute [at]. */
    private fun Shift.walk(at: Int, n: Int, pace: Int) = ShiftMath.add(this, start + at * m, start + (at + n) * m - 1, n * pace)

    @Test fun stepsLandInTheirMinutesAndNoneAreLost() {
        var s = Shift(t0); s = ShiftMath.add(s, t0, t0 + 5 * m - 1, 503); assertEquals(503, s.steps); assertEquals(5, s.minutes.size)
        s = ShiftMath.add(s, t0 + 7 * m, t0 + 7 * m + 10, 40); assertEquals(543, s.steps); assertEquals(40, ShiftMath.steps(s, t0 + 6 * m, t0 + 8 * m))
        // Half of these were before work began.
        assertEquals(50, ShiftMath.add(Shift(t0), t0 - 10 * m, t0 + 10 * m, 100).steps); assertEquals(0, ShiftMath.add(Shift(t0), t0 - 10 * m, t0 - m, 100).steps)
    }
    @Test fun eachJobGetsItsOwn() {
        var s = Shift(t0); s = ShiftMath.on(s, "Carts", t0 + 10 * m); s = s.walk(10, 30, 90); s = ShiftMath.on(s, "Break", t0 + 40 * m); val now = t0 + 60 * m
        val by = ShiftMath.byJob(s, now).toMap(); assertEquals(2700, by["Carts"]!!.steps); assertEquals(30 * m, by["Carts"]!!.to); assertEquals(20 * m, by["Break"]!!.to); assertEquals(s.steps, ShiftMath.spans(s, now).sumOf { it.steps })
        assertEquals(mapOf("carts" to 90f, "break" to 0f), ShiftMath.learned(listOf(s.copy(end = now)), now))
        // Said later than it began: what came before is put right.
        assertEquals("Sweeps", ShiftMath.on(s, "Sweeps", t0 + 5 * m).let { assertEquals(1, it.turns.size); it.job })
    }
    @Test fun asksWhenYouSpeedUpOnceInAWhile() {
        val s = Shift(t0).walk(0, 20, 5).walk(20, 12, 95); val now = t0 + 32 * m
        val r = ShiftTalk.pick(s, now, Job.STARTERS, emptyMap(), true)!!; assertTrue(r.text, r.text.contains("Are you on Carts?")); assertEquals(listOf("Carts", "Sweeps", "Just busy"), r.choices.map { it.first }); assertTrue(r.asks)
        // The answer counts from when the walking began, not from when it was asked.
        val at = r.choices[0].second.split('|')[1].toLong(); assertTrue("${(at - t0) / m}", (at - t0) / m in 15..23)
        assertNull("just asked", ShiftTalk.pick(s.copy(askedAt = now - 5 * m), now, Job.STARTERS, emptyMap(), true)); assertNull("said already", ShiftTalk.pick(ShiftMath.on(s, "Carts", t0 + 19 * m), now, Job.STARTERS, emptyMap(), true))
        assertNull("a calm spell", ShiftTalk.pick(Shift(t0).walk(0, 32, 20), now, Job.STARTERS, emptyMap(), true))
        // Your own pace beats the first idea.
        assertEquals("Sweeps", ShiftMath.guess(95f, Job.STARTERS, mapOf("sweeps" to 96f, "carts" to 60f))!!.name)
    }
    @Test fun asksAboutABreakAndTellsMilestones() {
        val s = ShiftMath.on(Shift(t0), "Carts", t0).walk(0, 30, 90).walk(30, 15, 0); val r = ShiftTalk.pick(s, t0 + 45 * m, Job.STARTERS, emptyMap(), true)!!; assertEquals(listOf("On a break", "Still on Carts"), r.choices.map { it.first })
        val k = ShiftMath.on(Shift(t0), "Carts", t0).walk(0, 60, 90); val five = ShiftTalk.pick(k, t0 + 60 * m, Job.STARTERS, emptyMap(), true)!!; assertEquals("5,000 steps this shift! That's around 2.2 mi.", five.text); assertNull(ShiftTalk.pick(k.copy(said = setOf(five.key)), t0 + 60 * m, Job.STARTERS, emptyMap(), true))
        val last = Shift(t0, until = t0 + 8 * 60 * m).walk(0, 10, 10); assertEquals("Last hour! 100 steps so far.", ShiftTalk.pick(last, t0 + 7 * 60 * m + m, Job.STARTERS, emptyMap(), true)!!.text)
    }
    @Test fun beginsAndEndsOnlyWhenItKnows() {
        val f = t0; val to = t0 + 8 * 60 * m; val now = t0 + 5 * m; fun d(s: Shift?, here: Boolean?, away: Long? = null, at: Long = now, from: Long? = f, no: Boolean = false) = ShiftSensing.decide(at, s, here, away, from, if (from == null) null else to, no)
        assertEquals(ShiftSensing.Do.Begin, d(null, true)); assertEquals("can't tell where", ShiftSensing.Do.AskBegin, d(null, null)); assertNull("not there", d(null, false)); assertNull("said no", d(null, true, no = true)); assertEquals("a day off, but there", ShiftSensing.Do.AskBegin, d(null, true, from = null)); assertNull(d(null, null, from = null))
        val s = Shift(t0, until = to); assertNull(d(s, true)); assertNull("just stepped out", d(s, false, now - 3 * m)); assertEquals(ShiftSensing.Do.End, d(s, false, now - 13 * m)); assertEquals(ShiftSensing.Do.AskEnd, d(s, null, at = to + 11 * m)); assertNull("still there", d(s, true, at = to + 11 * m)); assertNull(d(s.copy(said = setOf("over")), null, at = to + 11 * m)); assertEquals(ShiftSensing.Do.End, d(s, null, at = t0 + 17 * 60 * m))
    }
    @Test fun theStartCanMoveAndStepsKeepTheirTime() {
        val s = ShiftMath.on(Shift(t0), "Carts", t0 + 10 * m).walk(10, 5, 80); val now = t0 + 60 * m; val e = ShiftMath.startAt(s, t0 - 5 * m, now); assertEquals(t0 - 5 * m, e.start); assertEquals(400, ShiftMath.steps(e, t0 + 10 * m, t0 + 15 * m)); assertEquals(s.minutes, ShiftMath.startAt(e, t0, now).minutes)
        assertEquals(320, ShiftMath.startAt(s, t0 + 11 * m, now).steps)
    }
    @Test fun keptOnThePhoneAndButtonsWork() {
        val file = File(c.cacheDir, "shifts-${System.nanoTime()}.json"); var now = t0; val a = Shifts(c, file) { now }
        assertEquals("Carts, got it", a.act("job|0|Carts")); now += 60 * m; a.change { it.walk(0, 30, 90) }; assertEquals("Enjoy your break!", a.act("job|0|Break")); assertEquals("Break", a.now.value!!.job)
        val again = Shifts(c, file) { now }; assertEquals(a.now.value, again.now.value); now += 30 * m
        val said = again.act("end")!!; assertTrue(said, said.startsWith("Done! 1 h 30 min, 2,700 steps") && said.contains("Mostly Carts.")); assertNull(again.now.value); assertEquals(2700, Shifts(c, file) { now }.past.value.single().steps)
        again.begin(); now += 2 * m; again.finish(); assertEquals("a slip isn't kept", 1, again.past.value.size)
        val p = again.past.value[0]; again.remove(p); assertTrue(again.past.value.isEmpty()); again.restore(p); assertEquals(1, again.past.value.size)
        assertEquals("Carts", again.addJob("cart")!!.name); assertEquals("Recovery", again.addJob("recovery")!!.name); assertEquals("Break", again.jobs.value.last().name)
        file.writeText("not json"); assertNull(Shifts(c, file).now.value); assertTrue(file.parentFile!!.list()!!.any { it.startsWith(file.name + ".unreadable") })
    }
    @Test fun saidOutLoud() {
        val p = VoiceParser(emptyList()); fun w(x: String) = p.parse(x) as? Say.Work
        assertEquals("carts", w("I'm on carts")!!.job.lowercase()); assertEquals("sweeps", w("I'm on sweeps now")!!.job.lowercase()); assertEquals("break", w("i'm on break")!!.job); assertEquals("register", w("they put me on register")!!.job)
        assertEquals(WorkDo.Begin, w("start my shift")!!.what); assertEquals(WorkDo.Begin, w("clock me in")!!.what); assertEquals(WorkDo.Begin, w("I'm at work")!!.what); assertEquals(WorkDo.End, w("I'm off work")!!.what); assertEquals(WorkDo.End, w("clock out")!!.what); assertEquals(WorkDo.How, w("how's my shift going")!!.what); assertEquals(WorkDo.How, w("how many steps did I take at work")!!.what)
        for (x in listOf("I'm on my way", "I'm on it", "I'm driving", "take me to work", "stop", "I'm on vacation")) assertNull(x, w(x))
        assertEquals("Break", Job.match("my lunch break", Job.STARTERS)!!.name); assertNull(Job.match("the moon", Job.STARTERS))
    }
}
