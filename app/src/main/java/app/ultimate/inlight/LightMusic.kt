package app.ultimate.inlight

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/** What a piece is made of. Notes are semitones as on a piano, 60 the middle C. */
enum class Score(val chords: List<List<Int>>, val pad: Double, /** Bells a minute. */ val bells: Double = 0.0, /** Bowls a minute. */ val bowls: Double = 0.0, val wave: Double = 0.0, val rain: Double = 0.0, val fire: Double = 0.0, val beat: Boolean = false, val hold: Int = 20) {
    Space(listOf(listOf(33, 45, 52, 59), listOf(29, 45, 52, 60), listOf(31, 47, 50, 57), listOf(28, 43, 50, 59)), 0.95, bells = 5.0, hold = 25),
    Aurora(listOf(listOf(41, 53, 60, 64), listOf(38, 53, 57, 64), listOf(36, 52, 59, 62), listOf(43, 50, 59, 62)), 0.7, bells = 14.0),
    Ocean(listOf(listOf(38, 50, 57, 64), listOf(34, 50, 53, 60), listOf(36, 48, 55, 64)), 0.55, bells = 3.0, wave = 1.0, hold = 30),
    Temple(listOf(listOf(36, 43, 48, 55), listOf(36, 43, 50, 57)), 0.4, bowls = 4.5, hold = 40),
    Pulse(listOf(listOf(33, 45, 52, 60), listOf(29, 45, 53, 60), listOf(36, 48, 55, 64), listOf(31, 47, 55, 62)), 0.6, beat = true, hold = 16),
    Fire(listOf(listOf(38, 45, 53, 57), listOf(34, 46, 53, 57)), 0.45, fire = 1.0, hold = 32),
    Rain(listOf(listOf(36, 52, 55, 59), listOf(33, 48, 55, 60)), 0.22, bells = 1.5, rain = 1.0, hold = 32),
    Air(listOf(listOf(45, 52, 57, 61)), 0.7, hold = 60) }

/**
 * Music made on the phone while it plays, never twice the same: chords that melt into each other, bells, bowls, waves, rain or a fire, in a big room. No file,
 * nobody's recording. [ears] adds a low tone that differs a little between left and right, by as much as the light flashes, for headphones.
 */
class LightMusic(private val rate: Int, private val score: Score, private val ears: Boolean, seed: Long = System.nanoTime()) {
    private val r = Random(seed); private var n = 0L; private var env = 0.0; private var seen = 0.0
    private class Pad(val at: DoubleArray, val step: DoubleArray) { var loud = 0.0; var goal = 1.0 }
    private class Ring(val step: DoubleArray, val gain: DoubleArray, val fall: DoubleArray, val left: Double, val soft: Double) { val at = DoubleArray(step.size); val now = gain.copyOf(); var up = 0.0 }
    private val pads = ArrayList<Pad>(); private var chord = -1; private val rings = ArrayList<Ring>(); private var toBell = 3.0; private var toBowl = 0.5
    private var brown = 0.0; private var l1 = 0.0; private var r1 = 0.0; private var l2 = 0.0; private var r2 = 0.0; private var crack = 0.0; private var crackPan = 0.5; private var kick = 9.0; private var kickAt = 0.0; private var earL = 0.0; private var earR = 0.0; private var gap = 6.0
    private val room = Room(rate)
    val silent get() = env < 0.0005 && n > rate / 2

    private fun hz(note: Double) = 440 * 2.0.pow((note - 69) / 12)
    private fun wave(turn: Double): Double { val x = turn * SIZE; val i = x.toInt() and (SIZE - 1); return TABLE[i] }
    private fun ring(note: Double, parts: DoubleArray, gains: DoubleArray, falls: DoubleArray, gain: Double, soft: Double) { if (rings.size > 14) rings.removeAt(0); val f = hz(note); rings += Ring(DoubleArray(parts.size) { f * parts[it] / rate }, DoubleArray(parts.size) { gains[it] * gain }, DoubleArray(parts.size) { exp(-1.0 / (falls[it] * rate)) }, 0.2 + 0.6 * r.nextDouble(), soft) }
    private fun tones(): List<Int> = score.chords[chord.coerceAtLeast(0) % score.chords.size]

