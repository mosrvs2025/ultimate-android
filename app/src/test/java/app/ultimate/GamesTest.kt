package app.ultimate

import app.ultimate.play.Bowling
import app.ultimate.play.Disc
import app.ultimate.play.Game
import app.ultimate.play.GameMath
import app.ultimate.play.GameTalk
import app.ultimate.play.Hit
import app.ultimate.play.Hoops
import app.ultimate.play.Pool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class GamesTest {
    private fun Game.run(s: Float): List<Hit> { hits.clear(); repeat((s * 60).toInt()) { step(1 / 60f) }; return hits.toList() }

    @Test fun aBumpKeepsTheMomentum() {
        val a = Disc(0f, 0f, 10f); val b = Disc(19f, 0f, 10f); a.vx = 300f; GameMath.bump(a, b); assertEquals(300f, a.vx + b.vx, 0.1f); assertTrue(b.vx > 280f)
        val x = Disc(0f, 0f, 10f); val y = Disc(12f, 0f, 10f); GameMath.bump(x, y); assertTrue("apart again", hypot(y.x - x.x, y.y - x.y) >= 19.99f)
    }

    @Test fun bowlingIsCountedAsEverywhere() {
        assertEquals(300, GameMath.bowling(List(12) { 10 })); assertEquals(90, GameMath.bowling(List(10) { listOf(9, 0) }.flatten())); assertEquals(150, GameMath.bowling(List(21) { 5 })); assertEquals(150, GameMath.bowling(List(7) { 10 }, 5)); assertEquals(0, GameMath.bowling(emptyList(), 5))
    }

    @Test fun poolBreaksAndNothingLeavesTheTable() {
        for ((w, h) in listOf(330f to 600f, 480f to 700f)) { val g = Pool(w, h, 10); assertTrue(g.ready); val (far, hit) = g.aim(0f, -1f); assertTrue(hit != null && far > 50f); g.shoot(0f, -9_000f); assertFalse(g.ready)
            assertTrue(Hit.Knock in g.run(0.8f)); g.run(20f); assertTrue("it stops", g.ready || g.over); assertTrue("they went everywhere", g.all.count { it.out || it.y < h * 0.25f || it.x < w * 0.25f || it.x > w * 0.75f } > 3)
            for (d in g.all + g.ball) assertTrue(d.x in 0f..w && d.y in 0f..h); assertTrue(g.shots >= 1) }
    }

    @Test fun poolIsOverWhenTheTableIsClearAndFallingInCostsAShot() {
        val g = Pool(330f, 600f, 1); val b = g.all[0]; b.put(60f, 60f); g.ball.put(120f, 120f); g.shoot(-500f, -500f); val hits = g.run(12f); assertTrue("$hits", Hit.Down in hits && Hit.Over in hits); assertTrue(g.over)
        val s = Pool(330f, 600f, 3); s.ball.put(60f, 60f); s.shoot(-500f, -500f); assertTrue(Hit.Scratch in s.run(8f)); assertEquals(2, s.shots); assertTrue(s.ready); assertFalse(s.ball.out); assertTrue(s.ball.y > 300f)
    }

    @Test fun aStraightFlickScoresAndAWildOneMisses() {
        val g = Hoops(360f, 640f, 8); g.shoot(0f, -2_000f); val hits = g.run(2f); assertTrue("$hits", Hit.Swish in hits); assertEquals(3, g.points); assertEquals(1, g.lit.count { it }); assertTrue(g.ready)
        g.shoot(-1_900f, -2_000f); assertTrue(Hit.Miss in g.run(3f)); assertEquals(3, g.points); g.shoot(0f, 900f); assertTrue("down isn't a throw", g.ready)
        g.run(45f); assertTrue(g.over); assertFalse(g.ready); val soft = Hoops(360f, 640f, 8); soft.shoot(0f, -300f); assertTrue("soft gets there too", Hit.Swish in soft.run(2f))
    }

    @Test fun bowlingRollsFiveFrames() {
        val g = Bowling(360f, 640f, 6); g.shoot(20f, -2_500f); val hits = g.run(8f); assertTrue("$hits", Hit.Knock in hits); assertEquals(1, g.rolls.size); assertTrue("some fall: ${g.rolls}", g.rolls[0] >= 5)
        val bad = Bowling(360f, 640f, 6); bad.shoot(-1_500f, -900f); assertTrue(Hit.Gutter in bad.run(8f)); assertEquals(listOf(0), bad.rolls); assertEquals(10, bad.all.count { !it.out })
        var n = 0; while (!g.over && n++ < 14) { assertTrue(g.ready); g.shoot((n % 5 - 2) * 40f, -2_200f); g.run(8f) }; assertTrue("over after $n", g.over); assertTrue(g.rolls.size in 5..12); assertTrue(g.score in 10..150)
    }

    @Test fun heHasSomethingToSay() { for (h in Hit.entries) GameTalk.all(h).forEach { assertTrue(it, it.length < 60) }; repeat(20) { val a = GameTalk.say(Hit.Down); assertTrue(a != GameTalk.say(Hit.Down)) } }
}
