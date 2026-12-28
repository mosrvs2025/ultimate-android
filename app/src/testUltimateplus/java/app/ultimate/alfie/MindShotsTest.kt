package app.ultimate.alfie

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The web of your days, from made-up links. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w384dp-h832dp-xhdpi")
class MindShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun l(a: String, b: String, before: Boolean, w: Double, o: Double) = Link(a, b, before, w, o, 0.001, 30)
    private val links = listOf(l("a late shift", "less sleep", true, 0.82, 0.2), l("less sleep", "more screen time", false, 0.7, 0.22), l("carts", "more steps", false, 0.9, 0.15), l("sweeps", "less steps", false, 0.6, 0.2), l("lo-fi beats", "more focus", false, 0.66, 0.24), l("kim", "more photos", false, 0.7, 0.1))
    private fun show(l: List<Link>?, days: Int, crossed: Int = 0, keeps: Boolean = false, onKeep: (Boolean) -> Unit = {}, onWrong: (Link) -> Unit = {}) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { MindPage(l, days, crossed, onWrong, {}, keeps, onKeep, {}) } }; compose.mainClock.advanceTimeBy(1_200) }

    @Test fun theWeb() {
        val wrong = ArrayList<String>(); show(links, 30, 1) { wrong += it.key }; compose.onNodeWithText("6 things go together in 30 days").assertIsDisplayed(); compose.onNodeWithText("Bring back the one you crossed out").assertExists(); save("mind-web")
        val d = MindMap.place(links) { it.startsWith("less ") || it.startsWith("more ") }.first { it.thing == "less sleep" }; val dp = compose.density.density
        compose.onNodeWithContentDescription("6 links between 11 things").performTouchInput { click(Offset(width / 2 + d.x * (width / 2 - 44 * dp), height / 2 + d.y * (height / 2 - 40 * dp))) }; compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText("Less sleep the day after a late shift: 82% of the time, 20% otherwise").assertIsDisplayed(); save("mind-picked")
        compose.onAllNodesWithText("Not true")[0].performClick(); assertEquals(1, wrong.size)
    }
    @Test fun nothingSureYet() { var kept: Boolean? = null; show(emptyList(), 9, onKeep = { kept = it }); compose.onNodeWithText("Nothing sure yet").assertIsDisplayed(); save("mind-empty"); compose.onNodeWithText("Remember my days for a year").performClick(); assertEquals(true, kept) }
    @Test fun stoppingAsksTwice() { var kept: Boolean? = null; show(links, 200, keeps = true, onKeep = { kept = it }); compose.onNodeWithText("I remember your days for a year. Stop").performClick(); compose.mainClock.advanceTimeBy(300); assertEquals(null, kept)
        compose.onNodeWithText("Tap again to throw away the days I kept").performClick(); assertEquals(false, kept) }
}
