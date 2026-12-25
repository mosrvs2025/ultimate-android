package app.ultimate.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.inbox.LiveNotifications
import app.ultimate.inbox.Waiting
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.LauncherSettings
import app.ultimate.launcher.Looks
import app.ultimate.launcher.ShadeHost
import app.ultimate.launcher.ShadePull
import app.ultimate.launcher.UltimateShade
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Ultimate's shade with made-up notifications: open, halfway down, hidden, on paper and unfolded; and pulled down and lifted by a finger. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w352dp-h780dp-notnight-xxhdpi")
class ShadeShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private var gone = 0
    private lateinit var pull: ShadePull

    @After fun clear() { LiveNotifications.waiting.value = emptyMap() }

    private fun waiting() {
        app.notificationLog.connected(true); val now = System.currentTimeMillis()
        LiveNotifications.waiting.value = listOf(Waiting("a", "chat", "Messages", "Sam", "Are we still on for lunch? I can pick you up at noon.", now - 120_000),
            Waiting("b", "mail", "Mail", "Your parcel is on its way", "It should be with you tomorrow.", now - 1_500_000), Waiting("c", "cal", "Calendar", "Dentist", "Tomorrow at 9:30", now - 7_200_000)).associateBy { it.key }
    }
    private fun open(at: Float = 1f, look: (LauncherSettings) -> LauncherSettings = { it }) {
        val repo = LauncherRepo(app); repo.update(look)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { val scope = rememberCoroutineScope(); pull = androidx.compose.runtime.remember { ShadePull(scope, true) { gone++ } }; Box(Modifier.fillMaxSize().background(Color(0xFF33507A))) { UltimateShade(repo, pull, ShadeHost({}, {}, {}, screenshot = {}, lock = {})) } } }
        compose.waitForIdle(); compose.runOnIdle { pull.grab(1_000f); pull.by(at * 1_000f) }; compose.mainClock.advanceTimeBy(1_200); compose.waitForIdle()
    }
    private fun shot(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.6))) } }

    @Test fun out() { waiting(); open(); compose.onNodeWithText("Sam").assertExists(); shot("shade") }
    @Test fun halfway() { waiting(); open(0.55f); shot("shade-halfway") }
    @Test fun paper() { waiting(); open { Looks.paper.apply(it) }; shot("shade-paper") }
    @Test @Config(qualifiers = "w844dp-h720dp-notnight-xhdpi") fun unfolded() { waiting(); open(); shot("shade-unfolded") }

    @Test fun hidingKeepsNamesAndWordsAway() {
        waiting(); open(); compose.onNodeWithContentDescription("Hide what they say").performClick(); compose.mainClock.advanceTimeBy(600); compose.waitForIdle()
        for (t in listOf("Sam", "Messages", "Dentist")) assertEquals(t, 0, compose.onAllNodesWithText(t).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("Show what they say").performClick()
    }

    @Test fun pushingItUpPutsItAway() {
        app.notificationLog.connected(true); open(); compose.onRoot().performTouchInput { swipeUp(durationMillis = 150) }; compose.mainClock.advanceTimeBy(1_500); compose.waitForIdle()
        assertEquals(1, gone); assertEquals(0f, pull.at, 0.001f)
    }

    @Test fun withoutAccessItSaysSoInsteadOfAllClear() {
        app.notificationLog.connected(false); open(); compose.onNodeWithText("Let me see your notifications and they show up here.").assertExists()
        assertTrue(compose.onAllNodesWithText("All clear. Nothing needs you.").fetchSemanticsNodes().isEmpty())
    }
}
