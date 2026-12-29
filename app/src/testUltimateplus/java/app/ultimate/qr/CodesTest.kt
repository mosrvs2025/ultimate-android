package app.ultimate.qr

import java.net.InetAddress
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class CodesTest {
    private fun link(s: String) = Codes.read(s) as Said.Link
    @Test fun aLinkShowsWhereItReallyGoes() { assertEquals("example.com" to emptyList<String>(), link("https://www.example.com/menu?table=4").let { it.host to it.notes })
        link("https://mybank.example@evil.test/login").let { assertEquals("evil.test", it.host); assertTrue(it.notes.any { n -> "before the @" in n }) }; link("https://example.com/@someone").let { assertEquals("example.com", it.host); assertTrue(it.notes.isEmpty()) }
        assertTrue(link("https://bit.ly/abc").notes.any { "shortened" in it }); assertTrue(link("http://example.com").notes.any { "encrypted" in it }); assertTrue(link("https://203.0.113.7/x").notes.any { "bare number" in it }); assertTrue(link("https://example.com:8443/").notes.any { "8443" in it }); assertTrue(link("https://example.com/get/app.apk?x=1").notes.any { "app" in it })
        link("https://\u0430pple.example/").let { assertTrue(it.host, it.host.startsWith("xn--")); assertTrue(it.notes.any { n -> "special letters" in n }) }; assertEquals("evil.test", link("https://evil.test\\@example.com/").host); assertEquals("example.com", link("www.example.com/a").host); assertTrue(Codes.read("https://") is Said.Words); assertTrue(Codes.read("just words") is Said.Words) }
    @Test fun wifiSurvivesOddLetters() { val w = Codes.read(Codes.wifi("Ca\"fe;1", "pa:ss\\w,ord", true)) as Said.Wifi; assertEquals("Ca\"fe;1", w.name); assertEquals("pa:ss\\w,ord", w.pass); assertTrue(w.hidden); assertEquals("WPA", w.kind); (Codes.read("WIFI:S:Open;;") as Said.Wifi).let { assertEquals("nopass", it.kind); assertEquals("", it.pass) } }
    @Test fun people() { val p = Codes.read(Codes.person("Ada Example", "+1 555 0100", "ada@example.com")) as Said.Person; assertEquals(listOf("Ada Example", "+1 555 0100", "ada@example.com"), listOf(p.name, p.phone, p.mail)); (Codes.read("MECARD:N:Example,Ada;TEL:5550100;;") as Said.Person).let { assertEquals("Ada Example", it.name); assertEquals("5550100", it.phone) } }
    @Test fun theOthers() { assertEquals("+15550100", (Codes.read("tel:+15550100") as Said.Call).number); (Codes.read("SMSTO:5550100:Hello: you") as Said.Message).let { assertEquals("5550100" to "Hello: you", it.number to it.body) }; (Codes.read("mailto:a@example.com?subject=Hi%20there") as Said.Mail).let { assertEquals("a@example.com" to "Hi there", it.to to it.subject) }; assertEquals(47.5, (Codes.read("geo:47.5,-122.3?z=4") as Said.Place).lat, 0.0); assertTrue(Codes.read("geo:900,1") is Said.Words) }
    @Test fun whatIsDrawnReadsBack() { for (t in listOf("https://example.com/menu", Codes.wifi("Guest", "correct horse", false), "Grüße ✓ 你好", "x".repeat(700))) for (ink in listOf(0xFF111318.toInt(), 0xFFB3202C.toInt(), 0xFF0E6B45.toInt())) { val b = Codes.draw(t, ink); assertNotNull(t.take(20), b); assertEquals(t, Codes.find(b!!)) }
        assertNull("too much for one", Codes.draw("y".repeat(5000))); assertNull(Codes.draw("")) }
    @Test fun followingKeepsOutOfYourHome() { fun a(s: String) = Follow.inside(InetAddress.getByName(s))
        for (s in listOf("192.168.1.1", "10.0.0.2", "127.0.0.1", "169.254.1.1", "100.100.1.1", "::1", "fd00::1", "fe80::1", "0.0.0.0")) assertTrue(s, a(s)); assertFalse(a("203.0.113.7")); assertFalse(a("100.128.0.1"))
        assertEquals("https://a.example/two", Follow.next("https://a.example/one", "/two")); assertEquals("https://b.example/", Follow.next("https://a.example/", "https://b.example/")); assertNull(Follow.next("https://a.example/", "intent://x")); assertNull(Follow.next("https://a.example/", null)); assertTrue(Follow.go("https://127.0.0.1/x").why!!.contains("own network")) }
}
