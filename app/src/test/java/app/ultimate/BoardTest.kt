package app.ultimate

import app.ultimate.board.BoardLinks
import app.ultimate.board.BoardStore
import app.ultimate.glass.GlassServer
import java.io.DataInputStream
import java.io.File
import java.io.OutputStream
import java.net.Socket
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BoardTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun board(id: String, name: String) = """{"id":"$id","name":"$name","items":[]}"""

    @Test fun boardsAreKeptAndTheLastOneComesBack() {
        val s = BoardStore(File(tmp.root, "b"))
        assertEquals("", s.load(""))
        assertTrue(s.save(board("a1", "One"))); assertTrue(s.save(board("b2", "Two"))); s.current("a1")
        assertEquals(board("a1", "One"), s.load("")); assertEquals(board("b2", "Two"), s.load("b2"))
        assertEquals(2, JSONArray(s.list()).length())
        s.remove("a1"); assertEquals(board("b2", "Two"), s.load("")); assertEquals("", s.load("a1"))
    }

    @Test fun rubbishAndWaysOutOfTheFolderAreRefused() {
        val s = BoardStore(File(tmp.root, "b"))
        assertFalse(s.save("nope")); assertFalse(s.save("""{"id":"x"}""")); assertFalse(s.save(board("../out", "x"))); assertFalse(File(tmp.root, "out.json").exists())
        assertEquals("", s.load("../current"))
    }

    @Test fun theWatchTurnsFramesAndOtherWordsAreNotForTheBoard() { assertTrue(BoardLinks.receive("board:next")); assertTrue(BoardLinks.receive("board:prev")); assertFalse(BoardLinks.receive("pad:tap")) }

    @Test fun aPictureSizedMessageArrivesFromABrowser() {
        var got = ""; val server = GlassServer({ null }, { _, t -> if (t.length > 100) got = t }, {}, most = 4, limit = 2 * 1024 * 1024, wanted = 0)
        assertTrue(server.start())
        try { Socket("127.0.0.1", server.port).use { s ->
            s.soTimeout = 5_000; val out: OutputStream = s.getOutputStream(); val host = "127.0.0.1:${server.port}"
            out.write("GET /${server.code}/ws HTTP/1.1\r\nHost: $host\r\nOrigin: http://$host\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n\r\n".toByteArray())
            val input = DataInputStream(s.getInputStream()); val head = StringBuilder(); while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar()); assertTrue(head.startsWith("HTTP/1.1 101"))
            val body = ByteArray(300_000) { 'a'.code.toByte() }
            out.write(byteArrayOf(0x81.toByte(), 0xFF.toByte(), 0, 0, 0, 0, 0, 4, 0x93.toByte(), 0xE0.toByte(), 0, 0, 0, 0)); out.write(body); out.flush()
            val until = System.currentTimeMillis() + 5_000; while (got.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
            assertEquals(300_000, got.length)
        } } finally { server.stop() }
    }
}
