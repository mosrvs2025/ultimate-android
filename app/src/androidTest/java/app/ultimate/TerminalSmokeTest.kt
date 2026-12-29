package app.ultimate

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.ultimate.home.Route
import app.ultimate.terminal.DropTerminal
import app.ultimate.terminal.SavedCommand
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real PTY/JNI and UI tests: Robolectric cannot reproduce native shell startup or hidden API enforcement. */
@RunWith(AndroidJUnit4::class)
class TerminalSmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = ui.activity.application as UltimateApp

    private fun output(): String {
        var result = ""
        ui.runOnIdle { result = app.terminal.current.value?.emulator?.screen?.transcriptText.orEmpty() }
        return result
    }

    /** Opens the terminal the way the Jump panel and orb do (the bottom bar holds Home, Library and Activity). */
    private fun openTerminal() = ui.runOnIdle { app.shell.open(app.tools.first { it.id == "terminal" }) }

    private fun awaitOutput(text: String) {
        ui.waitUntil(15_000) { output().contains(text) }
    }

    @Test fun shellLaunchesRunsPhoneCommandsAndSurvivesNavigation() {
        openTerminal()
        awaitOutput("Ultimate terminal")
        ui.runOnIdle {
            assertNull(app.terminal.error.value)
            assertTrue(app.terminal.current.value!!.isRunning)
            app.terminal.type("printf 'ULT_%s\\n' SHELL_OK", false)
        }
        // Exercise the on-screen Enter key, not just the manager.
        ui.onNodeWithText("ENTER").performScrollTo().performClick()
        awaitOutput("ULT_SHELL_OK")
        ui.runOnIdle { app.terminal.type("help", true) }
        awaitOutput("Phone commands")
        ui.runOnIdle { app.shell.showLibrary() }
        openTerminal()
        awaitOutput("ULT_SHELL_OK")
        ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
        ui.runOnIdle { assertEquals(Route.Library, app.shell.route.value) }
        ui.onNodeWithText("Home").assertIsDisplayed()
    }

    /** The same shell from the top of the screen, a saved command by a tap, and commands run with no screen, as the watch does. */
    @Test fun dropsDownAndRunsSavedCommands() {
        val gone = java.util.concurrent.atomic.AtomicBoolean()
        // An earlier test may have left the terminal's own page open, with the same buttons on it.
        ui.runOnIdle { app.shell.showHome() }
        ui.waitForIdle()
        ui.runOnUiThread {
            ui.activity.addContentView(androidx.compose.ui.platform.ComposeView(ui.activity).apply { setContent { DropTerminal(this@TerminalSmokeTest.app, androidx.compose.ui.graphics.Color.Cyan, true, onFull = {}, onGone = { gone.set(true) }) } },
                android.view.ViewGroup.LayoutParams(-1, -1))
        }
        awaitOutput("Ultimate terminal")
        val saved = app.terminal.saved
        // First in the row, and a name nothing behind the panel has.
        val before = saved.all.value
        ui.runOnIdle { before.forEach { saved.remove(it.id) }; saved.put(SavedCommand("mine", "ult-check", "printf 'ULT_%s\\n' SAVED_OK")) }
        ui.onNodeWithText("ult-check").performClick()
        awaitOutput("ULT_SAVED_OK")
        ui.runOnIdle { saved.remove("mine"); before.forEach(saved::put) }
        fun run(c: String) = kotlinx.coroutines.runBlocking { saved.run(SavedCommand("x", "x", c), 20) }
        run("battery").let { assertEquals(it.text, 0, it.code); assertTrue(it.text, it.text.contains("%")) }
        run("echo from the watch | clip").let { assertEquals(it.text, 0, it.code) }
        run("clip").let { assertEquals("read, not wiped", "from the watch", it.text) }
        run("battery | alfie is it full").let { assertEquals("no brain here, and it says so", 1, it.code); assertTrue(it.text, it.text.contains("brain")) }
        ui.onNodeWithContentDescription("Put it away").performClick()
        ui.waitUntil(5_000) { gone.get() }
        ui.runOnIdle { assertTrue("the shell goes on", app.terminal.current.value!!.isRunning) }
    }

    @Test fun exitedShellKeepsItsOutputAndCanBeReplaced() {
        openTerminal()
        awaitOutput("Ultimate terminal")
        ui.runOnIdle { app.terminal.type("exit 7", true) }
        ui.waitUntil(15_000) {
            var exited = false
            ui.runOnIdle { exited = app.terminal.current.value?.isRunning == false }
            exited
        }
        ui.onNodeWithText("Shell exited (7)").assertIsDisplayed()
        ui.runOnIdle { assertTrue(app.terminal.sessions.value.contains(app.terminal.current.value)) }
        ui.onNodeWithText("New shell").performClick() // the exit banner's button
        awaitOutput("Ultimate terminal")
        ui.runOnIdle { assertTrue(app.terminal.current.value!!.isRunning) }
    }
}
