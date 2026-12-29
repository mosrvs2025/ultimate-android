package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.terminal.SavedCommand
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Runs without a screen, where there is an Android-like shell (`/system/bin/sh`). The emulator test does it with the app's own commands. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class SavedRunTest {
    private val saved get() = ApplicationProvider.getApplicationContext<UltimateApp>().terminal.saved
    private fun run(cmd: String, s: Long = 10) = runBlocking { saved.run(SavedCommand("x", "x", cmd), s) }
    @Test fun runsAndSaysHowItWent() {
        assumeTrue(BuildConfig.HAS_TERMINAL && File("/system/bin/sh").exists())
        assertEquals("hi there" to 0, run("echo 'hi there'").let { it.text to it.code }); assertEquals("x y" to 3, run("echo \"x y\"; exit 3").let { it.text to it.code })
        val long = run("i=0; while [ \$i -lt 20000 ]; do echo line \$i; i=\$((i+1)); done"); assertEquals(0, long.code); assertTrue(long.text.endsWith("line 19999")); assertTrue(long.text.length <= 80_000)
        val slow = run("echo begun; sleep 30", 1); assertNull(slow.code); assertEquals("begun", slow.text); assertTrue(slow.seconds < 5)
        assertEquals("nobody can type, so a question gets no answer", "end", run("read a; echo \$a end").text.trim())
    }
}
