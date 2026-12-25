package app.ultimate.launcher

import android.app.usage.UsageEvents.Event
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(application = android.app.Application::class, sdk = [34])
class AppLeavingTest {
    private val now = 100_000L
    private fun note(pkg: String, ago: Long, kind: Int, screen: String = "Main") = AppLeaving.Note(pkg, screen, now - ago, kind)
    private fun from(vararg n: AppLeaving.Note) = AppLeaving.cameFrom(n.toList(), now, "Home", setOf("sys"))

    @Test fun knowsTheAppYouJustLeft() {
        assertEquals("video", from(note("music", 2_000, Event.ACTIVITY_PAUSED), note("video", 100, Event.ACTIVITY_PAUSED), note("us", 40, Event.ACTIVITY_RESUMED, "Home")))
        assertEquals("our own app counts", "us", from(note("us", 200, Event.ACTIVITY_PAUSED, "Main")))
        assertNull("Home pressed again on home doesn't play it twice", from(note("video", 900, Event.ACTIVITY_PAUSED), note("us", 90, Event.ACTIVITY_PAUSED, "Home")))
    }
    @Test fun nothingPlaysAfterUnlockingOrLongAfterwards() {
        assertNull(from()); assertNull(from(note("video", 9_000, Event.ACTIVITY_PAUSED))); assertNull(from(note("sys", 100, Event.ACTIVITY_PAUSED)))
        assertNull(from(note("video", 900, Event.ACTIVITY_PAUSED), note("android", 300, Event.KEYGUARD_HIDDEN)))
        assertNull(from(note("us", 100, Event.ACTIVITY_PAUSED, "Home")))
    }
    @Test fun aCardOfOursOverHomeIsNotAnApp() {
        fun own(screen: String) = AppLeaving.cameFrom(listOf(note("video", 1_500, Event.ACTIVITY_PAUSED), note("us", 100, Event.ACTIVITY_PAUSED, screen)), now, "Home", ours = "us", main = "Main")
        assertNull("the voice card", own("Voice")); assertEquals("us", own("Main"))
    }
    @Test fun nothingIsDrawnBehindTheIcon() {
        assertEquals("only fire", 0, AppLeaving.nothing.getPixel(4, 4))
        val icon = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888); Canvas(icon).drawCircle(96f, 96f, 60f, Paint().apply { color = 0xFFE02020.toInt() })
        AppLeaving.forTests = "x" to icon; try { val b = kotlinx.coroutines.runBlocking { AppLeaving.icon(org.robolectric.RuntimeEnvironment.getApplication(), "x")!! }; assertEquals(0, b.getPixel(0, 0) ushr 24); assertEquals(255, b.getPixel(96, 96) ushr 24) } finally { AppLeaving.forTests = null }
    }
    @Test fun aPictureThatCantBeUsedGivesWayToTheIcon() {
        assertTrue(AppLeaving.fits(540, 1170, 1080f, 2340f)); assertFalse("a sideways video", AppLeaving.fits(1170, 540, 1080f, 2340f))
        val b = Bitmap.createBitmap(100, 200, Bitmap.Config.ARGB_8888); b.eraseColor(-0x1000000); assertTrue("an app that hides itself", AppLeaving.blank(b)); b.eraseColor(0xFF203040.toInt()); assertFalse(AppLeaving.blank(b))
    }
    @Test fun thePictureIsForgotten() {
        val b = Bitmap.createBitmap(108, 234, Bitmap.Config.ARGB_8888)
        kotlinx.coroutines.runBlocking {
            AppLeaving.expect().complete(b); assertSame(b, AppLeaving.screen(1080f, 2340f)); AppLeaving.used(); assertNull(AppLeaving.screen(1080f, 2340f))
            AppLeaving.expect().complete(b); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(AppLeaving.KEEP + 10)); assertNull("not used, and gone", AppLeaving.screen(1080f, 2340f))
        }
    }
    @Test fun choicesSavedBeforeThisStillLoad() { assertEquals(Effects(), Effects.decode("true,true,Cube,Lamp,true")); assertEquals(Effects(apps = false), Effects.decode(Effects(apps = false).encode())) }
    /** The dock sorts itself when you come home: the icon follows its place there, and never goes to where that was. */
    @Test fun anIconTurnsWhenItsPlaceMoves() {
        val box = androidx.compose.ui.geometry.Rect(400f, 1000f, 680f, 1280f); val a = androidx.compose.ui.geometry.Rect(900f, 2300f, 1000f, 2400f); val b = androidx.compose.ui.geometry.Rect(200f, 2300f, 300f, 2400f)
        var place: androidx.compose.ui.geometry.Rect? = a; val g = Ghost(android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888), box, box, Goodbye.Lamp, true) { place }
        g.t = 0.5f; g.heading(); place = b; g.t = 0.55f; val turning = g.heading().center.x; org.junit.Assert.assertTrue("$turning", turning in 260f..940f); repeat(25) { g.heading() }; assertEquals(b.center.x, g.heading().center.x, 1f); place = null; org.junit.Assert.assertFalse(g.lands); assertEquals(b.center.x, g.heading().center.x, 1f)
    }
}
