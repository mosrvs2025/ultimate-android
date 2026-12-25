package app.ultimate.voice.say

/** A list of words and how they sound, one to a line and in order, searched as it lies in memory: 170,000 words in the size of a photo. */
class SoundList(private val b: ByteArray) {
    /** The line for exactly [word]: its sound, then |V.. |N.. |A.. where it sounds different as a verb, noun or adjective. */
    operator fun get(word: String): String? {
        val w = word.toByteArray(); var lo = 0; var hi = b.size
        while (lo < hi) {
            var s = (lo + hi) ushr 1; while (s > lo && b[s - 1] != NL) s--
            var i = 0; while (i < w.size && b[s + i] == w[i]) i++
            val end = generateSequence(s) { it + 1 }.first { b[it] == NL }
            if (i == w.size && b[s + i] == TAB) return String(b, s + i + 1, end - s - i - 1)
            val less = if (i == w.size) b[s + i] < TAB else (b[s + i].toInt() and 255) < (w[i].toInt() and 255)
            if (less) lo = end + 1 else hi = s
        }
        return null
    }
    private companion object { const val NL = '\n'.code.toByte(); const val TAB = '\t'.code.toByte() }
}

/** Numbers the way people say them. Pure. */
object SayNumber {
    private val ones = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ")
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(" ")
    fun of(n: Long): String = when {
        n < 0 -> "minus " + of(-n)
        n < 20 -> ones[n.toInt()]
        n < 100 -> tens[(n / 10 - 2).toInt()] + if (n % 10 > 0) " " + ones[(n % 10).toInt()] else ""
        n < 1_000 -> ones[(n / 100).toInt()] + " hundred" + rest(n % 100)
        n < 1_000_000 -> of(n / 1_000) + " thousand" + rest(n % 1_000)
        n < 1_000_000_000 -> of(n / 1_000_000) + " million" + rest(n % 1_000_000)
        else -> of(n / 1_000_000_000) + " billion" + rest(n % 1_000_000_000)
    }
    private fun rest(n: Long) = if (n > 0) " " + of(n) else ""
    fun year(n: Int): String = when { n in 2000..2009 || n % 1000 == 0 -> of(n.toLong()); n % 100 == 0 -> of(n / 100L) + " hundred"; n % 100 < 10 -> of(n / 100L) + " oh " + of(n % 100L); else -> of(n / 100L) + " " + of(n % 100L) }
    fun ordinal(n: Long): String {
        val w = of(n); val last = w.substringAfterLast(' '); val head = w.removeSuffix(last)
        return head + (mapOf("one" to "first", "two" to "second", "three" to "third", "five" to "fifth", "eight" to "eighth", "nine" to "ninth", "twelve" to "twelfth")[last] ?: if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th")
    }
    private fun digits(s: String) = s.map { ones[it - '0'] }.joinToString(" ")

    /** Every number, time, amount and sign in [t] written out. */
    fun spell(t: String): String = t
        .replace(Regex("\\b(\\d{1,2}):(\\d{2})(?: ?([ap])\\.?m\\b\\.?)?", RegexOption.IGNORE_CASE)) { m -> val h = m.groupValues[1].toLong(); val min = m.groupValues[2].toLong(); val ap = m.groupValues[3].lowercase()
            of(h) + (if (min == 0L) (if (ap.isEmpty()) " o'clock" else "") else if (min < 10) " oh " + of(min) else " " + of(min)) + if (ap.isEmpty()) "" else if (ap == "a") " A M" else " P M" }
        .replace(Regex("\\b(\\d{1,2}) ?([ap])m\\b", RegexOption.IGNORE_CASE)) { m -> of(m.groupValues[1].toLong()) + if (m.groupValues[2].lowercase() == "a") " A M" else " P M" }
        .replace(Regex("\\$(\\d[\\d,]*)(?:\\.(\\d{2}))?")) { m -> val d = m.groupValues[1].replace(",", "").toLongOrNull() ?: 0; val c = m.groupValues[2].toLongOrNull() ?: 0; of(d) + (if (d == 1L) " dollar" else " dollars") + if (c > 0) " and " + of(c) + (if (c == 1L) " cent" else " cents") else "" }
        .replace(Regex("(\\d[\\d,]*)(st|nd|rd|th)\\b")) { m -> m.groupValues[1].replace(",", "").toLongOrNull()?.let(::ordinal) ?: m.value }
        .replace(Regex("(\\d) ?%"), "$1 percent").replace(Regex("(\\d) ?°[CF]?"), "$1 degrees")
        .replace(Regex("(?<![\\d.,])(-?)(\\d[\\d,]*)(?:\\.(\\d+))?([KMB]\\b)?")) { m ->
            val (minus, whole, part, big) = m.destructured; val raw = whole.trimEnd(','); val tail = whole.drop(raw.length); val n = raw.replace(",", "")
            (if (minus.isEmpty()) "" else "minus ") + when { n.length > 9 || n.length > 1 && n[0] == '0' -> digits(n); part.isEmpty() && big.isEmpty() && ',' !in raw && n.length == 4 && n.toInt() in 1100..2099 -> year(n.toInt()); else -> of(n.toLong()) } +
                (if (part.isEmpty()) "" else " point " + digits(part)) + (mapOf("K" to " thousand", "M" to " million", "B" to " billion")[big] ?: "") + tail
        }
        .replace("&", " and ").replace("@", " at ").replace(Regex("(?<=\\w)\\+(?=\\s|$)"), " plus").replace("+", " plus ").replace("=", " equals ")
}

/**
 * Words into the sounds the voice was taught, after the rules of misaki (Apache 2.0), which its makers used: the word list first, then endings
 * (-s, -ed, -ing), then letters spelled out, then a guess from the spelling. Pure.
 */
class SpeechSounds(private val list: SoundList) {
    private class T(val text: String, val gap: Boolean) { var sound = "" }

