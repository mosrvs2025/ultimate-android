package app.ultimate.models

import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.ai.ModelUse
import app.ultimate.alfie.ModelFile
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DAY = 86_400_000L

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h840dp-night-xxhdpi")
class ModelsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun save(name: String) { compose.waitForIdle(); System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }

    @Test fun everyDownloadIsListedOnceWithATool() { val all = Models.all(app)
        assertEquals(listOf("brain", "meaning", "eraser", "voice", "karaoke", "ears", "commands", "voices", "depth"), all.map { it.id })
        assertEquals(all.sortedByDescending { it.bytes }.map { it.id }, all.map { it.id }); all.forEach { m -> m.tool?.let { t -> assertTrue("$t for ${m.id}", app.tools.any { it.id == t }) }; assertTrue(m.by.isNotBlank() && m.without.endsWith(".")) }
        assertTrue("reachable", app.tools.any { it.id == "models" }) }
    @Test fun whatComesInsideIsReallyThere() = Models.within.forEach { assertNotNull(it.file, it.bytes(app)) }

    @Test fun twoFilesAreOneAndGoTogether() = runBlocking { org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_64_BIT_ABIS", arrayOf("arm64-v8a")); val words = listOf("one", "three"); fun f(i: Int) = object : ModelFile("https://example.com/$i", "made-up-$i.bin", words[i].length.toLong(), MessageDigest.getInstance("SHA-256").digest(words[i].toByteArray()).joinToString("") { "%02x".format(it) }, "made-up-$i", 0) {}
        val a = f(0); val b = f(1); val m = FileModel("made-up", "Made up", "x", "x", "x.", listOf(a, b)); assertEquals(8L, m.bytes); assertEquals(Stand.Missing, m.stand(app)); assertEquals(0L, m.takes(app))
        a.file(app).apply { parentFile!!.mkdirs(); writeText(words[0]) }; assertNotEquals(Stand.Here, m.stand(app)); assertEquals("half a download still takes room", 3L, m.takes(app))
        b.file(app).writeText(words[1]); ModelUse.mark(app, "made-up", 5 * DAY); assertEquals(5 * DAY, ModelUse.last(app, "made-up")); m.remove(app)
        assertFalse(a.file(app).exists()); assertFalse(b.file(app).exists()); assertEquals(0L, ModelUse.last(app, "made-up")); assertEquals(Stand.Missing, m.stand(app)) }

    @Test fun plainWords() { assertEquals("2.6 GB", Models.size(2_588_147_712)); assertEquals("35 MB", Models.size(35_335_380)); assertEquals("under 1 MB", Models.size(300_000)); val now = 100 * DAY
        assertNull("never counted, so nothing is said", Models.used(0, now)); assertEquals("Used just now", Models.used(now - 1000, now)); assertEquals("Used yesterday", Models.used(now - DAY - 1, now)); assertEquals("Last used 40 days ago", Models.used(now - 40 * DAY, now))
        assertFalse(Models.idle(0, now)); assertFalse(Models.idle(now - 5 * DAY, now)); assertTrue(Models.idle(now - 31 * DAY, now)) }

    @Test fun thePage() { val now = 1000 * DAY; val all = Models.all(app); val seen = all.associate { it.id to when (it.id) { "brain" -> Seen(Stand.Here, it.bytes, now - 1000); "meaning" -> Seen(Stand.Here, it.bytes, now - 43 * DAY); "voice" -> Seen(Stand.Getting(0.42f), it.bytes * 42 / 100, 0)
            "karaoke" -> Seen(Stand.Getting(0f, true), 0, 0); else -> Seen(Stand.Missing, 0, 0) } }
        val gone = ArrayList<String>(); var got: Pair<String, Boolean>? = null
        compose.setContent { UltimateTheme { Surface { ModelsPage(all, seen, 412_000_000_000, Models.within.map { it to 4_000_000L }, emptyMap(), {}, { m, any -> got = m.id to any }, {}, { gone += it.id }, {}, {}, {}, now) } } }
        compose.onNodeWithText("Last used 43 days ago").assertIsDisplayed(); save("models")
        compose.onAllNodesWithText("Remove")[0].performClick(); compose.onNodeWithText("This frees 2.6 GB", substring = true).assertIsDisplayed(); assertTrue("asked first", gone.isEmpty()); compose.onNodeWithText("Keep it").performClick(); assertTrue(gone.isEmpty())
        compose.onAllNodesWithText("Remove")[0].performClick(); compose.onNode(hasText("Remove") and hasAnyAncestor(isDialog())).performClick(); assertEquals(listOf("brain"), gone)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Use mobile data")); compose.onNodeWithText("Use mobile data").performClick(); assertEquals("karaoke" to true, got)
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Inside the app")); compose.onNodeWithText("Inside the app").performClick(); compose.onNode(hasScrollAction()).performScrollToNode(hasText("Clean speech")); save("models-inside") }
}
