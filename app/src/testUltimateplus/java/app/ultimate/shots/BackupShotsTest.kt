package app.ultimate.shots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.backup.Backup
import app.ultimate.backup.BackupScreen
import app.ultimate.core.UltimateTheme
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h1100dp-notnight-xxhdpi")
class BackupShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun save(name: String) { System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    @Test fun itWaitsForTheSamePasswordTwice() {
        File(app.filesDir, "keepsakes.json").writeText("[]"); File(app.filesDir, "keepsakes").mkdirs(); File(app.filesDir, "keepsakes/1.m4a").writeBytes(ByteArray(163_000)); File(app.filesDir, "reminders.json").writeText("[]")
        compose.setContent { UltimateTheme { BackupScreen(Backup(app, "3.49.0", 10), {}, work = kotlin.coroutines.EmptyCoroutineContext) } }
        compose.onNodeWithText("Keepsakes", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Save it somewhere").assertIsNotEnabled(); compose.onNodeWithText("Choose a password").performTextInput("short"); compose.onNodeWithText("At least 8 characters").assertIsDisplayed()
        compose.onNodeWithText("Choose a password").performTextReplacement("short and sweet"); compose.onNodeWithText("The two aren't the same yet").assertIsDisplayed()
        compose.onNodeWithText("The same again").performTextReplacement("short and sweet"); compose.onNodeWithText("Save it somewhere").assertIsEnabled().let { save("backup") }
    }

    @Test fun aLockedYouPageKeepsItsDataIn() {
        var asked = 0; var shut by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent { UltimateTheme { BackupScreen(Backup(app, "3.49.0", 10), {}, work = kotlin.coroutines.EmptyCoroutineContext, locked = { shut }, unlock = { asked++; shut = false }) } }
        compose.onNodeWithText("Save it somewhere").assertDoesNotExist(); compose.onNodeWithText("Unlock You first").performClick(); compose.onNodeWithText("Save it somewhere").assertIsDisplayed(); org.junit.Assert.assertEquals(1, asked)
    }
}