    fun of(text: String): String {
        val ts = Regex("(\\s*)(\\p{L}+(?:['’]\\p{L}+)*['’]?|[.,!?;:…]+|[—–]|-+|[()“”\"])").findAll(SayNumber.spell(text)).map { T(it.groupValues[2].replace('’', '\''), it.groupValues[1].isNotEmpty()) }.toList()
        // From the end back: "the" and "to" sound different before a vowel.
        var vowel: Boolean? = null
        for (i in ts.indices.reversed()) {
            val t = ts[i]
            if (!t.text[0].isLetter()) { t.sound = mark(t.text); if (t.sound.isNotEmpty() && t.sound != " ") vowel = null; continue }
            t.sound = word(t.text, ts.getOrNull(i - 1)?.text?.lowercase(), vowel)
            t.sound.firstOrNull { it in VOWELS || it in CONSONANTS }?.let { vowel = it in VOWELS }
        }
        val o = StringBuilder()
        ts.forEach { t -> if (t.gap && o.isNotEmpty() && o.last() != ' ' && t.sound != " ") o.append(' '); o.append(t.sound) }
        return o.toString().replace(Regex(" +"), " ").trim()
    }

    private fun mark(s: String) = when { '?' in s -> "?"; '!' in s -> "!"; s.startsWith("..") || s[0] == '…' -> "…"; s[0] in ".,;:" -> s.take(1); s[0] == '—' || s[0] == '–' || s.length > 1 && s[0] == '-' -> "—"; s[0] == '-' -> " "; else -> "" }

    internal fun word(w: String, before: String?, vowel: Boolean?): String {
        when (w) { "a" -> return "ɐ"; "an", "An" -> return "ɐn"; "the", "The" -> return if (vowel == true) "ði" else "ðə"; "to", "To" -> return when (vowel) { null -> "tu"; true -> "tʊ"; else -> "tə" }; "I" -> return "ˌI"; "A" -> return if (before != null && before.length == 1) "ˈA" else if (vowel != null) "ɐ" else "ˈA" }
        val kind = when (before) { "to", "will", "can", "can't", "don't", "won't", "let's", "please", "i", "you", "we", "they", "could", "should", "would", "might", "must" -> 'V'; "the", "a", "my", "your", "this", "that", "his", "her", "our", "an", "some", "any" -> 'N'; else -> ' ' }
        // SHOUTING is said with more weight, not spelled, when it is a word.
        return find(w, kind) ?: ending(w, kind) ?: (if (w != w.lowercase()) ending(w.lowercase(), kind) else null) ?: spelled(w) ?: Guess.of(w.lowercase())
    }

    private fun find(w: String, kind: Char): String? {
        val low = w.lowercase(); val shout = w.length > 1 && w == w.uppercase()
        val line = list[w] ?: list[low] ?: list[low.replaceFirstChar { it.uppercase() }] ?: return null
        val parts = line.split('|'); val s = parts.drop(1).firstOrNull { it[0] == kind }?.drop(1) ?: parts[0]
        return if (shout && 'ˈ' !in s && 'ˌ' in s) s.replaceFirst('ˌ', 'ˈ') else s
    }

