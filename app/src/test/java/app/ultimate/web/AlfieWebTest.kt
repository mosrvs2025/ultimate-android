package app.ultimate.web

import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.orb.Travel
import app.ultimate.orb.ThoughtKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class)
class AlfieWebTest {
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private fun get(path: String, q: Map<String, String> = emptyMap()) = AlfieWeb.handle(app, "GET", path, q, false, 0, "".byteInputStream())
    private fun post(path: String, q: Map<String, String> = emptyMap(), ours: Boolean = true, body: String = "") = AlfieWeb.handle(app, "POST", path, q, ours, body.length, body.byteInputStream())
    private fun AlfieWeb.Reply.json() = JSONObject(String(body))

    @Test fun thePageAndTheSkyAreThere() { assertTrue(String(get("").body).contains("<title>Alfie</title>")); assertTrue(String(get("sky").body).contains("uniform float2 size")); assertEquals(404, get("nothing").status); assertEquals("Dots", get("me").json().getString("look")) }
    @Test fun heIsDrawnWithRoomForAHat() {
        val b = BitmapFactory.decodeByteArray(get("back.png").body, 0, get("back.png").body.size); assertEquals(640, b.width); assertEquals("nothing at the corner", 0, b.getPixel(4, 4)); assertTrue("him in the middle", b.getPixel(320, 320) ushr 24 == 255); assertEquals("half as wide as the picture", 0, b.getPixel(140, 320))
    }
    @Test fun anotherWebsiteCanDoNothing() { for (p in listOf("open", "home", "hop", "link", "ask")) assertEquals(p, 403, post(p, ours = false).status) }
    @Test fun theNewestPageHasHim() {
        val a = post("open").json().getString("id"); assertTrue(AlfieWeb.open); val b = post("open").json().getString("id"); assertEquals(409, post("hop", mapOf("id" to a)).status)
        assertTrue("the old one is told", String(get("poll", mapOf("id" to a)).body).contains("moved")); assertEquals(200, post("home", mapOf("id" to b)).status); assertFalse(AlfieWeb.open); assertTrue(Travel.isPlace(Travel.WEB))
    }
    @Test fun heCarriesOnlyWebLinks() { assertTrue(AlfieWeb.link("https://example.org/a?b=1")); for (u in listOf("javascript:alert(1)", "file:///etc/hosts", "intent://x", "https://a b", "tel:911", "")) assertFalse(u, AlfieWeb.link(u)) }
    @Test fun withoutABrainHeSaysSo() { val id = post("open").json().getString("id"); val r = post("ask", mapOf("id" to id), body = "hello"); assertEquals(409, r.status); assertTrue(r.json().getString("error").contains("brain")); post("home", mapOf("id" to id)) }
    @Test fun whatIsYoursStaysOnThePhone() { assertEquals(setOf(ThoughtKind.Play, ThoughtKind.Vibe), ThoughtKind.entries.filter { AlfieWeb.chatty(it) }.toSet()) }
}
