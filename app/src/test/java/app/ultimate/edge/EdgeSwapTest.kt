package app.ultimate.edge

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.battery.ChargeSpan
import app.ultimate.battery.ScreenEvent
import app.ultimate.tune.BatterySample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Taking over from One Hand Operation +: its swipes, whether it is still there, and the battery before and since. */
@RunWith(RobolectricTestRunner::class)
class EdgeSwapTest {
    private val h = 3_600_000L
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun EdgeSettings.at(e: Edge, d: Direction, v: Variant, z: Zone = Zone.TOP) = actionFor(Slot(e, z, d, v)).action

    @Test fun itsSwipesInOneTapAndTheOtherSideStays() {
        val own = EdgeSettings(allZonesSame = false).with(Slot(Edge.LEFT, Zone.TOP, Direction.STRAIGHT, Variant.SHORT), SlotAction(EdgeAction.Home)).with(Slot(Edge.RIGHT, Zone.TOP, Direction.STRAIGHT, Variant.SHORT), SlotAction(EdgeAction.Home))
        assertFalse(own.isLikeSamsung(Edge.RIGHT)); val s = own.likeSamsung(Edge.RIGHT); assertTrue(s.isLikeSamsung(Edge.RIGHT)); assertFalse(s.isLikeSamsung(Edge.LEFT))
        assertEquals(EdgeAction.None, s.at(Edge.RIGHT, Direction.STRAIGHT, Variant.SHORT)); assertEquals(EdgeAction.Flashlight, s.at(Edge.RIGHT, Direction.DIAGONAL_UP, Variant.SHORT)); assertEquals(EdgeAction.RecordScreen, s.at(Edge.RIGHT, Direction.DIAGONAL_DOWN, Variant.SHORT))
        assertEquals(EdgeAction.QuickTools, s.at(Edge.RIGHT, Direction.STRAIGHT, Variant.HOLD)); assertEquals(EdgeAction.AppDrawer, s.at(Edge.RIGHT, Direction.DIAGONAL_UP, Variant.HOLD)); assertEquals(EdgeAction.RecentList, s.at(Edge.RIGHT, Direction.DIAGONAL_DOWN, Variant.HOLD))
        assertEquals(EdgeAction.Home, s.at(Edge.LEFT, Direction.STRAIGHT, Variant.SHORT)); assertEquals(s, EdgeSettings.decode(EdgeSettings.encode(s)))
        assertFalse("one change and it is yours again", s.with(Slot(Edge.RIGHT, Zone.TOP, Direction.STRAIGHT, Variant.SHORT), SlotAction(EdgeAction.Back)).isLikeSamsung(Edge.RIGHT))
        assertTrue(EdgeSettings(rightOn = false).likeSamsung(Edge.RIGHT).rightOn)
    }

    @Test fun theHandleGoesAnywhereAtAnyLength() {
        for (l in 0..20) for (c in 0..20) { val z = ZoneSplit().placed(l / 20f, c / 20f)
            assertTrue("$l $c $z", z.start >= 0f && z.end <= 1.0001f && z.start < z.topEnd && z.topEnd < z.bottomStart && z.bottomStart < z.end); assertEquals("$l $c", maxOf(0.2f, l / 20f), z.length, 0.002f)
            assertEquals(z, z.sane()) }
        assertEquals(0.15f, ZoneSplit().placed(0.7f, 0.5f).start, 0.001f)
    }

    /** Two days: awake for the first quarter of every four hours, at [on] percent an hour then and [off] in between. */
    private fun life(on: Float, off: Float, from: Long = 0): Pair<List<BatterySample>, List<ScreenEvent>> {
        val s = ArrayList<BatterySample>(); val e = ArrayList<ScreenEvent>(); var left = 100.0
        for (half in 0..40) { val t = from + half * h / 2; val lit = half % 8 < 2
            if (half % 8 == 0) e += ScreenEvent(t, true); if (half % 8 == 2) e += ScreenEvent(t, false)
            s += BatterySample(t, Math.round(left).toInt(), false, boot = 1); left -= (if (lit) on else off) / 2 }
        return s to e
    }

