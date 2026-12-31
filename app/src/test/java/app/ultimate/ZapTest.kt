package app.ultimate

import androidx.compose.ui.geometry.Offset
import app.ultimate.glow.ZapMath
import app.ultimate.glow.Zaps
import app.ultimate.orb.Play
import app.ultimate.orb.PlayTalk
import app.ultimate.orb.Temper
import app.ultimate.orb.Thump
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class ZapTest {
    @After fun clear() = Zaps.clear()
    @Test fun wallsAreLiveOnlyWhileItCharges() { assertTrue(ZapMath.live(true, true, true, 500f, 1f)); assertFalse(ZapMath.live(false, true, true, 5_000f, null)); assertFalse(ZapMath.live(true, false, true, 5_000f, null)); assertFalse(ZapMath.live(true, true, true, 100f, null))
        assertTrue(ZapMath.live(true, true, false, 2_000f, null)); assertFalse("not every time", ZapMath.live(true, true, false, 2_000f, 5f)); assertTrue(ZapMath.live(true, true, false, 2_000f, 30f)) }
    @Test fun tappingFastNeverStrobes() { repeat(40) { Zaps.strike(Offset(0f, 10f * it), 1f) }; assertTrue("only one is bright", Zaps.all.count { !it.soft } == 1); assertTrue(Zaps.all.size <= 6); assertTrue(1 / ZapMath.APART < 3f) }
    @Test fun aStrikeEnds() { assertEquals(1f, ZapMath.fade(0f), 0f); assertEquals(0f, ZapMath.fade(ZapMath.LIFE), 0f); assertEquals(0f, ZapMath.fade(-1f), 0f); assertTrue(ZapMath.reach(0.2f, 1f) > ZapMath.reach(0.05f, 1f)); assertEquals(0f, ZapMath.charge(99f), 0f) }
    @Test fun touchingHimTakesTheCharge() { assertEquals(0f, Zaps.left, 0f); Zaps.charge(Offset.Zero, 40f); assertTrue(Zaps.left > 0.9f); Zaps.drained(); assertEquals(0f, Zaps.left, 0f) }
    @Test fun heNoticesTheThirdTime() { assertFalse(ZapMath.onPurpose(listOf(1_000, 2_000), 3_000)); assertTrue(ZapMath.onPurpose(listOf(1_000, 2_000, 3_000), 3_000)); assertFalse(ZapMath.onPurpose(listOf(1_000, 2_000, 90_000), 90_000)) }
    @Test fun heHasSomethingToSay() { for (p in listOf(Play.Zapped, Play.ZapAgain, Play.Static, Play.Sparked)) for (t in Temper.entries) PlayTalk.all(p, t).let { assertTrue(it.size >= 4); it.forEach { l -> assertTrue(l, l.length < 60) } }; assertTrue(Thump.zap.lasts < 250) }
}
