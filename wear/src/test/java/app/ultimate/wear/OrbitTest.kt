package app.ultimate.wear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import app.ultimate.air.NowWire
import app.ultimate.air.SpellBook
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

class RingTest {
    private val n = 9; private val r = 100f
    private fun at(i: Int, turn: Float) = Ring.angle(i, turn, n).let { kotlin.math.cos(it) * r to kotlin.math.sin(it) * r }
    @Test fun whatIsInFrontIsOnTop() { for (t in -20..20) { val f = Ring.front(t.toFloat(), n); val (x, y) = at(f, t.toFloat()); assertEquals(0f, x, 0.01f); assertEquals(-r, y, 0.01f); assertEquals(0f, Ring.away(f, t.toFloat(), n), 0.001f) } }
    @Test fun aTapFindsWhatIsThere() { for (t in listOf(0f, 0.3f, 4f, -7.4f)) for (i in 0 until n) { val (x, y) = at(i, t); assertEquals("$i at $t", i, Ring.hit(x, y, t, n, r)) }; assertNull("the middle is his", Ring.hit(10f, 20f, 0f, n, r)) }
    @Test fun itGoesTheShortWay() { assertEquals(9f, Ring.to(0, 8f, n), 0.001f); assertEquals(-1f, Ring.to(8, 0f, n), 0.001f); assertEquals(3f, Ring.to(3, 2.6f, n), 0.001f); for (t in -12..12) for (i in 0 until n) { val to = Ring.to(i, t.toFloat(), n); assertEquals(i, Ring.front(to, n)); assertTrue(kotlin.math.abs(to - t) <= n / 2f) } }
    @Test fun theRingFollowsYourFinger() { assertEquals(n / 4f, Ring.swept(0f, -1f, 1f, 0f, n), 0.001f); assertEquals("over the left side, where angles jump", 0.5f, kotlin.math.abs(Ring.swept(-1f, -0.176f, -1f, 0.176f, n)), 0.02f) }
    @Test fun whatYouNeedComesFirst() { val u = mapOf(Planet.Cameras to 5, Planet.Music to 4, Planet.Update to 9); assertEquals(Planet.Update, Front.pick(true, true, u)); assertEquals(Planet.Music, Front.pick(false, true, u)); assertEquals(Planet.Cameras, Front.pick(false, false, u)); assertEquals("not from one try", Planet.Moment, Front.pick(false, false, mapOf(Planet.Cameras to 2))) }
    @Test fun theSpellBookSurvivesTheTrip() { val b = SpellBook.Book(false, mapOf("cast" to "Open\tAlfie", "up" to "a=b")); val r = SpellBook.read(SpellBook.write(b))!!; assertFalse(r.able); assertEquals("Open Alfie", r.does("cast")); assertEquals("a=b", r.does("up")); assertNull(SpellBook.read("wand:done")); assertNull(SpellBook.read("spellbook:")) }
    @Test fun theMiddleSaysOneThing() { assertEquals("Looking for your phone…", news(true, PhoneRecording(5.0, 5, 0), true)); assertEquals("Phone is recording, 1.2 km, 10:05", news(false, PhoneRecording(1200.0, 605, 0), false)); assertNull(news(false, null, false)) }
    @Test fun whatIsPlayingSurvivesTheTrip() { val a = NowWire.Now(true, 7, 15, true, "A song\twith a tab", "Somebody: me"); val b = NowWire.read(NowWire.write(a))!!; assertEquals("A song with a tab", b.title); assertEquals("Somebody: me", b.artist); assertEquals(7 / 15f, b.level, 0.001f); assertNull(NowWire.read("now?")); assertNull(NowWire.read("now:1\t2")); assertEquals(0f, NowWire.Now(false, 0, 0, true).level, 0f) }
}

/** Draws the real pages on a round watch, and with -Pscreenshots keeps the pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-round-watch-xhdpi", application = android.app.Application::class)
class WatchPagesTest {
    /** One test for all of them: after the first test in a run the simulator loses Compose's frames, and later pages would stay at their first moment. */
    @Test fun everyPageDraws() { home(); homeWithMusic(); homeWithAnUpdate(); music(); musicNotAllowed(); magic(); yours(); wandFirstStep(); wandAwake(); wandDid(); spells(); noCameras(); phoneCamera() }
    private fun page(name: String, after: Long = 2_500, content: @Composable () -> Unit) {
        // Frames 16 ms apart, as on a watch; by default the simulator draws without time passing, and nothing that moves in arrives.
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup(); a.get().setContent { content() }; repeat((after / 50).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        val v = a.get().window.decorView; assertTrue(v.width > 0); val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); assertTrue("something is drawn", (0 until b.width step 7).map { b.getPixel(it, b.height / 2) }.distinct().size > 4)
        System.getProperty("screenshots.dir")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; a.pause().stop().destroy()
    }
    private val planets = Planet.entries - Planet.Update
    @Composable private fun home(front: Planet, news: String? = null, song: String? = null, all: List<Planet> = planets) { val sky = remember { WatchSky() }; WatchPage(0.35f, sky) { OrbitHome(all, front, "8:24", news, sky, true, {}, {}, {}, song) } }
    private fun home() = page("watch-home") { home(Planet.Moment) }
    private fun homeWithMusic() = page("watch-home-music") { home(Planet.Music, song = "Midnight on the Water") }
    private fun homeWithAnUpdate() = page("watch-home-update") { home(Planet.Update, all = Planet.entries) }
    private fun music() = page("watch-music") { val sky = remember { WatchSky() }; WatchPage(0.55f, sky) { MusicFace(NowWire.Now(true, 9, 15, true, "Midnight on the Water", "The Example Band"), sky) {} } }
    private fun musicNotAllowed() = page("watch-music-off") { val sky = remember { WatchSky() }; WatchPage(0.55f, sky) { MusicFace(NowWire.Now(false, 4, 15, false), sky) {} } }
    private fun magic() = Trick.entries.forEachIndexed { i, t -> page("watch-magic-${t.name.lowercase()}", 1_500) { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { MagicPages(sky, { if (it == Trick.Point) null else it == Trick.Wand }, { null }, i) {} } } }
    private fun yours() = page("watch-more") { WatchPage(0.8f) { MoreList(setOf(Share.Heart), false, true, "1.28.0", "On your watch", { _, _ -> }, {}, {}) } }
    private val book = SpellBook.Book(true, mapOf("cast" to "Open Alfie", "right" to "Next track", "circle_right" to "Play / pause", "up" to "Volume up"))
    private fun wandFirstStep() = page("watch-wand", 2_800) { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(null, book, sky, {}, {}) } }
    private fun wandAwake() = page("watch-wand-awake") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(WandService.Shown("", WandService.Step.Awake), book, sky, {}, {}) } }
    private fun wandDid() = page("watch-wand-did") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(WandService.Shown("", WandService.Step.Did, Wand.Spell.Right), book, sky, {}, {}) } }
    private fun spells() = page("watch-spells") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { SpellList(book, sky) } }
    private fun noCameras() = page("watch-cams") { WatchPage { NoCams("A spare phone can be one too: Octopus Mesh › Use this phone as a camera.", true) {} } }
    private fun phoneCamera() = page("watch-eye") { val b = remember { Bitmap.createBitmap(270, 360, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 270f, 360f, 0xFF2A6B8C.toInt(), 0xFFE0A060.toInt(), android.graphics.Shader.TileMode.CLAMP) }) }.asImageBitmap() }; WatchPage { PhoneEye(b, "My phone", "Saved on your phone", {}, {}) } }
}
