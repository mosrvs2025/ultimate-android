package app.ultimate.morse

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Morse code, both ways. Pure, and the same on the phone and the watch.
 *
 * A message is a list of times in milliseconds: on, off, on, off. One unit is a dot; a dash is three, the pause inside a letter one, between letters
 * three and between words seven.
 */
object Morse {
    private val signs = mapOf('A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-", 'U' to "..-", 'V' to "...-",
        'W' to ".--", 'X' to "-..-", 'Y' to "-.--", 'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-", '5' to ".....", '6' to "-....",
        '7' to "--...", '8' to "---..", '9' to "----.", '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '\'' to ".----.", '!' to "-.-.--", '/' to "-..-.", '(' to "-.--.",
        ')' to "-.--.-", '&' to ".-...", ':' to "---...", ';' to "-.-.-.", '=' to "-...-", '+' to ".-.-.", '-' to "-....-", '"' to ".-..-.", '@' to ".--.-.")
    private val letters = signs.entries.associate { it.value to it.key }
    const val SOS = "...---..."
    const val MAX = 200

    /** What of [text] can be sent: capitals, single spaces, accents taken off, and nothing Morse has no sign for. */
    fun clean(text: String): String = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).uppercase(java.util.Locale.ROOT).replace('\u2019', '\'')
        .map { if (it.isWhitespace()) ' ' else it }.filter { it == ' ' || it in signs }.joinToString("").replace(Regex(" +"), " ").trim().take(MAX)

    fun sign(c: Char): String? = signs[c.uppercaseChar()]
    fun letter(sign: String): Char? = letters[sign]
    /** To look at: `... --- ...`, words apart by a slash. */
    fun dots(text: String): String = clean(text).split(' ').joinToString(" / ") { w -> w.mapNotNull(::sign).joinToString(" ") }

    /** Milliseconds a dot lasts at [wpm] words a minute, the way it is always counted: the word PARIS is 50 units. */
    fun unit(wpm: Int): Long = 1200L / wpm.coerceIn(3, 30)

    /** On, off, on, … in milliseconds, starting and ending with on. Empty when there is nothing to send. */
    fun times(text: String, unit: Long): List<Long> { val out = ArrayList<Long>()
        clean(text).split(' ').filter { it.isNotEmpty() }.forEachIndexed { w, word -> if (w > 0) out += unit * 7
            word.forEachIndexed { l, c -> if (l > 0) out += unit * 3
                sign(c)!!.forEachIndexed { i, s -> if (i > 0) out += unit; out += if (s == '.') unit else unit * 3 } } }
        return out }
}

/**
 * Reads times back into words. The speed isn't known, and a person's hand isn't even, so it tries every speed and keeps the one under which the dots,
 * dashes and pauses fit best. It reads everything again as more comes in: a first letter read wrong puts itself right.
 */
object MorseRead {
    class Heard(val text: String, val unit: Double, /** The letter being made, as dots and dashes. */ val open: String)

    private fun off(ms: Double, unit: Double) = ln(ms / unit).let { it * it }
    /** [times] is on, off, on, …, starting with on. */
    fun speed(times: List<Long>): Double { var best = 120.0; var least = Double.MAX_VALUE; var u = 35.0
        val marks = times.filterIndexed { i, _ -> i % 2 == 0 }.takeLast(60); val gaps = times.filterIndexed { i, _ -> i % 2 == 1 }.takeLast(60)
        while (u < 700) {
            val m = marks.sumOf { min(off(it.toDouble(), u), off(it.toDouble(), 3 * u)) } / max(1, marks.size)
            val g = gaps.sumOf { val t = it.toDouble(); if (t > 7 * u) min(0.25, off(t, 7 * u)) else min(off(t, u), min(off(t, 3 * u), off(t, 7 * u))) } / max(1, gaps.size)
            // A lone dot or dash fits any speed: then it leans to the one most people send at.
            val cost = m + 0.45 * g + 0.012 * off(u, 130.0); if (cost < least) { least = cost; best = u }
            u *= 1.03 }
        return best }

    /** [since] is how long it has been quiet after the last mark, or null while the mark is still on. */
    fun read(times: List<Long>, since: Long? = null, unit: Double? = null): Heard {
        if (times.isEmpty()) return Heard("", 0.0, "")
        val u = unit ?: speed(times); val out = StringBuilder(); val now = StringBuilder()
        fun close() { if (now.isEmpty()) return; val s = now.toString(); now.clear(); out.append(if (s == Morse.SOS) "SOS" else Morse.letter(s)?.toString() ?: "\u00b7") }
        times.forEachIndexed { i, t -> if (i % 2 == 0) now.append(if (t < 1.8 * u) '.' else '-') else if (t > 5 * u) { close(); out.append(' ') } else if (t > 2 * u) close() }
        if (since != null && since > 2.6 * u) close()
        return Heard(out.toString().trim(), u, now.toString()) }
}

