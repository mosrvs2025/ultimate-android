package app.ultimate.pitch

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.UltimateApp
import app.ultimate.air.Beat
import app.ultimate.core.UltimateTheme
import app.ultimate.fix.FixApp
import app.ultimate.fix.FixWork
import app.ultimate.gif.Cut
import app.ultimate.gif.GifWork
import app.ultimate.gif.JavaGif
import app.ultimate.gif.StillPage
import app.ultimate.gif.Words
import app.ultimate.karaoke.Band
import app.ultimate.karaoke.KaraokeApp
import app.ultimate.karaoke.SongPage
import app.ultimate.karaoke.Tape
import app.ultimate.qr.Codes
import app.ultimate.qr.QrApp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-night-xxhdpi")
class ToolShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    @Test fun aStringALittleLow() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { TunerFace(Notes.hz(45) * 0.99f, true, null) {} } } } }; compose.onNodeWithText("Too low. Tighten a little").assertIsDisplayed(); compose.onNodeWithText("Stop listening").assertIsDisplayed(); save("tuner") }
    @Test fun inTune() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { TunerFace(Notes.hz(64), true, null) {} } } } }; compose.onNodeWithText("In tune").assertIsDisplayed(); save("tuner-in-tune") }
    @Test fun theBeat() { var b = Beat(96, 4); compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) { BeatFace(b, 1, true, 5, { b = it }, {}) {} } } } }; compose.onNodeWithContentDescription("One faster").performClick(); assertEquals(97, b.bpm); compose.onNodeWithText("3").performClick(); assertEquals(3, b.bar); save("metronome") }
    @Test fun aLinkBeforeItOpens() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { QrApp({}, first = Codes.read("https://parking.example@pay.test/lot/7")) } } }; compose.onNodeWithText("pay.test").assertIsDisplayed(); compose.onNodeWithText("Open it").assertIsDisplayed(); compose.onNodeWithText("See where it ends").assertIsDisplayed(); save("qr-read") }
    @Test fun makingOneForGuests() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { QrApp({}) } } }; compose.onNodeWithText("Make").performClick(); compose.onNodeWithText("Wi-Fi").performClick(); compose.onNodeWithText("Network name").performTextInput("Guest at Ada's"); compose.onNodeWithText("Password, or empty").performTextInput("short"); compose.waitForIdle(); compose.onNodeWithContentDescription("Your code").assertDoesNotExist()
        compose.onNodeWithText("Password, or empty").performTextInput("er than you think"); compose.waitUntil(20_000) { compose.onAllNodesWithContentDescription("Your code").fetchSemanticsNodes().isNotEmpty() }; compose.onNodeWithText("Share").assertIsEnabled(); save("qr-make") }
    @Test fun wordsOnAPicture() { val b = sunset(1200, 900); compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) { StillPage(b, "WHEN THE LAST CART ROLLS IN", "BY ITSELF") } } } }; compose.onNodeWithText("Save").assertIsEnabled(); save("meme") }
    @Test fun aFilmBecomesAGif() { val f = File.createTempFile("made", ".gif"); var seen = 0; GifWork.write(f, Cut(0, 1_000, back = true), { ms -> seen++; sunset(320, 180, ms / 1000f).also { Words.draw(it, "HELLO", "") } }) { true }; assertEquals("each moment is read once", 12, seen)
        val r = JavaGif.read(f.readBytes()); assertEquals(22, r.size); assertEquals(320, r[0].w); assertFalse(File(f.path + ".tmp").exists()); assertTrue("${f.length()}", f.length() < 600_000) }
    private fun sunset(w: Int, h: Int, t: Float = 0.3f) = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { b -> val c = android.graphics.Canvas(b); val p = android.graphics.Paint(1); p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF2B1B6B.toInt(), 0xFFFF9A5A.toInt(), android.graphics.Shader.TileMode.CLAMP); c.drawPaint(p); p.shader = null; p.color = 0xFFFFE9A8.toInt(); c.drawCircle(w * (0.2f + 0.6f * t), h * 0.5f, h * 0.13f, p) }
    @Test fun beforeAndAfter() { val a = sunset(160, 120); val z = sunset(1280, 960); compose.setContent { UltimateTheme { androidx.compose.material3.Surface { FixApp({}) } } }; compose.runOnIdle { FixWork.from = a; FixWork.before = a }; compose.onNodeWithText("Fix it").assertIsEnabled(); save("photofix-pick"); compose.runOnIdle { FixWork.done = z }; compose.onNodeWithText("Save a copy").assertIsEnabled(); compose.onNodeWithText("1280 × 960", substring = true).assertExists(); save("photofix"); compose.runOnIdle { FixWork.close() } }
    @Test fun karaoke() { compose.setContent { UltimateTheme { androidx.compose.material3.Surface { KaraokeApp({}) } } }; compose.onNodeWithText("Pick a song").assertIsNotEnabled(); compose.onNodeWithText("What takes a song apart").assertExists(); save("karaoke-start") }
    @Test fun aSongApart() { val d = createTempDir(); fun tape(n: String, every: Int) = File(d, n).let { f -> Tape.Writer(f).use { w -> val x = ShortArray(44_100 * 2); for (s in 0 until 12) { for (i in x.indices) x[i] = (kotlin.math.sin(i * 0.05) * (if ((s + 1) % every == 0) 26_000 else 9_000 + 1_500 * s)).toInt().toShort(); w.add(x, x.size) } }; Tape(f) }
        val a = tape("song", 4); val b = tape("voice", 3)
        val o = Band.At.Open("Made-up song", a, b, Band.wave(a), Band.wave(b)); compose.setContent { UltimateTheme { androidx.compose.material3.Surface { Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp)) { SongPage(o) } } } }; compose.onNodeWithText("Only the music").assertIsDisplayed(); compose.onNodeWithText("0:12").assertIsDisplayed(); compose.onNodeWithText("Save this").assertIsEnabled(); save("karaoke") }
    private fun plate(name: String, look: app.ultimate.plate.PlateLook, tab: Int, vararg hz: Float) { val h = app.ultimate.plate.Heard(hz.mapIndexed { i, f -> app.ultimate.plate.Tone(f, 1f / (i + 1)) }, 0.8f); val scene = app.ultimate.plate.PlateScene(9_000); repeat(260) { scene.advance(h, look, it / 60f, 0.016f) }
        compose.setContent { UltimateTheme { app.ultimate.plate.PlateFace(scene, 1, tab, look, true, h, hz[0], null, {}, {}, {}, {}, {}) } }; compose.onNodeWithText("Stop").assertIsDisplayed(); save(name) }
    @Test fun sandOnAPlate() = plate("cymatics-sand", app.ultimate.plate.PlateLook.Sand, 0, 560f)
    @Test fun aChordInLight() = plate("cymatics-light", app.ultimate.plate.PlateLook.Light, 0, 952f, 1_400f)
    @Test fun waterFromATone() = plate("cymatics-water", app.ultimate.plate.PlateLook.Water, 1, 233f)
    @Test fun theNextFigure() { val scene = app.ultimate.plate.PlateScene(10); var hz = 230f; compose.setContent { UltimateTheme { app.ultimate.plate.PlateFace(scene, 1, 1, app.ultimate.plate.PlateLook.Sand, false, app.ultimate.plate.Heard.Quiet, hz, null, {}, {}, {}, { hz = it }, {}) } }; compose.onNodeWithText("Next figure").performClick(); assertEquals(280f, hz, 0.5f) }

    /** A drawn hand, fingers up; [pinch] brings thumb and first finger together at [tip]. */
    private fun drawnHand(tip: app.ultimate.strings.Spot, right: Boolean, pinch: Boolean): List<app.ultimate.strings.Spot> { val d = if (right) 1f else -1f
        val at = if (pinch) listOf(.10f to .26f, .05f to .22f, .01f to .16f, -.005f to .08f, .006f to 0f, .07f to .10f, .05f to .04f, .02f to .01f, -.006f to 0f, .11f to .09f, .12f to .0f, .12f to -.05f, .115f to -.09f, .14f to .10f, .16f to .02f, .165f to -.03f, .165f to -.06f, .17f to .13f, .20f to .07f, .21f to .03f, .215f to .0f)
            else listOf(.02f to .33f, -.03f to .28f, -.07f to .23f, -.09f to .19f, -.11f to .16f, -.02f to .17f, -.02f to .10f, -.01f to .05f, 0f to 0f, .02f to .17f, .04f to .12f, .035f to .16f, .03f to .19f, .05f to .18f, .07f to .14f, .065f to .18f, .06f to .2f, .08f to .2f, .1f to .17f, .095f to .2f, .09f to .22f)
        return at.map { (x, y) -> app.ultimate.strings.Spot(tip.x + d * x, tip.y + y) } }
    private fun air(name: String, seen: (app.ultimate.strings.AirHarp, app.ultimate.strings.StringScene) -> List<List<app.ultimate.strings.Spot>>, wide: Float = 0.75f, played: Int = 2, loop: app.ultimate.strings.Looper.State = app.ultimate.strings.Looper.State.Off, demo: app.ultimate.strings.Shape? = null) { val h = app.ultimate.strings.AirHarp(); h.wide = wide; val scene = app.ultimate.strings.StringScene(); val hands = seen(h, scene)
        compose.setContent { UltimateTheme { app.ultimate.strings.StringsFace(app.ultimate.strings.StageState(h, scene, 1, hands, wide, h.count, played, h.notes, app.ultimate.strings.Sound.Harp, true, null, true, false, loop, 0.4f, 0f, demo, 0.8f, emptyList()), app.ultimate.strings.StageDo()) {} } }; save(name) }
    private fun app.ultimate.strings.AirHarp.play(scene: app.ultimate.strings.StringScene, frames: Int, a: app.ultimate.strings.Spot, b: app.ultimate.strings.Spot) { touch(a, b, 40, 9_000).forEach { p -> strings.firstOrNull { it.id == p.id }?.let { scene.struck(p, it) }; things.firstOrNull { it.id == p.id }?.let { scene.struck(p, it) } }; repeat(frames) { scene.advance(0.016f) } }
    private fun spot(x: Float, y: Float) = app.ultimate.strings.Spot(x, y)
    @Test fun pullingAStringOutOfTheAir() { air("air-strings-pull", { h, _ -> val m = spot(0.375f, 0.42f); var last = emptyList<List<app.ultimate.strings.Spot>>()
        for (i in 0..24) { val f = (i - 6).coerceAtLeast(0) / 18f; last = listOf(drawnHand(spot(m.x - 0.05f - 0.13f * f, m.y + 0.02f * f), false, true), drawnHand(spot(m.x + 0.05f + 0.13f * f, m.y - 0.03f * f), true, true)); h.feed(last, 1_000L + i * 33) }; assertTrue(h.strings.single().making); last }); compose.onNodeWithText("Pull apart", substring = true).assertIsDisplayed() }
    @Test fun drawingADrum() { air("air-band-draw", { h, _ -> h.add(spot(0.1f, 0.2f), spot(0.62f, 0.17f)); var last = emptyList<List<app.ultimate.strings.Spot>>(); val way = app.ultimate.strings.Sketch.example(app.ultimate.strings.Shape.Drum, spot(0.36f, 0.5f), 0.19f); for (i in 0..60) { last = listOf(drawnHand(way[(i - 6).coerceIn(0, 58)], true, true)); h.feed(last, 1_000L + i * 33) }; assertTrue(h.pens.isNotEmpty()); last }); compose.onNodeWithText("Drum. Let go when it's done.").assertIsDisplayed() }
    @Test fun theWholeBand() { air("air-band", { h, s -> h.band(0.75f); h.play(s, 3, spot(0.16f, 0.4f), spot(0.18f, 0.6f)); h.play(s, 3, spot(0.6f, 0.65f), spot(0.58f, 0.3f)); h.play(s, 4, spot(0.3f, 0.65f), spot(0.33f, 0.8f)); listOf(drawnHand(spot(0.33f, 0.8f), true, false)) }, played = 12, loop = app.ultimate.strings.Looper.State.Round); compose.onNodeWithContentDescription("Stop the loop").assertIsDisplayed(); compose.onNodeWithText("Clear").assertIsDisplayed() }
    @Test fun oneShowsHowToDrawIt() { air("air-band-demo", { _, _ -> emptyList() }, demo = app.ultimate.strings.Shape.Bars); compose.onNodeWithText("Draw a zigzag", substring = true).assertIsDisplayed() }
    @Test @Config(qualifiers = "w840dp-h384dp-land-night-xxhdpi") fun stringsLyingDown() { air("air-band-wide", { h, s -> h.drums(1.33f); h.draw(app.ultimate.strings.Sketch.example(app.ultimate.strings.Shape.Bars, spot(0.24f, 0.24f), 0.17f)); h.draw(app.ultimate.strings.Sketch.example(app.ultimate.strings.Shape.Song, spot(1.08f, 0.24f), 0.18f)); h.play(s, 5, spot(0.05f, 0.24f), spot(0.5f, 0.24f)); h.play(s, 5, spot(0.66f, 0.42f), spot(0.67f, 0.7f)); emptyList() }, wide = 1.33f, played = 6); compose.onNodeWithText("Clear").assertExists() }
    @Test @Config(qualifiers = "w344dp-h882dp-night-xxhdpi") fun stringsWithoutTheCamera() { val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { app.ultimate.strings.StringsApp {} } }; compose.mainClock.advanceTimeBy(500); compose.onNodeWithText("Draw and play in the air").assertIsDisplayed()
        val stage = compose.onNodeWithContentDescription("Your instruments", substring = true); stage.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.2f, height * 0.3f)); for (i in 1..10) moveTo(androidx.compose.ui.geometry.Offset(width * (0.2f + 0.06f * i), height * 0.3f), 20); up() }; compose.mainClock.advanceTimeBy(300)
        stage.performTouchInput { val n = 40; for (i in 0..n) { val t = i * 2 * Math.PI / n; val o = androidx.compose.ui.geometry.Offset(width * 0.5f + (Math.cos(t) * width * 0.25).toFloat(), height * 0.65f + (Math.sin(t) * width * 0.25).toFloat()); if (i == 0) down(o) else moveTo(o, 16) }; up() }; compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithContentDescription("Your instruments, 2", substring = true).assertExists(); assertTrue("kept for next time", c.getSharedPreferences("strings", 0).getString("stage", "")!!.contains("Drum:")); compose.onNodeWithText("Finger draws").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(200)
        stage.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 0.5f, height * 0.05f)); moveTo(androidx.compose.ui.geometry.Offset(width * 0.52f, height * 0.7f), 40); up() }
        compose.mainClock.advanceTimeBy(100); assertTrue("playing it counts as having tried it", app.ultimate.orb.Fresh.memory(c).done.containsAll(listOf("strings", "band"))); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.resolve("air-band-touch.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }

    private fun skate(name: String, until: (app.ultimate.skate.Ride) -> Boolean, watching: Int = 0, address: String? = null, best: Int = 8_450, seed: Long = 7) { val r = app.ultimate.skate.Ride(seed, 60f); val scene = app.ultimate.skate.RideScene(); if (name != "skate-start") r.start(); var n = 0
        while (!until(r) && n++ < 6_000) { val to = r.things.filter { it.kind != app.ultimate.skate.Kind.Star && it.z + it.len > r.z && it.h < 1f && Math.abs(it.x - r.x) < 5f }.minByOrNull { it.z }; if (to != null && !r.air && !r.grinding && to.kind != app.ultimate.skate.Kind.Ramp && (to.z - r.z) / r.speed.coerceAtLeast(1f) in 0.15f..0.5f) r.trick(app.ultimate.skate.Flick(app.ultimate.skate.Trick.Kickflip, 1, -1))
            r.step(1 / 60f, to?.let { ((it.x - r.x) * 0.5f - r.head).coerceIn(-0.5f, 0.5f) } ?: 0f, 0f); while (r.beats.isNotEmpty()) scene.beat(r.beats.removeFirst(), r); scene.advance(1 / 60f, r) }; assertTrue("never got there", n < 6_000)
        compose.setContent { UltimateTheme { app.ultimate.skate.SkateFace(app.ultimate.skate.SkateState(r, scene, 1, r.phase, best, false, true, true, address, watching), app.ultimate.skate.SkateDo()) } }; save(name) }
    @Test fun skateBegins() { skate("skate-start", { true }); compose.onNodeWithText("Start").assertIsDisplayed(); compose.onNodeWithText("Hold on tight", substring = true).assertIsDisplayed() }
    @Test fun skateFlips() = skate("skate-flip", { it.air && Math.abs(it.roll) > 2.4f && it.y > 0.9f })
    @Test fun skateGrinds() { var f = 0; skate("skate-grind", { it.grinding && f++ > 25 }) }
    @Test fun skateRampAhead() = skate("skate-ramp", { r -> r.things.any { it.kind == app.ultimate.skate.Kind.Ramp && it.z - r.z in 4f..5f } })
    @Test fun skateFalls() = skate("skate-fall", { r -> if (r.phase == app.ultimate.skate.Ride.Phase.Go && r.z > 6 && r.air && r.y > 0.4f) r.trick(app.ultimate.skate.Flick(app.ultimate.skate.Trick.Heelflip, 2, 1)); r.fall > 0.3f })
    @Test fun skateIsOver() { skate("skate-over", { it.phase == app.ultimate.skate.Ride.Phase.Over && it.speed < 0.5f }); compose.onNodeWithText("Again").assertIsDisplayed() }
    @Test fun skateOnTheBigScreen() = skate("skate-deck", { it.z > 5 }, watching = 1, address = "http://192.168.1.20:8787/made-up/skate")
    @Test @Config(qualifiers = "w344dp-h882dp-night-xxhdpi") fun skateForReal() { val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { app.ultimate.skate.SkateApp {} } }; compose.mainClock.advanceTimeBy(300); compose.onNodeWithText("Start").assertIsDisplayed().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(300)
        val stage = compose.onNodeWithContentDescription("The skateboard", substring = true); stage.performTouchInput { swipeLeft(startX = width * 0.8f, endX = width * 0.2f, durationMillis = 80) }; compose.mainClock.advanceTimeBy(200); compose.onNodeWithText("Kickflip").assertExists(); assertTrue("skate" in app.ultimate.orb.Fresh.memory(c).done); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.resolve("skate-real.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }

    private fun invite(name: String, address: String?, guests: Int = 0, join: app.ultimate.mesh.home.CarNet.Join? = null) { compose.setContent { UltimateTheme { app.ultimate.glass.Invite(address, true, guests, join, null, false, {}) {} } }; save(name) }
    @Test @Config(qualifiers = "w344dp-h882dp-night-xxhdpi") fun glassInvite() { invite("glass-invite", "http://192.168.1.20:8688/madeupco/"); compose.onNodeWithText("Try it alone").assertIsDisplayed() }
    @Test @Config(qualifiers = "w344dp-h882dp-night-xxhdpi") fun glassInviteOwnNetwork() { invite("glass-own", "http://192.168.43.1:8688/madeupco/", join = app.ultimate.mesh.home.CarNet.Join("AndroidShare_1234", "made-up-password")); compose.onNodeWithText("2. Then this, to play").assertExists() }
    @Test fun glassNoWifi() { invite("glass-none", null); compose.onNodeWithText("This phone isn't on Wi-Fi").assertIsDisplayed() }
}
