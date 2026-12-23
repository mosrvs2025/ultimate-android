package app.ultimate.drive

import kotlin.math.*

/** Watch elapsed time only. Overlapping batches tolerate a missed poll. */
internal class WristEngine {
    private var last = -1L
    private var quiet = 0
    private var armed = false
    private val stroke = mutableListOf<FloatArray>()
    private var start = 0L
    fun reset() { armed=false; quiet=0; stroke.clear() }

    fun receive(packet: String, consume: (FloatArray)->Unit) {
        if (packet.length>8192) return
        for (line in packet.split(';').takeLast(50)) {
            val fields=line.split(',')
            if (fields.size!=7) continue
            val t=fields.first().toLongOrNull() ?: continue
            if (t<=last || t<0) continue
            val axes=fields.drop(1).mapNotNull { it.toIntOrNull()?.takeIf { n -> n in -20000..20000 } }
            if (axes.size!=6) continue
            if (t-last>180) reset()
            last=t
            val a=FloatArray(6) { axes[it]/100f }
            val gravity=sqrt(a[0]*a[0]+a[1]*a[1]+a[2]*a[2])
            val spin=sqrt(a[3]*a[3]+a[4]*a[4]+a[5]*a[5])
            val moving=spin>0.8f || abs(gravity-9.81f)>1.6f
            if (!armed) {
                quiet=if (moving) 0 else quiet+1
                if (quiet>=7) armed=true
                continue
            }
            if (stroke.isEmpty() && !moving) continue
            if (stroke.isEmpty()) start=t
            quiet=if (moving) 0 else quiet+1
            stroke.add(a)
            if (t-start>2500) { reset(); continue }
            if (quiet>=6) {
                val n=stroke.size-quiet
                if (n>=4) {
                    val vector=FloatArray(96) { i ->
                        val axis=i%6
                        val k=(i/6)*(n-1)/15
                        if (axis<3) (stroke[k][axis]-stroke.first()[axis])/5f else stroke[k][axis]/3f
                    }
                    consume(vector)
                }
                reset()
            }
        }
    }

    companion object {
        fun match(vector: FloatArray, library: Map<Int,List<FloatArray>>): Int? {
            if (library.size<2 || vector.size!=96) return null
            fun distance(a: FloatArray,b: FloatArray): Double {
                val diff=a.indices.sumOf { i -> (a[i]-b[i]).toDouble().pow(2) }
                val power=a.indices.sumOf { i -> (a[i]*a[i]+b[i]*b[i]).toDouble() }
                return if (power<0.01) 2.0 else sqrt(diff/power)
            }
            val ranked=library.mapNotNull { (slot,examples) ->
                if (examples.size!=3 || examples.any { it.size!=96 }) return@mapNotNull null
                val scores=examples.map { distance(vector,it) }.sorted()
                slot to (scores[0]+scores[1])/2
            }.sortedBy { it.second }
            if (ranked.size<2) return null
            val best=ranked[0]
            return best.first.takeIf { best.second<0.65 && best.second+0.12<ranked[1].second }
        }
    }
}
