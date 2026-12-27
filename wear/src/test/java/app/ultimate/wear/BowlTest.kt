package app.ultimate.wear

import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Neck
import app.ultimate.orb.Topper
import app.ultimate.orb.Wall
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BowlTest {
    private fun Bowl.run(ax: Float, ay: Float, seconds: Float): Boolean { var s = false; repeat((seconds * 60).toInt()) { s = step(ax, ay, 1 / 60f); if (s) return true }; return s }

    @Test fun heFallsToTheSideThatIsDownAndLiesStill() {
        val b = Bowl(80f); assertTrue(b.run(0f, Bowl.G, 12f)); assertEquals(80f, b.y, 1f); assertEquals(0f, b.x, 2f)
        assertTrue(b.run(-Bowl.G, 0f, 20f)); assertTrue("he rolled to the left: ${b.x}", b.x < -70f)
    }
    @Test fun aFlatWatchPullsHimNowhere() { assertEquals(0f to 0f, Bowl.pull(0.3f, 0.4f)); val b = Bowl(80f); assertTrue(b.run(0f, 0f, 1f)); assertEquals(0f, hypot(b.x, b.y), 0.01f) }
    @Test fun downIsDown() { val (x, y) = Bowl.pull(0f, 9.81f); assertEquals(0f, x, 0.01f); assertEquals(Bowl.G, y, 1f); assertTrue("right side down", Bowl.pull(-9.81f, 0f).first > 0f) }
    @Test fun heNeverLeavesTheRoomByHimself() { val b = Bowl(80f); b.throwIt(9_000f, -7_000f); repeat(600) { b.step(400f, 900f, 0.05f); assertTrue(hypot(b.x, b.y) <= 80.01f) } }
    @Test fun onlyAHardThrowGoesThrough() {
        val fall = Bowl(80f).apply { put(0f, -80f) }; var most = 0f; repeat(120) { fall.step(0f, Bowl.G, 1 / 60f); most = maxOf(most, fall.knock) }; assertTrue("a fall gave $most", most < Bowl.THROUGH)
        val t = Bowl(80f); t.throwIt(1_900f, 0f); most = 0f; repeat(20) { t.step(0f, 0f, 1 / 60f); most = maxOf(most, t.knock) }; assertTrue("a throw gave $most", most > Bowl.THROUGH)
    }
    @Test fun heComesOutWhereHeLeft() { assertEquals(Wall.Right, Bowl.side(80f, 5f, 80f).first); assertEquals(Wall.Ceiling, Bowl.side(5f, -80f, 80f).first); assertEquals(0.1f, Bowl.side(0f, -80f, 80f).second, 0.001f) }
    @Test fun aLittleWindingIsALittleHop() { assertTrue(Bowl.wound(0.2f) < Bowl.THROUGH); assertTrue(Bowl.wound(-3f) > Bowl.THROUGH) }
    @Test fun heIsWhoThePhoneSaysHeIs() {
        val m = Alfie.parse("alfie:me:Bot:Galaxy,Wizard,None,Cloak,Hype:Max")!!; assertEquals(BuddyLook.Bot, m.look); assertEquals(Topper.Wizard, m.style.top); assertEquals(Neck.Cloak, m.style.neck); assertEquals("Max", m.name)
        assertEquals("a:b", Alfie.parse("alfie:me:New:x:a:b")!!.name); assertEquals(BuddyLook.Dots, Alfie.parse("alfie:me:New:x:y")!!.look); assertNull(Alfie.parse("alfie:me:Bot")); assertFalse(Alfie.open)
    }
}
