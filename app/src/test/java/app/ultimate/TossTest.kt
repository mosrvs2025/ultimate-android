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
