package app.ultimate.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FxTest {
    private val box = Rect(100f, 200f, 900f, 1000f); private val into = Rect(700f, 1800f, 780f, 1840f)
    private fun lamp(t: Float, to: Rect = into) = FloatArray(5 * 9 * 2).also { FxMath.lamp(box, to, t, 4, 8, it) }

    @Test fun theLampStartsAsItIsAndEndsInTheTarget() {
        val a = lamp(0f); assertEquals(100f, a[0], 0.01f); assertEquals(200f, a[1], 0.01f); assertEquals(900f, a[88], 0.01f); assertEquals(1000f, a[89], 0.01f)
        val z = lamp(1f); for (i in z.indices step 2) { assertTrue(z[i] in 699.9f..780.1f); assertTrue(z[i + 1] in 1799.9f..1840.1f) }
    }

    @Test fun theNearEdgeGoesFirstWhicheverSideTheTargetIs() {
        val m = lamp(0.4f); val top = m[1] - 200f; val bottom = m[89] - 1000f; assertTrue("$top $bottom", bottom > top + 50)
        val up = lamp(0.4f, Rect(100f, 0f, 200f, 40f)); assertTrue(200f - up[1] > 1000f - up[89] + 10)
        for (t in listOf(0.2f, 0.5f, 0.8f)) lamp(t).let { k -> for (r in 1..8) assertTrue("rows never cross", k[r * 10 + 1] >= k[(r - 1) * 10 + 1] - 0.5f) }
    }

    @Test fun piecesStartWholeAndFallAway() {
        val mid = Offset(500f, 600f); val c = Offset(520f, 610f)
        assertEquals(c, FxMath.shard(c, mid, box, 0f, 3)); assertTrue(FxMath.shard(c, mid, box, 1f, 3).y > c.y + 400f); assertTrue(FxMath.shard(c, mid, box, 0.5f, 3) != FxMath.shard(c, mid, box, 0.5f, 4))
    }

    @Test fun cubeFacesMeetAtTheEdge() { assertEquals(0f, FxMath.cube(0f).first, 0f); assertEquals(90f to 0f, FxMath.cube(1f)); assertEquals(-90f to 1f, FxMath.cube(-1f)); assertEquals(90f to 0f, FxMath.cube(3f)) }

    @Test fun jellyLagsWobblesAndComesToRest() {
        val j = Jelly(); j.carry(120f, 0f, 0f, 0f)
        assertEquals("held where the finger is", 0f, j.x[0], 0f); assertTrue(j.x.last() < -100f)
        var over = false; var frames = 0
        while (j.step(1 / 60f)) { frames++; if (j.x.last() > 2f) over = true; assertTrue(j.x.all { abs(it) < 200f }); assertTrue("never stops", frames < 240) }
        assertTrue("it swings past", over); assertTrue("not a twitch", frames > 15); assertTrue(j.x.all { it == 0f }); assertFalse(j.step(0.016f))
    }

    @Test fun jellyStaysTogetherOnASlowPhone() { val j = Jelly(); repeat(30) { j.carry(60f, -40f, 0.5f, 0.5f); j.step(0.2f); assertTrue(j.x.all { it.isFinite() && abs(it) < 2_000f }) }; var n = 0; while (j.step(0.05f)) assertTrue(++n < 200) }

    @Test fun choicesAreKept() {
        for (e in listOf(Effects.Calm, Effects.Fun, Effects.Wild, Effects(water = false, pages = PageTurn.Cards, goodbye = Goodbye.Shatter))) assertEquals(e, Effects.decode(e.encode()))
        assertEquals("saved before there was a main switch", Effects(water = false), Effects.decode("false,true,Cube,Lamp")); assertEquals(Effects.Calm, Effects.Wild.copy(on = false).now); assertEquals(Effects.Wild.copy(on = false), Effects.decode(Effects.Wild.copy(on = false).encode()))
        assertNull(Effects.decode("")); assertNull(Effects.decode("true,true,Cube,Explode"))
        val s = LauncherSettings(effects = Effects.Wild); val x = SettingsCodec.extras(s); assertEquals(s, SettingsCodec.withExtras(LauncherSettings()) { x[it] })
        assertEquals(Goodbye.Lamp, Goodbye.Burn.possible(32)); assertEquals(Goodbye.Burn, Goodbye.Burn.possible(33)); assertEquals(Goodbye.Shatter, Goodbye.Shatter.possible(29))
    }

    @Test fun waterForgetsTheOldestDrop() { val w = Water(); repeat(6) { w.drop(Offset(it.toFloat(), 0f)) }; assertEquals(listOf(2f, 3f, 4f, 5f), w.drops.map { it.at.x }) }

    @Test fun `an icon goes home whole, and turns when its place moves`() {
        val box = androidx.compose.ui.geometry.Rect(400f, 1000f, 680f, 1280f); val a = androidx.compose.ui.geometry.Rect(900f, 2300f, 1000f, 2400f); val b = androidx.compose.ui.geometry.Rect(200f, 2300f, 300f, 2400f)
        for (t in listOf(0.1f, 0.3f)) assertEquals("it waits in the middle", box.center, FxMath.flight(box, a, t).at)
        for (i in 0..100) { val f = FxMath.flight(box, a, i / 100f); assertTrue("not a banana", f.along in 1f..1.25f); assertTrue(f.size in 99f..281f); assertTrue(f.at.x in 539f..951f) }
        val end = FxMath.flight(box, a, 1f); assertEquals(a.center.x, end.at.x, 0.5f); assertEquals(a.center.y, end.at.y, 0.5f); assertEquals(100f, end.size, 0.5f)
        var place: androidx.compose.ui.geometry.Rect? = a; val g = Ghost(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888), box, box, Goodbye.Lamp, true) { place }
        g.t = 0.5f; g.heading(); place = b; g.t = 0.55f; val turning = g.heading().center.x; assertTrue("$turning", turning in 260f..940f); repeat(25) { g.heading() }; assertEquals(b.center.x, g.heading().center.x, 1f); place = null; assertFalse(g.lands); assertEquals(b.center.x, g.heading().center.x, 1f)
    }
}
