package app.ultimate

import app.ultimate.air.*
import app.ultimate.echo.GestureModel
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Made-up hands and made-up knocks: this shows the parts fit together, not how well a real wrist feels a real finger. */
class FingerTapsTest {
    private val rnd = Random(5)
    private fun hand(lift: Map<Finger, Float> = emptyMap(), turn: Double = 0.0, size: Float = 0.2f): List<Pair<Float, Float>> {
        val p = Array(21) { 0f to 0f }; p[0] = 0f to 0f
        Finger.entries.forEachIndexed { i, f -> val x = (i - 2) * 0.28f; val k = f.ordinal * 4 + 1; for (j in 0..3) p[k + j] = x to 1f; val up = lift[f] ?: 0f; val base = when (f) { Finger.Thumb -> 2; else -> f.ordinal * 4 + 1 }; p[base] = x to 1f; p[f.ordinal * 4 + 4] = x to 1.4f + up }
        val c = kotlin.math.cos(turn).toFloat(); val s = sin(turn).toFloat(); return p.map { (x, y) -> 0.5f + size * (x * c - y * s) + rnd.nextGaussian().toFloat() * 0.001f to 0.5f + size * (x * s + y * c) + rnd.nextGaussian().toFloat() * 0.001f }
    }
    private fun lifted(t: Long, down: Long) = when { t < down - 300 || t > down -> 0f; t < down - 150 -> (t - down + 300) / 150f * 0.4f; else -> (down - t) / 150f * 0.4f }

    @Test fun theCameraNamesTheFingerThatCameDown() {
        for (turn in listOf(0.0, 1.2, 3.0)) { val eye = TapEye(); val got = ArrayList<TapEye.Tap>()
            for (t in 0L..7_000L step 33) { val lift = Finger.entries.associateWith { f -> lifted(t, 1_500L + f.ordinal * 1_000) }.let { m -> val lead = m.maxBy { it.value }; m.mapValues { (f, v) -> if (v == 0f && kotlin.math.abs(f.ordinal - lead.key.ordinal) == 1) lead.value * 0.5f else v } }; eye.feed(hand(lift, turn), t)?.let { got += it } }
            assertEquals(Finger.entries.toList(), got.map { it.finger }); got.forEachIndexed { i, g -> assertTrue("${g.at}", g.at in 1_400L + i * 1_000..1_540L + i * 1_000) } }
    }
    @Test fun aHandThatOnlyMovesIsNoTap() { val eye = TapEye(); for (t in 0L..5_000L step 33) assertNull(eye.feed(hand(turn = t / 2500.0, size = 0.2f + t / 50_000f), t)) }

    /** Each finger shakes the wrist its own way. */
    private fun wrist(t: Long, taps: List<Pair<Long, Finger?>>, hard: Float = 1f): WristCalibration.Sample {
        val v = FloatArray(6) { (rnd.nextGaussian() * if (it < 3) 0.04 else 0.01).toFloat() }; v[0] += (0.5 * sin(t / 900.0)).toFloat()
        for ((at, f) in taps) { val d = t - at; if (d !in 0..250) continue; val i = f?.ordinal ?: 9; val hz = 12.0 + i * 5; val fade = exp(-d / (40.0 + i * 6)) * hard
            v[0] += (fade * sin(2 * PI * hz * d / 1000) * (2.2 - i * 0.4)).toFloat(); v[1] += (fade * sin(2 * PI * hz * d / 1000 + 1) * (0.5 + i * 0.35)).toFloat(); v[2] += (fade * 2.5 * sin(2 * PI * hz * d / 1000 + 0.6)).toFloat(); v[3] += (fade * 0.3 * (i - 2) * sin(2 * PI * 9 * d / 1000)).toFloat() }
        return WristCalibration.Sample(t, v[0], v[1], v[2], v[3], v[4], v[5]).let { WristCalibration.Sample(t, v[3], v[4], v[5], v[0], v[1], v[2]) }
    }

    @Test fun afterTheLessonTheWatchKnowsTheFingerByItself() {
        val shift = 640L; val order = List(60) { Finger.entries[rnd.nextInt(5)] }; var at = 1_500L; val taps = order.map { f -> (at to f).also { at += 700 + rnd.nextInt(500) } }
        val lesson = TapLesson(); val knocks = Knocks(); var i = 0
        for (t in 0L..at + 2_000 step 10) { knocks.feed(wrist(t + shift, taps.map { it.first + shift to it.second }))?.let { k -> knocks.print(k.at)?.let { lesson.felt(k, it) } }
            // The camera is late, and not always by as much.
            while (i < taps.size && taps[i].first + 200 < t) { lesson.saw(TapEye.Tap(taps[i].second, taps[i].first + 15 + rnd.nextInt(40), 0.4f)); i++ }; lesson.settle(t + shift) }
        assertTrue("${lesson.ahead}", lesson.ahead!! in shift - 80..shift + 40); assertTrue("${lesson.takes.size} of 60", lesson.takes.size >= 54)
        val (right, of) = lesson.score()!!; assertTrue("$right of $of", right * 10 >= of * 9)
        val model = GestureModel(lesson.samples); val alone = Knocks(); var good = 0; val test = List(40) { 1_500L + it * 900L to Finger.entries[it % 5] }
        for (t in 0L..40_000L step 10) alone.feed(wrist(t, test, 0.7f))?.let { k -> val f = test.minBy { kotlin.math.abs(it.first - k.at) }; if (Finger.of(model.predict(alone.print(k.at)!!)?.label) == f.second) good++ }
        assertTrue("$good of 40", good >= 36)
    }
    @Test fun movingTheArmIsNoKnock() { val k = Knocks(); var n = 0; for (t in 0L..20_000L step 10) { val s = wrist(t, emptyList()); if (k.feed(WristCalibration.Sample(t, sin(t / 200.0).toFloat() * 3, s.gy, s.gz, s.ax + 4 * sin(t / 250.0).toFloat(), s.ay, s.az)) != null) n++ }; assertEquals(0, n) }
    @Test fun withoutAgreementNothingIsLearned() { val l = TapLesson(); repeat(12) { l.saw(TapEye.Tap(Finger.Index, 1_000L * it, 0.4f)); l.felt(Knocks.Knock(1_000L * it + rnd.nextInt(900), 1f), FloatArray(72)) }; assertTrue(l.takes.size <= 4) }

