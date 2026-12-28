package app.ultimate.core

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.ultimate.core.alive.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The app's own buttons do everything Material's do, and every screen uses them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w400dp-h1000dp")
class ControlsTest {
    @get:Rule val compose = createComposeRule()

    private fun works(alive: Boolean) {
        var taps = 0; var on by mutableStateOf(false); var chip by mutableStateOf(false); var check by mutableStateOf(false); var v by mutableStateOf(0.2f); var ended = 0
        compose.setContent { CompositionLocalProvider(LocalAlive provides if (alive) AliveField() else null) { Column {
            FilledTonalButton({ taps++ }) { Text("tonal") }; OutlinedButton({ taps++ }) { Text("outlined") }; TextButton({ taps++ }) { Text("text") }; Button({ taps++ }) { Text("main") }; IconButton({ taps++ }) { Text("i") }
            TextButton({ taps += 100 }, enabled = false) { Text("off") }; Button({ taps += 100 }, enabled = false) { Text("main off") }; IconButton({ taps += 100 }, enabled = false) { Text("x") }
            Switch(on, { on = it }, Modifier.testTag("switch")); FilterChip(chip, { chip = !chip }, { Text("chip") }); Checkbox(check, { check = it }, Modifier.testTag("check"))
            Slider(v, { v = it }, Modifier.testTag("slider"), onValueChangeFinished = { ended++ }); LinearProgressIndicator({ 0.4f }, Modifier.testTag("bar"))
        } } }
        listOf("tonal", "outlined", "text", "main", "i").forEach { val b = compose.onNodeWithText(it).assertHasClickAction().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)); assertTrue("$it is easy to hit", b.fetchSemanticsNode().touchBoundsInRoot.height >= 47.5f * compose.density.density); b.performClick() }; assertEquals(5, taps)
        listOf("off", "main off", "x").forEach { compose.onNodeWithText(it).assertIsNotEnabled().performClick() }; assertEquals("one that is off does nothing", 5, taps)
        compose.onNodeWithTag("switch").assertIsOff().performClick(); assertTrue(on); compose.onNodeWithTag("switch").assertIsOn()
        compose.onNodeWithText("chip").assertIsNotSelected().performClick(); assertTrue(chip); compose.onNodeWithText("chip").assertIsSelected()
        compose.onNodeWithTag("check").assertIsOff().performClick(); assertTrue(check)
        compose.onNodeWithTag("slider").performSemanticsAction(SemanticsActions.SetProgress) { it(0.7f) }; assertEquals(0.7f, v, 0.01f); assertEquals(1, ended)
        assertEquals("a bar without a width of its own still has one", 240f, compose.onNodeWithTag("bar").getUnclippedBoundsInRoot().let { (it.right - it.left).value }, 1f)
    }
    @Test fun `they work in the app's own look`() = works(true)
    @Test fun `they work in the phone's look`() = works(false)

    @Test fun `words stay visible in a row you scroll`() {
        compose.setContent { CompositionLocalProvider(LocalAlive provides AliveField()) { androidx.compose.foundation.layout.Row(Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(true, {}, { Text("Outfits") }); AssistChip({}, { Text("Add one") }); FilterChip(false, {}, { Text("Color") }, trailingIcon = { Text("v") }); Button({}) { Text("Save it") }; TextButton({}) { Text("Not now") } } } }
        for (t in listOf("Outfits", "Add one", "Color", "Save it", "Not now")) assertTrue(t, compose.onNodeWithText(t, useUnmergedTree = true).getUnclippedBoundsInRoot().let { (it.right - it.left).value } > 2f)
    }
    @Test fun `how full a slider is`() { assertEquals(0.5f, part(15f, 10f..20f), 0f); assertEquals(0f, part(5f, 10f..20f), 0f); assertEquals(1f, part(99f, 10f..20f), 0f); assertEquals(0f, part(3f, 3f..3f), 0f); assertEquals(0f, part(Float.NaN, 0f..1f), 0f) }

    @Test fun `no screen uses the plain ones`() {
        val names = "Button|FilledTonalButton|OutlinedButton|TextButton|IconButton|FilledIconButton|FilledTonalIconButton|Switch|Slider|FilterChip|AssistChip|SuggestionChip|InputChip|LinearProgressIndicator|CircularProgressIndicator|Checkbox|RadioButton|DropdownMenu"
        val plain = Regex("import androidx\\.compose\\.material3\\.($names)\n|androidx\\.compose\\.material3\\.($names)\\s*[({]"); val use = Regex("(?<![\\w.])($names)\\s*[({]")
        val files = File("src").listFiles()!!.filter { !it.name.contains("est") }.flatMap { d -> File(d, "java").walkTopDown().filter { it.extension == "kt" && "core/alive" !in it.path } }; assertTrue("found the sources", files.size > 200)
        val bad = files.mapNotNull { f -> val s = f.readText(); val star = "import androidx.compose.material3.*\n" in s; val miss = plain.findAll(s).map { it.value.trim() } + if (star) use.findAll(s).map { it.groupValues[1] }.filter { "import app.ultimate.core.alive.$it\n" !in s && "fun $it(" !in s } else emptySequence()
            miss.toSet().takeIf { it.isNotEmpty() }?.let { "${f.path}: $it" } }
        assertEquals("import these from app.ultimate.core.alive", emptyList<String>(), bad)
    }
}
