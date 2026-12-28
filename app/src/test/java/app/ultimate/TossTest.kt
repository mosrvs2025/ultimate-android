package app.ultimate

import app.ultimate.inbox.News
import app.ultimate.inbox.Waiting
import app.ultimate.orb.Body
import app.ultimate.orb.Room
import app.ultimate.voice.SmallTalk
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class TossTest {
    private val room = Room(0f, 50f, 900f, 2000f)

    @Test fun thrownItStaysOnScreenBouncesAndComesToRestOnTheFloor() {
        for ((vx, vy) in listOf(9_000f to -6_000f, -20_000f to 3_000f, 0f to -30_000f, 4_000f to 0f)) for (fps in listOf(30, 60, 120)) {
            val b = Body(400f, 900f, 3f); b.throwIt(vx, vy); var t = 0f; var hits = 0
            while (!b.fly(room, 1f / fps)) { t += 1f / fps; if (b.knock > 0) hits++; assertTrue("$vx $vy left the screen", b.x in room.left..room.right && b.y in room.top..room.bottom); assertTrue("$vx,$vy at $fps never settles", t < 7f) }
            assertEquals(room.bottom, b.y, 1f); assertTrue("$vx $vy at $fps: $hits", hits >= 2)
        }
    }

    @Test fun onlyAHardThrowSplats() {
        fun hardest(vx: Float, vy: Float, tall: Float): Float { val b = Body(400f, 60f, 3f); b.throwIt(vx, vy); var k = 0f; val r = Room(0f, 50f, 900f, tall); repeat(1200) { if (!b.fly(r, 1 / 120f)) k = maxOf(k, b.knock) }; return k }
        assertTrue("falling down a whole Fold", hardest(0f, 0f, 2700f) < Body.SPLAT); assertTrue("an easy throw", hardest(5_000f, -2_000f, 2400f) < Body.SPLAT)
        assertTrue("as hard as you can", hardest(14_000f, -500f, 2400f) > Body.SPLAT)
        val b = Body(400f, 900f, 3f); b.throwIt(-14_000f, 0f); while (b.knock == 0f) b.fly(room, 1 / 120f); assertEquals(app.ultimate.orb.Wall.Left, b.wall)
    }

    @Test fun harderIsMorePointsAndOnlyTheHardestGoThrough() {
        val p = app.ultimate.orb.Power; val pts = listOf(1_300f, 2_600f, 5_000f, 8_500f, 10_000f).map(p::points); assertEquals(listOf(17, 68, 250, 723, 1_000), pts)
        assertEquals("wound up is double", 500, p.points(5_000f, 1f)); val slams = (13..150).map { p.slam(it * 100f) }; assertEquals("in order", slams.sortedBy { it.ordinal }, slams); assertEquals(5, slams.toSet().size); assertEquals(app.ultimate.orb.Power.Slam.Through, p.slam(3_500f, true))
        // Swung to the left, then thrown to the right: only the throw counts.
        val swung = (0..5).map { Triple(it * 10L, 500f - it * 40f, 0f) } + (1..5).map { Triple(50L + it * 10, 300f + it * 40f, 0f) }; assertEquals(4_000f, app.ultimate.orb.Body.flick(swung, app.ultimate.orb.Body.SNAP).first, 1f); assertTrue(app.ultimate.orb.Body.flick(swung).first < 500f)
        for (w in app.ultimate.orb.Wallness.entries) { assertFalse("only sticks, however hard", p.breaks(20_000f, 0.99f, w)); assertFalse(p.breaks(w.speed - 1, 1f, w)); assertTrue(p.breaks(w.speed, 1f, w)); assertTrue(w.speed > app.ultimate.orb.Body.SPLAT) }
    }

    /** Barely flicked, he bounces. To stick he has to be swung a bit first, or thrown harder than a hand does by accident. */
    @Test fun aQuickFlickOnlyBounces() {
        val p = app.ultimate.orb.Power; val hard = app.ultimate.orb.Wallness.Brick
        assertFalse(p.sticks(4_500f, 0f, 4_500f, hard)); assertFalse(p.sticks(6_000f, 0.2f, 4_500f, hard)); assertTrue(p.sticks(3_000f, 0.5f, 2_900f, hard)); assertTrue(p.sticks(7_500f, 0f, 4_500f, hard)); assertFalse("a slow hit", p.sticks(9_000f, 1f, 2_000f, hard))
        assertTrue(app.ultimate.orb.Wallness.entries.zipWithNext().all { (a, b) -> a.part < b.part && a.bare < b.bare })
    }

    @Test fun swingingWindsHimUpAndDraggingDoesNot() {
        val need = app.ultimate.orb.Wallness.Brick.swing; val w = app.ultimate.orb.Windup(2f); var most = 0f
        for (i in 0..200) most = maxOf(most, w.move(i * 10L, i * 10f, i * 4f, need)); assertTrue("straight across: $most", most < 0.01f)
        // Circles of 80 dp round, one in half a second.
        w.clear(); var full = -1; for (i in 0..400) { val a = i * 10 / 500f * 6.2832f; if (w.move(i * 10L, 160 * kotlin.math.cos(a), 160 * kotlin.math.sin(a), need) >= 1f && full < 0) full = i * 10 }; assertTrue("in $full ms", full in 1_500..3_000)
        assertEquals("time to aim", 1f, w.move(4_600L, 0f, 0f, need), 0f); assertTrue("not for ever", w.move(8_000L, 0f, 0f, need) < 0.1f)
    }

    @Test fun theMeterComesForAWindUpAndShowsThePoints() {
        val m = app.ultimate.orb.Meter(); fun run(s: Float) = repeat((s * 60).toInt()) { m.step(1 / 60f) }
        m.start(app.ultimate.orb.Wallness.Brick, 90); m.pull(900f); run(0.3f); assertEquals("moving it somewhere is no game", 0f, m.there, 0f)
        repeat(20) { m.pull(4_000f); m.step(1 / 60f) }; assertTrue(m.there > 0.9f); assertTrue(m.bar > 3_500f); val high = m.bar; run(0.6f); assertTrue("falls when your hand stops", m.bar < high / 2)
        m.release(6_000f); m.score(360, true); run(1f); assertTrue(m.there > 0.9f); assertEquals(360, m.points); assertEquals(6_000f, m.peak, 1f); run(2.5f); assertEquals("and goes again", 0f, m.there, 0f)
    }

    @Test fun aHoleOpensAndClosesAndThePiecesFlyIn() {
        for (w in app.ultimate.orb.Wall.entries) { val s = app.ultimate.orb.Smash(3f); s.burst(w, androidx.compose.ui.geometry.Offset(500f, 500f), 7)
            assertTrue("$w", s.shards.count { when (w) { app.ultimate.orb.Wall.Left -> it.vx > 0; app.ultimate.orb.Wall.Right -> it.vx < 0; app.ultimate.orb.Wall.Ceiling -> it.vy > 0; app.ultimate.orb.Wall.Floor -> it.vy < 0 } } > 18)
            repeat(100) { s.step(1 / 60f) }; assertTrue(s.shards.isEmpty()); assertEquals("open until told", 1, s.holes.size); s.close(); repeat(60) { s.step(1 / 60f) }; assertTrue(s.empty); assertTrue(app.ultimate.orb.Smash.back(w) != w) }
    }

    /** Thrown out on the right he is behind the glass, and comes in on the left, further on the way he was going. */
    @Test fun outOnOneSideIsInOnTheOther() {
        val w = 1080f; val h = 2400f; fun at(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x, y)
        val right = app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Right, at(w, 900f), 0f, w, h); assertEquals(at(0f, 900f), right.to); assertEquals(at(w, 900f), right.at(0f)); assertEquals(right.to, right.at(1f))
        assertEquals(w, app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Left, at(0f, 900f), 0f, w, h).to.x, 0f); assertEquals(0f, app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Floor, at(500f, h), 0f, w, h).to.y, 0f); assertEquals(h, app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Ceiling, at(500f, 0f), 0f, w, h).to.y, 0f)
        assertTrue("thrown up, in higher", app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Right, at(w, 900f), -0.6f, w, h).to.y < 800f); assertTrue("thrown down, in lower", app.ultimate.orb.Smash.behind(app.ultimate.orb.Wall.Right, at(w, 900f), 0.6f, w, h).to.y > 1_000f)
        for (o in app.ultimate.orb.Wall.entries) for (sl in listOf(Float.NaN, -9f, 0f, 9f)) for (i in 0..20) { val p = app.ultimate.orb.Smash.behind(o, at(w / 2, h / 2), sl, w, h).at(i / 20f); assertTrue("$o $sl $p", p.x in 0f..w && p.y in 0f..h) }
        assertEquals("the same as between two phones", app.ultimate.orb.Trip.through(app.ultimate.orb.Wall.Right), app.ultimate.orb.Smash.back(app.ultimate.orb.Wall.Right))
    }

    @Test fun whatFliesOffIsGoneSoon() {
        val g = app.ultimate.orb.Goo(180f, 3f); val at = androidx.compose.ui.geometry.Offset(0f, 400f)
        g.stick(app.ultimate.orb.Wall.Left, at, 3); g.spray(at, app.ultimate.orb.Wall.Left, 3); assertEquals(26, g.bits.size); assertTrue("away from the wall", g.bits.count { it.vx > 0 } > 22)
        repeat(90) { g.step(1 / 60f, 2_000f) {} }; assertTrue(g.bits.isEmpty())
    }

    @Test fun theTailGrowsWithSpeed() {
        fun long(v: Float): Float { val t = app.ultimate.orb.Tail(3f); var x = 0f; repeat(60) { x += v * 3 / 120; t.add(x, 100f, v, 1 / 120f) }; return t.beads().let { if (it.isEmpty()) 0f else (it.first().x - it.last().x) / 3f } }
        val l = listOf(60f, 700f, 1_500f, 2_600f, 4_500f).map(::long); assertEquals("none when it is slow", 0f, l[0], 0f); assertTrue("$l", l.zipWithNext().all { (a, b) -> b > a - 0.1f }); assertTrue("$l", l[1] in 20f..120f && l[4] in 220f..270f)
        val t = app.ultimate.orb.Tail(3f); repeat(30) { t.add(it * 30f, 0f, 1_200f, 1 / 120f) }; repeat(60) { t.add(870f, 0f, 0f, 1 / 120f) }; assertTrue("gone once it stops", t.beads().isEmpty())
    }

    @Test fun itDripsAndTheDropsReachTheFloor() {
        val m = app.ultimate.orb.SplatMath; val g = app.ultimate.orb.Goo(180f, 3f); var t = 0f; var let = 0; var landed = 0; var last = List(3) { 0f }
        g.stick(app.ultimate.orb.Wall.Left, androidx.compose.ui.geometry.Offset(0f, 400f), 3)
        while (t < m.HOLD) { val n = t + 1 / 60f; for (k in m.let(t, n)) { let++; g.fall(androidx.compose.ui.geometry.Offset(30f, 500f), 10f) }; g.step(1 / 60f, 2_000f) { landed++ }; t = n
            val now = List(3) { m.hang(it, t) }; now.forEach { assertTrue("$it", it in 0f..0.9f) }; if (let == 0) now.zip(last).forEach { (a, b) -> assertTrue("only longer until the first drop", a >= b - 0.001f) }; last = now }
        assertTrue("$let", let in 8..14); repeat(120) { g.step(1 / 60f, 2_000f) { landed++ } }; assertEquals(let, landed)
        g.pull(); repeat(200) { g.step(1 / 60f, 2_000f) {} }; assertTrue("nothing stays on the wall", g.empty)
    }

    @Test fun itHasSomethingElseToSayEachTime() {
        val talk = app.ultimate.orb.PlayTalk; for (p in app.ultimate.orb.Play.entries) { val last = ArrayList<String>(); repeat(40) { val s = talk.line(p, 1, last); assertTrue("$s again", last.isEmpty() || s != last.last()); assertTrue(s, s.length < 60); last += s }; assertEquals("uses them all", talk.all(p).toSet(), last.toSet()) }
        assertTrue(talk.line(app.ultimate.orb.Play.Threw, 5, emptyList()).startsWith("Five")); assertTrue("the first ones always", (1..3).all { talk.speaks(app.ultimate.orb.Play.Threw, it) }); assertFalse(talk.speaks(app.ultimate.orb.Play.Threw, 4)); assertTrue(talk.speaks(app.ultimate.orb.Play.Splat, 2))
    }

    @Test fun theSpringArrivesWithoutExplodingEvenOnSlowFrames() {
        for (dt in listOf(1 / 120f, 1 / 60f, 0.2f)) { val b = Body(0f, 0f, 3f); var n = 0; while (!b.follow(800f, 1500f, dt, 190f, 20f)) { assertTrue(++n < 600); assertTrue(abs(b.x) < 1000 && abs(b.y) < 1900) }; assertEquals(800f, b.x, 0f); assertEquals(0f, b.vx, 0f) }
    }

    @Test fun itKeepsUpWithAFinger() {
        val b = Body(0f, 0f, 3f); var f = 0f; repeat(120) { f += 1500f / 120; b.follow(f, 0f, 1 / 120f, 1_100f, 44f) }
        assertTrue("trails by ${f - b.x}", f - b.x in 5f..75f)
    }

    @Test fun aFlickIsMeasuredAtTheEnd() {
        assertEquals(2_000f, Body.flick((0..20).map { Triple(it * 10L, it * 20f, 0f) }).first, 1f)
        // Moved fast, then held still before letting go: put down, not thrown.
        assertEquals(0f, Body.flick((0..10).map { Triple(it * 10L, it * 50f, 0f) } + (11..30).map { Triple(it * 10L, 500f, 0f) }).first, 0f)
        assertEquals(0f to 0f, Body.flick(emptyList()))
    }

    private fun w(k: String, pkg: String, at: Long) = Waiting(k, pkg, pkg.uppercase(), "t$k", "x", at)
    @Test fun theNumberCountsWhatIsWaitingAndNew() {
        val all = listOf(w("1", "a", 10), w("2", "b", 20), w("3", "a", 30), w("4", "c", 5))
        assertEquals(2, News.fresh(all, 15)); val g = News.groups(all, 15)
        assertEquals(listOf("a", "b", "c"), g.map { it.pkg }); assertEquals(listOf(1, 1, 0), g.map { it.fresh }); assertEquals("3", g[0].items[0].key)
        assertEquals("2 new from 2 apps", News.headline(g)); assertEquals("1 new from B", News.headline(News.groups(listOf(all[1]), 0))); assertEquals("Nothing new", News.headline(News.groups(all, 99))); assertEquals("All clear", News.headline(emptyList()))
    }

    @Test fun smallTalkIsAnsweredAndRequestsAreLeftAlone() {
        assertEquals("Yes, I can hear you", SmallTalk.answer("Can you hear what I'm saying?")!!.first); assertEquals("Yes, I can hear you", SmallTalk.answer("Hey Alfie, can you hear me")!!.first)
        assertTrue(SmallTalk.answer("What's your name?")!!.first.contains("Alfie")); assertNotNull(SmallTalk.answer("Alfie")); assertNotNull(SmallTalk.answer("so what can you do"))
        for (q in listOf("Can you hear the ocean in this song", "help me find my car", "what is the capital of France", "nice restaurants near me", "did you call mom", "")) assertNull(q, SmallTalk.answer(q))
    }
}
