package app.ultimate.pitch

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A note: 69 is the A above middle C, one step per semitone. */
internal object Notes { private val names = listOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
    fun name(n: Int) = names[Math.floorMod(n, 12)]; fun octave(n: Int) = Math.floorDiv(n, 12) - 1
    fun hz(n: Int, a: Float = 440f) = a * 2f.pow((n - 69) / 12f)
    fun exact(hz: Float, a: Float = 440f) = 69 + 12 * ln(hz / a) / ln(2f)
    /** How far [hz] is from note [n], in hundredths of a semitone. */ fun cents(hz: Float, n: Int, a: Float = 440f) = (exact(hz, a) - n) * 100 }

internal enum class Strings(val label: String, val notes: List<Int>) { Any("Any note", emptyList()), Guitar("Guitar", listOf(40, 45, 50, 55, 59, 64)), Bass("Bass", listOf(28, 33, 38, 43)), Ukulele("Ukulele", listOf(67, 60, 64, 69)), Violin("Violin", listOf(55, 62, 69, 76));
    /** The string you are most likely tuning. */
    fun nearest(hz: Float, a: Float): Int { val e = Notes.exact(hz, a); return if (notes.isEmpty()) e.roundToInt() else notes.minBy { abs(it - e) } } }

/** The pitch of a sound, by YIN (de Cheveigné and Kawahara, 2002). Null when it has none: noise, silence, a crowd. */
internal class PitchEar(private val rate: Int) { private val most = rate / 26; private val least = rate / 1500; val need = 2048 + most; private val d = FloatArray(most + 1)
    fun hear(x: FloatArray): Float? { require(x.size >= need); var loud = 0f; for (i in 0 until 2048) loud += x[i] * x[i]; if (sqrt(loud / 2048) < 0.004f) return null
        var sum = 0f; d[0] = 1f; for (t in 1..most) { var s = 0f; for (i in 0 until 2048) { val e = x[i] - x[i + t]; s += e * e }; sum += s; d[t] = if (sum <= 0f) 1f else s * t / sum }
        var t = least; while (t <= most && d[t] >= 0.15f) t++; if (t > most) return null; while (t + 1 <= most && d[t + 1] < d[t]) t++
        val at = if (t in 2 until most) { val a = d[t - 1]; val b = d[t]; val c = d[t + 1]; val k = a - 2 * b + c; if (abs(k) < 1e-9f) t.toFloat() else t + (a - c) / (2 * k) } else t.toFloat()
        return rate / at } }

/** Holds the needle still: the middle of the last few, and it lets go only after a moment of nothing. */
internal class Steady { private val last = ArrayDeque<Float>(); private var quiet = 0
    fun of(hz: Float?): Float? { if (hz == null) { if (++quiet > 8) last.clear() } else { quiet = 0; if (last.isNotEmpty() && abs(Notes.exact(hz) - Notes.exact(mid()!!)) > 0.8f && ++jump < 3) return mid(); if (jump >= 3) last.clear(); jump = 0; last.addLast(hz); while (last.size > 5) last.removeFirst() }; return mid() }
    private var jump = 0; private fun mid() = last.sorted().let { if (it.isEmpty()) null else it[it.size / 2] } }

/** Clicks made sample by sample, so the beat is exact whatever else the phone does. A new tempo starts with the next beat. */
internal class ClickMaker(private val rate: Int) { private var next = 0.0; private var n = 0L; private var pos = 0L; private var live = -1L; private var kind = 0
    /** Which beat began at which sample, for the light on the screen. */ val began = ArrayDeque<Pair<Long, Long>>()
    fun fill(o: ShortArray, bpm: Int, bar: Int, split: Int) { for (i in o.indices) { if (pos >= next) { live = pos; val whole = n % split == 0L; val beat = n / split; kind = if (!whole) 2 else if (bar > 1 && beat % bar == 0L) 0 else 1
                if (whole) synchronized(began) { began.addLast(pos to beat); while (began.size > 32) began.removeFirst() }; next += rate * 60.0 / bpm / split; n++ }
            val t = (pos - live).toFloat() / rate; val long = if (kind == 2) 0.02f else 0.035f
            o[i] = if (live < 0 || t > long) 0 else { val f = when (kind) { 0 -> 1760f; 1 -> 1174f; else -> 880f }; val v = when (kind) { 0 -> 0.85f; 1 -> 0.6f; else -> 0.28f }; val rise = (t / 0.0008f).coerceAtMost(1f); (kotlin.math.sin(2 * Math.PI * f * t).toFloat() * v * rise * kotlin.math.exp(-t * 130f) * 32767).toInt().toShort() }
            pos++ } }
    fun beatAt(sample: Long): Long? = synchronized(began) { began.lastOrNull { it.first <= sample }?.second } }
