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
    @Test fun saysHowLong() { assertNull(GlowMath.until(-1)); assertEquals("full in 45 min", GlowMath.until(45 * 60_000L)); assertEquals("full in 1 h 5 min", GlowMath.until(65 * 60_000L)); assertEquals("full in 2 h", GlowMath.until(120 * 60_000L)) }
    @Test fun choicesAreKept() { val g = GlowChoice(false, GlowStyle.Storm, GlowColor.Neon, 9, false, false); GlowChoice.save(c, g); assertEquals(g, GlowChoice.load(c)); GlowChoice.save(c, GlowChoice()) }

    @Test fun overOtherAppsItLetsTouchesThroughElseItPlaysInside() {
        val windows = { org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(c.getSystemService(WindowManager::class.java)).views }
        ShadowSettings.setCanDrawOverlays(false); val before = GlowShow.inside.value; GlowShow.play(c, GlowChoice()); assertEquals(before + 1, GlowShow.inside.value); assertTrue(windows().isEmpty())
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); ShadowSettings.setCanDrawOverlays(true); GlowShow.play(c, GlowChoice())
        val flags = (windows().single().layoutParams as WindowManager.LayoutParams).flags
        assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0); assertTrue(flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        // Unplugged: gone at once.
        GlowShow.start(c); val off = Intent(Intent.ACTION_POWER_DISCONNECTED)
        // Only Android itself may send this, so it is handed straight to whoever listens for it.
        shadowOf(c).registeredReceivers.filter { it.intentFilter.hasAction(Intent.ACTION_POWER_DISCONNECTED) && it.broadcastReceiver.javaClass.name.contains("GlowShow") }.forEach { it.broadcastReceiver.onReceive(c, off) }
        shadowOf(Looper.getMainLooper()).idle(); assertTrue(windows().isEmpty())
        // Locked: the black screen over the lock, if it is wanted.
        shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(true)
        GlowShow.play(c, GlowChoice(locked = false)); assertNull(shadowOf(c).nextStartedActivity)
        GlowShow.play(c, GlowChoice()); assertEquals(GlowActivity::class.java.name, shadowOf(c).nextStartedActivity.component!!.className)
        shadowOf(c.getSystemService(android.app.KeyguardManager::class.java)).setKeyguardLocked(false)
    }
}
