package app.ultimate

import androidx.test.core.app.ApplicationProvider
import app.ultimate.glass.GlassFiles
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class)
class GlassFilesTest {
    private val c = ApplicationProvider.getApplicationContext<android.content.Context>()
    @Test fun aGuestGetsTheGameAndHim() { assertTrue(String(GlassFiles.of(c, "")!!.second).contains("core.js")); assertTrue(String(GlassFiles.of(c, "core.js")!!.second).contains("class World")); for (p in listOf("alfie/back.png", "alfie/front.png")) assertEquals("PNG", String(GlassFiles.of(c, p)!!.second, 1, 3)) }
    @Test fun andNothingElseOfThePhone() { assertEquals(setOf("name", "look", "style"), JSONObject(String(GlassFiles.of(c, "alfie/me")!!.second)).keys().asSequence().toSet()); for (p in listOf("files", "alfie", "alfie/poll", "../skate.html", "skate.html", "alfie/me/", "clipboard")) assertNull(p, GlassFiles.of(c, p)) }
}