    @Test fun theTwoPacesAreTakenApart() {
        val (s, e) = life(10f, 1f); val p = SwapMath.pace(s, emptyList(), e, 0, 20 * h)
        assertEquals(10f, p.on!!, 0.6f); assertEquals(1f, p.off!!, 0.4f); assertEquals(5f, p.onH, 0.1f); assertEquals(15f, p.offH, 0.1f)
        val blind = SwapMath.pace(s, emptyList(), null, 0, 20 * h); assertNull(blind.on); assertNull(blind.off); assertEquals(3.25f, blind.all!!, 0.2f); assertEquals(20f, blind.hours, 0.1f)
        // Charging in the middle is left out, and a history that starts late isn't taken for a lit screen.
        assertEquals(10f, SwapMath.pace(s, listOf(ChargeSpan(9 * h, 10 * h)), e, 0, 20 * h).on!!, 0.8f)
        val late = SwapMath.pace(s, emptyList(), e.filter { it.atMs >= 8 * h }, 0, 20 * h); assertEquals(3f, late.onH, 0.1f); assertEquals(10f, late.on!!, 0.9f); assertEquals(20f, late.hours, 0.1f)
        assertNull(SwapMath.pace(emptyList(), emptyList(), e, 0, h).all); assertEquals(p, Pace.decode(p.encode())); assertEquals(blind, Pace.decode(blind.encode())); assertNull(Pace.decode("what"))
    }

    @Test fun itOnlySaysWhatWasMeasured() {
        val was = Pace(12f, 1f, 4f, 9f, 40f)
        val v = SwapMath.verdict(was, Pace(9f, 1f, 3f, 5f, 20f)); assertEquals(SwapMath.Verdict.Better, v.verdict); assertEquals("Saving 3% an hour with the screen on", v.title); assertEquals("That's about 2 h 47 min more screen time from a full battery.", v.more)
        assertEquals(SwapMath.Verdict.Same, SwapMath.verdict(was, was.copy(on = 11.2f)).verdict); assertEquals(SwapMath.Verdict.Worse, SwapMath.verdict(was, was.copy(on = 15f)).verdict)
        val wait = SwapMath.verdict(was, was.copy(on = 5f, onH = 1.5f)); assertEquals(SwapMath.Verdict.Wait, wait.verdict); assertEquals("1.5 of 3 hours with the screen on so far. Just use your phone.", wait.more)
        assertEquals("No before to compare with", SwapMath.verdict(Pace(12f, 1f, 4f, 1f, 2f), was).title)
        assertEquals("Saving 1% an hour", SwapMath.verdict(Pace(null, null, 4f, 0f, 0f, 30f), Pace(null, null, 3f, 0f, 0f, 20f)).title)
    }

    @Test fun itFollowsTheOldAppAndKeepsTheBefore() {
        val c = app; val pm = shadowOf(c.packageManager); val now = System.currentTimeMillis(); EdgeSwap.again(c)
        assertEquals("never had it, nothing to show", SwapStage.Never, EdgeSwap.view(c, now).stage)
        fun put(on: Boolean) = pm.installPackage(PackageInfo().apply { packageName = EdgeBatteryCheck.ONE_HAND; applicationInfo = ApplicationInfo().apply { packageName = EdgeBatteryCheck.ONE_HAND; enabled = on } })
        put(true); assertEquals(SwapStage.There, EdgeSwap.view(c, now).stage)
        EdgeSwap.asked(c, true); assertEquals(SwapStage.Asked, EdgeSwap.view(c, now).stage); EdgeSwap.asked(c, false); assertEquals(SwapStage.There, EdgeSwap.view(c, now).stage)
        EdgeSwap.off(c, now); val off = EdgeSwap.view(c, now + h); assertEquals(SwapStage.Off, off.stage); assertNotNull(off.was); assertEquals(now, off.sinceMs)
        pm.removePackage(EdgeBatteryCheck.ONE_HAND); val gone = EdgeSwap.view(c, now + 2 * h); assertEquals(SwapStage.Gone, gone.stage); assertEquals("still counted from when it was switched off", now, gone.sinceMs)
        put(true); assertEquals("installed again starts over", SwapStage.There, EdgeSwap.view(c, now + 3 * h).stage)
        pm.removePackage(EdgeBatteryCheck.ONE_HAND); val again = EdgeSwap.view(c, now + 4 * h); assertEquals(SwapStage.Gone, again.stage); assertEquals(now + 4 * h, again.sinceMs); EdgeSwap.again(c)
    }
}
