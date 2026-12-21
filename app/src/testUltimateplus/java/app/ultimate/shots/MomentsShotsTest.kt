package app.ultimate.shots

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.launcher.HomeApp
import app.ultimate.launcher.LauncherHome
import app.ultimate.launcher.LauncherRepo
import app.ultimate.moments.AppRef
import app.ultimate.moments.DriveFacts
import app.ultimate.moments.MomentFacts
import app.ultimate.moments.RecordingFacts
import app.ultimate.moments.SmallVideoFacts
import app.ultimate.moments.VideoFacts
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The moment card on the home screen, with made-up facts. The checks always run; the pictures only with -Pscreenshots. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xxhdpi")
class MomentsShotsTest {
    @get:Rule val compose = createComposeRule()
    private val now = System.currentTimeMillis()
    private val opened = mutableListOf<Pair<String, String?>>()

    private fun show(f: MomentFacts): LauncherRepo {
        val repo = LauncherRepo(ApplicationProvider.getApplicationContext())
        val apps = listOf("Camera", "Discord", "Gmail", "Maps", "Messages", "Phone", "Photos", "Spotify", "Weather", "YouTube")
        repo.seed(apps.map { HomeApp(it.lowercase(), it) }, listOf("phone", "messages", "camera", "discord"))
        repo.seedMoments(f)
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { LauncherHome(repo, 0, {}, autoLoad = false, onOpenTool = { t, s -> opened += t to s }) } }
        compose.mainClock.advanceTimeBy(1_500)
        return repo
    }
    private fun save(name: String) {
        val out = System.getProperty("screenshots.dir")?.let(::File)?.apply { mkdirs() }?.resolve("$name.png") ?: return
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)))
    }

    @Test fun driving() {
        show(MomentFacts(now, DriveFacts(now, true, "My car", maps = AppRef("maps", "Maps"), music = AppRef("spotify", "Spotify"), otherPhone = Triple("p", "Rear phone", false))))
        compose.onNodeWithText("Connected to My car").assertIsDisplayed()
        compose.onNodeWithText("Rear phone camera").assertIsDisplayed()
        save("moment_driving")
        compose.onNodeWithText("+ Dash cam").performClick()
        assertEquals(listOf<Pair<String, String?>>("drive" to "car+cam"), opened)
    }

    @Test fun dashCamStopped() {
        show(MomentFacts(now, DriveFacts(0, false, interruptedSince = now - 60_000)))
        compose.onNodeWithText("Resume").assertIsDisplayed()
        save("moment_dashcam_stopped")
    }

    @Test fun recordingPutAway() {
        show(MomentFacts(now, recording = RecordingFacts("r", "content://r/1", "Recording Dec 21, 2:10 PM", 312_000, now - 60_000, false)))
        compose.onNodeWithText("Transcript").assertIsDisplayed()
        save("moment_recording")
        compose.onNodeWithContentDescription("Put this away").performClick()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithText("Transcript").assertDoesNotExist()
    }

    @Test fun bigVideo() {
        show(MomentFacts(now, bigVideo = VideoFacts("content://v/1", 412_000_000, now - 60_000, true), discord = true))
        compose.onNodeWithText("Fit for Discord").assertIsDisplayed()
        save("moment_big_video")
    }

    @Test fun smallerVideo() {
        show(MomentFacts(now, smallVideo = SmallVideoFacts("s", "content://v/2", 412_000_000, 9_400_000, now - 60_000), discord = true))
        compose.onNodeWithText("Send in Discord").assertIsDisplayed()
        save("moment_smaller_video")
    }
}
