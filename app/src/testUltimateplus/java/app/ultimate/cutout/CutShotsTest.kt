package app.ultimate.cutout

import android.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.studio.LayerBitmaps
import app.ultimate.studio.LayerKind
import app.ultimate.studio.StudioLayer
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-notnight-xxhdpi")
class CutShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
    private fun done(w: CutWork) { compose.waitUntil(30_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); w.busy == null }; compose.waitForIdle() }
    private fun work(ball: Boolean = true) = CutWork(app, CoroutineScope(Dispatchers.Main.immediate)) { Meadow.eye }.also { it.start(Meadow.draw(ball)) }
    private val photo get() = compose.onNodeWithContentDescription("Your photo", substring = true)

    @Test fun startsWithOneButton() { val w = CutWork(app, CoroutineScope(Dispatchers.Main.immediate)) { Meadow.eye }; compose.setContent { UltimateTheme { CutApp(w) {} } }; compose.onNodeWithText("Choose a photo").assertIsDisplayed(); compose.onNodeWithText("Smart eraser").assertIsDisplayed(); save("cutout-start") }

    @Test fun touchLiftAndPutOnWhite() { val w = work(); compose.setContent { UltimateTheme { CutApp(w) {} } }; compose.onNodeWithText("Cut out").assertDoesNotExist()
        photo.performTouchInput { click(percentOffset(0.5f, 0.62f)) }; done(w); assertNotNull(w.said, w.veil); save("cutout-picked"); compose.onNodeWithText("Cut out").performClick(); done(w); save("cutout-piece")
        val alone = w.piece!!; assertEquals(0, Color.alpha(alone.getPixel(2, 2))); compose.onNodeWithText("White edge, like a sticker").performClick(); done(w); assertTrue(w.piece!!.width > alone.width)
        compose.onNodeWithText("Blurred").performClick(); done(w); assertEquals(Meadow.W, w.piece!!.width); save("cutout-blurred"); compose.onNodeWithContentDescription("Back").performClick(); assertNull(w.piece) }

    @Test fun eraseUndoAndNoLosingWorkByAccident() { val w = work(); compose.setContent { UltimateTheme { CutApp(w) {} } }; val was = w.photo!!.copy(w.photo!!.config!!, false)
        photo.performTouchInput { click(percentOffset(0.5f, 0.62f)) }; done(w); compose.onNodeWithText("Erase").performClick(); done(w); val p = w.photo!!.getPixel(450, 760); assertTrue("green now", Color.green(p) > Color.red(p)); save("cutout-erased"); compose.onNodeWithText("Save a copy").assertIsEnabled()
        compose.onNodeWithContentDescription("Back").performClick(); compose.onNodeWithText("Leave without saving a copy?").assertIsDisplayed(); compose.onNodeWithText("Stay").performClick()
        compose.onNodeWithContentDescription("Undo").performClick(); assertTrue(w.photo!!.sameAs(was)); assertNotNull(w.veil); compose.onNodeWithContentDescription("Undo").performClick(); assertNull(w.veil); compose.onNodeWithContentDescription("Undo").assertIsNotEnabled() }

    @Test fun rubbingWorksWhereTheModelSeesNothing() { val w = work(false); compose.setContent { UltimateTheme { CutApp(w) {} } }; photo.performTouchInput { click(percentOffset(0.5f, 0.5f)) }; done(w); compose.onNodeWithText("Rub over it", substring = true).assertIsDisplayed()
        photo.performTouchInput { down(percentOffset(0.3f, 0.5f)); for (i in 1..8) moveTo(percentOffset(0.3f + i * 0.05f, 0.5f)); up() }; compose.waitForIdle(); val b = w.veil!!.box()!!; assertTrue("$b", b.left < 0.33f && b.right > 0.67f); compose.onNodeWithText("Start over").performClick(); assertNull(w.veil) }

    @Test fun aPictureIsDrawnOnTheFilm() { val m = app.studioManager; val b = Cuts.piece(Meadow.draw(), Veil.over(Meadow.W, Meadow.H).also { it.rub(0.5f, 0.62f, 0.5f, 0.62f, 0.1f, true) }, Behind.Nothing, false)!!; val id = m.addPicture(b, 0)!!; val l = m.project.value.layers.first { it.id == id }; assertEquals("Picture", l.label)
        val f = LayerBitmaps.render(l, 720, 1280); assertEquals(0, Color.alpha(f.getPixel(20, 20))); val c = f.getPixel(360, 640); assertTrue("red in the middle", Color.red(c) > 180 && Color.alpha(c) > 250)
        val gone = LayerBitmaps.render(StudioLayer(kind = LayerKind.Picture, text = "/nowhere.png", startMs = 0, endMs = 1), 100, 100); assertEquals("a lost file shows nothing", 0, gone.getPixel(50, 50)) }
}
