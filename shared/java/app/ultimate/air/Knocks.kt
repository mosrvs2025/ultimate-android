package app.ultimate.air

import java.nio.ByteBuffer
import java.util.Base64
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** The fingers, by the points of a hand they end and begin at. Shared by the phone, which sees them, and the watch, which feels them. */
enum class Finger(val label: String, val words: String, val tip: Int, val knuckle: Int) {
    Thumb("tap_thumb", "Thumb", 4, 2), Index("tap_index", "Pointing finger", 8, 5), Middle("tap_middle", "Middle finger", 12, 9), Ring("tap_ring", "Ring finger", 16, 13), Little("tap_little", "Little finger", 20, 17);
    companion object { fun of(label: String?) = entries.firstOrNull { it.label == label } }
}

/** One moment at the wrist: turning (rad/s) and push (m/s²), at [t] ms. */
data class WristFeel(val t: Long, val gx: Float, val gy: Float, val gz: Float, val ax: Float, val ay: Float, val az: Float)

/** What the watch feels, kept for a few seconds: the knocks in it, and what each one was like. */
class Knocks(private val keepMs: Long = 6_000) {
    data class Knock(val at: Long, val strength: Float)
    private val all = ArrayDeque<WristFeel>(); private var floor = 0.15f; private var lastAt = Long.MIN_VALUE / 2; private var prev: WristFeel? = null
    private var peak: Knock? = null

    /** How many readings a second really arrive. */
    val rate: Float get() = if (all.size < 10) 0f else (all.size - 1) * 1000f / (all.last().t - all.first().t).coerceAtLeast(1)

    /** One reading. A knock, a moment after it happened, or null. */
    fun feed(s: WristFeel): Knock? {
        val p = prev; prev = s; if (p != null && s.t < p.t) { all.clear(); peak = null; lastAt = Long.MIN_VALUE / 2; return null }
        all.addLast(s); while (all.size > 2 && s.t - all.first().t > keepMs) all.removeFirst(); if (p == null) return null
        // The change from one reading to the next: moving the arm is slow, a knock is not.
        val j = sqrt((s.ax - p.ax) * (s.ax - p.ax) + (s.ay - p.ay) * (s.ay - p.ay) + (s.az - p.az) * (s.az - p.az)); val turning = maxOf(abs(s.gx), abs(s.gy), abs(s.gz)); val now = peak
        if (now == null) { if (j > maxOf(floor * 4.5f, LEAST) && turning < BUSY && s.t - lastAt > GAP) peak = Knock(s.t, j) else floor += (j.coerceAtMost(floor * 3 + 0.05f) - floor) * 0.02f; return null }
        if (j > now.strength && s.t - now.at < 60) peak = Knock(s.t, j)
        if (s.t - peak!!.at < AFTER) return null
        lastAt = peak!!.at; return peak.also { peak = null }
    }

    /** What the knock at [at] was like: how strongly it rang on every axis, early and late, and how fast. Loudness is taken out, so a soft tap and a hard one are the same tap. Null when too little was felt. */
    fun print(at: Long): FloatArray? {
        val w = all.filter { it.t in at - BEFORE..at + AFTER }; if (w.size < 8 || w.first().t > at - BEFORE + 30 || w.last().t < at + AFTER - 30) return null
        val n = ((BEFORE + AFTER) / STEP).toInt(); val axes = arrayOf<(WristFeel) -> Float>({ it.ax }, { it.ay }, { it.az }, { it.gx }, { it.gy }, { it.gz }); val out = ArrayList<Float>()
        val waves = axes.map { f -> FloatArray(n) { i -> val t = at - BEFORE + i * STEP; val k = w.indexOfFirst { it.t >= t }.let { if (it < 0) w.size - 1 else it }; if (k == 0) f(w[0]) else { val a = w[k - 1]; val b = w[k]; val d = (b.t - a.t).coerceAtLeast(1); f(a) + (f(b) - f(a)) * ((t - a.t).toFloat() / d).coerceIn(0f, 1f) } } .let { v -> val m = v.average().toFloat(); FloatArray(n) { v[it] - m } } }
        for (g in listOf(waves.take(3), waves.drop(3))) { val total = g.sumOf { v -> v.sumOf { (it * it).toDouble() } }.toFloat() + 1e-6f
            for (v in g) { val part = n / PARTS; for (q in 0 until PARTS) { var e = 0f; for (i in q * part until (q + 1) * part) e += v[i] * v[i]; out += ln(e / total + 0.002f) }
                for (hz in HZ) { var re = 0f; var im = 0f; for (i in 0 until n) { val a = (2 * PI * hz * i * STEP / 1000).toFloat(); re += v[i] * cos(a); im += v[i] * sin(a) }; out += ln((re * re + im * im) / (total * n) + 0.002f) } } }
        // Which way it went first, on each axis: left and right of the hand push the wrist opposite ways.
        val b = (BEFORE / STEP).toInt(); for (g in listOf(waves.take(3), waves.drop(3))) { val most = g.maxOf { v -> v.maxOf { abs(it) } } + 1e-6f; for (v in g) { var s = 0f; for (i in b - 2 until b + 6) s += v[i]; out += s / 8 / most } }
        return out.toFloatArray()
    }
    companion object { const val BEFORE = 60L; const val AFTER = 180L; const val STEP = 5L; const val PARTS = 6; val HZ = floatArrayOf(8f, 14f, 22f, 32f, 45f); private const val LEAST = 0.35f; private const val BUSY = 2.5f; private const val GAP = 170L }
}

