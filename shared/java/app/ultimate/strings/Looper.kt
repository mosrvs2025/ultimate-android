package app.ultimate.strings

import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs

/**
 * Plays back what you played, round and round, while you play on top. It starts with the first note, so there is nothing to count in,
 * finds the beat in what it heard and moves each note onto it. Time is counted in samples. Pure.
 */
class Looper(private val rate: Int) {
    enum class State { Off, Waiting, Taking, Round }
    data class Hit(val p: Pluck, val pan: Float, val sound: Sound)
    private class Kept(val at: Long, val hit: Hit, val from: Long)
    @Volatile var state = State.Off; private set
    private val kept = ArrayList<Kept>(); private var start = 0L; private var grid = 0L
    /** How long one round is, in samples. */ @Volatile var length = 0L; private set
    /** How far round it is, 0..1. */ @Volatile var turn = 0f; private set
    /** What the loop has just played, for the picture. */ val played = ConcurrentLinkedQueue<Pluck>()

    fun press(now: Long) { when (state) { State.Off -> state = State.Waiting; State.Waiting -> stop(); State.Taking -> close(now); State.Round -> stop() } }
    fun stop() { state = State.Off; kept.clear(); played.clear(); length = 0; grid = 0; turn = 0f }

    fun hear(h: Hit, now: Long) { if (state == State.Waiting) { if (h.p.power <= 0f) return; start = now; state = State.Taking }
        when (state) { State.Taking -> if (kept.size < MOST) kept += Kept(now - start, h, 0)
            State.Round -> if (kept.size < MOST) { val raw = (now - start) % length; val at = if (h.p.shape == Shape.Song) raw else tidy(raw) % length; kept += Kept(at, h, now + length / 2) }
            else -> Unit } }

    private fun tidy(t: Long) = if (grid <= 0) t else (t + grid / 2) / grid * grid

    private fun close(now: Long) { val raw = now - start; if (raw < rate / 2) return; val hits = kept.filter { it.hit.p.shape != Shape.Song }.map { it.at }; val beat = beat(hits, rate); grid = beat / 2; val last = kept.maxOf { it.at }
        length = if (beat > 0) Math.round(raw / beat.toDouble()).coerceAtLeast(1) * beat else raw
        if (beat > 0) while (length <= tidy(hits.max()) || length + beat / 2 < last) length += beat
        val all = kept.map { Kept(if (it.hit.p.shape == Shape.Song) minOf(it.at, length - 1) else tidy(it.at) % length, it.hit, 0) }; kept.clear(); kept += all
        // The first round is over now, so the second begins at once, wherever the button was pressed.
        start = if (raw >= length) now - (raw - length) else start; if (raw < length) kept.replaceAll { Kept(it.at, it.hit, if (it.at < raw) now + 1 else 0) }; state = State.Round; mark = now; skip = raw < length }
    private var mark = 0L; private var skip = false

    /** What has to sound between [from] and [to]. */
    fun due(from: Long, to: Long): List<Hit> { if (state == State.Taking && from - start > rate * 40L) close(from); if (state != State.Round || length <= 0) return emptyList(); turn = ((to - start) % length) / length.toFloat()
        val a = maxOf(from, mark); mark = to; val out = ArrayList<Hit>()
        for (k in kept) { val n = Math.floorDiv(a - start - k.at + length - 1, length); val next = start + k.at + n * length; if (next in a until to && next >= k.from && next >= start) out += k.hit }
        for (h in out) if (h.p.shape != Shape.Song) { played.add(h.p); while (played.size > 40) played.poll() }; return out }

    companion object { const val MOST = 1_500
        /** The length of a beat that the times in [hits] fit on, or 0 when they fit on none. Between 60 and 150 beats a minute. */
        fun beat(hits: List<Long>, rate: Int): Long { val t = hits.sorted().fold(ArrayList<Long>()) { l, x -> if (l.isEmpty() || x - l.last() > rate / 20) l += x; l }; if (t.size < 4) return 0; val first = t.first()
            fun off(b: Float): Float { val g = b / 2; return t.map { val x = (it - first) / g; abs(x - Math.round(x)) }.average().toFloat() }
            val tries = generateSequence(rate * 0.4f) { it * 1.0012f }.takeWhile { it <= rate * 1f }.map { it to off(it) }.toList(); val best = tries.minOf { it.second }; if (best > 0.1f) return 0
            return tries.filter { it.second <= best + 0.02f }.maxBy { it.first }.first.toLong() / 2 * 2 } }
}
