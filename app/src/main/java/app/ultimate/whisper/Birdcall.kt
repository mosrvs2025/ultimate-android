package app.ultimate.whisper

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/** One note of a call: when, how high (steps of the shared scale), how long and how loud. */
data class Note(val at: Double, val step: Int, val long: Double, val loud: Double = 1.0)
enum class Voice { Glass, Bell, Pluck, Flute, Pulse }

/**
 * The song a device is known by. It is made from the device's own id, so it is the same on every phone and no two are alike, and its shape comes
 * from what kind of device it is. All songs share one scale, so any number of them together is still music. Pure.
 */
data class Birdcall(val voice: Voice, val notes: List<Note>) {
    val seconds get() = notes.maxOf { it.at + it.long }
    companion object {
        private fun seed(id: String): Long { var h = -3750763034362895579L; for (c in id) h = (h xor c.code.toLong()) * 1099511628211L; return h }
        fun of(id: String, model: String): Birdcall { val r = Random(seed(id)); val m = model.lowercase(); val base = r.nextInt(3, 8)
            fun run(steps: List<Int>, gap: Double, long: Double, voice: Voice) = Birdcall(voice, steps.mapIndexed { i, s -> Note(i * gap, base + s, long + if (i == steps.size - 1) long else 0.0, 1 - i * 0.04) })
            return when {
                // Opens upwards, like the phone.
                "flip" in m || "f7" in m -> { var s = 0; run(List(6) { i -> if (i > 0) s += r.nextInt(1, 3); s }, 0.10 + r.nextDouble() * 0.03, 0.45, Voice.Glass) }
                // Folds over: up on one side, down on the other.
                "fold" in m || "f9" in m -> { val a = r.nextInt(1, 3); val b = a + r.nextInt(1, 3); run(listOf(0, a, b, b + 2, b, a, 0), 0.13 + r.nextDouble() * 0.03, 0.40, Voice.Bell) }
                "watch" in m || "sm-l" in m || "sm-r" in m -> { val s = r.nextInt(2, 6); Birdcall(Voice.Pulse, listOf(Note(0.0, base + s, 0.09), Note(0.12, base + s, 0.09), Note(0.42, base + s + 2, 0.09), Note(0.54, base + s + 2, 0.16))) }
                "ultra" in m || "sm-s9" in m -> { var s = 9; run(List(5) { i -> if (i > 0) s -= r.nextInt(1, 3); s }, 0.16 + r.nextDouble() * 0.04, 0.55, Voice.Flute) }
                else -> { val s = r.nextInt(0, 4); val up = r.nextInt(1, 4); val gap = 0.26 + r.nextDouble() * 0.05; Birdcall(Voice.Pluck, (0..2).flatMap { k -> listOf(Note(k * gap, base + s + k % 2, 0.12), Note(k * gap + 0.07, base + s + up + k % 2, 0.22)) }) }
            } }
        /** The helper's own tune: the same first notes, and never the same ending. */
        fun alfie(time: Int): Birdcall { val r = Random(time * 7919L + 13); val steps = ArrayList(listOf(5, 7, 6, 9)); repeat(3 + time % 3) { steps += (steps.last() + listOf(-2, -1, 1, 2, 3).random(r)).coerceIn(4, 13) }; var t = 0.0
            return Birdcall(Voice.Flute, steps.mapIndexed { i, s -> val long = if (i == 3 || i == steps.size - 1) 0.34 else 0.15; Note(t, s, long * 1.5).also { t += long } }) }
    }
}

/** Turns calls into sound you can hear. Pure. */
object Choir {
    const val RATE = 44_100
    private val SCALE = doubleArrayOf(0.0, 2.0, 4.0, 7.0, 9.0)
    /** D major without its two sharp corners: every pair of notes gets along. */
    fun hz(step: Int) = 146.83 * 2.0.pow((SCALE[Math.floorMod(step, 5)] + 12 * Math.floorDiv(step, 5)) / 12)

