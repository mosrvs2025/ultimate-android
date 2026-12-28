package app.ultimate.shots

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.*
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Every control once, resting, on, off and held. */
@OptIn(ExperimentalLayoutApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-night-xhdpi", application = android.app.Application::class)
class ControlsShotsTest {
    @get:Rule val compose = createComposeRule()
    @Test fun `all of them`() { compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Scaffold { p -> Column(Modifier.fillMaxSize().padding(p).padding(20.dp), Arrangement.spacedBy(14.dp)) {
            Button({}, Modifier.fillMaxWidth().height(54.dp)) { Text("Start") }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { FilledTonalButton({}) { Text("Share") }; OutlinedButton({}) { Text("Preview") }; TextButton({}) { Text("Not now") } }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Button({}, enabled = false) { Text("Start") }; FilledTonalButton({}, enabled = false) { Text("Share") }; OutlinedButton({}, enabled = false) { Text("Preview") } }
            Row(verticalAlignment = Alignment.CenterVertically) { IconButton({}) { Icon(Icons.Rounded.Search, "Search") }; FilledTonalIconButton({}) { Icon(Icons.Rounded.Edit, "Edit") }; FilledIconButton({}) { Icon(Icons.Rounded.PlayArrow, "Play") }; FilledIconButton({}, enabled = false) { Icon(Icons.Rounded.PlayArrow, "Off") }; CircularProgressIndicator(Modifier.size(28.dp)); Spacer(Modifier.width(14.dp)); CircularProgressIndicator({ 0.7f }, Modifier.size(28.dp)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilterChip(true, {}, { Text("Today") }); FilterChip(false, {}, { Text("This week") }); FilterChip(true, {}, { Text("Starred") }, leadingIcon = { Icon(Icons.Rounded.Star, null, Modifier.size(18.dp)) }); AssistChip({}, { Text("Add") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) }); FilterChip(false, {}, { Text("Off") }, enabled = false) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) { Switch(true, {}); Switch(false, {}); Switch(true, {}, enabled = false); Checkbox(true, {}); Checkbox(false, {}); RadioButton(true, {}); RadioButton(false, {}) }
            Slider(0.6f, {}); Slider(2f, {}, valueRange = 0f..4f, steps = 3); Slider(0.4f, {}, enabled = false); LinearProgressIndicator({ 0.65f }, Modifier.fillMaxWidth()); LinearProgressIndicator(Modifier.fillMaxWidth())
        } } } }
        compose.mainClock.advanceTimeBy(1_000); save("controls")
        compose.onAllNodesWithText("Share").onFirst().performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(260); save("controls-held") }
    private fun save(n: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$n.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) } }
}
