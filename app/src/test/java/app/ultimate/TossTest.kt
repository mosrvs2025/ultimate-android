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

    @Test fun theHardestThrowsComeAtYou() {
        val g = app.ultimate.orb.GlassMath; assertTrue(g.atYou(6_000f, 1)); assertFalse("any other throw", (0..9).any { g.atYou(2_000f, it) }); assertEquals("every third hard one", listOf(3, 6, 9), (1..9).filter { g.atYou(3_500f, it) })
        val size = List(11) { g.near(it / 10f, 0.2f) }; assertEquals(0.2f, size.first(), 0.001f); assertEquals(1f, size.last(), 0.001f)
        val grew = size.zipWithNext { a, b -> b - a }; assertTrue("faster and faster: $grew", grew.zipWithNext().all { (a, b) -> b > a && a > 0 })
        val far = (0..200).maxOf { g.reach(it / 100f) }; assertTrue("$far", far in 1.02f..1.2f)
        for (s in 0..200) { for (a in g.arms(s)) assertTrue("an arm stays in its window", (0.8f + a.long * far + a.end) * g.BODY < 0.5f); assertEquals(9, g.arms(s).size) }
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
        assertTrue(talk.line(app.ultimate.orb.Play.Threw, 5, emptyList()).startsWith("Five")); assertFalse(talk.speaks(app.ultimate.orb.Play.Threw, 2)); assertTrue(talk.speaks(app.ultimate.orb.Play.Splat, 2))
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
