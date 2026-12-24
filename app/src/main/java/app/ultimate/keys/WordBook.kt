package app.ultimate.keys

import java.io.BufferedReader
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One touch while spelling a word: the letter the key says, and where the finger really was, in key widths. */
data class Tap(val letter: Char, val x: Float, val y: Float)

/** Where the letters are, in key widths: x to the right, y down. One unit is one letter key. */
class LetterMap(val x: FloatArray, val y: FloatArray) {
    /** How far a touch at ([px], [py]) is from the middle of [c]. */
    fun away(px: Float, py: Float, c: Char): Float { val i = c - 'a'; return if (i !in 0..25 || x[i].isNaN()) 9f else hypot(px - x[i], py - y[i]) }

    companion object {
        /** An ordinary QWERTY, for tests and until the real one has been measured. */
        val Qwerty: LetterMap = run {
            val x = FloatArray(26) { Float.NaN }; val y = FloatArray(26) { Float.NaN }
            listOf("qwertyuiop" to 0.5f, "asdfghjkl" to 1f, "zxcvbnm" to 2f).forEachIndexed { r, (row, from) -> row.forEachIndexed { i, c -> x[c - 'a'] = from + i; y[c - 'a'] = 0.5f + r * 1.35f } }
            LetterMap(x, y)
        }
    }
}

data class Guess(val word: String, val score: Float, /** How much had to be changed to get here: 0 is exactly what was typed. */ val cost: Float, /** The word goes on past what was typed. */ val longer: Boolean)

/**
 * The words the keyboard knows, in a tree, and the two searches over it: what was meant by these taps, and what word this swipe draws.
 * The words and how common they are come from the Android Open Source Project (Apache 2.0). Everything happens on the phone.
 */
class WordBook(entries: Sequence<Pair<String, Int>>, sizeHint: Int = 70_000) {
    // The tree as plain arrays: a child, a sibling, a letter, a word, and how common the commonest word below is.
    private var child = IntArray(sizeHint * 3); private var next = IntArray(sizeHint * 3); private var letter = CharArray(sizeHint * 3)
    private var first = IntArray(sizeHint * 3); private var best = ShortArray(sizeHint * 3); private var nodes = 1
    private val words = ArrayList<String>(sizeHint); private val freq = ArrayList<Short>(sizeHint)
    /** Words spelled with the same letters (its, it's) follow each other from here. */
    private val same = ArrayList<Int>(sizeHint)
    private val known = HashMap<String, Int>(sizeHint * 2)
    /** Words by first and last letter, for swipes. */
    private val ends = arrayOfNulls<ArrayList<Int>>(26 * 26)

    init { entries.forEach { (w, f) -> put(w, f) } }

    val size get() = words.size

    fun put(word: String, f: Int) {
        if (known.containsKey(word)) return
        val l = letters(word); if (l.isEmpty()) return
        var n = 0; best[0] = max(best[0].toInt(), f).toShort()
        for (c in l) {
            var k = child[n]; while (k != 0 && letter[k] != c) k = next[k]
            if (k == 0) { k = node(); letter[k] = c; next[k] = child[n]; child[n] = k }
            if (f > best[k]) best[k] = f.toShort()
            n = k
        }
        val id = words.size; words.add(word); freq.add(f.toShort()); same.add(first[n] - 1); first[n] = id + 1; known[word] = id
        if (l.length >= 2) { val e = (l.first() - 'a') * 26 + (l.last() - 'a'); (ends[e] ?: ArrayList<Int>().also { ends[e] = it }).add(id) }
    }

    private fun node(): Int {
        if (nodes == child.size) { val s = nodes * 2; child = child.copyOf(s); next = next.copyOf(s); letter = letter.copyOf(s); first = first.copyOf(s); best = best.copyOf(s) }
        return nodes++
    }

