package app.ultimate.air

import kotlin.math.roundToInt

/** A tempo: beats a minute, and how many to a bar (1 = no louder first one). */
data class Beat(val bpm: Int = 100, val bar: Int = 4) {
    fun faster(by: Int) = copy(bpm = (bpm + by).coerceIn(SLOW, FAST))
    /** When beat number [n] comes, in milliseconds after the first. Counted from the start each time, so it never drifts. */
    fun at(n: Long) = n * 60_000.0 / bpm
    fun first(n: Long) = bar > 1 && n % bar == 0L
    companion object { const val SLOW = 30; const val FAST = 250
        /** The old Italian words, for those who read music. */
        fun word(bpm: Int) = when { bpm < 60 -> "Largo"; bpm < 76 -> "Adagio"; bpm < 108 -> "Andante"; bpm < 120 -> "Moderato"; bpm < 156 -> "Allegro"; bpm < 176 -> "Vivace"; else -> "Presto" } }
}

/** Finds the tempo from taps: the middle of the last few gaps, so one clumsy tap doesn't matter. A pause starts over. */
class TapTempo { private val at = ArrayDeque<Long>()
    fun tap(ms: Long): Int? { if (at.isNotEmpty() && ms - at.last() > 2_200) at.clear(); at.addLast(ms); while (at.size > 7) at.removeFirst(); if (at.size < 3) return null
        val gaps = at.zipWithNext { a, b -> b - a }.sorted(); val mid = if (gaps.size % 2 == 1) gaps[gaps.size / 2].toDouble() else (gaps[gaps.size / 2 - 1] + gaps[gaps.size / 2]) / 2.0
        return if (mid <= 0) null else (60_000 / mid).roundToInt().coerceIn(Beat.SLOW, Beat.FAST) } }

/** The phone's tempo for the watch, asked for when the watch opens its metronome. Pure, on both. */
object BeatWire { const val ASK = "beat?"; private const val NOW = "beat:"
    fun write(b: Beat) = "$NOW${b.bpm}:${b.bar}"
    fun read(t: String): Beat? { val p = t.removePrefix(NOW).takeIf { it != t }?.split(':') ?: return null; if (p.size != 2) return null; val b = p[0].toIntOrNull() ?: return null; val r = p[1].toIntOrNull() ?: return null; return if (b in Beat.SLOW..Beat.FAST && r in 1..12) Beat(b, r) else null } }
