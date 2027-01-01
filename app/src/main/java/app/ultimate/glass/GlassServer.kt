package app.ultimate.glass

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** The few rules of a web socket (RFC 6455) that a game needs: short texts both ways. */
object Socketry {
    const val MOST = 16 * 1024
    private const val MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    fun accept(key: String): String = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key.trim() + MAGIC).toByteArray(Charsets.US_ASCII)))

    fun frame(op: Int, body: ByteArray): ByteArray { val n = body.size
        val head = when { n < 126 -> byteArrayOf((0x80 or op).toByte(), n.toByte()); n < 65_536 -> byteArrayOf((0x80 or op).toByte(), 126, (n shr 8).toByte(), n.toByte()); else -> byteArrayOf((0x80 or op).toByte(), 127, 0, 0, 0, 0, (n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) }
        return head + body }

    class Got(val op: Int, val body: ByteArray, val last: Boolean)
    /** The next piece from a browser. Null when it is over, or breaks a rule: unmasked, or too long. */
    fun read(d: DataInputStream, limit: Int = MOST): Got? = runCatching {
        val a = d.readUnsignedByte(); val b = d.readUnsignedByte(); if (b and 0x80 == 0 || a and 0x70 != 0) return null
        val n: Long = when (val s = b and 0x7f) { 126 -> d.readUnsignedShort().toLong(); 127 -> d.readLong(); else -> s.toLong() }; if (n < 0 || n > limit) return null
        val mask = ByteArray(4).also(d::readFully); val body = ByteArray(n.toInt()).also(d::readFully); for (i in body.indices) body[i] = (body[i].toInt() xor mask[i and 3].toInt()).toByte()
        Got(a and 15, body, a and 0x80 != 0) }.getOrNull()
}

/**
 * Lets up to [MOST] others play on this phone's screen with theirs, in any browser on the same Wi-Fi. It has its own code, new every time, and
 * serves the game and nothing else: not files, not the clipboard, nothing the "Send to computer" page can do. The game itself runs in the
 * page on this phone ([hear] and [send]); this only carries short texts between the two.
 */
class GlassServer(private val file: (String) -> Pair<String, ByteArray>?, private val hear: (from: Int, text: String) -> Unit, private val coming: (Int) -> Unit,
    private val most: Int = MOST, private val limit: Int = Socketry.MOST, private val wanted: Int = PORT, private val rooms: Boolean = false) {
    val code: String = SecureRandom().let { r -> String(CharArray(8) { ALPHABET[r.nextInt(ALPHABET.length)] }) }
    @Volatile private var socket: ServerSocket? = null
    val port get() = socket?.localPort ?: 0
    private class Guest(val id: Int, val s: Socket) { val out = LinkedBlockingDeque<Pair<Boolean, ByteArray>>(QUEUE) }
    private val guests = ConcurrentHashMap<Int, Guest>(); private val talking = AtomicInteger(); private val seats = Any()

    fun start(): Boolean { val s = runCatching { ServerSocket(wanted) }.recoverCatching { ServerSocket(0) }.getOrNull() ?: return false; socket = s
        thread(name = "glass", isDaemon = true) { while (!s.isClosed) { val c = runCatching { s.accept() }.getOrNull() ?: break
            if (talking.incrementAndGet() > 16) { talking.decrementAndGet(); runCatching { c.close() } } else thread(name = "glass-guest", isDaemon = true) { try { runCatching { serve(c) } } finally { talking.decrementAndGet(); runCatching { c.close() } } } } }
        return true }
    fun stop() { runCatching { socket?.close() }; socket = null; for (g in guests.values) runCatching { g.s.close() }; guests.clear() }

    /** To guest [to], or to all when 0. A [moment] (where things are right now) may be left out when the Wi-Fi is slow; the next is newer anyway. */
    fun send(to: Int, text: String, moment: Boolean, except: Int = 0) { val f = Socketry.frame(1, text.toByteArray()); for (g in guests.values) if ((to == 0 || g.id == to) && g.id != except) {
        if (moment) { if (g.out.size < 6) g.out.offer(true to f) } else if (!g.out.offer(false to f)) runCatching { g.s.close() } } }

    private fun serve(c: Socket) { c.soTimeout = 10_000; c.tcpNoDelay = true; val input = BufferedInputStream(c.getInputStream()); val out = c.getOutputStream()
        val lines = ArrayList<String>(); var total = 0; while (true) { val l = line(input) ?: return; total += l.length; if (total > 8_192 || lines.size > 80) return; if (l.isEmpty()) break; lines += l }
        val first = lines.firstOrNull()?.split(' ') ?: return; val heads = lines.drop(1).associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':', "").trim() }; val path = first.getOrNull(1)?.substringBefore('?').orEmpty()
        if (first[0] != "GET" || !(path == "/$code" || path.startsWith("/$code/"))) return answer(out, 404, "text/plain", "Not here".toByteArray())
        val rest = path.removePrefix("/$code").trim('/')
        if (rest != "ws" && !(rooms && rest.startsWith("room/"))) { val f = file(rest) ?: return answer(out, 404, "text/plain", "Not here".toByteArray()); return answer(out, 200, f.first, f.second) }
        val key = heads["sec-websocket-key"]
        // Only the page this phone served may talk to it, not another website that is open in the same browser.
        if (key == null || heads["origin"]?.removePrefix("http://") != heads["host"]) return answer(out, 403, "text/plain", "Not here".toByteArray())
        val me = synchronized(seats) { (1..most).firstOrNull { it !in guests.keys }?.let { Guest(it, c).also { g -> guests[it] = g } } } ?: return answer(out, 503, "text/plain", "It's full".toByteArray())
        try { out.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${Socketry.accept(key)}\r\n\r\n".toByteArray()); out.flush()
            thread(name = "glass-out", isDaemon = true) { runCatching { while (!c.isClosed) { val f = me.out.poll(5, TimeUnit.SECONDS)?.second ?: Socketry.frame(9, ByteArray(0)); out.write(f); out.flush() } }; runCatching { c.close() } }
            coming(guests.size); c.soTimeout = 20_000; val d = DataInputStream(input); val whole = java.io.ByteArrayOutputStream()
            while (true) { val g = Socketry.read(d, limit) ?: break
                when (g.op) { 8 -> break; 9 -> me.out.offer(false to Socketry.frame(10, g.body)); 0, 1 -> { whole.write(g.body); if (whole.size() > limit) break; if (g.last) { hear(me.id, whole.toString("UTF-8")); whole.reset() } } } }
        } finally { guests.remove(me.id, me); coming(guests.size); hear(me.id, "{\"k\":\"bye\"}") } }

    private fun line(i: InputStream): String? { val b = StringBuilder(); while (b.length < 4_096) { val c = i.read(); if (c < 0) return null; if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()) }; return null }
    private fun answer(o: OutputStream, status: Int, type: String, body: ByteArray) { o.write("HTTP/1.1 $status OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n".toByteArray()); o.write(body); o.flush() }

    companion object { const val PORT = 8688; const val MOST = 3; private const val QUEUE = 64; private const val ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789" }
}