/** What was taught, on the watch: the five taught knocks most like this one decide. The same sums as the phone's `GestureModel`, without its files. Pure. */
class TapModel(val taught: List<Pair<String, FloatArray>>) {
    private val dims = taught.firstOrNull()?.second?.size ?: 0; private val mean = FloatArray(dims); private val scale = FloatArray(dims) { 1f }
    init { if (taught.isNotEmpty()) for (d in 0 until dims) { val m = taught.map { it.second[d] }.average().toFloat(); mean[d] = m; scale[d] = sqrt(taught.map { (it.second[d] - m) * (it.second[d] - m) }.average()).toFloat().coerceAtLeast(1e-3f) } }
    val fingers get() = Finger.entries.filter { f -> taught.any { it.first == f.label } }
    private fun dist(a: FloatArray, b: FloatArray): Float { var s = 0f; for (d in 0 until dims) { val t = (a[d] - b[d]) / scale[d]; s += t * t }; return s }
    /** The finger, or null when it was something else or the five don't agree well enough. */
    fun which(x: FloatArray, skip: Int = -1): Finger? { if (x.size != dims || taught.size < 6) return null
        val near = taught.indices.filter { it != skip }.sortedBy { dist(x, taught[it].second) }.take(5).groupingBy { taught[it].first }.eachCount().maxBy { it.value }; return if (near.value < 3) null else Finger.of(near.key) }
    /** Of each finger's own taps, how many the others would have named right: tried, not promised. */
    fun tried(): Map<Finger, Pair<Int, Int>> = fingers.associateWith { f -> val own = taught.indices.filter { taught[it].first == f.label }; own.count { which(taught[it].second, it) == f } to own.size }
    /** Without the fingers not in [keep]: theirs count as something else. */
    fun only(keep: Set<Finger>) = TapModel(taught.map { (l, x) -> if (Finger.of(l) == null || Finger.of(l) in keep) l to x else NONE to x })
    companion object { const val NONE = "none" }
}

/** Two taps of the same finger, close together. One alone does nothing: hands knock against things all day. */
class TapTwice {
    private var last: Finger? = null; private var at = 0L
    fun feed(f: Finger?, t: Long): Finger? { val twice = f != null && f == last && t - at in 120..SOON; last = if (twice) null else f; at = t; return if (twice) f else null }
    companion object { const val SOON = 700L }
}

/** What the phone and the watch say to each other about it. Only what a knock was like is sent, never the movement around it. */
object TapWire {
    const val OPEN = "taps:open"; const val CLOSE = "taps:close"; const val ON = "taps:on"; const val OFF = "taps:off"; const val DONE = "taps:done"; const val LOCKED = "taps:locked"
    private const val KNOCK = "taps:knock:"; private const val DID = "taps:did:"; private const val MODEL = "taps:model:"; private const val SAW = "taps:saw:"
    private fun pack(x: FloatArray): ByteArray = ByteBuffer.allocate(x.size * 2).apply { x.forEach { putShort((it * 2_000).toInt().coerceIn(-32_000, 32_000).toShort()) } }.array()
    private fun unpack(b: ByteArray) = ByteBuffer.wrap(b).let { r -> FloatArray(b.size / 2) { r.short / 2_000f } }
    fun knock(at: Long, x: FloatArray, rate: Float) = "$KNOCK$at:${rate.toInt()}:${Base64.getEncoder().encodeToString(pack(x))}"
    data class Felt(val at: Long, val rate: Int, val x: FloatArray)
    fun readKnock(t: String): Felt? = runCatching { val p = t.removePrefix(KNOCK).takeIf { it != t }!!.split(':'); Felt(p[0].toLong(), p[1].toInt(), unpack(Base64.getDecoder().decode(p[2]))) }.getOrNull()
    fun did(f: Finger) = DID + f.label
    fun readDid(t: String): Finger? = Finger.of(t.removePrefix(DID).takeIf { it != t })
    fun saw(f: Finger) = SAW + f.label
    fun readSaw(t: String): Finger? = Finger.of(t.removePrefix(SAW).takeIf { it != t })
    /** An empty one forgets it. */
    fun model(m: TapModel) = MODEL + m.taught.joinToString(";") { (l, x) -> l + "," + Base64.getEncoder().encodeToString(pack(x)) }
    fun readModel(t: String): TapModel? { val b = t.removePrefix(MODEL).takeIf { it != t } ?: return null
        return runCatching { TapModel(if (b.isEmpty()) emptyList() else b.split(';').map { e -> val (l, x) = e.split(',', limit = 2); l to unpack(Base64.getDecoder().decode(x)) }) }.getOrNull()?.takeIf { m -> m.taught.map { it.second.size }.distinct().size <= 1 } }
}
