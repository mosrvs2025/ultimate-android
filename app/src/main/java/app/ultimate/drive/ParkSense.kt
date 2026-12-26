package app.ultimate.drive

import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Notices that you have parked, and that the phone slipped in its holder, from what the dash cam already has: the speed, which way is down for the phone,
 * the car's Bluetooth and what the camera sees. Waiting at a light or in traffic is not parking, so with a red light or a car right ahead it needs more.
 */
class ParkSense {
    enum class Say { /** Sure: finish the drive. */ Parked, /** Probably: offer it. */ Maybe, /** Off again: take the offer back. */ Moving, /** Knocked while driving. */ Slipped, /** Still again after a knock. */ Settled }
    enum class Why(val text: String) { Lifted("You took the phone out of its holder"), CarLeft("Your car's Bluetooth went off"), Still("You've been still for a while") }
    var why: Why? = null; private set

    /** Whether there has been a drive to finish. */
    var drove = false; private set
    private var stillSince = -1L; private var fastSince = -1L
    private var lastFix = -1L
    private var hold: FloatArray? = null; private var tiltSince = -1L; private var slipped = false; private var steadySince = -1L; private var recent: FloatArray? = null
    private var liftedInTraffic = false
    private var offered = false; private var done = false
    private var busyAt = Long.MIN_VALUE / 2; private var car: Boolean? = null; private var carLeft = -1L

    /** A red light, or a car close in front: you are in traffic. */
    fun traffic(atMs: Long) { busyAt = atMs }

    fun car(atMs: Long, connected: Boolean): Say? { val was = car; car = connected; if (was == true && !connected) carLeft = atMs else if (connected) carLeft = -1L; return settle(atMs) }

    fun speed(atMs: Long, mps: Float?): Say? {
        if (mps == null) return settle(atMs)
        lastFix = atMs
        if (mps >= DRIVING) { if (fastSince < 0) fastSince = atMs; if (atMs - fastSince >= 3_000) { drove = true; val back = offered || done; offered = false; done = false; carLeft = -1L; if (mps >= DRIVING) stillSince = -1L; if (back) return Say.Moving } } else fastSince = -1
        if (mps < STILL) { if (stillSince < 0) stillSince = atMs } else stillSince = -1L
        return settle(atMs)
    }

    /** Which way is down (the gravity sensor). */
    fun down(atMs: Long, x: Float, y: Float, z: Float): Say? {
        val g = floatArrayOf(x, y, z); if (norm(g) < 5f) return null
        val moving = fastSince >= 0
        val steady = recent?.let { angle(it, g) < 4f } == true; recent = g
        if (!steady) steadySince = -1L else if (steadySince < 0) steadySince = atMs
        val h = hold
        if (h == null) { if (moving && steadySince >= 0 && atMs - steadySince >= 1_500) hold = g; return null }
        val off = angle(h, g) > TILT
        if (!off) { tiltSince = -1L; if (slipped) { slipped = false; return Say.Settled }; if (moving) for (i in 0..2) h[i] += (g[i] - h[i]) * 0.01f; return settle(atMs) }
        // Out of its holder it can't see the light any more, so what it last saw counts until you drive on.
        if (tiltSince < 0) { tiltSince = atMs; liftedInTraffic = atMs - busyAt < BUSY_MS }
        if (moving) {
            if (!slipped && atMs - tiltSince >= 400) { slipped = true; return Say.Slipped }
            // Back in the holder, a little differently.
            if (slipped && steadySince >= 0 && atMs - steadySince >= 2_500) { hold = g; slipped = false; tiltSince = -1L; return Say.Settled }
            return null
        }
        return settle(atMs)
    }

    /** "I'm still driving": not again until you have driven on. */
    fun no() { done = true; offered = false }

    private fun settle(atMs: Long): Say? {
        if (!drove || done) return null
        val still = if (stillSince >= 0) atMs - stillSince else 0L; val traffic = atMs - busyAt < BUSY_MS || (tiltSince >= 0 && liftedInTraffic)
        // A phone that fell while you drove hasn't been taken out.
        val lifted = !slipped && tiltSince >= 0 && atMs - tiltSince >= 1_200
        // Bluetooth went: also believed when GPS has gone quiet (a garage).
        if (carLeft >= 0 && atMs - carLeft >= 2_000 && (still > 0 || lastFix < 0 || atMs - lastFix > 5_000)) return sure(Why.CarLeft)
        if (still >= 4_000 && lifted && !traffic) return sure(Why.Lifted)
        if (!offered && if (traffic && lifted) atMs - tiltSince >= LIFTED_WAIT else still >= (if (traffic) LONG_WAIT else SHORT_WAIT)) { offered = true; why = if (lifted) Why.Lifted else Why.Still; return Say.Maybe }
        return null
    }
    private fun sure(w: Why): Say { done = true; offered = false; why = w; return Say.Parked }

    companion object {
        const val DRIVING = 4.5f; const val STILL = 0.6f; const val TILT = 28f
        const val BUSY_MS = 15_000L; const val LIFTED_WAIT = 40_000L; const val SHORT_WAIT = 45_000L; const val LONG_WAIT = 240_000L
        private fun norm(a: FloatArray) = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2])
        fun angle(a: FloatArray, b: FloatArray): Float = Math.toDegrees(acos(((a[0] * b[0] + a[1] * b[1] + a[2] * b[2]) / (norm(a) * norm(b))).toDouble().coerceIn(-1.0, 1.0))).toFloat()
    }
}
