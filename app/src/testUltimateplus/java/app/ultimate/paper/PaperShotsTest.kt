package app.ultimate.paper

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-notnight-xxhdpi")
class PaperShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    private fun wait(what: () -> Boolean) = compose.waitUntil(20_000) { what() }
    private fun drawn() { repeat(12) { Thread.sleep(120); compose.waitForIdle() } }
    private val sign = listOf(Stroke(listOf(Spot(0.10f, 0.60f), Spot(0.18f, 0.20f), Spot(0.22f, 0.75f), Spot(0.30f, 0.45f), Spot(0.36f, 0.70f), Spot(0.44f, 0.44f), Spot(0.52f, 0.68f), Spot(0.62f, 0.40f), Spot(0.90f, 0.52f)), 0.012f, 0xFF14213D.toInt()))

    @Test fun startsEmptyAndSaysWhatItDoes() { compose.setContent { UltimateTheme { PaperApp(PaperStore(app), {}) } }; compose.onNodeWithText("Scan a page").assertIsDisplayed(); compose.onNodeWithText("Open PDFs").assertIsDisplayed(); save("paper-home") }

    @Test fun pagesPickedTurnedAndSigned() {
        val store = PaperStore(app); val a = store.photo(Desk.on(Desk.LEAN)); val b = store.photo(Desk.on(Desk.LEAN, seed = 3)); store.put(Paper("p", "Library letter", 1, listOf(a, b))); Autograph.save(app, sign)
        compose.setContent { UltimateTheme { PaperApp(store, {}) } }; compose.onNodeWithText("Library letter").performClick(); drawn(); save("paper-pages")
        compose.onNodeWithText("Pick").performClick(); compose.onNodeWithContentDescription("Page 2").performClick(); compose.onNodeWithText("1 picked").assertIsDisplayed(); compose.onNodeWithText("To the front").performClick(); assertEquals(listOf(b.id, a.id), store.find("p")!!.sheets.map { it.id })
        compose.onNodeWithText("New PDF from these").performClick(); assertEquals(2, store.all.value.size); assertEquals(1, store.all.value.first { it.id != "p" }.sheets.size)
        drawn(); compose.onNodeWithContentDescription("Page 1").performClick(); drawn(); compose.onNodeWithText("Sign").performClick(); drawn(); save("paper-sign"); compose.onNodeWithText("Put it here").performClick(); drawn()
        val s = store.all.value.first { it.id != "p" }.sheets[0]; assertEquals(1, s.ink.size); compose.onNodeWithText("Remove ink").assertIsDisplayed(); compose.onNodeWithText("Turn").performClick(); assertEquals(1, store.all.value.first { it.id != "p" }.sheets[0].turn)
        compose.onNodeWithText("Corners").performClick(); drawn(); save("paper-corners"); compose.onNodeWithText("Whole picture").performClick(); compose.onNodeWithText("Done").performClick(); assertEquals(Quad.WHOLE, store.all.value.first { it.id != "p" }.sheets[0].quad)
    }
    @Test fun drawingASignatureKeepsIt() {
        val store = PaperStore(app); Autograph.forget(app); store.put(Paper("p", "Form", 1, listOf(store.photo(Desk.on(Desk.LEAN))))); compose.setContent { UltimateTheme { PaperApp(store, {}) } }; compose.onNodeWithText("Form").performClick(); drawn(); compose.onNodeWithContentDescription("Page 1").performClick(); drawn(); compose.onNodeWithText("Sign").performClick()
        compose.onNodeWithText("Use it").assertIsNotEnabled(); compose.onNodeWithContentDescription("Draw here").performTouchInput { down(percentOffset(0.2f, 0.6f)); for (i in 1..12) moveTo(percentOffset(0.2f + i * 0.05f, if (i % 2 == 0) 0.6f else 0.3f)); up() }; compose.onNodeWithText("Use it").performClick(); assertTrue(Autograph.read(app).isNotEmpty()); drawn(); compose.onNodeWithText("Drag it where it belongs.").assertIsDisplayed()
    }
    @Test fun sharingOffersSizeAndAPassword() { val store = PaperStore(app); store.put(Paper("p", "Form", 1, listOf(store.photo(Desk.on(Desk.LEAN))))); compose.setContent { UltimateTheme { PaperApp(store, {}) } }; compose.onNodeWithText("Form").performClick(); compose.onNodeWithText("Share or save").performClick(); compose.onNodeWithText("Small, for email").assertIsDisplayed(); compose.onNodeWithText("Share").assertIsEnabled(); compose.onNodeWithText("Save to phone").assertIsEnabled() }
    @Test fun aPasswordIsAskedForOnlyWhenWanted() { var w = Weight.Normal; var on by androidx.compose.runtime.mutableStateOf(false); compose.setContent { UltimateTheme { SendChoices(w, { w = it }, on, { on = it }, "", {}) } }; compose.onNodeWithText("Its password").assertDoesNotExist(); compose.onNodeWithText("Small, for email").performClick(); assertEquals(Weight.Small, w); compose.onNodeWithText("Password").performClick(); compose.onNodeWithText("Its password").assertExists() }
    @Test fun theCameraShowsWhatItFound() { val b = Desk.on(Desk.LEAN); compose.setContent { UltimateTheme { Viewfinder(PaperStore.find(b), 0.6f, true, false, false, null, 2, Desk.page().asImageBitmap(), {}, {}, {}, {}, {}) { Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } } }; drawn(); compose.onNodeWithText("Hold still").assertIsDisplayed(); compose.onNodeWithText("Done (2)").assertIsDisplayed(); save("paper-camera") }
}