    /** Whether this is a word as it is written, or as it would be at the start of a sentence. */
    fun knows(word: String) = known.containsKey(word) || known.containsKey(word.lowercase())
    fun commonness(word: String): Int = known[word]?.let { freq[it].toInt() } ?: 0
    /** Kept out of suggestions, but still a word: it is never "corrected". */
    private fun hidden(id: Int) = freq[id] <= 0

    /**
     * What was meant by [taps]: best first. [bonus] is what is known about you: words you use, and what usually follows the last word.
     * A slip onto a neighbouring key is cheap, depending on how near the finger was; a missing, extra or swapped letter costs more.
     */
    fun guesses(taps: List<Tap>, map: LetterMap, most: Int = 8, bonus: (String) -> Float = { 0f }): List<Guess> {
        val n = taps.size; if (n == 0 || n > 24) return emptyList()
        val limit = when { n <= 2 -> 0.75f; n <= 4 -> 1.25f; n <= 7 -> 2f; else -> 2.6f }
        val out = HashMap<String, Guess>()
        fun offer(id: Int, cost: Float, extra: Int) {
            var i = id
            while (i >= 0) {
                if (!hidden(i)) {
                    val w = words[i]; val g = Guess(w, freq[i] * COMMON - cost * COST - (if (extra > 0) 0.9f + extra * 0.16f else 0f) + bonus(w), cost, extra > 0)
                    val had = out[w]; if (had == null || had.score < g.score) out[w] = g
                }
                i = same[i]
            }
        }
        /** The commonest few words below this one: how the word could go on. */
        fun ahead(from: Int, cost: Float, depth: Int, left: IntArray) {
            var k = child[from]; if (k == 0 || left[0] <= 0 || depth > 12) return
            val kids = ArrayList<Int>(8); while (k != 0) { kids.add(k); k = next[k] }
            kids.sortByDescending { best[it] }
            for (c in kids.take(if (depth < 3) 4 else 2)) { if (left[0] <= 0) return; if (best[c] <= 0) continue; if (first[c] > 0) { offer(first[c] - 1, cost, depth + 1); left[0]-- }; ahead(c, cost, depth + 1, left) }
        }
        val rows = Array(n + 6) { FloatArray(n + 1) }
        for (i in 0..n) rows[0][i] = i * 1.05f
        val path = CharArray(n + 6)
        fun walk(node: Int, depth: Int) {
            if (depth >= n + 4) return
            var k = child[node]
            while (k != 0) {
                val c = letter[k]; path[depth] = c; val was = rows[depth]; val row = rows[depth + 1]
                val doubled = depth > 0 && path[depth - 1] == c
                row[0] = was[0] + 0.95f; var low = row[0]
                for (i in 1..n) {
                    val t = taps[i - 1]
                    val slip = if (t.letter == c) 0f else map.away(t.x, t.y, c).let { d -> if (d < 1.65f) min(1.15f, 0.2f + (d - 0.5f).coerceAtLeast(0f) * 0.65f) else 1.15f }
                    var v = was[i - 1] + slip
                    v = min(v, was[i] + if (doubled) 0.5f else 0.95f)
                    v = min(v, row[i - 1] + if (i > 1 && taps[i - 2].letter == t.letter) 0.6f else 1.05f)
                    if (depth > 0 && i > 1 && t.letter == path[depth - 1] && taps[i - 2].letter == c) v = min(v, rows[depth - 1][i - 2] + 0.6f)
                    row[i] = v; if (v < low) low = v
                }
                if (low <= limit) {
                    if (row[n] <= limit) { if (first[k] > 0) offer(first[k] - 1, row[n], 0); if (row[n] <= limit * 0.6f) ahead(k, row[n], 0, intArrayOf(if (row[n] < 0.01f) 24 else 4)) }
                    walk(k, depth + 1)
                }
                k = next[k]
            }
        }
        walk(0, 0)
        return out.values.sortedByDescending { it.score }.take(most)
    }

