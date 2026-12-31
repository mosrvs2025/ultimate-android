package app.ultimate.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.glow.GlowColor
import app.ultimate.glow.ZapLayer
import app.ultimate.glow.Zaps
import app.ultimate.inlight.*
import app.ultimate.sessions.SessionFace
import app.ultimate.sessions.SessionTool
import app.ultimate.sessions.Setting
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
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

/** Food, Inner Light, sound sessions and the electric walls, with made-up meals and people. Pictures only when asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h840dp-night-xxhdpi")
class CalmShotsTest {
    @get:Rule val compose = createComposeRule()
    private val dir = System.getProperty("screenshots.dir")?.let(::File)
    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(name: String, node: SemanticsNodeInteraction = compose.onRoot()) { if (dir != null) node.captureRoboImage(File(dir.apply { mkdirs() }, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun page(content: @Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize()) { content() } } }; settle() }
    private fun settle() { repeat(6) { compose.mainClock.advanceTimeBy(300); compose.waitForIdle() } }
    private val foods by lazy { Foods(listOf(File("src/vision/assets/foods.txt"), File("app/src/vision/assets/foods.txt")).first { it.exists() }.readLines().asSequence()) }

    @Test fun aMealIsUnderstoodAndAdded() { var got: FoodEntry? = null; page { AddFood(emptyList(), true, {}, { got = it }, "two fried eggs, toast with butter and a coffee", foods) }; save("food", compose.onNode(isDialog()))
        compose.onNodeWithText("Likely", substring = true).assertExists(); compose.onNodeWithText("Add").performSemanticsAction(SemanticsActions.OnClick); val e = got!!; assertTrue("${e.kcal}", e.kcal!! in 200..450); assertTrue(e.low!! < e.kcal!! && e.kcal!! < e.high!!) }
    @Test fun withoutCaloriesNoneAreShown() { var got: FoodEntry? = null; page { AddFood(emptyList(), false, {}, { got = it }, "a banana", foods) }; compose.onNodeWithText("calories", substring = true).assertDoesNotExist(); compose.onNodeWithText("Add").performSemanticsAction(SemanticsActions.OnClick); assertEquals("a banana", got!!.text) }
    @Test fun whatYouAlwaysHaveIsOneTap() { var got: FoodEntry? = null; page { AddFood(listOf(FoodEntry("1", 3, 3, "Breakfast", "Oatmeal with berries", 290, 240, 350, 9)), true, {}, { got = it }, "", foods) }; save("food-again", compose.onNode(isDialog())); compose.onNodeWithText("Oatmeal with berries", substring = true).performSemanticsAction(SemanticsActions.OnClick); assertEquals(290, got!!.kcal); assertNotEquals("1", got!!.id) }

    @Test fun healthComesFirst() { page { Box(Modifier.fillMaxSize().background(Color(0xFF0A0A18))) { AskFace({}) {} } }; save("inner-light-ask"); compose.onNodeWithText("epilepsy?", substring = true).assertExists() }
    @Test fun picking() { page { Box(Modifier.fillMaxSize().background(Color(0xFF0A0A18))) { PickFace(true, true, true, 3, LightTaste(), {}, {}) {} } }; save("inner-light") }
    @Test fun soundSessions() { page { SessionTool().Screen({}, ToolLaunch()) }; save("sound-sessions"); compose.onNodeWithText("Start").assertExists() }
    @Test fun aSessionBreathes() { var stop = 0; page { SessionFace(Setting(180, 6, true, true, false), {}, 5, {}, true, 187, { 0.8f }, 64, "", false, false, true, {}, {}, {}) { stop++ } }; save("sound-sessions-on"); compose.onNodeWithText("3:07").assertExists(); compose.onNodeWithText("Following your pulse, 64").assertExists(); compose.onNodeWithText("Stop").performSemanticsAction(SemanticsActions.OnClick); assertEquals(1, stop) }
    @Test fun lightning() { val now = System.nanoTime(); Zaps.clear(); Zaps.charge(Offset(700f, 1_250f), 110f); Zaps.strike(Offset(0f, 900f), 1f, Offset(700f, 1_250f)); Zaps.finger(1, Offset(1e6f, 1_700f)); page { Box(Modifier.fillMaxSize().background(Color(0xFF05060F))) { ZapLayer(GlowColor.Ocean.at(80), 40.dp, Modifier.fillMaxSize(), still = now + 120_000_000L) } }; save("zap"); Zaps.clear() }
}
