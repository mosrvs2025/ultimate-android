package app.ultimate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultimate.board.BoardLinks
import app.ultimate.board.boardFile
import app.ultimate.board.boardType
import app.ultimate.board.newRoom
import app.ultimate.glass.GlassServer
import java.io.DataInputStream
import java.io.OutputStream
import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BoardTest {
    @Test fun aComputerCanOnlyFetchBoardsOwnFiles() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        for (bad in listOf("../AndroidManifest.xml", "assets/../../x", "/etc/hosts", "a\\b", "nothing-here.js")) assertNull(bad, boardFile(c, bad))
        assertEquals("text/javascript; charset=utf-8", boardFile(c, "bridge.js")!!.first)
        assertEquals("font/woff2", boardType("fonts/x/y.woff2")); assertEquals("application/octet-stream", boardType("ocr/lang/eng.traineddata.gz"))
        assertEquals(12, newRoom().length); assertTrue(Regex("[a-z2-7]{12}").matches(newRoom()))
    }

    @Test fun theWatchTurnsFramesAndOtherWordsAreNotForTheBoard() { assertTrue(BoardLinks.receive("board:next")); assertTrue(BoardLinks.receive("board:prev")); assertFalse(BoardLinks.receive("pad:tap")) }

    @Test fun aPictureSizedMessageArrivesFromABrowser() {
        var got = ""; val server = GlassServer({ null }, { _, t -> if (t.length > 100) got = t }, {}, most = 4, limit = 2 * 1024 * 1024, wanted = 0, rooms = true)
        assertTrue(server.start())
        try { Socket("127.0.0.1", server.port).use { s ->
            s.soTimeout = 5_000; val out: OutputStream = s.getOutputStream(); val host = "127.0.0.1:${server.port}"
            out.write("GET /${server.code}/room/abcdefgh2345 HTTP/1.1\r\nHost: $host\r\nOrigin: http://$host\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n".toByteArray())
            val input = DataInputStream(s.getInputStream()); val head = StringBuilder(); while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar()); assertTrue(head.startsWith("HTTP/1.1 101"))
            val body = ByteArray(300_000) { 'a'.code.toByte() }
            out.write(byteArrayOf(0x81.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0, 4, 0x93.toByte(), 0xE0.toByte(), 0, 0, 0, 0)); out.write(body); out.flush()
            val until = System.currentTimeMillis() + 5_000; while (got.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
            assertEquals(300_000, got.length)
        } } finally { server.stop() }
    }
}
