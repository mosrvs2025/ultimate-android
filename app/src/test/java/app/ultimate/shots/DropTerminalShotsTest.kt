package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.edge.GooColour
import app.ultimate.terminal.DropPanel
import app.ultimate.terminal.DropResult
import app.ultimate.terminal.DropTab
import app.ultimate.terminal.Ran
import app.ultimate.terminal.SavedCommand
import app.ultimate.terminal.SavedMath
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

/** The drop-down terminal over a made-up screen. A shell can't start here, so the lines in it are written by hand. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w360dp-h800dp-notnight-xhdpi")
class DropTerminalShotsTest {
    @get:Rule val compose = createComposeRule()
    private val ice = Color(GooColour.ICE.argb)
    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir")?.let(::File) ?: return; dir.mkdirs(); compose.onRoot().captureRoboImage(dir.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) }
    private val ran = mutableListOf<String>(); private val kept = mutableListOf<SavedCommand>()
    private fun show(result: DropResult? = null, hosts: List<Pair<String, String>> = emptyList(), start: SavedCommand? = null) = compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF39476B), Color(0xFFB9785A))))) {
        DropPanel(listOf(DropTab("Shell 1", true), DropTab("web-01", false)), SavedMath.STARTERS, ice, Modifier.height(480.dp), setOf("CTRL"), result = result, hosts = hosts, start = start, watch = true, onRun = { ran += it.id }, onSave = { kept += it }, make = { SavedCommand("n", "", "") }) { m ->
            Column(m.padding(6.dp)) { listOf("ult:Download \$ ls -lt | alfie what is newest", "The newest file is holiday-plan.pdf,", "from today at 9:12. Before that, two", "photos from yesterday evening.", "ult:Download \$ squeeze \"\$(last video)\"", "Shrinking walk.mp4…", "184 MB → 21 MB", "ult:Download \$ ").forEach { Text(it, color = Color(0xFFD5DEEC), fontFamily = FontFamily.Monospace, fontSize = 12.sp) } }
        }
    } } }

    @Test fun aTapRunsOneOfYours() { show(); compose.onNodeWithText("Battery").performClick(); assertEquals(listOf("battery"), ran); save("drop-terminal") }
    @Test fun keepingACommand() {
        show(hosts = listOf("h" to "Home server")); compose.onNodeWithContentDescription("Keep a command").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("Name, like Restart the site").performTextInput("Restart the site"); compose.onNodeWithText("Command").performTextInput("sudo systemctl restart site"); compose.onNodeWithText("Home server", useUnmergedTree = true).assertExists()
        save("drop-terminal-keep"); compose.onNodeWithText("Save").performSemanticsAction(SemanticsActions.OnClick); compose.waitForIdle()
        assertEquals(listOf(SavedCommand("n", "Restart the site", "sudo systemctl restart site")), kept)
    }
    @Test fun changingOneCanBeSaidToTheWatch() { show(start = SavedMath.STARTERS[0].copy(command = "rm -r /sdcard/old", wrist = true)); compose.onNodeWithText("the watch doesn't ask twice", substring = true).assertExists(); compose.onNodeWithText("Remove").assertExists() }
    @Test fun whatAComputerSaid() { show(DropResult("Restart the site", "Home server", Ran("site.service: active (running)", 0, 3))); compose.onNodeWithText("Home server · Done in 3 s").assertIsDisplayed(); save("drop-terminal-far"); assertTrue(true) }
}
