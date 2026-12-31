package app.ultimate.skate

import java.io.OutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The ride on a computer, a TV or another phone: its browser gets every picture as a few numbers and draws it itself. Only what the game shows leaves the phone. */
object BigScreen {
    private val lock = Object(); private var now: ByteArray? = null; private var turn = 0L
    private val _watching = MutableStateFlow(0)
    /** How many browsers have the page open. */ val watching: StateFlow<Int> = _watching.asStateFlow()

    fun show(line: String?) = synchronized(lock) { now = line?.let { "data: $it\n\n".toByteArray() }; turn++; lock.notifyAll() }

    /** Keeps sending to one browser until it goes, or [open] says no. A slow one gets fewer pictures and not old ones. */
    fun stream(out: OutputStream, alive: () -> Unit = {}, open: () -> Boolean) {
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray()); out.flush()
        _watching.update { it + 1 }
        try { var had = -1L
            while (open()) { val b = synchronized(lock) { if (turn == had) lock.wait(1_000); if (turn == had) null else { had = turn; now ?: "data: {\"p\":-1}\n\n".toByteArray() } }
                out.write(b ?: ": still here\n\n".toByteArray()); out.flush(); alive() }
        } finally { _watching.update { it - 1 } }
    }

    private val beats = ArrayDeque<Pair<Int, Int>>(); private var count = 0
    fun beat(b: Beat) { beats += ++count to b.ordinal; while (beats.size > 8) beats.removeFirst() }

    /** One picture, as short as it gets. */
    fun line(r: Ride, record: Int): String {
        fun n(v: Float) = ((v * 1000).roundToInt() / 1000f).toString()
        fun t(s: String) = "\"" + s.replace("\\", "").replace("\"", "") + "\""
        return buildString { append("{\"p\":").append(r.phase.ordinal).append(",\"b\":["); listOf(r.x, r.y, r.z, r.head, r.roll, r.pitch, r.yaw, r.speed, r.hop, r.fall).joinTo(this, ",") { n(it) }
            append("],\"g\":").append(if (r.grinding) 1 else 0).append(",\"s\":").append(r.score).append(",\"l\":").append(n(r.left)).append(",\"r\":").append(record).append(",\"w\":").append(r.worth).append(",\"m\":").append(r.combo.size)
            append(",\"c\":").append(t(if (r.saidFor > 0) r.said else "")).append(",\"q\":").append(t(r.best)).append(",\"n\":").append(r.bestWorth).append(",\"e\":["); beats.joinTo(this, ",") { "[${it.first},${it.second}]" }
            append("],\"o\":["); r.things.filter { it.id !in r.taken }.joinTo(this, ",") { "[${it.id},${it.kind.ordinal},${n(it.x)},${n(it.z)},${n(it.w)},${n(it.len)},${n(it.h)}]" }; append("]}") } }
}
