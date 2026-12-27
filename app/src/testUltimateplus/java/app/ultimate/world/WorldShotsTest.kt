package app.ultimate.world

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The map with made-up places in the sea. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class WorldShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun hours(vararg on: IntRange) = List(24) { h -> if (on.any { h in it }) 10 else 0 }
    private fun place(name: String, e: Double, n: Double, h: List<Int>) = WorldPlace(name, 10.0 + n / 111_132, -30.0 + e / 109_450, 15, 0L, 86_400_000L * 20, 30, h, listOf(PlaceThing("Wi-Fi", "$name net", -48, 1f), PlaceThing("Bluetooth", "$name speaker", -60, .8f)))
    private val places = listOf(place("Home", 0.0, 0.0, hours(0..8, 19..23)), place("Work", 1_900.0, 1_300.0, hours(10..17)), place("Gym", -900.0, 1_500.0, hours(18..18)))
    private fun pin(name: String, kind: String, e: Double, n: Double, w: Int, best: Int, mine: Boolean = false) = Pin(name, kind, name, 10.0 + n / 111_132, -30.0 + e / 109_450, w, 9, best, 0L, mine)
    private val pins = listOf(pin("Reef 5G", "Wi-Fi", 6.0, 9.0, 8, -44, true), pin("Neighbour", "Wi-Fi", -34.0, 20.0, 22, -74), pin("Kitchen speaker", "Bluetooth", -9.0, -12.0, 7, -50, true), pin("TV", "Bluetooth", 16.0, -20.0, 10, -58, true))
    private fun show(walking: Boolean = false, you: Step? = null, p: List<WorldPlace> = places, streets: Boolean? = false, onShare: () -> Unit = {}, onWalk: () -> Unit = {}, onTiles: (Boolean) -> Unit = {}) {
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { WorldPage(p, if (p.isEmpty()) emptyList() else pins, walking, you, null, streets, { null }, onTiles, onWalk, onShare, {}) } }; compose.mainClock.advanceTimeBy(2_500) }

    @Test fun allOfThem() {
        var shared = 0; show(onShare = { shared++ }); compose.onNodeWithText("Your world").assertExists(); save("world"); compose.onNodeWithText("Give it to an AI").performClick(); assertEquals(1, shared)
        compose.onNodeWithContentDescription("Hour of the day").performSemanticsAction(SemanticsActions.SetProgress) { it(14f) }; compose.mainClock.advanceTimeBy(500); compose.onNodeWithText("2 pm · Work").assertExists(); save("world-hour")
    }
    @Test fun walkingAround() { show(walking = true, you = Step(1, 10.0, -30.0, 9)); compose.onNodeWithText("4 things so far", substring = true).assertExists(); save("world-walk") }
    @Test fun noNameCoversAnother() {
        val all = (0 until 12).map { Name("Speaker $it", androidx.compose.ui.geometry.Offset(300f + it % 4 * 30, 300f + it / 4 * 25), it % 3, 255) }; val got = spread(all, { it.length * 16f }, 30f, 24f)
        assertTrue("some fit", got.size >= 4); for (a in got) for (b in got) if (a !== b) assertFalse("${a.first.text} on ${b.first.text}", a.second.overlaps(b.second)); assertEquals("the important one is placed first", 0, got.first().first.rank)
    }
    @Test fun nothingYet() { var walks = 0; show(p = emptyList(), onWalk = { walks++ }); compose.onNodeWithText("Map this place").performClick(); assertEquals(1, walks); save("world-empty") }
    @Test fun streetsAreAskedForFirst() { var said: Boolean? = null; show(streets = null, onTiles = { said = it }); compose.onNodeWithText("No thanks").performClick(); assertEquals(false, said) }
    @Test fun theFileLeavesOutWhereYouLive() {
        var t = ""; compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { androidx.compose.material3.Surface { SharePage(places, pins, { t = it }) {} } } }; compose.mainClock.advanceTimeBy(500); save("world-share")
        compose.onNodeWithText("Copy").performClick(); assertFalse("10.000" in t); compose.onNodeWithText("Exact locations").performClick(); compose.mainClock.advanceTimeBy(500); compose.onNodeWithText("Copy").performClick(); assertTrue("10.00000" in t)
        compose.onNodeWithText("Anyone who gets this file", substring = true).assertExists()
    }
}