    /**
     * What word this swipe draws. Every word that starts and ends near where the finger did is drawn as straight lines between its keys and
     * compared with the real line, both cut into the same number of steps.
     */
    fun swiped(line: List<FloatArray>, map: LetterMap, most: Int = 6, bonus: (String) -> Float = { 0f }): List<Guess> {
        if (line.size < 2) return emptyList()
        val long = length(line); if (long < 0.5f) return emptyList()
        val real = even(line, STEPS); val a = line.first(); val b = line.last()
        val starts = near(a[0], a[1], map); val stops = near(b[0], b[1], map)
        val found = ArrayList<Guess>()
        val ideal = FloatArray(STEPS * 2)
        for (s in starts) for (e in stops) for (id in ends[s * 26 + e] ?: continue) {
            if (hidden(id)) continue
            val w = words[id]; val pts = track(w, map) ?: continue
            val l = length(pts); if (l > long * 1.45f + 1f || l < long * 0.55f - 1f) continue
            even(pts, STEPS, ideal)
            var place = 0f; var worst = 0f
            for (i in 0 until STEPS) { val d = hypot(real[i * 2] - ideal[i * 2], real[i * 2 + 1] - ideal[i * 2 + 1]); val at = if (i == 0 || i == STEPS - 1) 1.5f else 1f; place += d * at; if (d > worst) worst = d }
            place /= STEPS + 1f
            // Every letter of the word has to have been passed: a swipe that never went near one is another word.
            var miss = 0f
            for (p in pts) { var d = 9f; for (i in 0 until STEPS) { val q = hypot(real[i * 2] - p[0], real[i * 2 + 1] - p[1]); if (q < d) d = q }; miss += (d - 0.35f).coerceAtLeast(0f) }
            val cost = place * 5f + worst + miss / pts.size * 8f + abs(l - long) / max(l, long) * 3f
            found += Guess(w, freq[id] * 0.05f - cost + bonus(w), cost, false)
        }
        return found.sortedByDescending { it.score }.take(most)
    }

    private fun near(x: Float, y: Float, map: LetterMap): List<Int> {
        val d = (0..25).map { it to map.away(x, y, 'a' + it) }.sortedBy { it.second }
        return d.filterIndexed { i, (_, v) -> i == 0 || (v < 1.25f && i < 4) }.map { it.first }
    }

    private fun track(w: String, map: LetterMap): List<FloatArray>? {
        val out = ArrayList<FloatArray>(w.length); var last = ' '
        for (ch in w) { val c = ch.lowercaseChar(); if (c !in 'a'..'z' || c == last) continue; val i = c - 'a'; if (map.x[i].isNaN()) return null; out.add(floatArrayOf(map.x[i], map.y[i])); last = c }
        return if (out.size < 2) null else out
    }

    companion object {
        const val STEPS = 40
        private const val COMMON = 0.05f; private const val COST = 4.4f
        fun letters(w: String) = buildString(w.length) { for (c in w) { val l = c.lowercaseChar(); if (l in 'a'..'z') append(l) } }

        fun length(p: List<FloatArray>): Float { var s = 0f; for (i in 1 until p.size) s += hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]); return s }

        /** [p] as [n] points an equal way apart along the line. */
        fun even(p: List<FloatArray>, n: Int, out: FloatArray = FloatArray(n * 2)): FloatArray {
            val step = length(p) / (n - 1); var i = 1; var gone = 0f; var seg = if (p.size > 1) hypot(p[1][0] - p[0][0], p[1][1] - p[0][1]) else 0f
            for (k in 0 until n) {
                val want = k * step
                while (i < p.size - 1 && gone + seg < want) { gone += seg; i++; seg = hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1]) }
                val t = if (seg <= 0f) 0f else ((want - gone) / seg).coerceIn(0f, 1f); val j = min(i, p.size - 1); val h = max(0, j - 1)
                out[k * 2] = p[h][0] + (p[j][0] - p[h][0]) * t; out[k * 2 + 1] = p[h][1] + (p[j][1] - p[h][1]) * t
            }
            return out
        }

        /** The file is one word and how common it is on each line. */
        fun read(r: BufferedReader): WordBook = r.use { b -> WordBook(b.lineSequence().mapNotNull { l -> val s = l.lastIndexOf(' '); if (s <= 0) null else l.substring(0, s) to (l.substring(s + 1).toIntOrNull() ?: 0) }) }
    }
}

