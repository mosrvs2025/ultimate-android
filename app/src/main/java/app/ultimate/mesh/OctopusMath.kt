package app.ultimate.mesh

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Where the octopus's arms point and how far they reach, from what the phones actually know, never made up:
 *  - direction: from the device map (positions measured by sound) when it has both this phone and that device; otherwise the arm keeps
 *    its own place in the fan and says so ([Arm.placed] false), because a phone cannot tell direction from signal strength.
 *  - reach: the distance measured by sound if there is a recent one, else the Bluetooth band, else a middle length.
 *  - pulse: quicker when the link answers quickly.
 */
object OctopusMath {
    /** [angle] in radians on screen (0 = right, π/2 = down); [reach] 0..1 of the longest arm; [pulseHz] how fast the tip glows. */
    data class Arm(val id: String, val angle: Double, val reach: Double, val pulseHz: Double, val placed: Boolean, val why: String)

    const val FRESH_DISTANCE_MS = 10 * 60_000L

    fun reach(metres: Double?, band: MeshBleCodec.Band?): Pair<Double, String> = when {
        metres != null -> (0.3 + 0.7 * (metres.coerceIn(0.0, 10.0) / 10.0)) to "%.1f m by sound".format(metres)
        band != null -> when (band) {
            MeshBleCodec.Band.Touching -> 0.3; MeshBleCodec.Band.Near -> 0.45; MeshBleCodec.Band.Room -> 0.65; MeshBleCodec.Band.Far -> 0.95
        } to "Bluetooth: ${band.label}"
        else -> 0.75 to "distance unknown"
    }

    fun pulseHz(rttMs: Double): Double = when { rttMs <= 0 -> 0.5; rttMs < 30 -> 1.6; rttMs < 120 -> 1.0; rttMs < 400 -> 0.6; else -> 0.3 }

    /** The fan slot for arm [i] of [n] when there is no map: spread across the lower half, as before. */
    fun slot(i: Int, n: Int): Double = PI * (0.15 + 0.7 * (i + 0.5) / n.coerceAtLeast(1))

    fun arms(
        selfId: String, peers: List<Pair<String, Double>>, positions: Map<String, Pair<Double, Double>>,
        distances: Map<String, Pair<Double, Long>>, bands: Map<String, MeshBleCodec.Band>, now: Long,
    ): List<Arm> {
        val me = positions[selfId]
        val n = maxOf(peers.size, 1)
        return peers.mapIndexed { i, (id, rtt) ->
            val there = positions[id]
            val placed = me != null && there != null && hypot(there.first - me.first, there.second - me.second) > 0.05
            val angle = if (placed) atan2(there!!.second - me!!.second, there.first - me.first) else slot(i, n)
            val metres = distances[id]?.takeIf { now - it.second < FRESH_DISTANCE_MS }?.first
                ?: if (placed) hypot(there!!.first - me!!.first, there.second - me.second) else null
            val (r, why) = reach(metres, bands[id])
            Arm(id, angle, r, pulseHz(rtt), placed, if (placed) "$why · placed by your device map" else why)
        }
    }
}