/** Keeps when it went on and off. What is too short to be meant ([slip]) is taken out when it is read. */
class MorseLog(private val slip: Long = 25, private val most: Int = 600) {
    private val at = ArrayList<Long>(); private var isOn = false
    val on @Synchronized get() = isOn
    val empty @Synchronized get() = at.isEmpty()
    /** It is on or off at [t] milliseconds. Saying the same twice changes nothing. */
    @Synchronized fun set(on: Boolean, t: Long) { if (on == isOn) return; isOn = on; at += t; if (at.size > most) repeat(2) { at.removeAt(0) } }
    @Synchronized fun clear() { at.clear(); isOn = false }
    /** On, off, on, …, ending with a mark that is over. */
    @Synchronized fun times(): List<Long> { val marks = ArrayList<LongArray>()
        for (i in 0 until at.size - 1 step 2) { val a = at[i]; val b = at[i + 1]; if (marks.isNotEmpty() && a - marks.last()[1] < slip) marks.last()[1] = b else marks += longArrayOf(a, b) }
        marks.removeAll { it[1] - it[0] < slip }
        return buildList { marks.forEachIndexed { i, m -> if (i > 0) add(m[0] - marks[i - 1][1]); add(m[1] - m[0]) } } }
    @Synchronized fun read(now: Long, unit: Double? = null): MorseRead.Heard = MorseRead.read(times(), if (isOn || at.isEmpty()) null else now - at.last(), unit)
}

/**
 * Finds a beeping tone in what the microphone hears and says when it is on. The pitch isn't known, so it listens on many at once and stays with the one that
 * has been strongest lately. A tone counts when it is near its own recent loudness and stands out from everything else at that moment.
 */
class MorseEar(private val rate: Int, private val out: (on: Boolean, ms: Long) -> Unit) {
    private val hop = rate / 100; private val size = hop * 2
    private val pitches = FloatArray(27) { 400f + it * 50f }
    private val turn = FloatArray(pitches.size) { (2 * cos(2 * PI * pitches[it] / rate)).toFloat() }
    private val lens = FloatArray(size) { (0.5 - 0.5 * cos(2 * PI * it / size)).toFloat() }
    private val lately = FloatArray(pitches.size); private val buf = FloatArray(size); private var fill = 0; private var seen = 0L
    private var top = 0f; private var on = false
    /** The pitch it follows, in hertz, or null when nothing beeps. */
    var pitch: Int? = null; private set
    /** 0 to 1, for a picture. */
    var level = 0f; private set

    fun add(pcm: ShortArray, n: Int = pcm.size) { for (i in 0 until n) { buf[fill++] = pcm[i] / 32768f; seen++; if (fill == size) { step(); System.arraycopy(buf, hop, buf, 0, size - hop); fill = size - hop } } }

    private fun step() {
        var all = 1e-9f; for (i in 0 until size) { val v = buf[i] * lens[i]; all += v * v }
        var best = 0; val power = FloatArray(pitches.size)
        for (p in pitches.indices) { var a = 0f; var b = 0f; val c = turn[p]
            for (i in 0 until size) { val s = buf[i] * lens[i] + c * a - b; b = a; a = s }
            // 1 when there is nothing but this tone. 0.75 undoes what the lens takes.
            power[p] = (a * a + b * b - c * a * b) * 2 / (size * 0.6667f)
            lately[p] = max(power[p] * min(1f, power[p] / all), lately[p] * 0.997f); if (lately[p] > lately[best]) best = p }
        val near = max(power[best], max(power.getOrElse(best - 1) { 0f }, power.getOrElse(best + 1) { 0f })); val clear = near / all
        top = max(near * min(1f, clear * 1.5f), top * 0.997f)
        val loud = near / (top + 1e-9f); val was = on
        on = top > 2e-6f && if (on) loud > 0.12f && clear > 0.2f else loud > 0.25f && clear > 0.32f
        level = min(1f, if (clear > 0.2f) loud else 0f); pitch = if (top > 2e-6f && lately[best] > 0) pitches[best].toInt() else null
        // The middle of what was just listened to.
        if (on != was) out(on, (seen - size / 2) * 1000 / rate) }
}

/**
 * Finds a blinking light in small gray pictures and says when it is on. Of all the squares of the picture it follows the one that has gone up and down most in
 * the last seconds, so a lamp that stays on, or a window, doesn't matter.
 */
class MorseEye(val across: Int = 24, val down: Int = 32, private val out: (on: Boolean, ms: Long) -> Unit) {
    private val n = across * down; private val hi = FloatArray(n); private val lo = FloatArray(n) { 255f }; private var last = 0L; private var on = false; private var held = -1
    /** Which square blinks, or -1. */
    val at get() = held
    /** [cells] is how bright each square is, 0 to 255, at [ms]. */
    fun add(cells: FloatArray, ms: Long) { val fade = if (last == 0L) 0f else 1 - exp(-(ms - last) / 2500f); last = ms; var best = -1; var span = 48f
        for (i in 0 until n) { val v = cells[i]; val mid = (hi[i] + lo[i]) / 2
            hi[i] = max(v, hi[i] + (mid - hi[i]) * fade); lo[i] = min(v, lo[i] + (mid - lo[i]) * fade); val s = hi[i] - lo[i]; if (s > span) { span = s; best = i } }
        // Stay with the square it has, unless another blinks clearly more.
        if (held >= 0 && hi[held] - lo[held] > 36f && (best < 0 || hi[best] - lo[best] < 1.35f * (hi[held] - lo[held]))) best = held
        if (best != held) held = best
        val was = on; on = if (held < 0) false else { val r = (cells[held] - lo[held]) / max(1f, hi[held] - lo[held]); if (on) r > 0.4f else r > 0.6f }
        if (on != was) out(on, ms) }
}
