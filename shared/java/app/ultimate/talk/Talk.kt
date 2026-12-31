package app.ultimate.talk

import java.util.Base64
import java.util.TreeMap

/** Speech at a quarter of its size, with nothing to wait for: IMA ADPCM, four bits a sample. Every piece can be read without the one before it. */
object Adpcm {
    private val step = intArrayOf(7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371,
        408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487,
        12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767)
    private val move = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)
    private class State(var at: Int, var i: Int) { fun take(code: Int): Int { val s = step[i]; var d = s shr 3; if (code and 4 != 0) d += s; if (code and 2 != 0) d += s shr 1; if (code and 1 != 0) d += s shr 2
        at = (if (code and 8 != 0) at - d else at + d).coerceIn(-32768, 32767); i = (i + move[code and 7]).coerceIn(0, 88); return at } }
    /** Remembers how loud it was between pieces, so that a new piece doesn't start with a crackle. */
    class Packer { private var i = 0
        fun pack(pcm: ShortArray, n: Int = pcm.size): ByteArray { if (n == 0) return ByteArray(0); val out = ByteArray(4 + n / 2); val s = State(pcm[0].toInt(), i); out[0] = s.at.toByte(); out[1] = (s.at shr 8).toByte(); out[2] = s.i.toByte(); out[3] = (n and 1).toByte()
            for (k in 1 until n) { var d = pcm[k] - s.at; val z = step[s.i]; var c = 0; if (d < 0) { c = 8; d = -d }; if (d >= z) { c = c or 4; d -= z }; if (d >= z shr 1) { c = c or 2; d -= z shr 1 }; if (d >= z shr 2) c = c or 1
                s.take(c); val at = 4 + (k - 1) / 2; out[at] = (out[at].toInt() or (c shl (if ((k - 1) and 1 == 0) 0 else 4))).toByte() }
            i = s.i; return out } }
    fun open(b: ByteArray): ShortArray { if (b.size < 4) return ShortArray(0); val n = 1 + (b.size - 4) * 2 - (if (b[3].toInt() == 0) 1 else 0); if (n < 1) return ShortArray(0); val s = State((b[0].toInt() and 0xFF) or (b[1].toInt() shl 8), (b[2].toInt() and 0xFF).coerceIn(0, 88))
        val out = ShortArray(n); out[0] = s.at.toShort(); for (k in 1 until n) out[k] = s.take((b[4 + (k - 1) / 2].toInt() shr (if ((k - 1) and 1 == 0) 0 else 4)) and 15).toShort(); return out }
}

/** One piece of what someone says: which [talk] it belongs to, its number, and whether it is the last. */
class Piece(val talk: String, val n: Int, val last: Boolean, val sound: ByteArray)

object TalkWire {
    const val RATE = 16_000
    /** Samples in a piece: a fifth of a second. */ const val PIECE = 3_200
    /** Nobody holds the button longer than this. */ const val MOST_S = 60
    /** Watch and phone: the talk itself, and that the watch's page is open. */ const val WATCH = "talk:"; const val HERE = "talk-here"
    /** Watch to phone: words tapped in Morse. */ const val MORSE = "talk-morse:"
    private val id = Regex("[A-Za-z0-9-]{1,40}")
    fun args(p: Piece) = mapOf("t" to p.talk, "n" to p.n.toString(), "e" to if (p.last) "1" else "0", "a" to Base64.getUrlEncoder().withoutPadding().encodeToString(p.sound))
    fun piece(a: Map<String, String>): Piece? { val t = a["t"]?.takeIf { id.matches(it) } ?: return null; val n = a["n"]?.toIntOrNull()?.takeIf { it in 0..MOST_S * 10 } ?: return null
        val s = runCatching { Base64.getUrlDecoder().decode(a["a"].orEmpty()) }.getOrNull()?.takeIf { it.size <= 12_000 } ?: return null; return Piece(t, n, a["e"] == "1", s) }
    fun text(p: Piece) = WATCH + args(p).let { "${it["t"]}:${it["n"]}:${it["e"]}:${it["a"]}" }
    fun read(s: String): Piece? { if (!s.startsWith(WATCH)) return null; val q = s.removePrefix(WATCH).split(':'); return if (q.size == 4) piece(mapOf("t" to q[0], "n" to q[1], "e" to q[2], "a" to q[3])) else null }
}

/**
 * Puts the pieces of one talk back in order. It waits for a little before the first sound comes, so that a slow piece doesn't leave a hole, and gives up on
 * a piece that never comes.
 */
class TalkQueue(private val first: Int = 2, private val patience: Long = 1_500) {
    private val waiting = TreeMap<Int, ByteArray>(); private var next = 0; private var end = -1; private var going = false; private var since = 0L; private val all = ArrayList<ShortArray>()
    @Synchronized fun add(p: Piece, now: Long) { if (p.last) end = p.n; if (p.n >= next && p.sound.isNotEmpty()) waiting[p.n] = p.sound; since = now }
    /** What to play now, or null when there is nothing yet. */
    @Synchronized fun take(now: Long): ShortArray? { if (!going) { if (waiting.size < first && end < 0) return null; going = true }
        val b = waiting.remove(next) ?: run { if (waiting.isEmpty() || now - since < patience && end < 0) return null; next = waiting.firstKey(); waiting.remove(next)!! }
        next++; return Adpcm.open(b).also { all += it } }
    @Synchronized fun done(now: Long) = waiting.isEmpty() && (end in 0 until next || end == 0 || end >= 0 && now - since > patience || now - since > patience * 4)
    /** Everything so far, to hear it again. */
    @Synchronized fun whole(): ShortArray { val o = ShortArray(all.sumOf { it.size }); var i = 0; all.forEach { it.copyInto(o, i); i += it.size }; return o }
}
