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
import app.ultimate.air.TapeWire
import app.ultimate.home.GlobeMath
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

class GlobeTest {
    private val n = 14; private fun Ball.run(s: Float) { repeat((s / 0.016f).toInt()) { move(0.016f) } }
    @Test fun itComesToTheFrontAndRests() { for (i in 0 until n) { val b = Ball(n, 0); assertEquals(0, b.front); b.to(i); b.run(3f); assertEquals(i, b.front); assertTrue("$i rests", b.still); assertTrue(b.spots()[i].z > 0.9999f) } }
    @Test fun theCrownPassesEverythingInShortSteps() { val b = Ball(n, 5); val seen = HashSet<Int>(); repeat(n) { val was = b.lie; b.step(1); val to = b.goal!!; b.run(2.5f); assertEquals(to, b.front); seen += to; val moved = b.lie.m.indices.sumOf { k -> kotlin.math.abs(b.lie.m[k] - was.m[k]).toDouble() }; assertTrue(moved > 0.1) }; assertEquals(n, seen.size); assertEquals(5, b.front)
        b.step(3); b.step(-3); assertEquals(5, b.goal); for (k in listOf(9, 14, 15, 18)) { val way = GlobeMath.tour(k); assertEquals((0 until k).toSet(), way.toSet()); val p = List(k) { GlobeMath.place(it, k) }; val far = way.indices.maxOf { val a = p[way[it]]; val c = p[way[(it + 1) % k]]; kotlin.math.acos((a.x * c.x + a.y * c.y + a.z * c.z).coerceIn(-1f, 1f)) }; assertTrue("$k: $far", far < 1.9f) } }
    @Test fun thrownItRunsOutAndSettles() { val b = Ball(n, 0); b.hold(); repeat(8) { b.push(0.12f, 0.05f, 0.016f) }; assertTrue(b.speed > 4f); assertFalse("not while you hold it", b.still); b.release(); b.run(0.1f); assertNull("still running", b.goal); b.run(6f); assertTrue(b.still); assertEquals(b.goal, b.front) }
    @Test fun slowlyPutDownItGoesToTheNearest() { val b = Ball(n, 3); b.hold(); b.push(0.06f, 0f, 0.5f); b.release(); b.run(2f); assertEquals(3, b.front); assertTrue(b.still) }
    @Test fun withAnimationsOffItIsJustThere() { val b = Ball(n, 0); b.step(1); val g = b.goal; b.arrive(); assertEquals(g, b.front); assertTrue(b.still) }
    @Test fun aFingerCarriesWhatItIsOn() { val l = GlobeMath.Lie(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)); val p = GlobeMath.Spot(0f, 0f, 1f); assertTrue("right", l.roll(0.2f, 0f).of(p).x > 0.1f); assertTrue("down", l.roll(0f, 0.2f).of(p).y < -0.1f)
        val q = GlobeMath.Spot(0.6f, -0.48f, 0.64f); val f = l.facing(q).of(q); assertEquals(1f, f.z, 0.0001f); val (r, d) = GlobeMath.toFront(q); assertTrue(r < 0 && d < 0) }
    @Test fun whatYouNeedComesFirst() { val u = mapOf(Planet.Cameras to 5, Planet.Music to 4, Planet.Update to 9); assertEquals(Planet.Update, Front.pick(true, true, u)); assertEquals(Planet.Music, Front.pick(false, true, u)); assertEquals(Planet.Cameras, Front.pick(false, false, u)); assertEquals("not from one try", Planet.Moment, Front.pick(false, false, mapOf(Planet.Cameras to 2))) }
    @Test fun theSpellBookSurvivesTheTrip() { val b = SpellBook.Book(false, mapOf("cast" to "Open\tAlfie", "up" to "a=b")); val r = SpellBook.read(SpellBook.write(b))!!; assertFalse(r.able); assertEquals("Open Alfie", r.does("cast")); assertEquals("a=b", r.does("up")); assertNull(SpellBook.read("wand:done")); assertNull(SpellBook.read("spellbook:")) }
    @Test fun theMiddleSaysOneThing() { assertEquals("You usually leave at 16:30", news(false, null, false, "You usually leave at 16:30")); assertEquals("Looking for your phone…", news(true, PhoneRecording(5.0, 5, 0), true, "You usually leave at 16:30")); assertEquals("Phone is recording, 1.2 km, 10:05", news(false, PhoneRecording(1200.0, 605, 0), false)); assertNull(news(false, null, false)) }
    @Test fun whatIsPlayingSurvivesTheTrip() { val a = NowWire.Now(true, 7, 15, true, "A song\twith a tab", "Somebody: me"); val b = NowWire.read(NowWire.write(a))!!; assertEquals("A song with a tab", b.title); assertEquals("Somebody: me", b.artist); assertEquals(7 / 15f, b.level, 0.001f); assertNull(NowWire.read("now?")); assertNull(NowWire.read("now:1\t2")); assertEquals(0f, NowWire.Now(false, 0, 0, true).level, 0f) }
}