    /** A whole lesson, as the screen runs it: taps the camera misses, then moving about, then the watch alone. */
    @Test fun aWholeLessonAndThenTheWatchAlone() {
        val shift = 420L; val c = TapCourse(); val order = ArrayList<Finger>(); repeat(16) { order += Finger.entries }; var at = 1_500L
        val taps = order.map { f -> (at to f).also { at += 700 + rnd.nextInt(400) } }; val bumps = List(24) { at + 2_000 + it * 800L }; val k = Knocks(1_200); var i = 0
        val all = taps.map { it.first + shift to it.second as Finger? } + bumps.map { it + shift to null }; assertEquals(Finger.Thumb, c.next)
        for (t in 0L..bumps.last() + 2_000 step 5) { val near = all.filter { t + shift - it.first in 0..250 }
            k.feed(wrist(t + shift, near))?.let { n -> k.print(n.at)?.let { c.felt(n.at, it) } }
            while (i < taps.size && taps[i].first + 120 < t) { if (i % 9 != 4) c.saw(TapEye.Tap(taps[i].second, taps[i].first + rnd.nextInt(30), 0.4f)); i++ } }
        assertEquals(TapCourse.Stage.Done, c.stage); val v = c.view(); assertTrue("${v.result}", v.result!!.size == 5 && v.result!!.values.all { it.first * 10 >= it.second * 8 })
        // Over to the watch as text, and from there on its own.
        val m = TapWire.readModel(TapWire.model(c.model!!))!!; assertEquals(5, m.fingers.size); assertTrue(TapWire.model(m).length < 60_000)
        val alone = Knocks(1_200); val twice = TapTwice(); val did = ArrayList<Finger>(); val test = Finger.entries.flatMapIndexed { n, f -> listOf(1_000L + n * 2_000 to f as Finger?, 1_350L + n * 2_000 to f) } + List(6) { 12_000L + it * 400 to null }
        for (t in 0L..16_000L step 5) alone.feed(wrist(t, test.filter { t - it.first in 0..250 }))?.let { n -> alone.print(n.at)?.let { x -> twice.feed(m.which(x), n.at)?.let { did += it } } }
        assertTrue("$did", did.size >= 4 && did == did.sortedBy { it.ordinal } && did.distinct().size == did.size)
    }
    @Test fun fingersLeftOutAreNotAskedFor() {
        val c = TapCourse(); c.skip(Finger.Thumb); assertEquals(Finger.Index, c.next); assertFalse(c.tooFew); Finger.entries.forEach { c.skip(it) }; assertTrue(c.tooFew); assertEquals(TapCourse.Stage.Taps, c.stage); assertNull(c.model)
    }
    @Test fun aFingerItMixesUpDoesNothing() {
        fun x(a: Float) = FloatArray(6) { a + rnd.nextGaussian().toFloat() * 0.1f }
        val m = TapModel(List(10) { "tap_index" to x(0f) } + List(10) { "tap_middle" to x(5f) } + List(10) { "none" to x(-5f) }); assertEquals(Finger.Index, m.which(x(0f))); assertNull(m.which(x(-5f))); assertEquals(10 to 10, m.tried()[Finger.Middle])
        val less = m.only(setOf(Finger.Index)); assertEquals(listOf(Finger.Index), less.fingers); assertNull(less.which(x(5f))); assertNull(TapModel(emptyList()).which(x(0f)))
    }
    @Test fun oneTapDoesNothingTwoOfTheSameDo() {
        val t = TapTwice(); assertNull(t.feed(Finger.Index, 1_000)); assertNull(t.feed(Finger.Middle, 1_300)); assertEquals(Finger.Middle, t.feed(Finger.Middle, 1_600)); assertNull(t.feed(Finger.Middle, 1_900))
        assertNull(t.feed(Finger.Ring, 3_000)); assertNull(t.feed(null, 3_200)); assertNull(t.feed(Finger.Ring, 3_400)); assertNull(t.feed(Finger.Ring, 5_000))
    }
    @Test fun whatTheySayToEachOtherSurvivesTheTrip() {
        val x = FloatArray(72) { (it - 36) / 7f }; val k = TapWire.readKnock(TapWire.knock(1_795_000_000_123, x, 104.7f))!!; assertEquals(1_795_000_000_123, k.at); assertEquals(104, k.rate); assertArrayEquals(x, k.x, 0.001f)
        assertNull(TapWire.readKnock("taps:knock:x:1:%%")); assertNull(TapWire.readKnock("taps:open")); assertEquals(Finger.Ring, TapWire.readDid(TapWire.did(Finger.Ring))); assertNull(TapWire.readDid("taps:did:toe")); assertEquals(Finger.Thumb, TapWire.readSaw(TapWire.saw(Finger.Thumb)))
        assertTrue(TapWire.readModel(TapWire.model(TapModel(emptyList())))!!.fingers.isEmpty()); assertNull(TapWire.readModel("taps:model:tap_index,!!")); assertNull(TapWire.readModel("wand:on"))
    }
}
