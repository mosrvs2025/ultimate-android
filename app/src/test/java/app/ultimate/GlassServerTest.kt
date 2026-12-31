package app.ultimate

import app.ultimate.glass.GlassServer
import app.ultimate.glass.Socketry
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class GlassServerTest {
    private val heard = LinkedBlockingQueue<Pair<Int, String>>(); private val count = LinkedBlockingQueue<Int>()
    private val server = GlassServer({ if (it.isEmpty()) "text/html" to "hello".toByteArray() else null }, { f, t -> heard += f to t }, { count += it }).also { assertTrue(it.start()) }
    @After fun stop() = server.stop()

    private fun get(path: String): Int = (URL("http://127.0.0.1:${server.port}$path").openConnection() as HttpURLConnection).responseCode
    private fun masked(text: String): ByteArray { val b = text.toByteArray(); val m = byteArrayOf(7, 1, 9, 4); return byteArrayOf(0x81.toByte(), (0x80 or b.size).toByte()) + m + ByteArray(b.size) { (b[it].toInt() xor m[it and 3].toInt()).toByte() } }
    private fun join(origin: String = "http://127.0.0.1:${server.port}", code: String = server.code): Pair<Socket, String> { val s = Socket("127.0.0.1", server.port).apply { soTimeout = 5_000 }
        s.getOutputStream().write("GET /$code/ws HTTP/1.1\r\nHost: 127.0.0.1:${server.port}\r\nOrigin: $origin\r\nUpgrade: websocket\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n".toByteArray())
        val b = StringBuilder(); while (!b.endsWith("\r\n\r\n")) { val c = s.getInputStream().read(); if (c < 0) break; b.append(c.toChar()) }; return s to b.toString() }
    private fun text(s: Socket): String { val i = DataInputStream(s.getInputStream()); assertEquals(0x81, i.readUnsignedByte()); return String(ByteArray(i.readUnsignedByte()).also(i::readFully)) }

    @Test fun theHandshakeIsTheOneInTheStandard() = assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", Socketry.accept("dGhlIHNhbXBsZSBub25jZQ=="))
    @Test fun onlyWithTheCode() { assertEquals(200, get("/${server.code}/")); assertEquals(404, get("/")); assertEquals(404, get("/wrongone/")); assertEquals(404, get("/${server.code}x/")); assertEquals("and nothing else of the phone", 404, get("/${server.code}/files")) }
    @Test fun textsGoBothWays() { val (s, head) = join(); assertTrue(head, "101" in head && "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=" in head); assertEquals(1, count.poll(5, TimeUnit.SECONDS)); s.getOutputStream().write(masked("{\"k\":\"hi\"}")); assertEquals(1 to "{\"k\":\"hi\"}", heard.poll(5, TimeUnit.SECONDS)); server.send(0, "all", false); assertEquals("all", text(s)); server.send(2, "not you", false); server.send(1, "you", false); assertEquals("you", text(s)); s.close(); assertEquals(1 to "{\"k\":\"bye\"}", heard.poll(5, TimeUnit.SECONDS)) }
    @Test fun anotherWebsiteCantJoin() { assertTrue("403" in join("http://evil.example").second); assertTrue("404" in join(code = "wrongone").second); assertNull(heard.poll(100, TimeUnit.MILLISECONDS)) }
    @Test fun aFourthOneFindsItFull() { val all = (1..3).map { join().also { (_, h) -> assertTrue("101" in h) } }; assertTrue("503" in join().second); all[1].first.close(); repeat(4) { count.poll(2, TimeUnit.SECONDS) }; val (s, h) = join(); assertTrue(h, "101" in h); s.getOutputStream().write(masked("a")); var got = heard.poll(5, TimeUnit.SECONDS); while (got?.second != "a") got = heard.poll(5, TimeUnit.SECONDS)!!; assertEquals("the free seat", 2, got.first); all.forEach { it.first.close() }; s.close() }
    @Test fun rubbishEndsIt() {
        fun of(vararg b: Int) = DataInputStream(ByteArrayInputStream(ByteArray(b.size) { b[it].toByte() }))
        assertNull("not masked", Socketry.read(of(0x81, 1, 65))); assertNull("cut short", Socketry.read(of(0x81, 0x85, 1, 2, 3, 4, 5))); assertNull("far too long", Socketry.read(of(0x81, 0xff, 0, 0, 0, 0, 0x7f, 0, 0, 0))); assertEquals(300, Socketry.frame(1, ByteArray(300)).size - 4) }
}
