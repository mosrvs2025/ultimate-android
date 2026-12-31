package app.ultimate.stir

import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Notices someone moving by how the strength of a radio signal wavers between two things that lie still. Pure.
 *
 * A body between or beside them soaks up and mirrors the waves, so the strength drifts by some decibels while it moves. A still room wavers too: Bluetooth
 * hops between three channels that are each received differently, on some phones many times a second and on others every few seconds. So each short piece is
 * looked at by itself, with one jump taken out of it, and two things count: how much it wavers, and how much each reading is like the last few, which a body
 * is and a hop is not. Both are held against what this room did while nobody moved. The worst piece is left out.
 *
 * With [slow] readings, one every few seconds from the Wi-Fi alone, that can't be seen, and the size has to do.
 *
 * It can't tell a person from a dog or a curtain, how many there are, where they are, or that somebody is sitting still.
 */
class Stir(private val slow: Boolean = false) {
    /** How much it takes. */ enum class Keen(val label: String, val at: Double) { Low("Only when sure", 1.25), Middle("Normal", 1.0), High("Every little thing", 0.75) }
    @Volatile var keen = Keen.Middle
    enum class Phase { Learning, Quiet, Moving }
    private val block = if (slow) 3_000L else 1_600L; private val blocks = if (slow) 8 else 5; /** How many looks the quiet room is learned from. */ private val learn = if (slow) 40 else 45; private val least = if (slow) 0.14 else 0.12
    private class Learned { var quiet = 0.0; var loose = 1.0; val seen = ArrayList<Double>(); private var more = 0
        fun set(least: Double) { val o = seen.sorted(); val n = o.size; quiet = o[n / 2]; loose = max(least, max((o[(n * 0.85).toInt()] - o[(n * 0.15).toInt()]) / 2.07, (o[(n * 0.97).toInt()] - quiet) / 1.88)) }
        /** Another look at the quiet room: the longer it goes on, the better it knows how much it wavers by itself. Old ones go, so it follows slow changes. */
        fun more(q: Double, least: Double) { seen += q; if (seen.size > 500) seen.removeAt(0); if (++more % 15 == 0) set(least) } }
    private class Link { var from = 0L; val now = ArrayList<Pair<Long, Double>>(); val parts = ArrayDeque<DoubleArray>(); val by = List(2) { Learned() }; var last = 0L; var score: Double? = null; val seen get() = by[0].seen }
    private val links = LinkedHashMap<String, Link>(); private var over = 0; private var under = 0
    var phase = Phase.Learning; private set
    /** 0 while the room is as it was when learned, 1 at the point where it counts as movement, more above. */ var level = 0f; private set
    /** 0 to 1. */ val learned @Synchronized get() = if (links.isEmpty()) 0f else links.values.maxOf { it.seen.size }.coerceAtMost(learn) / learn.toFloat()

    /** Per link, once it knows the quiet room. */ @Synchronized fun levels(): Map<String, Float> = links.mapNotNull { (k, l) -> l.score?.let { k to max(0.0, it).toFloat() } }.toMap()

    @Synchronized fun reset() { links.clear(); phase = Phase.Learning; level = 0f; over = 0; under = 0 }

    /** A reading in dBm from [link] at [t] milliseconds. */
    @Synchronized fun add(link: String, dbm: Int, t: Long) { if (dbm !in -120..-1) return; val l = links.getOrPut(link) { Link().also { it.from = t } }
        // After a hole in the readings the old ones say nothing about now.
        if (l.last != 0L && t - l.last > if (slow) 20_000 else 4_000) { l.now.clear(); l.parts.clear(); l.from = t; l.score = null }
        l.last = t; if (t - l.from >= block) { close(l); l.from = t }; l.now += t to dbm.toDouble() }

    /** One piece: how much it wavers and how alike neighbours are, in square decibels, without the one jump that explains most. */
    private fun look(l: List<Pair<Long, Double>>): DoubleArray { val x = l.groupBy { it.first / 100 }.toSortedMap().values.map { g -> g.sumOf { it.second } / g.size }.toDoubleArray(); val n = x.size
        fun off(a: Int, b: Int): Double { var m = 0.0; for (i in a until b) m += x[i]; m /= b - a; var s = 0.0; for (i in a until b) s += (x[i] - m) * (x[i] - m); return s }
        val cut = (3..n - 3).minByOrNull { off(0, it) + off(it, n) } ?: n; var i0 = 0; for (e in intArrayOf(cut, n)) { if (e > i0) { var m = 0.0; for (i in i0 until e) m += x[i]; m /= e - i0; for (i in i0 until e) x[i] -= m }; i0 = e }
        var v = 0.0; for (q in x) v += q * q; var k = 0.0; var c = 0; for (lag in 1..2) for (i in 0 until n - lag) { k += x[i] * x[i + lag]; c++ }; return doubleArrayOf(v / n, k / c) }

    private fun close(l: Link) { val x = l.now.toList(); l.now.clear(); if (x.isEmpty() || !slow && x.distinctBy { it.first / 100 }.size < 8) return; l.parts += if (slow) doubleArrayOf(x.sumOf { it.second } / x.size) else look(x); if (l.parts.size > blocks) l.parts.removeFirst(); if (l.parts.size < blocks) return
        val v = if (slow) { val m = l.parts.sumOf { it[0] } / blocks; doubleArrayOf(ln(0.4 + sqrt(l.parts.sumOf { (it[0] - m) * (it[0] - m) } / blocks))) } else DoubleArray(2) { k -> l.parts.map { it[k] }.sorted().dropLast(1).average() }
        val z = v.mapIndexed { k, q -> val b = l.by[k]
            if (b.seen.size < learn) { b.seen += q; if (b.seen.size < learn) return@mapIndexed null; b.set(least) }; (q - b.quiet) / b.loose }
        if (z.any { it == null }) return
        l.score = if (slow) z[0]!! / (3.6 * keen.at) else max(z[0]!!, max(z[1]!!, (max(0.0, z[0]!!) + max(0.0, z[1]!!)) / 1.45)) / (3.8 * keen.at)
        if (l.score!! < 0.95) v.forEachIndexed { k, q -> l.by[k].more(q, least) }
        judge() }

    private fun judge() { level = max(0.0, links.values.mapNotNull { it.score }.maxOrNull() ?: return).toFloat(); if (level >= 1f) { over++; under = 0 } else if (level < 0.7f) { under++; over = 0 }
        if (phase != Phase.Moving && (over >= 2 || level > 1.35f)) phase = Phase.Moving else if (phase == Phase.Moving && under >= 2 || phase == Phase.Learning) phase = Phase.Quiet }
}

/** When something moved, newest first, joined when only a moment lies between. */
class StirLog(private val gap: Long = 20_000, private val most: Int = 60) { data class Time(val from: Long, val to: Long)
    private val all = ArrayDeque<Time>(); val times: List<Time> @Synchronized get() = all.toList()
    /** True when this is a new one. */ @Synchronized fun moving(t: Long): Boolean { val f = all.firstOrNull(); if (f != null && t - f.to < gap) { all[0] = f.copy(to = t); return false }; all.addFirst(Time(t, t)); if (all.size > most) all.removeLast(); return true } }