    private fun ending(w: String, kind: Char): String? {
        fun f(x: String) = if (x.length > 1) find(x, kind) else null
        if (w.endsWith("'") && w.length > 2) return find(w.dropLast(1), kind) ?: ending(w.dropLast(1), kind)
        if (w.endsWith("s") && !w.endsWith("ss")) (f(w.dropLast(1)) ?: (if (w.endsWith("'s") || w.length > 4 && w.endsWith("es")) f(w.dropLast(2)) else null) ?: if (w.length > 4 && w.endsWith("ies")) f(w.dropLast(3) + "y") else null)?.let { return s(it) }
        if (w.endsWith("'s")) ending(w.dropLast(2), kind)?.let { return s(it) }
        if (w.endsWith("d") && !w.endsWith("dd")) (f(w.dropLast(1)) ?: (if (w.endsWith("ed") && !w.endsWith("eed")) f(w.dropLast(2)) ?: (if (w.length > 5 && w[w.length - 3] == w[w.length - 4]) f(w.dropLast(3)) else null) ?: (if (w.endsWith("ied")) f(w.dropLast(3) + "y") else null) else null))?.let { return ed(it) }
        if (w.endsWith("ing") && w.length > 4) (f(w.dropLast(3)) ?: f(w.dropLast(3) + "e") ?: if (w.length > 6 && w[w.length - 4] == w[w.length - 5]) f(w.dropLast(4)) else null)?.let { return if (it.length > 1 && it.last() == 't' && it[it.length - 2] in TAUS) it.dropLast(1) + "ɾɪŋ" else it + "ɪŋ" }
        if (w.endsWith("ly") && w.length > 4) f(w.dropLast(2))?.let { return it + "li" }
        return null
    }
    private fun s(x: String) = when (x.last()) { in "ptkfθ" -> x + "s"; in "szʃʒʧʤ" -> x + "ᵻz"; else -> x + "z" }
    private fun ed(x: String) = when { x.last() in "pkfθʃsʧ" -> x + "t"; x.last() == 'd' -> x + "ᵻd"; x.last() != 't' -> x + "d"; x.length > 1 && x[x.length - 2] in TAUS -> x.dropLast(1) + "ɾᵻd"; else -> x + "ᵻd" }

    /** Letters by name: USB, or a word with no vowel in it. */
    private fun spelled(w: String): String? {
        if (w.length > 5 || !(w.length == 1 || w == w.uppercase() || w.lowercase().none { it in "aeiouy" })) return null
        val names = w.uppercase().filter { it in 'A'..'Z' }.map { LETTERS[it - 'A'] }; return names.mapIndexed { i, n -> if (i == names.lastIndex) "ˈ$n" else "ˌ$n" }.joinToString("").ifEmpty { null }?.let(::stress)
    }

