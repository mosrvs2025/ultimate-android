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
    @Test fun asksAtTheTopOfEachHour() {
        val z = java.time.ZoneId.of("UTC"); val h = Hours.H; val five = Hours.of(t0, z); val start = five + 30 * m; val s = Shift(start, until = five + 6 * h)
        assertEquals("whole hours only", (1..5).map { five + it * h }, Hours.all(s, start, z)); assertNull(Hours.ask(s, start + m, Job.STARTERS, z, false))
        val six = five + h; val r = Hours.ask(s, six + 2000, Job.STARTERS, z, false)!!; assertEquals(listOf("Carts", "Sweeps", "Nothing"), r.choices.map { it.first }); assertTrue(r.text, r.text.endsWith("carts, sweeps or nothing?"))
        assertNull("once", Hours.ask(s.copy(said = setOf(r.key)), six + 9 * m, Job.STARTERS, z, false)); assertNull("shift over", Hours.ask(s, five + 6 * h + m, Job.STARTERS, z, false))
        // Answered twenty minutes late: it still counts from the top of the hour.
        var a = Hours.set(Hours.turn(s, six + 2000, z), six, "Sweeps", six + 20 * m); assertEquals("Sweeps", a.job); assertEquals(six, a.turns.last().from)
        assertNull("no pace question in an hour you answered", ShiftTalk.pick(a.walk(60, 20, 95), start + 80 * m, Job.STARTERS, emptyMap(), true, settled = true))
        // The next hour isn't taken for granted, unless it was planned.
        assertNull(Hours.turn(a, six + h + 2000, z).job); a = Hours.set(a, six + h, "Carts", six + 21 * m); assertEquals("not yet", "Sweeps", a.job); a = Hours.turn(a, six + h + 2000, z); assertEquals("Carts", a.job)
        val told = Hours.ask(a, six + h + 2000, Job.STARTERS, z, false)!!; assertTrue(told.text, "You have carts till" in told.text && told.choices.isEmpty())
        // A break in between stays where it was.
        val b = Hours.set(ShiftMath.on(Shift(six), "Break", six + 10 * m), six, "Carts", six + 30 * m); assertEquals(listOf("Carts", "Break", "Carts"), b.turns.map { it.job }); assertNull(Hours.set(b, six + h, "", six + h + m).job)
        assertEquals(six + h, Hours.named(s, (java.time.Instant.ofEpochMilli(six + h).atZone(z).hour + 11) % 12 + 1, start, z))
    }
    @Test fun usualHoursFindTheShift() {
        val z = java.time.ZoneId.of("UTC"); val day = java.time.LocalDate.of(2026, 1, 5); fun at(d: java.time.LocalDate, h: Int, mi: Int = 0) = d.atTime(h, mi).atZone(z).toInstant().toEpochMilli()
        val u = Usual(9 * 60 + 15, 14 * 60, setOf(1, 3)); assertEquals(at(day, 9, 15) to at(day, 14), u.around(at(day, 8), z)); assertNull("a Tuesday", u.around(at(day.plusDays(1), 10), z)); assertNull(u.around(at(day, 15), z)); assertEquals(at(day.plusDays(2), 9, 15), u.next(at(day, 10), z))
        val night = Usual(22 * 60, 6 * 60); assertEquals(at(day, 6), night.around(at(day, 2), z)!!.second); val s = Shifts(c, File(c.cacheDir, "u-${System.nanoTime()}.json")) { t0 }; s.usual = u; assertEquals(u, s.usual); s.usual = null; assertNull(s.usual)
    }
    @Test fun anHourAnsweredFromAButton() {
        val file = File(c.cacheDir, "h-${System.nanoTime()}.json"); val h = Hours.of(t0); val a = Shifts(c, file) { h + 3 * m }; a.begin(h - 30 * m); assertTrue(a.act("hour|$h|Sweeps")!!.startsWith("Sweeps till")); assertEquals("Sweeps", a.now.value!!.job)
        assertEquals(a.now.value, Shifts(c, file).now.value); assertEquals("Nothing this hour. Nice!", a.act("hour|$h|")); assertNull(a.now.value!!.job); a.on("Carts"); assertEquals("Carts", a.now.value!!.job)
    }
    @Test fun saidOutLoud() {
        val p = VoiceParser(emptyList()); fun w(x: String) = p.parse(x) as? Say.Work
        assertEquals("carts", w("I'm on carts")!!.job.lowercase()); assertEquals("sweeps", w("I'm on sweeps now")!!.job.lowercase()); assertEquals("break", w("i'm on break")!!.job); assertEquals("register", w("they put me on register")!!.job)
        assertEquals(WorkDo.Begin, w("start my shift")!!.what); assertEquals(WorkDo.Begin, w("clock me in")!!.what); assertEquals(WorkDo.Begin, w("I'm at work")!!.what); assertEquals(WorkDo.End, w("I'm off work")!!.what); assertEquals(WorkDo.End, w("clock out")!!.what); assertEquals(WorkDo.How, w("how's my shift going")!!.what); assertEquals(WorkDo.How, w("how many steps did I take at work")!!.what)
        val h = w("I have sweeps from 7 to 8")!!; assertEquals(WorkDo.Plan, h.what); assertEquals("sweeps" to (7 to 8), h.job to (h.from to h.to)); assertEquals(8 to 9, w("I'm on carts at 8")!!.let { it.from to it.to }); assertEquals(12 to 1, w("I got sweeps at 12")!!.let { it.from to it.to })
        for (x in listOf("I'm on my way", "I'm on it", "I'm driving", "take me to work", "stop", "I'm on vacation")) assertNull(x, w(x))
        assertEquals("Break", Job.match("my lunch break", Job.STARTERS)!!.name); assertNull(Job.match("the moon", Job.STARTERS))
    }
}
