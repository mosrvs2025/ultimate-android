package app.ultimate.shots

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.studio.*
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

/** The video editor as a person uses it: opened, a film chosen, text put on it, a cut given a transition. Made-up clips only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xhdpi")
class VideoEditorShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private fun shot(name: String) { compose.waitForIdle(); dir?.let { d -> compose.onAllNodes(isRoot()).onLast().captureRoboImage(d.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    private val film = StudioProject(id = "f", name = "Beach day", shape = CanvasShape.Portrait, clips = listOf(
        StudioClip(id = "a", uri = Uri.parse("file:///none/a.mp4").toString(), name = "Waves", sourceMs = 9_000, endMs = 2_500),
        StudioClip(id = "b", uri = Uri.parse("file:///none/b.mp4").toString(), name = "Walk", sourceMs = 9_000, endMs = 3_000),
    ))
    private fun manager(vararg films: StudioProject): StudioManager {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>()
        File(app.filesDir, "studio").apply { mkdirs() }.let { d -> d.listFiles()?.forEach { it.deleteRecursively() }; films.forEach { File(d, "${it.id}.project").writeText(StudioJson.encode(it)) } }
        return StudioManager(app, app.work).also { m -> compose.waitUntil(5_000) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); !m.loading.value } }
    }
    private fun open(m: StudioManager) { compose.setContent { UltimateTheme { StudioScreen(m, {}) } } }

    @Test fun opensOnTheFilmsAndDeletingOneAsksFirst() {
        val m = manager(film, film.copy(id = "g", name = "Dinner", updatedAt = 5)); open(m)
        compose.onNodeWithText("New video").assertIsDisplayed(); shot("video-home")
        compose.onNodeWithContentDescription("Delete Dinner").performClick(); compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Dinner").assertDoesNotExist(); assertEquals(listOf("f"), m.projects.value.map { it.id })
    }

    @Test fun textIsAddedChangedAndStyledAndEachIsOneUndo() {
        val m = manager(film); open(m); compose.onNodeWithText("Beach day").performClick()
        shot("video-editor")
        compose.onNodeWithText("Text").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Golden hour"); shot("video-typing"); compose.onAllNodesWithText("Add").onLast().performClick()
        assertEquals("Golden hour", m.project.value.layers.single().text)
        compose.onNodeWithText("Label").performClick(); shot("video-text")
        compose.onNodeWithText("Change words").performClick(); compose.onNode(hasSetTextAction()).performTextReplacement("Sunset"); compose.onNodeWithText("Save").performClick()
        assertEquals("Sunset" to LayerStyle.Label, m.project.value.layers.single().let { it.text to it.style })
        compose.runOnIdle { m.undo(); m.undo() }; assertEquals("Golden hour" to LayerStyle.Outline, m.project.value.layers.single().let { it.text to it.style })
    }

    @Test fun aTextBarIsDraggedOnTheTimelineAsOneStep() {
        val m = manager(film.copy(layers = listOf(StudioLayer(id = "t", kind = LayerKind.Text, text = "Hello", startMs = 0, endMs = 1_000)))); open(m)
        compose.onNodeWithText("Beach day").performClick()
        val bar = { compose.onAllNodes(hasText("Hello") and hasClickAction()).onLast() }
        bar().performClick(); compose.waitForIdle()
        bar().performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(10f, 0f)) }; up() }
        compose.waitForIdle(); val l = m.project.value.layers.single()
        assertTrue("moved to ${l.startMs}", l.startMs > 300); assertEquals(1_000L, l.durationMs)
        compose.runOnIdle { m.undo() }; assertEquals("one drag, one undo", 0L, m.project.value.layers.single().startMs)
    }

    @Test fun theSquareOnACutGivesItATransition() {
        val m = manager(film); open(m); compose.onNodeWithText("Beach day").performClick()
        compose.onNodeWithContentDescription("Add a transition").performClick(); compose.onNodeWithText("Zoom").performClick()
        assertEquals(listOf(Join.Cut, Join.Zoom), m.project.value.clips.map { it.join }); shot("video-transition")
    }

    @Test @Config(qualifiers = "w720dp-h820dp-notnight-xhdpi") fun onAnUnfoldedScreenTheToolSitsBesideThePicture() {
        val m = manager(film); open(m); compose.onNodeWithText("Beach day").performClick()
        compose.onNodeWithText("Adjust").performClick(); compose.onNodeWithText("Warmth").assertIsDisplayed(); shot("video-wide")
    }
}