    private fun tone(v: Voice, f: Double, t: Double, long: Double): Double { val w = 2 * PI * f * t; val end = ((long * 1.6 - t) / (long * 0.6)).coerceIn(0.0, 1.0); return end * when (v) {
        Voice.Glass -> exp(-t * 5) * (sin(w * 2 + 1.1 * exp(-t * 14) * sin(w * 7)) + 0.35 * exp(-t * 9) * sin(w * 5.4))
        Voice.Bell -> exp(-t * 3.6) * sin(w + 1.7 * exp(-t * 6) * sin(w * 3.5)) + 0.2 * exp(-t * 2) * sin(w * 2)
        Voice.Pluck -> exp(-t * 11) * (sin(w * 2) + 0.5 * sin(w * 4) * exp(-t * 20) + 0.25 * sin(w * 6) * exp(-t * 30))
        Voice.Flute -> (1 - exp(-t * 45)) * exp(-t * 1.8) * (sin(w * 2 + 0.10 * sin(2 * PI * 5.5 * t)) + 0.18 * sin(w * 4))
        Voice.Pulse -> (1 - exp(-t * 300)) * exp(-t * 16) * sin(w * 4 + 0.8 * sin(w * 2)) } }

    /** A call placed in the music: where it comes in and which side it is on (-1 left to 1 right), [far] from 0 to 1. */
    data class Part(val call: Birdcall, val at: Double, val side: Double = 0.0, val far: Double = 0.0)

    /** Left and right one after the other. [pad] is a slow chord underneath that grows with how many have come in. */
    fun mix(parts: List<Part>, seconds: Double, pad: Boolean): FloatArray {
        val n = (seconds * RATE).toInt(); val l = DoubleArray(n); val r = DoubleArray(n)
        for (p in parts) for (k in p.call.notes) { val f = hz(k.step); val from = ((p.at + k.at) * RATE).toInt(); val loud = 0.24 * k.loud * (1 - 0.6 * p.far); val a = (p.side + 1) * PI / 4; val gl = kotlin.math.cos(a) * loud; val gr = sin(a) * loud
            for (i in 0 until (k.long * 1.6 * RATE).toInt()) { val o = from + i; if (o !in 0 until n) break; val v = tone(p.call.voice, f, i / RATE.toDouble(), k.long); l[o] += v * gl; r[o] += v * gr } }
        if (pad) { val starts = parts.groupBy { it.call.voice to it.side }.values.map { it.minOf { p -> p.at } }.sorted().take(5); starts.forEachIndexed { i, s -> val f = hz(listOf(0, 3, 5, 7, 9)[i]); for (o in (s * RATE).toInt() until n) { val t = o / RATE.toDouble() - s; val g = 0.040 * (1 - exp(-t * 0.7)) * ((seconds - s - t) / 2.5).coerceIn(0.0, 1.0); val x = 2 * PI * f * t; val sway = 0.5 + 0.35 * sin(2 * PI * 0.11 * t + i); val v = sin(x) + 0.5 * sin(x * 1.003) + 0.25 * sin(x * 2.002); l[o] += v * g * sway; r[o] += v * g * (1 - sway) } } }
        // A room round it: a few echoes that feed themselves, different on each side.
        fun room(x: DoubleArray, times: IntArray): DoubleArray { val wet = DoubleArray(n); for (d in times) { val b = DoubleArray(d); var i = 0; var soft = 0.0; for (o in 0 until n) { val v = b[i]; wet[o] += v; soft += (v - soft) * 0.45; b[i] = x[o] + soft * 0.80; i = (i + 1) % d } }; return wet }
        val a = room(l, intArrayOf(1_557, 1_617, 1_867, 2_053)); val b = room(r, intArrayOf(1_580, 1_641, 1_889, 2_081))
        return FloatArray(n * 2) { o -> val i = o / 2; (if (o % 2 == 0) tanh(l[i] + a[i] * 0.10 + b[i] * 0.03) else tanh(r[i] + b[i] * 0.10 + a[i] * 0.03)).toFloat() }
    }
}
