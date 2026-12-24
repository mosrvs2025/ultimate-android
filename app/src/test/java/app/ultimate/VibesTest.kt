package app.ultimate

import android.app.Application
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.ultimate.glow.*
import app.ultimate.orb.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(application = Application::class, sdk = [34])
class VibesTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun eachMarkOnceForEachTimeItRunsDown() {
        val w = LowWatch(53); val told = listOf(52, 51, 50, 51, 50, 49, 30, 20, 21, 20, 10, 6, 5, 4).mapNotNull { w.seen(it, false) }
        assertEquals(listOf(50, 20, 10, 5), told)
        assertNull(w.seen(12, true)); assertNull(w.seen(12, false)); assertEquals(10, w.seen(9, false))
        // Off for the night: only the lowest one it went past.
        assertEquals(20, LowWatch(80).seen(14, false)); assertNull(LowWatch(40).seen(40, false))
    }

    @Test fun lightSinksToWhereTheBatteryIsAndNeverStrobes() {
        val t = DrainMath.LOW; assertEquals(1f, DrainMath.line(0f, 0.2f, t), 0f); assertEquals(0.2f, DrainMath.line(t, 0.2f, t), 0.001f)
        val line = (0..100).map { DrainMath.line(it * t / 100, 0.5f, t) }; assertTrue(line.zipWithNext().all { (a, b) -> b <= a })
        val a = (0..(t * 100).toInt()).map { DrainMath.strength(it / 100f, t) }; assertTrue(a.all { it in 0f..1f }); assertEquals(0f, a.last(), 0.02f)
        val dips = (1 until a.size - 1).filter { a[it] < a[it - 1] && a[it] <= a[it + 1] && a[it] > 0f }; assertEquals("$dips", 2, dips.size); assertTrue(dips[1] - dips[0] > 34)
        assertEquals(1f, GlowMath.lit(0.3f, 50), 0.001f); assertTrue(GlowMath.lit(0.7f, 50) < 0.3f); assertEquals(1f, GlowMath.lit(0.96f, 100), 0.05f)
    }
    @Test fun thePowerGoesDownNotUp() {
        val s = GlowBuzz.down(); assertEquals(0, s.first().toInt()); val q = s.size / 4; assertTrue(GlowBuzz.loudest(s.copyOfRange(0, q)) > 4_000)
        assertTrue(GlowBuzz.loudest(s.copyOfRange(s.size - 200, s.size)) < 300); assertTrue(GlowBuzz.loudest(s.copyOfRange(3 * q, 4 * q)) < GlowBuzz.loudest(s.copyOfRange(0, q)))
        assertTrue(GlowBuzz.feel(true).second.let { v -> v.all { it in 0..255 } && v.last() == 0 && v.any { it > 0 } })
    }

    @Test fun saysWhatFitsAndDoesNotRepeatItself() {
        fun of(m: Moment, l: Int, h: Int = 14, again: Boolean = false) = VibeTalk.of(m, l, h, again)
        assertEquals(VibeTalk.On.PlugLow, of(Moment.Plug(), 9)); assertEquals(VibeTalk.On.Plug, of(Moment.Plug(), 45)); assertEquals(VibeTalk.On.PlugHigh, of(Moment.Plug(), 90)); assertEquals(VibeTalk.On.PlugNight, of(Moment.Plug(), 45, 23))
        assertEquals(VibeTalk.On.PlugWireless, of(Moment.Plug(true), 45)); assertEquals(VibeTalk.On.PlugAgain, of(Moment.Plug(), 45, again = true)); assertNull(of(Moment.Unplug, 45, again = true))
        assertEquals(VibeTalk.On.UnplugEarly, of(Moment.Unplug, 45)); assertEquals(VibeTalk.On.UnplugFull, of(Moment.Unplug, 95)); assertEquals(VibeTalk.On.Last, of(Moment.Low(5), 5)); assertEquals(VibeTalk.On.WifiOff, of(Moment.Link(Net.Mobile), 60))
        for (o in VibeTalk.On.entries) { val last = ArrayList<String>(); repeat(o.lines.size) { last += VibeTalk.line(o, last) }; assertEquals("$o", o.lines.size, last.toSet().size); assertNotEquals(last.last(), VibeTalk.line(o, last)); assertTrue(o.lines.all { it.length < 60 }) }
    }

    @Test fun itsLifeIsTheBattery() {
        assertEquals(1f, Pep(80).vigor, 0f); assertEquals(1f, Pep(null).vigor, 0f); assertEquals(1f, Pep(8, true).vigor, 0f); assertEquals(0f, Pep(5).vigor, 0f)
        assertTrue((1..100).map { Pep(it).vigor }.zipWithNext().all { (a, b) -> b >= a })
    }

    @Test fun readsTheBatteryAndWaitsForABetterMoment() {
        val p = c.getSharedPreferences("glow", 0); p.edit().clear().commit(); val before = GlowShow.inside.value; val power = shadowOf(c.getSystemService(android.os.PowerManager::class.java)); val lock = shadowOf(c.getSystemService(android.app.KeyguardManager::class.java))
        fun at(l: Int, plugged: Int = 0) = GlowShow.battery(c, Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", l).putExtra("scale", 100).putExtra("plugged", plugged))
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false); GlowShow.plugged.value = false
        at(70, BatteryManager.BATTERY_PLUGGED_AC); assertTrue(Buddy.pep.value.charging); at(51); assertEquals(51, Buddy.pep.value.level); assertEquals(before, GlowShow.inside.value)
        // Locked: nothing lights up, but it isn't forgotten.
        lock.setKeyguardLocked(true); at(50); assertEquals(before, GlowShow.inside.value); lock.setKeyguardLocked(false); at(49); assertEquals(before + 1, GlowShow.inside.value); assertEquals(Moment.Low(50), GlowShow.moment)
        power.turnScreenOn(false); at(20); assertEquals(before + 1, GlowShow.inside.value); power.turnScreenOn(true)
        // On the charger there is nothing left to say about it.
        at(20, 1); at(20); assertEquals(before + 1, GlowShow.inside.value)
        GlowChoice.save(c, GlowChoice(low = false)); at(10); assertEquals("switched off", before + 1, GlowShow.inside.value)
        p.edit().clear().commit(); Buddy.pep.value = Pep()
    }

    @Test fun theFirstNetworkIsNotNewsAndPassingThroughIsNot() {
        val told = ArrayList<Moment>(); val s = Surroundings(c) { told += it }; val l = shadowOf(Looper.getMainLooper()); fun wait(sec: Long) = l.idleFor(java.time.Duration.ofSeconds(sec))
        s.hear(Net.Wifi); wait(10); assertTrue(told.isEmpty()); s.hear(Net.None); wait(2); s.hear(Net.Wifi); wait(10); assertTrue("a blink", told.isEmpty())
        s.hear(Net.Mobile); wait(10); assertEquals(listOf<Moment>(Moment.Link(Net.Mobile)), told); s.hear(Net.Wifi); wait(10); assertEquals("not twice in a quarter of an hour", 1, told.size)
    }
}
