package app.ultimate

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import app.ultimate.glow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class) @Config(application = Application::class, sdk = [34])
class GlowTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    @Test fun fadesInAndOutAndNeverPastEither() { assertEquals(0f, GlowMath.fade(0f, 6f), 0f); assertEquals(1f, GlowMath.fade(3f, 6f), 0f); assertEquals(0f, GlowMath.fade(6f, 6f), 0f); assertEquals(0f, GlowMath.fade(9f, 6f), 0f) }
    @Test fun electricStrikesAtOnceThenDiesDown() {
        assertEquals(1f, GlowMath.current(0f, 6f), 0f); assertEquals(1f, GlowMath.current(3f, 6f), 0f); assertEquals(0f, GlowMath.current(6f, 6f), 0f)
        assertEquals(1f, GlowBuzz.surge(GlowMath.STRIKE), 0f); assertTrue(GlowBuzz.surge(0.8f) < 0.2f); assertTrue(GlowBuzz.surge(0.87f) > 0.6f); assertTrue(GlowBuzz.surge(1.9f) < 0.05f)
        // Whole-screen flashes stay under three a second.
        GlowMath.SURGES.zipWithNext().forEach { (a, b) -> assertTrue(b.first - a.first > 0.34f) }
    }
    @Test fun theZapIsLoudAtTheStrikeAndSilentAtBothEnds() {
        val a = GlowBuzz.sound(); assertEquals(0, a.first().toInt()); assertTrue(GlowBuzz.loudest(a.copyOfRange(a.size - 200, a.size)) < 300)
        val at = (GlowMath.STRIKE * 22_050).toInt(); assertTrue(GlowBuzz.loudest(a.copyOfRange(at, at + 2_000)) > 8_000); assertTrue(GlowBuzz.loudest(a) < 32_767)
        val (t, v) = GlowBuzz.feel(); assertEquals(t.size, v.size); assertTrue(v.all { it in 0..255 }); assertEquals(0, v.last())
    }
    @Test fun noSoundWhenItWouldBother() {
        assertTrue(GlowBuzz.mayListen(2, 0, false, 1)); assertFalse(GlowBuzz.mayListen(1, 0, false, 1)); assertFalse(GlowBuzz.mayListen(0, 0, false, 1))
        assertFalse(GlowBuzz.mayListen(2, 2, false, 1)); assertFalse(GlowBuzz.mayListen(2, 0, true, 1)); assertFalse(GlowBuzz.mayListen(2, 0, false, 2))
    }
    @Test fun saysHowLong() { assertNull(GlowMath.until(-1)); assertEquals("full in 45 min", GlowMath.until(45 * 60_000L)); assertEquals("full in 1 h 5 min", GlowMath.until(65 * 60_000L)); assertEquals("full in 2 h", GlowMath.until(120 * 60_000L)) }
    @Test fun choicesAreKept() { val g = GlowChoice(false, GlowStyle.Storm, GlowColor.Neon, 9, false, false, false, false); GlowChoice.save(c, g); assertEquals(g, GlowChoice.load(c)); GlowChoice.save(c, GlowChoice()) }

    @Test fun wokenWhileItChargesTheScreenIsBackAndOnlyThen() {
        val lock = shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)); val was = GlowShow.plugged.value; ShadowSettings.setCanDrawOverlays(true); GlowChoice.save(c, GlowChoice())
        fun opened(): Boolean { GlowShow.woken(c); return shadowOf(c).nextStartedActivity != null }
        lock.setKeyguardLocked(true); GlowShow.plugged.value = false; assertFalse("not charging", opened()); GlowShow.plugged.value = true; assertTrue(opened())
        lock.setKeyguardLocked(false); assertFalse("unlocked", opened()); lock.setKeyguardLocked(true); GlowChoice.save(c, GlowChoice(hold = false)); assertFalse("switched off", opened())
        GlowChoice.save(c, GlowChoice()); lock.setKeyguardLocked(false); GlowShow.plugged.value = was
    }
    @Test fun nothingBurnsIn() { val all = (0..29).map { app.ultimate.glow.drift(it) }; assertTrue(all.toSet().size > 25); assertTrue(all.all { kotlin.math.abs(it.first) <= 14.1f && it.second in -22.1f..0.1f }) }

    @Test fun overOtherAppsItLetsTouchesThroughElseItPlaysInside() {
        val windows = { org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(c.getSystemService(WindowManager::class.java)).views }
        ShadowSettings.setCanDrawOverlays(false); val before = GlowShow.inside.value; GlowShow.play(c, GlowChoice()); assertEquals(before + 1, GlowShow.inside.value); assertTrue(windows().isEmpty())
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); ShadowSettings.setCanDrawOverlays(true); GlowShow.play(c, GlowChoice())
        assertEquals(2, windows().size); val flags = (windows()[0].layoutParams as WindowManager.LayoutParams).flags
        // The pill is its own small window that can be tapped, and leaves the rest of the screen alone.
        val pill = windows()[1].layoutParams as WindowManager.LayoutParams
        assertEquals(0, pill.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE); assertTrue(pill.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0); assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, pill.width)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0); assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        // Unplugged: gone at once, and what is left of the light runs out. That has nothing to tap.
        GlowShow.start(c); val off = Intent(Intent.ACTION_POWER_DISCONNECTED)
        // Only Android itself may send this, so it is handed straight to whoever listens for it.
        shadowOf(c).registeredReceivers.filter { it.intentFilter.hasAction(Intent.ACTION_POWER_DISCONNECTED) && it.broadcastReceiver.javaClass.name.contains("GlowShow") }.forEach { it.broadcastReceiver.onReceive(c, off) }
        shadowOf(Looper.getMainLooper()).idle(); assertEquals(1, windows().size); assertTrue((windows()[0].layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0); assertEquals(Moment.Unplug, GlowShow.moment)
        // Locked: the black screen over the lock, if it is wanted.
        shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        GlowShow.play(c, GlowChoice(locked = false)); assertNull(shadowOf(c).nextStartedActivity)
        GlowShow.play(c, GlowChoice()); assertEquals(GlowActivity::class.java.name, shadowOf(c).nextStartedActivity.component!!.className)
        shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(false)
    }
}
