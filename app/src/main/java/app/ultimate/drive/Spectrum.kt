package app.ultimate.drive

import kotlin.math.abs

/** Compare short windows of observations. No room occupancy or distance is inferred. */
internal class Spectrum {
    private data class Sample(val time: Long, val value: Float)
    private val series = mutableMapOf<String,ArrayDeque<Sample>>()
    fun add(frame: SceneFrame, now: Long) {
        for (v in frame.values) {
            val t = frame.atMs-v.ageMs
            if (now-t !in 0..2500L || !v.value.isFinite()) continue
            val q = series.getOrPut(v.key) { ArrayDeque() }
            if (q.isNotEmpty() && q.last().time>=t) continue
            if (q.isNotEmpty() && t-q.last().time>3500) q.clear()
            q.addLast(Sample(t,v.value))
            while (q.size>32 || t-q.first().time>16000) q.removeFirst()
        }
    }
    fun report(now: Long): SpectrumReport {
        fun recent(key: String, span: Long) = series[key]?.filter { now-it.time in 0L..span }
            ?.takeIf { it.isNotEmpty() && now-it.last().time<=2500 }.orEmpty()
        val wifi = recent("WiFi",16000)
        val gyro = recent("Rotation",3000)
        val motion = recent("Motion",3000)
        val moving = when {
            gyro.any { it.value>.6f } || motion.any { abs(it.value-9.81f)>1.3f } -> true
            motion.size>=3 && motion.last().time-motion.first().time>=900 -> false
            else -> null
        }
        val values = wifi.map { it.value.toInt() }
        val delta = if (values.size>=8 && wifi.last().time-wifi.first().time>=7000)
            values.takeLast(3).sorted()[1]-values.take(3).sorted()[1] else null
        return SpectrumReport(moving,values,delta)
    }
}

internal data class SpectrumReport(val moving: Boolean?, val wifi: List<Int>, val change: Int?)

internal fun compareSpectrum(phones: List<SpectrumReport>, watches: List<SpectrumReport>): String {
    val still = phones.filter { it.moving==false && it.change!=null }
    val drops = still.count { (it.change ?: 0)<=-8 }
    return when {
        drops>=2 -> "Wi-Fi weakened on $drops steady phones. Check the connection before assuming movement."
        drops==1 && still.any { abs(it.change ?: 0)<=3 } -> "One steady phone lost signal strength while another stayed stable."
        watches.any { it.moving==true } && phones.firstOrNull()?.moving==false -> "Wrist movement while the recording phone stayed steady."
        phones.count { it.moving==true }>=2 -> "Several phones moved in the same short window."
        phones.any { it.moving==true && abs(it.change ?: 0)>=8 } -> "Signal changed during phone movement. Try again with the phone resting."
        drops>0 -> "Wi-Fi weakened on a steady phone. The cause is unknown."
        phones.none { it.change!=null } -> "Gathering readings. Leave the phones still for 15 seconds."
        else -> "No shared drop detected in this window."
    }
}
