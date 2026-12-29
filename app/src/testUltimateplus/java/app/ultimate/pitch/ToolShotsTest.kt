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
}