    /** The next piece of sound. [t] is where the session is, [hz] what the light does now, and [on] false lets it fade away. */
    fun fill(b: ShortArray, t: Double, hz: Double, on: Boolean) { val dt = b.size / 2.0 / rate; seen += dt
        val c = (seen / score.hold).toInt(); if (c != chord) { chord = c; pads.forEach { it.goal = 0.0 }; pads.removeAll { it.goal == 0.0 && it.loud < 0.001 }; val tones = tones()
            // Every note four times, a hair apart: two for each ear.
            pads += Pad(DoubleArray(tones.size * 4) { r.nextDouble() }, DoubleArray(tones.size * 4) { hz(tones[it / 4].toDouble()) * (1 + (it % 4 - 1.5) * 0.0011) / rate }) }
        if (score.bells > 0) { toBell -= dt; if (toBell <= 0) { toBell = 60 / score.bells * (0.4 + 1.2 * r.nextDouble()); ring(tones()[1 + r.nextInt(3)] + 24.0 + if (r.nextInt(3) == 0) 12 else 0, BELL, BELL_G, BELL_F, 0.10 + 0.08 * r.nextDouble(), 0.004) } }
        if (score.bowls > 0) { toBowl -= dt; if (toBowl <= 0) { toBowl = 60 / score.bowls * (0.8 + 0.4 * r.nextDouble()); ring(tones()[r.nextInt(3)] + 12.0, BOWL, BOWL_G, BOWL_F, 0.42, 0.03) } }
        val breath = Breath.full(t); val want = if (hz > 0) hz else 6.0; val up = 1 - exp(-1.0 / (rate * if (on) 1.6 else 0.7)); val melt = 1 - exp(-1.0 / (rate * 3.5)); val swell = 0.62 + 0.38 * breath
        for (i in b.indices step 2) { env += ((if (on) 1.0 else 0.0) - env) * up; var l = 0.0; var q = 0.0; var far = 0.0; val s = n.toDouble() / rate
            for (p in pads) { p.loud += (p.goal - p.loud) * melt; if (p.loud < 0.0005) continue; var a = 0.0; var d = 0.0
                for (k in p.at.indices) { p.at[k] = (p.at[k] + p.step[k]) % 1.0; val x = p.at[k]; val drift = 0.75 + 0.25 * wave((s * (0.031 + 0.007 * (k / 4)) + k * 0.21) % 1.0); val v = (wave(x) + 0.32 * wave(x * 2 % 1.0) + 0.10 * wave(x * 3 % 1.0)) * drift / (1 + 0.35 * (k / 4)); if (k % 2 == 0) a += v else d += v }
                l += a * p.loud * score.pad * swell * 0.05; q += d * p.loud * score.pad * swell * 0.05 }
            far += (l + q) * 0.5
            for (g in rings) { g.up += (1 - g.up) * (1.0 / (rate * g.soft)); var v = 0.0; for (k in g.at.indices) { g.at[k] = (g.at[k] + g.step[k]) % 1.0; g.now[k] *= g.fall[k]; v += wave(g.at[k]) * g.now[k] }; v *= g.up; l += v * g.left * 0.7; q += v * (1 - g.left) * 0.7; far += v * 0.8 }
            if (score.beat) { val at = s % 1.0; if (at < 1.0 / rate * 1.5) { kick = 0.0; kickAt = 0.0 }; kick += 1.0 / rate; kickAt = (kickAt + (46 + 70 * exp(-kick * 28)) / rate) % 1.0; val v = wave(kickAt) * exp(-kick * 5.5) * 0.42 * minOf(1.0, kick * 300); l += v; q += v
                if (n % (rate / 2) == 0L) { val step = (n / (rate / 2)).toInt(); if (step % 8 != 7) ring(tones()[1 + step * 5 % 3] + 24.0, PLUCK, PLUCK_G, PLUCK_F, 0.13, 0.003) } }
            if (score.wave > 0 || score.rain > 0 || score.fire > 0) { val x = r.nextFloat() * 2.0 - 1; val y = r.nextFloat() * 2.0 - 1
                if (score.wave > 0) { val k = 0.015 + 0.10 * breath * breath; l1 += (x - l1) * k; r1 += (y - r1) * k; val v = score.wave * (0.10 + 0.55 * breath * breath); l += l1 * v; q += r1 * v; far += (l1 + r1) * v * 0.15 }
                if (score.rain > 0) { l1 += (x - l1) * 0.35; r1 += (y - r1) * 0.35; l2 += (l1 - l2) * 0.06; r2 += (r1 - r2) * 0.06; val v = 0.13 + 0.03 * wave(s * 0.043 % 1.0); l += (l1 - l2) * v; q += (r1 - r2) * v; if (r.nextInt(rate / 9) == 0) ring(88.0 + r.nextInt(14), DROP, DROP_G, DROP_F, 0.02 + 0.03 * r.nextDouble(), 0.0008) }
                if (score.fire > 0) { brown += (x - brown) * 0.012; l += brown * 0.9; q += brown * 0.9; if (r.nextInt(rate / 7) == 0) { crack = 0.10 + 0.32 * r.nextDouble() * r.nextDouble(); crackPan = 0.25 + 0.5 * r.nextDouble() }; crack *= 0.9925; val v = x * crack; l += v * crackPan; q += v * (1 - crackPan); far += v * 0.2 } }
            room.put(far); l += room.left * 0.55; q += room.right * 0.55
            if (ears) { gap += (want - gap) * 0.00002; earL = (earL + 132.0 / rate) % 1.0; earR = (earR + (132.0 + gap) / rate) % 1.0; l += wave(earL) * 0.09; q += wave(earR) * 0.09 }
            b[i] = out(l * env); b[i + 1] = out(q * env); n++ }
        rings.removeAll { it.now.all { v -> v < 0.0004 } } }
    /** Never clips: it bends instead. */
    private fun out(x: Double): Short { val y = x * 1.9; val c = y.coerceIn(-3.0, 3.0); return (c * (27 + c * c) / (27 + 9 * c * c) * 26_000).toInt().toShort() }

