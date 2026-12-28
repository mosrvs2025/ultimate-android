package app.ultimate.room

import kotlin.math.roundToInt

/** Looks on their way from one of your phones to another: joints only, never a picture. About 700 letters each. Pure. */
object EyeWire {
    private const val JOINTS = 33
    fun write(l: EyeLook): String { val s = StringBuilder(); s.append(l.at); for (v in listOf(l.up.x, l.up.y, l.up.z)) s.append(',').append((v * 10_000).roundToInt())
        for (j in l.joints) { s.append(';').append((j.a * 4_000).roundToInt()).append(',').append((j.b * 4_000).roundToInt()).append(',').append((j.seen * 9).roundToInt().coerceIn(0, 9)); for (v in listOf(j.body.x, j.body.y, j.body.z)) s.append(',').append((v * 200).roundToInt()) }; return s.toString() }
    fun read(text: String): EyeLook? = runCatching { val p = text.split(';'); if (p.size != JOINTS + 1) return null; val h = p[0].split(','); val up = V3(h[1].toInt() / 1e4, h[2].toInt() / 1e4, h[3].toInt() / 1e4); if (up.length !in 0.9..1.1) return null
        EyeLook(h[0].toLong(), up.unit(), p.drop(1).map { q -> val v = q.split(',').map(String::toInt); require(v.size == 6); EyeJoint(v[0] / 4e3, v[1] / 4e3, v[2] / 9.0, V3(v[3] / 200.0, v[4] / 200.0, v[5] / 200.0)) }) }.getOrNull()
    fun write(l: List<EyeLook>) = l.joinToString("|") { write(it) }
    fun readAll(text: String) = text.split('|').mapNotNull(::read)
}

/** Spots in the air, kept on this phone, with the phones they were made with. */
object SpotStore {
    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim().take(40)
    fun write(l: List<AirSpot>) = l.joinToString("\n") { listOf(it.id, clean(it.name), it.at.x, it.at.y, it.at.z, it.action).joinToString("\t") }
    fun read(text: String) = text.lines().mapNotNull { l -> val p = l.split('\t'); if (p.size != 6) null else runCatching { AirSpot(p[0], p[1], V3(p[2].toDouble(), p[3].toDouble(), p[4].toDouble()), p[5]) }.getOrNull() }
    fun write(p: EyePlace) = listOf(p.turn, p.at.x, p.at.y, p.at.z).joinToString(",")
    fun place(text: String?) = text?.split(',')?.mapNotNull { it.toDoubleOrNull() }?.takeIf { it.size == 4 }?.let { EyePlace(it[0], V3(it[1], it[2], it[3])) }
}

/** How the walk is going: how long you were seen by both, and how much of the floor you used each way. */
data class WalkSoFar(val seconds: Float, val wide: Float, val deep: Float) {
    val part get() = minOf(seconds / 18f, minOf(wide, deep) / 1.1f, 1f).coerceIn(0f, 1f)
    /** The one thing that would help now. */
    val tip get() = when { seconds < 2f -> "Step back until both phones see all of you"; wide < 0.9f && wide <= deep -> "Walk from side to side"; deep < 0.9f -> "Walk closer, then further away"; else -> "Keep walking around" }
    companion object { fun of(pairs: List<Pair<EyeLook, EyeLook>>): WalkSoFar { val h = pairs.mapNotNull { it.first.hips }; if (h.size < 3) return WalkSoFar(0f, 0f, 0f)
        fun spread(v: List<Double>) = v.sorted().let { it[(it.size * 0.95).toInt().coerceAtMost(it.size - 1)] - it[(it.size * 0.05).toInt()] }.toFloat()
        return WalkSoFar(pairs.zipWithNext { a, b -> (b.first.at - a.first.at).coerceAtMost(900) }.sum() / 1000f, spread(h.map { it.x }), spread(h.map { it.z })) } }
}
