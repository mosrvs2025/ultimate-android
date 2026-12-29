package app.ultimate.shots

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.alfie.Conversation
import app.ultimate.alfie.LocalChat
import app.ultimate.core.UltimateTheme
import app.ultimate.insights.AlfieCheck
import app.ultimate.insights.AlfieLog
import app.ultimate.insights.AlfieTurn
import app.ultimate.insights.BrainRun
import app.ultimate.insights.InsightsCollector
import app.ultimate.insights.InsightsReport
import app.ultimate.insights.InsightsSheet
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The report you copy and send yourself: it tests him, you mark what went wrong, and your words stay out unless you say so. All made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class ReportShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    @After fun back() { LocalChat.forTests = null; AlfieLog.clear(app) }
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { d -> val r = compose.onAllNodes(isRoot()); r[r.fetchSemanticsNodes().size - 1].captureRoboImage(d.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    @Test fun testMarkAndCopy() {
        val run = BrainRun(4_200, 5_100, 7_900, "the graphics chip", 48)
        LocalChat.forTests = object : LocalChat {
            override fun ready(context: Context) = true
            override fun wake(context: Context, history: Conversation?) = Unit
            override fun wakeEyes(context: Context) = Unit
            override suspend fun meant(context: Context, input: String): String? = null
            override suspend fun answer(context: Context, input: String, history: Conversation, grows: (String) -> Unit): String? = null
            override suspend fun plan(context: Context, message: String): String? = null
            override suspend fun page(context: Context, facts: List<app.ultimate.alfie.Note>, week: Boolean): String? = null
            override suspend fun recall(context: Context, said: List<String>): String? = null
            override suspend fun look(context: Context, picture: String, question: String, history: Conversation, grows: (String) -> Unit): String? = null
            override suspend fun read(context: Context, picture: String): String? = null
            override suspend fun checkup(context: Context, step: (Int, Int) -> Unit) = listOf(AlfieCheck("A hint", true, run), AlfieCheck("A whole day", false, run))
            override fun setup(context: Context) = listOf("Brain" to "a made-up one")
        }
        AlfieLog.clear(app); AlfieLog.add(app, AlfieTurn(1, "directions", 30, 60, null, "I have an easy way to turn that off", "Finding the way")); AlfieLog.add(app, AlfieTurn(2, "a question", 700, 6_000, run, "How long did I sleep", "Six hours and a bit."))
        compose.setContent { UltimateTheme { InsightsSheet(app) {} } }; compose.waitForIdle()
        compose.onNodeWithText("Test ", substring = true).performScrollTo().performClick(); compose.waitForIdle(); compose.onNodeWithText("1 of 2 went well", substring = true).assertIsDisplayed()
        compose.onNodeWithText("easy way", substring = true).performScrollTo().performClick(); compose.waitForIdle(); assertTrue(AlfieLog.turns.value.first().wrong); save("report")
        val shut = kotlinx.coroutines.runBlocking { InsightsReport.markdown(InsightsCollector.collect(app, false, "", false, emptyList())) }; val open = kotlinx.coroutines.runBlocking { InsightsReport.markdown(InsightsCollector.collect(app, false, "", true, emptyList())) }
        assertFalse(shut, "easy way" in shut); assertTrue(open, "easy way" in open && "WRONG" in shut && "Running in the background now" in shut && "Battery use, last 24 h" in shut)
    }
}