    /** Echoes of a big quiet room. */
    private class Room(rate: Int) { private class Line(n: Int) { val b = DoubleArray(n); var i = 0; var low = 0.0 }
        private val q = rate / 44_100.0; private val a = listOf(1557, 1617, 1491, 1422, 1277, 1356).map { Line((it * 1.9 * q).toInt()) }; private val p = listOf(225, 556, 441, 341).map { Line((it * q).toInt()) }; var left = 0.0; private set; var right = 0.0; private set
        fun put(x: Double) { var l = 0.0; var r = 0.0; for (k in a.indices) { val c = a[k]; val o = c.b[c.i]; c.low += (o - c.low) * 0.45; c.b[c.i] = x * 0.22 + c.low * 0.86; if (++c.i == c.b.size) c.i = 0; if (k % 2 == 0) l += o else r += o }; left = pass(p[1], pass(p[0], l)); right = pass(p[3], pass(p[2], r)) }
        private fun pass(c: Line, x: Double): Double { val o = c.b[c.i]; val v = x + o * 0.5; c.b[c.i] = v; if (++c.i == c.b.size) c.i = 0; return o - v * 0.5 } }

    companion object { private const val SIZE = 8_192; private val TABLE = DoubleArray(SIZE) { sin(2 * PI * it / SIZE) }
        private val BELL = doubleArrayOf(1.0, 2.0, 3.01, 5.4); private val BELL_G = doubleArrayOf(1.0, 0.35, 0.18, 0.07); private val BELL_F = doubleArrayOf(1.6, 1.0, 0.6, 0.25)
        private val BOWL = doubleArrayOf(1.0, 1.0035, 2.71, 2.716, 5.15, 8.3); private val BOWL_G = doubleArrayOf(0.6, 0.5, 0.28, 0.22, 0.10, 0.03); private val BOWL_F = doubleArrayOf(5.5, 5.0, 3.2, 3.0, 1.5, 0.6)
        private val PLUCK = doubleArrayOf(1.0, 2.0, 3.0); private val PLUCK_G = doubleArrayOf(1.0, 0.4, 0.15); private val PLUCK_F = doubleArrayOf(0.35, 0.18, 0.09)
        private val DROP = doubleArrayOf(1.0, 1.6); private val DROP_G = doubleArrayOf(1.0, 0.4); private val DROP_F = doubleArrayOf(0.025, 0.012)
        /** How loud the loudest moment is, 0 to 1. */ fun peak(b: ShortArray) = b.maxOf { abs(it.toInt()) } / 32_768.0 } }
