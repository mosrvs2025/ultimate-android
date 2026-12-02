package app.ultimate.mesh

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

/** Wire-level audit findings from 2.48.0, each pinned by a test that fails on the 2.47.1 behaviour. */
class MeshSecurityTest {
    private val key = MeshWire.keyFromCode("471-902")
    private val nodes = mutableListOf<MeshNode>()
    private val servers = mutableListOf<ServerSocket>()
    @After fun tearDown() { nodes.forEach { it.stop() }; servers.forEach { runCatching { it.close() } } }

    private fun node(name: String = "n", deadline: Long = 5_000) =
        MeshNode(name, key, bindHost = "127.0.0.1", capacity = 1.0, heartbeatMs = 150, lineDeadlineMs = deadline).start().also { nodes += it }

    private fun waitFor(ms: Long = 5_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) { if (System.currentTimeMillis() > end) fail("timed out"); Thread.sleep(20) }
    }

    private val endlessFailed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val endlessWritten = AtomicLong(0)
    private val seq = AtomicLong(1_000)
    private fun sealed(type: MeshWire.Type, from: String, payload: Map<String, String>, at: Long = System.currentTimeMillis(), n: Long = seq.incrementAndGet()) =
        MeshWire.encode(MeshWire.Frame(type, from, n, at, payload), key)

    private fun exchange(port: Int, line: String): String? = Socket("127.0.0.1", port).use { s ->
        s.soTimeout = 3_000
        PrintWriter(s.getOutputStream(), true).println(line)
        runCatching { BoundedLine.read(s.getInputStream(), 64_000, 3_000) }.getOrNull()
    }

    // ---- replay ----

    @Test fun aReplayedFrameIsRefusedAndNoLongerEvictedByTrafficLikeBefore() {
        val now = AtomicLong(0)
        val g = ReplayGuard(capacity = 100_000, clock = now::get)
        assertTrue(g.firstTime("a", 1))
        // 2.47.1 kept only the newest 4,096 entries, so 5,000 other frames pushed ("a", 1) out and it could be replayed inside its 60-second window.
        for (i in 2..5_000L) { now.addAndGet(1); assertTrue(g.firstTime("b", i)) }
        assertFalse("still remembered", g.firstTime("a", 1))
        now.set(MeshWire.MAX_SKEW_MS * 2 + 10_000)   // far past the window; a frame this old is refused as stale by the decoder anyway
        assertTrue(g.firstTime("a", 1))
    }

    @Test fun aFullGuardRefusesInsteadOfForgetting() {
        val g = ReplayGuard(capacity = 3, clock = { 0 })
        assertTrue(g.firstTime("a", 1)); assertTrue(g.firstTime("a", 2)); assertTrue(g.firstTime("a", 3))
        assertFalse(g.firstTime("a", 4)); assertFalse(g.firstTime("a", 1))
    }

    @Test fun aCapturedFrameSentTwiceToARealNodeGetsOneAnswerThenNothing() {
        val n = node()
        val line = sealed(MeshWire.Type.BEAT, "intruder-device", mapOf("port" to "1", "name" to "x"))
        assertTrue("first is answered", exchange(n.boundPort, line) != null)
        val before = n.stats().rejected
        assertNull("the replay gets no answer", exchange(n.boundPort, line))
        waitFor { n.stats().rejected > before }
    }

    @Test fun aModifiedOrStaleOrForeignFrameIsRefused() {
        val n = node()
        val good = sealed(MeshWire.Type.BEAT, "a", mapOf("port" to "1"))
        val bad = good.substring(0, good.length - 3) + (if (good.last() == 'A') "BBB" else "AAA")
        assertNull(exchange(n.boundPort, bad))
        assertNull(exchange(n.boundPort, sealed(MeshWire.Type.BEAT, "a", mapOf("port" to "1"), at = System.currentTimeMillis() - 5 * MeshWire.MAX_SKEW_MS)))
        assertNull(exchange(n.boundPort, MeshWire.encode(MeshWire.Frame(MeshWire.Type.BEAT, "a", 5, System.currentTimeMillis(), emptyMap()), MeshWire.keyFromCode("another-code"))))
        waitFor { n.stats().rejected >= 3 }
    }

    // ---- pre-authentication resource limits ----

    @Test fun anUnauthenticatedStreamWithoutANewlineIsCutOffAtTheLimit() {
        val n = node()
        Socket("127.0.0.1", n.boundPort).use { s ->
            s.soTimeout = 2_500
            // 100 KB, no newline, connection left open: the 2.47.1 node kept waiting for the newline (up to its read timeout) and buffered it all.
            s.getOutputStream().apply { write(ByteArray(100_000) { 'x'.code.toByte() }); flush() }
            val outcome = try { if (s.getInputStream().read() == -1) "closed" else "data" } catch (e: java.net.SocketTimeoutException) { "timeout" } catch (e: java.io.IOException) { "closed" }
            assertEquals("the node should hang up on us", "closed", outcome)
        }
        waitFor(1_000) { n.stats().rejected >= 1 }
        assertTrue("still serving real frames", exchange(n.boundPort, sealed(MeshWire.Type.BEAT, "a", mapOf("port" to "1"))) != null)
    }

    @Test fun aSlowTrickleIsCutOffByTheDeadline() {
        val n = node(deadline = 600)
        val t0 = System.currentTimeMillis()
        Socket("127.0.0.1", n.boundPort).use { s ->
            val out = s.getOutputStream()
            try { repeat(40) { out.write('x'.code); out.flush(); Thread.sleep(100) } } catch (_: Exception) { }
        }
        assertTrue("took " + (System.currentTimeMillis() - t0), System.currentTimeMillis() - t0 < 3_500)
        waitFor { n.stats().rejected >= 1 }
    }

    @Test fun boundedLineReadsNormalLinesAndRefusesLongOnes() {
        assertEquals("hello", BoundedLine.read("hello\r\nrest".byteInputStream(), 100, 1_000))
        assertNull(BoundedLine.read("".byteInputStream(), 100, 1_000))
        assertEquals("tail", BoundedLine.read("tail".byteInputStream(), 100, 1_000))
        runCatching { BoundedLine.read("x".repeat(101).byteInputStream(), 100, 1_000) }.let { assertTrue(it.isFailure) }
        assertEquals(100, BoundedLine.read(("x".repeat(100) + "\n").byteInputStream(), 100, 1_000)!!.length)
    }

    // ---- replies: swapped, reflected, oversized ----

    /** A device that speaks the protocol but answers every request with [reply] (given the request's seq). */
    private fun fakePeer(reply: (requestSeq: Long, port: Int) -> String): ServerSocket {
        val s = ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")); servers += s
        Thread {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: Exception) { break }
                Thread { c.use {
                    runCatching {
                        val req = MeshWire.decode(BoundedLine.read(it.getInputStream(), 64_000, 3_000) ?: return@runCatching, key)
                        PrintWriter(it.getOutputStream(), true).println(reply(req.seq, s.localPort))
                    }
                } }.start()
            }
        }.start()
        return s
    }

    private fun beatReply(port: Int, re: String?) = sealed(MeshWire.Type.BEAT, "fake-peer-id", buildMap { put("port", port.toString()); put("name", "Fake"); put("cap", "1.0"); put("q", "0"); if (re != null) put("re", re) })

    @Test fun aReplyThatAnswersTheRightRequestIsAccepted_controlCase() {
        val me = node(); val f = fakePeer { n, port -> beatReply(port, n.toString()) }
        me.addSeed("127.0.0.1", f.localPort)
        waitFor { me.peers().any { it.id == "fake-peer-id" } }
    }

    @Test fun aValidReplyToADifferentRequestIsRefused() {
        val me = node(); val f = fakePeer { _, port -> beatReply(port, "424242") }
        me.addSeed("127.0.0.1", f.localPort)
        Thread.sleep(900)
        assertTrue("the swapped-in reply was not believed", me.peers().none { it.id == "fake-peer-id" })
    }

    @Test fun anEndlessReplyIsNotBufferedForever() {
        val me = node()
        val s = ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1")); servers += s
        Thread { while (!s.isClosed) { val c = try { s.accept() } catch (_: Exception) { break }; Thread { c.use { try { val o = it.getOutputStream(); val junk = ByteArray(8192) { 'y'.code.toByte() }; repeat(2_000) { _ -> o.write(junk); endlessWritten.addAndGet(junk.size.toLong()) } } catch (_: java.io.IOException) { endlessFailed.set(true) } } }.start() } }.start()
        me.addSeed("127.0.0.1", s.localPort)
        waitFor { endlessFailed.get() }   // the node hung up on the endless line, so the server's own writes began to fail
        assertTrue(me.peers().isEmpty())
        assertTrue("it did ask", me.stats().sent > 0)
        assertTrue("it never kept the endless line: ${me.stats().bytesIn} bytes counted", me.stats().bytesIn < 32_000)
        assertTrue("the server was cut off long before it finished", endlessWritten.get() < 2_000L * 8_192)
    }

    @Test fun aCommandIsJudgedByTheAddressItArrivedFromNotTheOneThePeerLastAnnounced() {
        val camera = node("camera"); val viewer = node("viewer")
        val seen = java.util.concurrent.atomic.AtomicReference<String?>()
        camera.commands = MeshNode.CommandHandler { from, _, _ -> seen.set(from.host); mapOf("ok" to "1") }
        viewer.addSeed("127.0.0.1", camera.boundPort); camera.addSeed("127.0.0.1", viewer.boundPort)
        waitFor { camera.peers().any { it.id == viewer.id } }
        assertEquals("127.0.0.1", camera.peers().first { it.id == viewer.id }.host)   // what the camera has on file for that device
        // The same device id, sealed with the right key, but arriving from another address (here 127.0.0.2, standing in for a Tailscale or public one).
        Socket().use { s ->
            s.bind(java.net.InetSocketAddress("127.0.0.2", 0)); s.connect(java.net.InetSocketAddress("127.0.0.1", camera.boundPort), 3_000); s.soTimeout = 3_000
            PrintWriter(s.getOutputStream(), true).println(sealed(MeshWire.Type.CMD, viewer.id, mapOf("cmd" to "x")))
            assertNotNull(BoundedLine.read(s.getInputStream(), 64_000, 3_000))
        }
        assertEquals("the command carries the live address", "127.0.0.2", seen.get())
    }

    @Test fun commandRepliesDoNotCarryTheInternalCorrelationField() {
        val a = node("a"); val b = node("b")
        b.commands = MeshNode.CommandHandler { _, _, _ -> mapOf("ok" to "1") }
        a.addSeed("127.0.0.1", b.boundPort); b.addSeed("127.0.0.1", a.boundPort)
        waitFor { a.peers().any { it.id == b.id } && b.peers().any { it.id == a.id } }
        assertEquals(mapOf("ok" to "1"), a.command(b.id, "anything"))
    }
}
