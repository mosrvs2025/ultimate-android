package app.ultimate.drive

import kotlin.math.abs
import kotlin.math.sqrt

/** Per-axis motion statistics. Keep source cadence separate so a fast phone
 * cannot outvote a watch merely by producing more samples. */
internal class MotionTrials {
    private class Moments {
        var first = Long.MAX_VALUE
        var last = Long.MIN_VALUE
        var n = 0
        var mean = 0.0
        var varianceSum = 0.0
        var power = 0.0
        fun add(ms: Long, x: Double) {
            if (!x.isFinite() || abs(x)>1000 || ms<=last) return
            first=minOf(first,ms)
            last=ms
            n++
            val shift=x-mean
            mean+=shift/n
            varianceSum+=shift*(x-mean)
            power+=x*x
        }
        fun features(remote: Boolean): List<Double>? {
            if (n < (if (remote) 4 else 30) || last-first<3000) return null
            return listOf(sqrt((varianceSum/n).coerceAtLeast(0.0)),sqrt(power/n))
        }
    }

    private val channels=linkedMapOf<String,Array<Moments>>()
    fun add(source: String, trial: Int, ms: Long, axis: Int, x: Double) {
        if (trial !in 1..6 || axis !in 0..2) return
        val allowed=when {
            source.startsWith("mesh.") -> source.endsWith(".Motion") || source.endsWith(".Rotation")
            else -> source=="android.sensor.accelerometer" || source=="android.sensor.gyroscope"
        }
        if (!allowed) return
        channels.getOrPut("$source.$axis") { Array(6) { Moments() } }[trial-1].add(ms,x)
    }
    fun freeze(): Map<String,List<List<Double>>> = channels.mapNotNull { (key,series) ->
        val features=series.mapNotNull { it.features(key.startsWith("mesh.")) }
        if (features.size==6) key to features else null
    }.toMap()
}

internal data class TrialComparison(val phone: String, val combined: String?, val devices: Int)

internal class MotionModel(private val training: Map<String,List<List<Double>>>, private val labels: List<Int>) {
    fun predict(test: Map<String,List<List<Double>>>): TrialComparison? {
        val keys=training.keys.intersect(test.keys)
        val local=keys.filter { it.startsWith("android.") }
        if (local.isEmpty()) return null
        val groups=keys.filter { it.startsWith("mesh.") }.groupBy { it.substringBeforeLast('.').substringBeforeLast('.') }
        fun distance(keysForDevice: List<String>, i: Int, j: Int): Double =
            keysForDevice.map { key ->
                val a=training.getValue(key)[i]
                val b=test.getValue(key)[j]
                a.indices.map { k -> abs(a[k]-b[k])/(0.1+a[k]+b[k]) }.average()
            }.average()
        fun classify(devices: List<List<String>>) = (0..5).joinToString("") { j ->
            val costs=(1..3).map { label ->
                val examples=labels.indices.filter { labels[it]==label }
                label to examples.map { i -> devices.map { distance(it,i,j) }.average() }.average()
            }.sortedBy { it.second }
            if (costs[1].second-costs[0].second<0.000001) "?" else costs.first().first.toString()
        }
        return TrialComparison(classify(listOf(local)),
            if (groups.isEmpty()) null else classify(listOf(local)+groups.values),groups.size)
    }
}