/** Draws the real pages on a round watch, and with -Pscreenshots keeps the pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w240dp-h240dp-round-watch-xhdpi", application = android.app.Application::class)
class WatchPagesTest {
    /** One test for all of them: after the first test in a run the simulator loses Compose's frames, and later pages would stay at their first moment. */
    @Test fun everyPageDraws() { home(); homeWithMusic(); homeWithAnUpdate(); music(); musicNotAllowed(); beat(); shapes(); strings(); drums(); skate(); blade(); walk(); talk(); morse(); breathe(); pulse(); code(); journal(); spaces(); commands(); tape("idle", TapeWire.Tape(TapeWire.Is.Idle)); tape("on", TapeWire.Tape(TapeWire.Is.On, 754_000, 3, 62)); tape("saved", TapeWire.Tape(TapeWire.Is.Idle, saved = "Recording Dec 28, 12:40")); tape("rewind", TapeWire.Tape(TapeWire.Is.Rewind, 30_000)); tape("off", TapeWire.Tape(TapeWire.Is.On, 12_000, able = false)); magic(); yours(); wandFirstStep(); wandAwake(); wandDid(); spells(); noCameras(); phoneCamera(); hisHint(); heThinks(); heAnswers(); heGoesOn(); heKnowsWhatYouAsk() }
    private fun walk() = page("watch-walk") { WatchPage(0.3f, rings = false) { WristLook({}) {} } }
    @Test fun theWristSendsWholeNumbersWithinReach() { assertEquals("walk:0:0", walkMessage(0f, -0f)); assertEquals("walk:100:-100", walkMessage(9f, 9f)); assertEquals("walk:-50:50", walkMessage(-0.3f, -0.3f)) }
    private fun page(name: String, after: Long = 2_500, /** His waits run by the real clock, which the simulator skips past. */ real: Boolean = false, /** A QR code is black and white, nothing else. */ colours: Int = 5, content: @Composable () -> Unit) {
        // Frames 16 ms apart, as on a watch; by default the simulator draws without time passing, and nothing that moves in arrives.
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val a = Robolectric.buildActivity(ComponentActivity::class.java).setup(); a.get().setContent { content() }; repeat((after / 50).toInt()) { if (real) Thread.sleep(50); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        val v = a.get().window.decorView; assertTrue(v.width > 0); val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); assertTrue("something is drawn", listOf(-14, 0, 14).flatMap { r -> (0 until b.width step 7).map { b.getPixel(it, b.height / 2 + r) } }.distinct().size >= colours)
        System.getProperty("screenshots.dir")?.let { d -> File(d).mkdirs(); File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }; a.pause().stop().destroy()
    }
    private val planets = Planet.entries - Planet.Update
    @Composable private fun home(front: Planet, news: String? = null, song: String? = null, all: List<Planet> = planets) { val sky = remember { WatchSky() }; WatchPage(0.35f, sky) { GlobeHome(all, front, "8:24", news, sky, true, {}, {}, {}, song) } }
    /** Words from the phone arrive while his page is up, as they do on a wrist. */
    @Composable private fun him(vararg w: Alfie.Word) { androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_200); w.forEach { Alfie.words.tryEmit(it) } }; AlfiePage({}) {} }
    private fun hisHint() = page("watch-alfie-hint", 2_000, true) { him() }
    private fun heThinks() = page("watch-alfie-thinks", 3_000, true) { him(Alfie.Word.Sent, Alfie.Word.Thinks) }
    private fun heAnswers() = page("watch-alfie-answers", 3_000, true) { him(Alfie.Word.Sent, Alfie.Word.Thinks, Alfie.Word.Told("Probably the late shift yesterday, and then you slept badly. Go easy on yourself today, okay?")) }
    private fun heGoesOn() = page("watch-alfie-long", 3_000, true) { him(Alfie.Word.Sent, Alfie.Word.Thinks, Alfie.Word.Told("Your knee hurt on December 12. You wrote that it was killing you after pushing carts all day. Two days later you wrote that it was better, after a hot bath and an early night. You have not written about it since then.")) }
    private fun heKnowsWhatYouAsk() = page("watch-alfie-often", 9_000, true) { him(Alfie.Word.Often("Do I need to leave early tomorrow?")) }
    private fun home() = page("watch-home") { home(Planet.Moment) }
    private fun homeWithMusic() = page("watch-home-music") { home(Planet.Music, song = "Midnight on the Water") }
    private fun homeWithAnUpdate() = page("watch-home-update") { home(Planet.Update, all = Planet.entries) }
    private fun music() = page("watch-music") { val sky = remember { WatchSky() }; WatchPage(0.55f, sky) { MusicFace(NowWire.Now(true, 9, 15, true, "Midnight on the Water", "The Example Band"), sky) {} } }
    private fun musicNotAllowed() = page("watch-music-off") { val sky = remember { WatchSky() }; WatchPage(0.55f, sky) { MusicFace(NowWire.Now(false, 4, 15, false), sky) {} } }
    /** A code from the phone arrives square for square, stays, and is drawn. */
    private fun code() { page("watch-code-none", colours = 2) { CodePage(null) }; val n = 33; val c = app.ultimate.air.WristCode("Wi-Fi: Example Guests", n, BooleanArray(n * n) { val x = it % n; val y = it / n; (x < 7 && y < 7 && (x % 6 == 0 || y % 6 == 0 || x in 2..4 && y in 2..4)) || x > 8 && y > 8 && (x * 7 + y * 13) % 5 < 2 })
        assertTrue(WristCodes.fromPhone(org.robolectric.RuntimeEnvironment.getApplication(), app.ultimate.air.CodeWire.write(c))); val w = WristCodes.now.value!!; assertEquals("Wi-Fi: Example Guests", w.name); for (y in 0 until n) for (x in 0 until n) assertEquals(c.dark(x, y), w.dark(x, y))
        page("watch-code", colours = 2) { CodePage(w) } }
    /** A page stays here until the phone says yes. */
    private fun journal() { val c = org.robolectric.RuntimeEnvironment.getApplication(); val a = Pages.say(c, "The rain stopped just when I walked out.", 1_000); val b = Pages.say(c, "And a double rainbow.", 1_000); assertEquals("two at once are two", setOf(1_000L, 1_001L), Pages.waits.value)
        val at = a to "The rain stopped just when I walked out."; page("watch-journal-waits") { WatchPage(0.7f) { JournalFace(at, setOf(a, b), null) {} } }; Pages.fromPhone(c, app.ultimate.air.PageWire.kept(a)); assertEquals(setOf(b), Pages.waits.value); Pages.fromPhone(c, "page-kept:$b"); assertEquals(emptySet<Long>(), Pages.waits.value)
        page("watch-journal") { WatchPage(0.7f) { JournalFace(at, emptySet(), null) {} } }; page("watch-journal-start") { WatchPage(0.7f) { JournalFace(null, emptySet(), null) {} } } }
    private fun spaces() { val all = listOf("Home", "Work", "Evening", "Car").mapIndexed { i, n -> app.ultimate.air.WristSpace("s$i", n, listOf(0xFF58C7FF, 0xFFFFB45C, 0xFFB68CFF, 0xFF6FE3A1)[i].toInt()) }; val s = app.ultimate.air.WristSpaces("s1", all, true); assertEquals(s, app.ultimate.air.SpaceWire.read(app.ultimate.air.SpaceWire.write(s)))
        page("watch-spaces") { WatchPage(0.6f) { SpacesFace(s) {} } }; page("watch-spaces-none") { WatchPage(0.6f) { SpacesFace(s.copy(all = emptyList())) {} } } }
    private fun commands() { val all = app.ultimate.air.WristCommands(listOf("Battery" to "", "Shrink last video" to "", "Restart the site" to "Home server", "Space left" to "").mapIndexed { i, (n, w) -> app.ultimate.air.WristCommand("c$i", n, w) }, true); val r = app.ultimate.air.WristRan("c0", 0, 2, "84% · on battery · 31.5°C")
        Commands.fromPhone(app.ultimate.air.CommandWire.write(all)); assertEquals(all, Commands.all.value); Commands.fromPhone(app.ultimate.air.CommandWire.busy("c0")); assertEquals("c0", Commands.busy.value); Commands.fromPhone(app.ultimate.air.CommandWire.write(r)); assertEquals(null, Commands.busy.value); assertEquals(r, Commands.ran.value); assertEquals(false, Commands.fromPhone("spaces?")); Commands.fresh()
        page("watch-commands") { WatchPage(0.75f) { CommandsFace(all, null, null, false, {}) {} } }; page("watch-commands-busy") { WatchPage(0.75f) { CommandsFace(all, "c2", null, false, {}) {} } }; page("watch-commands-ran") { WatchPage(0.75f) { CommandsFace(all, null, r, false, {}) {} } }
        page("watch-commands-bad") { WatchPage(0.75f) { CommandsFace(all, null, r.copy(id = "c2", code = 3, text = "Failed to restart site.service\nUnit not found."), false, {}) {} } }; page("watch-commands-none") { WatchPage(0.75f) { CommandsFace(all.copy(all = emptyList()), null, null, false, {}) {} } } }
    private fun shapes() { val h = app.ultimate.plate.Heard(listOf(app.ultimate.plate.Tone(560f, 1f)), 0.8f); val scene = app.ultimate.plate.PlateScene(2_200, 80); repeat(260) { scene.advance(h, app.ultimate.plate.PlateLook.Sand, it / 60f, 0.016f) }
        page("watch-cymatics", 300, colours = 3) { PlatePage(scene, 1, h, null) {} }; page("watch-cymatics-ask", 300, colours = 3) { PlatePage(scene, 1, app.ultimate.plate.Heard.Quiet, "Tap to let it hear") {} } }
    private fun strings() { val h = WristHarp.strung(0); val scene = app.ultimate.strings.StringScene(); assertEquals(WristHarp.COUNT, h.strings.map { it.hz }.distinct().size); assertTrue(h.strings.zipWithNext().all { (a, b) -> a.hz < b.hz }); assertEquals(2f, WristHarp.hz(5, 0) / WristHarp.hz(0, 0), 0.001f); assertEquals(WristHarp.hz(0, 0), WristHarp.hz(5, -5), 0.01f)
        val all = h.touch(app.ultimate.strings.Spot(0.4f, 0.98f), app.ultimate.strings.Spot(0.5f, 0.02f), 120, 1_000); assertEquals(WristHarp.COUNT, all.size); page("watch-strings-start", colours = 3) { StringsPage(h, scene, 0, true, {}) { _, _, _ -> } }
        all.drop(2).forEach { p -> scene.struck(p, h.strings.first { it.id == p.id }) }; repeat(9) { scene.advance(0.016f) }; page("watch-strings", colours = 3) { StringsPage(h, scene, 1, false, {}) { _, _, _ -> } } }
    private fun talk() { page("watch-talk", 300) { WatchPage(0.95f) { TalkFace(true, false, 0.6f, null, {}, {}) } }; page("watch-talk-wait", 300) { WatchPage(0.95f) { TalkFace(false, false, 0f, null, {}, {}) } } }
    private fun breathe() { page("watch-breathe", 300) { WatchPage(0.8f, rings = false) { BreatheFace(3.2, false) {} } }; page("watch-breathe-start", 300) { WatchPage(0.8f, rings = false) { BreatheFace(null, false) {} } } }
    private fun morse() { page("watch-morse", 300) { WatchPage(0.95f) { MorseFace(app.ultimate.morse.MorseRead.Heard("ON MY WA", 120.0, "-.-"), true, null, {}, {}) {} } }; page("watch-morse-wait", 300) { WatchPage(0.95f) { MorseFace(null, false, null, {}, {}) {} } } }
    private fun blade() { page("watch-blade", 300) { WatchPage(0.95f) { BladeFace(true, app.ultimate.blades.BladeWire.Cut(true, 2, 24), 0) {} } }; page("watch-blade-wait", 300) { WatchPage(0.95f) { BladeFace(false, null, 0) {} } } }
    private fun pulse() { page("watch-pulse", 300) { WatchPage(0.95f) { PulseFace(74, true) {} } }; page("watch-pulse-wait", 300) { WatchPage(0.95f) { PulseFace(null, true) {} } }; page("watch-pulse-ask", 300) { WatchPage(0.95f) { PulseFace(null, false) {} } } }
    private fun skate() { val r = app.ultimate.skate.Ride(7, 60f); val scene = app.ultimate.skate.RideScene(); scene.advance(0.016f, r); page("watch-skate-start", colours = 3) { SkatePage(r, scene, 0, r.phase, 0) {} }; r.start(); repeat(60) { r.step(1 / 60f, 0f, 0f); scene.advance(1 / 60f, r) }; r.trick(app.ultimate.skate.Flick(app.ultimate.skate.Trick.Kickflip, 1, -1)); repeat(14) { r.step(1 / 60f, 0f, 0f); scene.advance(1 / 60f, r) }; page("watch-skate", colours = 3) { SkatePage(r, scene, 1, r.phase, 900) {} } }
    private fun drums() { val set = WristDrums.set(); assertEquals(listOf(app.ultimate.strings.Shape.Drum, app.ultimate.strings.Shape.Drum, app.ultimate.strings.Shape.Bell), set.things.map { it.shape }); val scene = app.ultimate.strings.StringScene(); page("watch-drums-start", colours = 3) { DrumsPage(set, scene, 0, app.ultimate.strings.WristStick.Pad.Snap, true, true) {} }
        for (p in app.ultimate.strings.WristStick.Pad.entries) { val h = WristDrums.hit(set, app.ultimate.strings.WristStick.Stroke(p, 0.9f)); scene.struck(h, set.things[p.ordinal]); repeat(4) { scene.advance(0.016f) } }; page("watch-drums", colours = 3) { DrumsPage(set, scene, 1, app.ultimate.strings.WristStick.Pad.Boom, true, false) {} } }
    private fun beat() = page("watch-beat") { val sky = remember { WatchSky() }; WatchPage(0.75f, sky, rings = false) { BeatPage(app.ultimate.air.Beat(96, 4), true, 5, {}) {} } }
    private fun tape(name: String, t: TapeWire.Tape) = page("watch-tape-$name") { val sky = remember { WatchSky() }; WatchPage(0.5f, sky) { TapeFace(t, sky) {} } }
    private fun magic() = Trick.entries.forEachIndexed { i, t -> page("watch-magic-${t.name.lowercase()}", 1_500) { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { MagicPages(sky, { if (it == Trick.Point) null else it == Trick.Wand }, { null }, i) {} } } }
    private fun yours() { battery(); more() }
    private fun battery() { page("watch-battery") { WatchPage(0.8f) { BatteryList(71, setOf(Runs.Taps, Runs.Wave, Runs.Heart), setOf(Runs.Taps, Runs.Heart), app.ultimate.air.Drain.Seen(app.ultimate.air.Drain.Rate(52.0, 2.3), listOf(app.ultimate.air.Drain.Part("Finger taps", app.ultimate.air.Drain.Rate(20.0, 3.1), app.ultimate.air.Drain.Rate(32.0, 1.8)))), { _, _ -> }) {} } }; page("watch-battery-none") { WatchPage(0.8f) { BatteryList(71, emptySet(), emptySet(), null, { _, _ -> }) {} } } }
    private fun more() = page("watch-more") { WatchPage(0.8f) { MoreList(setOf(Share.Heart), false, true, "1.29.0", "On your watch", { _, _ -> }, {}, {}) } }
    private val book = SpellBook.Book(true, mapOf("cast" to "Open Alfie", "right" to "Next track", "circle_right" to "Play / pause", "up" to "Volume up"))
    private fun wandFirstStep() = page("watch-wand", 2_800) { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(null, book, sky, {}, {}) } }
    private fun wandAwake() = page("watch-wand-awake") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(WandService.Shown("", WandService.Step.Awake), book, sky, {}, {}) } }
    private fun wandDid() = page("watch-wand-did") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { WandCoach(WandService.Shown("", WandService.Step.Did, Wand.Spell.Right), book, sky, {}, {}) } }
    private fun spells() = page("watch-spells") { val sky = remember { WatchSky() }; WatchPage(0.6f, sky) { SpellList(book, sky) } }
    private fun photo() = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 200f, 450f, 0xFFFFB067.toInt(), 0xFF3A1D6E.toInt(), android.graphics.Shader.TileMode.CLAMP) }); Canvas(this).drawCircle(300f, 190f, 60f, android.graphics.Paint().apply { color = 0xFFFFE9B0.toInt() }) }.asImageBitmap()
    @Test fun picturesOnTheWrist() { page("watch-pics") { WatchPage { PicsFace(photo() to "2 years ago today", 3, 12, false, 1) {} } }; page("watch-pics-none") { WatchPage { PicsFace(null, 0, 0, false, 1) {} } } }
    @Test fun aPictureFromThePhone() { val p = PicsActivity.decode("3\t12\tA year ago today\n".toByteArray() + byteArrayOf(10, 9, 8))!!; assertEquals(3, p.at); assertEquals(12, p.of); assertEquals("A year ago today", p.words); assertTrue(byteArrayOf(10, 9, 8).contentEquals(p.jpeg)); assertEquals(0, PicsActivity.decode("0\t0\t\n".toByteArray())!!.of)
        assertEquals(null, PicsActivity.decode("hello".toByteArray())); assertEquals(null, PicsActivity.decode("x\t1\t\n".toByteArray())); assertEquals(11, PicsActivity.turn(0, -1, 12)); assertEquals(0, PicsActivity.turn(11, 1, 12)); assertEquals(0, PicsActivity.turn(5, 1, 0)) }
    private fun noCameras() = page("watch-cams") { WatchPage { NoCams("A spare phone can be one too: Octopus Mesh › Use this phone as a camera.", true) {} } }
    private fun phoneCamera() = page("watch-eye") { val b = remember { Bitmap.createBitmap(270, 360, Bitmap.Config.ARGB_8888).apply { Canvas(this).drawPaint(android.graphics.Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, 270f, 360f, 0xFF2A6B8C.toInt(), 0xFFE0A060.toInt(), android.graphics.Shader.TileMode.CLAMP) }) }.asImageBitmap() }; WatchPage { PhoneEye(b, "My phone", "Saved on your phone", {}, {}) } }
}