/** When to put a word right by itself, and how it is written. Kept careful: a wrong correction is worse than none. */
object Fixing {
    /** The word to use instead of [typed], or null to leave it. */
    fun instead(typed: String, guesses: List<Guess>, book: WordBook, mine: (String) -> Boolean): String? {
        if (typed.isEmpty() || typed.any { it.isDigit() } || mine(typed) || mine(typed.lowercase())) return null
        if (typed == "i") return "I"
        if (typed.length < 2) return null
        SWAPS[typed.lowercase()]?.let { return it }
        // CamelCase and ALLCAPS were meant.
        if (typed.drop(1).any { it.isUpperCase() }) return null
        val best = guesses.firstOrNull { !it.longer } ?: return null
        // A real word stays, unless the same letters make one that is far commoner (im: I'm; paris: Paris).
        if (book.knows(typed)) { val b = guesses.firstOrNull { !it.longer && it.cost < 0.01f } ?: return null; return if (b.word.equals(typed, true) || book.commonness(b.word) < book.commonness(typed.lowercase()) + 45) null else b.word }
        guesses.firstOrNull { !it.longer && it.cost < 0.01f && book.commonness(it.word) >= 90 }?.let { return it.word }
        val allowed = when { typed.length <= 3 -> 0.75f; typed.length <= 5 -> 1.2f; else -> 1.9f }
        return best.word.takeIf { best.cost <= allowed && book.commonness(it) >= (if (typed.length <= 3) 110 else 60) }
    }

    /** Where two real words are as near, and one of them is always meant. */
    private val SWAPS = mapOf("wierd" to "weird", "thier" to "their", "freind" to "friend", "alot" to "a lot")

    /** [word] written the way [typed] was: Capital first, or ALL. */
    fun like(typed: String, word: String, capital: Boolean = false): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() || !it.isLetter() } && typed.count { it.isLetter() } > 1 -> word.uppercase()
        capital || typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
        else -> word
    }
}

/** Sums typed as text: "12*4=" offers 48. */
object Sums {
    private val ending = Regex("(?:^|\\s)((?:[-+]?\\(*\\d+(?:\\.\\d+)?\\)*\\s?[-+*/x×÷]\\s?)+\\(*\\d+(?:\\.\\d+)?\\)*)\\s?=$")
    fun answer(before: String): String? {
        val e = ending.find(before)?.groupValues?.get(1)?.replace('x', '*')?.replace('×', '*')?.replace('÷', '/')?.replace(" ", "") ?: return null
        val v = runCatching { Reader(e).all() }.getOrNull() ?: return null
        if (v.isNaN() || v.isInfinite() || abs(v) > 1e12) return null
        return if (v == Math.rint(v)) v.toLong().toString() else "%.4f".format(java.util.Locale.US, v).trimEnd('0').trimEnd('.')
    }
    private class Reader(val s: String) {
        var i = 0
        fun all(): Double { val v = sum(); check(i == s.length); return v }
        fun sum(): Double { var v = part(); while (i < s.length && s[i] in "+-") { val o = s[i++]; val r = part(); v = if (o == '+') v + r else v - r }; return v }
        fun part(): Double { var v = one(); while (i < s.length && s[i] in "*/") { val o = s[i++]; val r = one(); v = if (o == '*') v * r else v / r }; return v }
        fun one(): Double {
            if (s[i] == '-') { i++; return -one() }; if (s[i] == '+') { i++; return one() }
            if (s[i] == '(') { i++; val v = sum(); check(s[i++] == ')'); return v }
            val from = i; while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++; return s.substring(from, i).toDouble()
        }
    }
}