    companion object {
        const val VOWELS = "AIOQWYaiuæɑɒɔəɛɜɪʊʌᵻɐᵊ"; const val CONSONANTS = "bdfhjklmnpstvwzðŋɡɹɾʃʒʤʧθ"; private const val TAUS = "AIOWYiuæɑəɛɪɹʊʌ"
        private val LETTERS = listOf("A", "bi", "si", "di", "i", "ɛf", "ʤi", "Aʧ", "I", "ʤA", "kA", "ɛl", "ɛm", "ɛn", "O", "pi", "kju", "ɑɹ", "ɛs", "ti", "ju", "vi", "dˈʌbᵊlju".replace("ˈ", ""), "ɛks", "wI", "zi")
        /** A stress mark goes right before the vowel it belongs to. */
        internal fun stress(s: String): String { val o = StringBuilder(); var hold = ' '; s.forEach { c -> if (c == 'ˈ' || c == 'ˌ') hold = c else { if (hold != ' ' && c in VOWELS) { o.append(hold); hold = ' ' }; o.append(c) } }; return o.toString() }
        /** The numbers the model knows the sounds by, with its start and end mark. */
        fun ids(sounds: String): LongArray = longArrayOf(0) + sounds.mapNotNull { VOCAB[it] }.take(508).toLongArray() + longArrayOf(0)
        private val VOCAB: Map<Char, Long> = (";1 :2 ,3 .4 !5 ?6 —9 …10 A24 I25 O31 Q33 W39 Y41 ᵊ42 a43 b44 d46 f48 h50 i51 j52 k53 l54 m55 n56 p58 s61 t62 u63 v64 w65 z68 ɑ69 ɐ70 ɒ71 æ72 ɔ76 ð81 ʤ82 ə83 ɛ86 ɜ87 ɡ92 ɪ102 ŋ112 θ119 ɹ123 ɾ125 ʃ131 ʧ133 ʊ135 ʌ138 ʒ147 ˈ156 ˌ157 ː158 ᵻ177".split(" ").associate { it[0] to it.drop(1).toLong() }) + (' ' to 16L)

        /** Sentences, and long ones at a comma: the first is said while the next is being made. */
        fun split(t: String, max: Int = 170): List<String> {
            val out = mutableListOf<String>()
            t.split(Regex("(?<=[.!?…])\\s+")).filter { x -> x.any { it.isLetterOrDigit() } }.forEach { s ->
                var r = s.trim()
                while (r.length > max) { val cut = Regex("[,;:—]\\s").findAll(r.take(max)).lastOrNull()?.range?.last ?: r.take(max).lastIndexOf(' ').takeIf { it > 20 } ?: max; out += r.take(cut + 1).trim(); r = r.drop(cut + 1).trim() }
                if (r.isNotEmpty()) { if (out.isNotEmpty() && r.length < 14 && out.last().length < 60) out[out.lastIndex] = out.last() + " " + r else out += r }
            }
            return out
        }
    }
}

/** How an unknown word most likely sounds, from its letters. For names above all. Pure. */
internal object Guess {
    private val rules = listOf(
        "tion" to "ʃən", "sion" to "ʒən", "cious" to "ʃəs", "tious" to "ʃəs", "ture" to "ʧəɹ", "ough" to "O", "augh" to "ɔ", "eigh" to "A", "igh" to "I", "tch" to "ʧ", "dge" to "ʤ", "sch" to "sk", "chr" to "kɹ", "ous" to "əs", "que" to "k",
        "ch" to "ʧ", "sh" to "ʃ", "th" to "θ", "ph" to "f", "wh" to "w", "ck" to "k", "ng" to "ŋ", "qu" to "kw", "gh" to "ɡ", "kn" to "n", "wr" to "ɹ",
        "ee" to "i", "ea" to "i", "oo" to "u", "ou" to "W", "ow" to "O", "oi" to "Y", "oy" to "Y", "ai" to "A", "ay" to "A", "au" to "ɔ", "aw" to "ɔ", "ie" to "i", "ei" to "A", "ey" to "i", "eu" to "ju", "ew" to "u", "oa" to "O", "ue" to "u", "ae" to "A",
        "ar" to "ɑɹ", "er" to "əɹ", "ir" to "ɜɹ", "or" to "ɔɹ", "ur" to "ɜɹ",
    )
    private val short = mapOf('a' to 'æ', 'e' to 'ɛ', 'i' to 'ɪ', 'o' to 'ɑ', 'u' to 'ʌ', 'y' to 'ɪ'); private val long = mapOf('a' to "A", 'e' to "i", 'i' to "I", 'o' to "O", 'u' to "u", 'y' to "I")
    fun of(word: String): String {
        val w = java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFD).filter { it in 'a'..'z' }; val o = StringBuilder(); var i = 0
        while (i < w.length) {
            val rest = w.drop(i); val hit = rules.firstOrNull { (a, _) -> rest.startsWith(a) && !(a.length == 2 && a[1] == 'r' && w.getOrNull(i + 2)?.let { it in "aeiouy" } == true) }
            if (hit != null) { o.append(hit.second); i += hit.first.length; continue }
            val c = w[i]; val n = w.getOrNull(i + 1); val last = i == w.lastIndex
            when {
                n == c && c !in "aeiou" -> { i++; continue }
                c == 'e' && last && w.count { it in "aeiouy" } > 1 -> Unit
                c in "aeiou" && last -> o.append(if (c == 'a') "ə" else if (c == 'i') "i" else long.getValue(c))
                c in "aeiouy" && n != null && n !in "aeiouwxyr" && w.getOrNull(i + 2) == 'e' && i + 2 == w.lastIndex -> o.append(long.getValue(c))
                c == 'y' && i == 0 -> o.append('j')
                c == 'y' && last -> o.append(if (w.dropLast(1).any { it in "aeiou" }) "i" else "I")
                c in "aeiouy" -> o.append(short.getValue(c))
                c == 'c' -> o.append(if (n != null && n in "eiy") 's' else 'k')
                c == 'g' -> o.append(if (n != null && n in "eiy" && i > 0) "ʤ" else "ɡ")
                c == 'x' -> o.append(if (i == 0) "z" else "ks"); c == 'j' -> o.append("ʤ"); c == 'r' -> o.append("ɹ"); c == 'q' -> o.append("k")
                else -> o.append(c)
            }
            i++
        }
        // The weight goes on the first beat, or on the one before last in a longer word.
        val beats = o.indices.filter { o[it] in SpeechSounds.VOWELS }; if (beats.isEmpty()) return o.toString()
        return o.insert(beats[if (beats.size > 2) beats.size - 2 else 0], 'ˈ').toString()
    }
}
