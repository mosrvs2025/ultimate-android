package app.ultimate.frame

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.UltimateTheme
import app.ultimate.journal.JournalPage
import app.ultimate.mesh.DeviceFling
import app.ultimate.mesh.Fling
import app.ultimate.mesh.FlingHost
import app.ultimate.mesh.MeshNode
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** The frame with painted hills instead of anyone's photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class FrameShotsTest {
    @get:Rule val compose = createComposeRule(); private val c get() = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneId.systemDefault(); private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli(); private var SkyNight = false; private val now get() = at(if (SkyNight) "2026-12-28T21:40" else "2026-12-28T17:20")
    private fun save(name: String) { val d = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(d, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    /** Pictures are read on another thread, which the test's clock doesn't wait for. */
    private fun settle() { repeat(12) { Thread.sleep(40); compose.mainClock.advanceTimeBy(300) } }
    private fun show(what: @androidx.compose.runtime.Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize()) { what() } } }; settle() }
    private fun hills(w: Int, h: Int, top: Int, low: Int): ByteArray { val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, h * 0.8f, top, low, Shader.TileMode.CLAMP) }); k.drawCircle(w * 0.66f, h * 0.42f, w * 0.07f, Paint(1).apply { color = 0xFFFFF1CC.toInt() })
        for (i in 0..3) k.drawPath(Path().apply { val y = h * (0.55f + 0.11f * i); moveTo(0f, h.toFloat()); lineTo(0f, y); for (x in 0..w step 8) lineTo(x.toFloat(), y + h * 0.05f * kotlin.math.sin(x / (w * 0.13f) + i * 1.9f)); lineTo(w.toFloat(), h.toFloat()); close() }, Paint(1).apply { color = low; alpha = 255; val f = 1f - 0.2f * (i + 1); color = android.graphics.Color.rgb((android.graphics.Color.red(top) * f * 0.7f).toInt(), (android.graphics.Color.green(top) * f * 0.8f).toInt(), (android.graphics.Color.blue(top) * f * 0.8f).toInt()) })
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() }
    private lateinit var store: FrameStore; private lateinit var tall: FramePic; private lateinit var wide: FramePic
    @Before fun pictures() { File(c.filesDir, "frame").deleteRecursively(); store = FrameStore(File(c.filesDir, "frame")) { now - 60_000 }; tall = store.put(hills(1080, 1440, 0xFF3A5BA8.toInt(), 0xFFFFB27A.toInt()), at("2023-12-28T17:00"), null)!!; wide = store.put(hills(1600, 1000, 0xFF2F8F8A.toInt(), 0xFFF6E2A8.toInt()), 0, "Z Flip")!! }

    private fun one(s: Slide, name: String, rest: Boolean = false) { val days = (1..27).filter { it % 3 != 0 }.map { JournalPage(it.toLong(), at("2026-12-%02dT20:00".format(it)), "x", mood = 1 + it * 7 % 5) }
        show { FrameShow(store.load(), FrameLook(stars = true), days, store::file, rest = rest, fixed = now, first = s) }; save(name) }
    @Test fun aTallPicture() { one(Slide.Pic(tall), "frame-tall"); compose.onNodeWithText("3 years ago today").assertExists() }
    @Test fun aWidePicture() { one(Slide.Pic(wide), "frame-wide"); compose.onNodeWithText("From Z Flip").assertExists() }
    @Test @Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi") fun onItsSide() = one(Slide.Pic(wide), "frame-side")
    @Test fun theSky() { one(Slide.Sky, "frame-sky") }
    @Test fun theSkyAtNight() { SkyNight = true; one(Slide.Sky, "frame-night") }
    @Test fun theStars() { one(Slide.Stars, "frame-stars"); compose.onNodeWithText("Your December so far").assertExists() }
    @Test fun aDarkRoom() { one(Slide.Sky, "frame-dark", rest = true) }
    @Test fun itsPage() { show { FrameScreen(store, listOf(DeviceFling.Target("f", "Z Flip", "fold", true)), true, {}, fixed = now, first = Slide.Pic(tall)) }; save("frame-page"); compose.onAllNodesWithText("Start").onFirst().assertExists(); compose.onNodeWithText("Z Flip").assertExists()
        compose.onAllNodes(hasScrollAction()).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 1_400f) }; settle(); save("frame-page-more") }
    @Test fun itsPageBeforeAnyPictures() { File(c.filesDir, "frame").deleteRecursively(); val none = FrameStore(File(c.filesDir, "frame")).also { it.load() }; show { FrameScreen(none, emptyList(), true, {}, fixed = now, first = Slide.Sky) }; save("frame-page-empty"); compose.onNodeWithText("Add pictures").assertExists(); compose.onNodeWithText("Open Octopus Mesh").assertExists() }

    @Test fun aPictureFromAnotherPhone() {
        val host = FlingHost(c) { true }; val from = peer(); val jpeg = hills(300, 400, 0xFF884422.toInt(), 0xFFFFCC88.toInt()); val s = FrameStore.get(c); val before = s.load().size
        fun send(b: ByteArray) = Fling.frames("t${b.size}", "picture.jpg", "image/jpeg", b, mapOf("to" to "frame", "taken" to "${at("2024-01-02T10:00")}")).fold(emptyMap<String, String>()) { _, (cmd, args) -> host.handle(from, cmd, args) }
        assertEquals("1", send(jpeg)["frame"]); val got = s.load().first(); assertEquals(before + 1, s.load().size); assertEquals("Z Flip", got.from); assertEquals(at("2024-01-02T10:00"), got.taken); assertTrue(s.file(got.name).exists())
        assertThrows(IllegalStateException::class.java) { send("not a picture at all".toByteArray()) }; assertEquals(before + 1, s.load().size)
        assertThrows(IllegalStateException::class.java) { FlingHost(c) { false }.handle(from, "fling.begin", mapOf("id" to "x")) }
    }
    private fun peer(): MeshNode.Peer = MeshNode.Peer("p1", "Z Flip", "192.168.1.20", 7000, 1.0, 0.0, null, 0, 1.0, 0)
}
