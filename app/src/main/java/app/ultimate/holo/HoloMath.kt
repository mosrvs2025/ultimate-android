package app.ultimate.holo

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** A point or direction in millimetres. The world's origin is the middle of the fold. */
data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)
    fun unit(): V3 { val l = length; return if (l < 1e-6f) this else this * (1f / l) }
}

/**
 * One screen half as a flat rectangle in the world: [lowerLeft], [lowerRight] and [upperLeft] are its corners as the
 * viewer sees them. "Lower" is the edge drawn at the bottom of that half's picture.
 */
data class Panel(val lowerLeft: V3, val lowerRight: V3, val upperLeft: V3) {
    val right get() = (lowerRight - lowerLeft).unit()
    val up get() = (upperLeft - lowerLeft).unit()
    /** Points out of the glass, toward the viewer. */
    val normal get() = (right cross up).unit()
}

/**
 * The geometry behind the folded-phone hologram. The phone stands in Flex mode like a tiny laptop: the bottom half
 * lies on the table as the floor, the top half rises from the fold as the back wall. Both halves are windows onto
 * one shared 3D scene; each is drawn with an off-axis projection from the viewer's eye through its own four
 * corners (Kooima's generalised perspective projection), so the scene seems to stand on the glass.
 *
 * World axes, in millimetres: x to the viewer's right along the fold, y straight up from the table, z toward the
 * viewer. The bottom half lies on y = 0 from the fold (z = 0) toward the viewer.
 */
object HoloMath {
    /** Typical adult distance between the pupils, used to tell how far away the face is. */
    const val IPD_MM = 63f
    /** Nearest the eye may be to a screen half (as in Tinyfolk), so the frustum stays sane. */
    const val MIN_EYE_MM = 50f
    /** Faces tilted further than this (radians) are ignored: the pupil gap then says little about distance. */
    const val MAX_ROLL = 0.9f
    /** Where the eye is assumed to be until a face is found: in front of and above the fold, as when the phone stands on a desk. */
    val DEFAULT_EYE = V3(0f, 260f, 330f)

    /** Which way the top half points from the fold, for a hinge angle in degrees (180 = flat, 90 = an upright wall). */
    fun wallDirection(hingeDeg: Float): V3 {
        val a = Math.toRadians(hingeDeg.coerceIn(0f, 180f).toDouble())
        return V3(0f, sin(a).toFloat(), cos(a).toFloat())
    }

    /** The bottom half, lying on the table, [w] wide and [h] deep (mm). Its lower edge is the one nearest the viewer. */
    fun floor(w: Float, h: Float) = Panel(V3(-w / 2, 0f, h), V3(w / 2, 0f, h), V3(-w / 2, 0f, 0f))

    /** The top half, [w] wide and [h] tall (mm), rising from the fold at [hingeDeg]. Its lower edge is the fold. */
    fun wall(w: Float, h: Float, hingeDeg: Float): Panel {
        val d = wallDirection(hingeDeg) * h
        return Panel(V3(-w / 2, 0f, 0f), V3(w / 2, 0f, 0f), V3(-w / 2, d.y, d.z))
    }

    /**
     * The view-projection matrix (column-major, for OpenGL) that draws the world as seen from [eye] through [panel]:
     * a point lying on the panel lands exactly where it is on the glass, whatever the eye position.
     */
    fun offAxis(panel: Panel, eyeIn: V3, near: Float = 5f, far: Float = 3000f): FloatArray {
        val vr = panel.right; val vu = panel.up; val vn = panel.normal
        // An eye almost on (or behind) the glass would blow the picture up; keep it at least [MIN_EYE_MM] in front.
        val gap = (eyeIn - panel.lowerLeft) dot vn
        val eye = if (gap < MIN_EYE_MM) eyeIn + vn * (MIN_EYE_MM - gap) else eyeIn
        val va = panel.lowerLeft - eye
        val vb = panel.lowerRight - eye
        val vc = panel.upperLeft - eye
        val d = -(va dot vn)
        val k = near / d
        val l = (vr dot va) * k; val r = (vr dot vb) * k
        val b = (vu dot va) * k; val t = (vu dot vc) * k
        val p = frustum(l, r, b, t, near, far)
        // Rotate the world into the panel's frame (rows vr, vu, vn), then move the eye to the origin.
        val m = floatArrayOf(
            vr.x, vu.x, vn.x, 0f,
            vr.y, vu.y, vn.y, 0f,
            vr.z, vu.z, vn.z, 0f,
            0f, 0f, 0f, 1f,
        )
        return mul(p, mul(m, translate(-eye.x, -eye.y, -eye.z)))
    }

    fun frustum(l: Float, r: Float, b: Float, t: Float, n: Float, f: Float) = floatArrayOf(
        2 * n / (r - l), 0f, 0f, 0f,
        0f, 2 * n / (t - b), 0f, 0f,
        (r + l) / (r - l), (t + b) / (t - b), -(f + n) / (f - n), -1f,
        0f, 0f, -2 * f * n / (f - n), 0f,
    )

    fun identity() = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
    fun translate(x: Float, y: Float, z: Float) = identity().also { it[12] = x; it[13] = y; it[14] = z }
    fun scale(x: Float, y: Float, z: Float) = identity().also { it[0] = x; it[5] = y; it[10] = z }

    /** Turns about the y axis by [rad]. */
    fun rotateY(rad: Float): FloatArray { val c = cos(rad); val s = sin(rad); return floatArrayOf(c, 0f, -s, 0f, 0f, 1f, 0f, 0f, s, 0f, c, 0f, 0f, 0f, 0f, 1f) }

    /** a × b for column-major 4×4 matrices. */
    fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0 until 4) for (r in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
            o[c * 4 + r] = s
        }
        return o
    }

    /** Where [p] lands in normalised device coordinates (x, y in -1..1 inside the picture) under matrix [m]. */
    fun project(m: FloatArray, p: V3): V3 {
        val x = m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12]
        val y = m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13]
        val z = m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14]
        val w = m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15]
        return V3(x / w, y / w, z / w)
    }

    /** The camera's focal length in pixels of an image whose long side is [imageLongPx], from the lens and sensor size. */
    fun focalPx(focalMm: Float, sensorLongMm: Float, imageLongPx: Int): Float = focalMm / sensorLongMm * imageLongPx

    /** A focal length for when the camera doesn't report one: a typical 80° selfie lens across the long side. */
    fun focalPxFallback(imageLongPx: Int): Float = (imageLongPx / 2f) / kotlin.math.tan(Math.toRadians(40.0).toFloat())

    /**
     * Where the viewer's eyes are, from the two pupil centres in an upright front-camera image ([w]×[h] pixels, not
     * mirrored). Distance comes from how far apart the pupils look ([IPD_MM] at [focalPx]); the result is the point
     * between the eyes, in the world, for a front camera sitting [cameraFromFold] mm up the top half.
     */
    fun eyeFromPupils(
        leftX: Float, leftY: Float, rightX: Float, rightY: Float, w: Int, h: Int, focalPx: Float,
        hingeDeg: Float, cameraFromFold: Float,
    ): V3? {
        val dx = (rightX - leftX) * w; val dy = (rightY - leftY) * h
        val gap = hypot(dx, dy)
        if (gap < 4f) return null
        if (kotlin.math.abs(kotlin.math.atan2(dy, kotlin.math.abs(dx))) > MAX_ROLL) return null
        val depth = focalPx * IPD_MM / gap
        val u = (leftX + rightX) / 2 * w - w / 2f
        val v = (leftY + rightY) / 2 * h - h / 2f
        val up = wallDirection(hingeDeg)
        val out = V3(0f, -up.z, up.y) // the top half's face, pointing at the viewer
        val camera = up * cameraFromFold
        // An unmirrored selfie image shows the viewer's right on its left, so image x runs toward world -x;
        // image y runs down, away from the top of the phone.
        val side = -u * depth / focalPx
        val rise = -v * depth / focalPx
        return camera + out * depth + V3(side, 0f, 0f) + up * rise
    }

    /** True for a hinge angle where the phone stands as a floor and a wall: half open, roughly 70° to 130°. */
    fun isFlex(hingeDeg: Float) = hingeDeg in 70f..130f

    /** True when the phone is open flat: one big floor, so the scene sinks into a well under the glass instead. */
    fun isFlat(hingeDeg: Float) = hingeDeg >= 160f
}

/**
 * The One Euro filter (Casiez et al.): steady when the face is still, quick when it moves, so the picture doesn't
 * shimmer from camera noise yet doesn't lag behind a turn of the head.
 */
class OneEuro(private val minCutoff: Float = 1.0f, private val beta: Float = 0.02f, private val dCutoff: Float = 1.0f) {
    private var x = Float.NaN
    private var dx = 0f
    private var lastT = 0L

    fun reset() { x = Float.NaN; dx = 0f; lastT = 0L }

    fun filter(value: Float, tMs: Long): Float {
        if (x.isNaN()) { x = value; lastT = tMs; return value }
        val dt = ((tMs - lastT).coerceAtLeast(1)) / 1000f
        lastT = tMs
        val edx = (value - x) / dt
        dx += alpha(dt, dCutoff) * (edx - dx)
        val cutoff = minCutoff + beta * abs(dx)
        x += alpha(dt, cutoff) * (value - x)
        return x
    }

    private fun alpha(dt: Float, cutoff: Float): Float { val tau = 1f / (2f * PI.toFloat() * cutoff); return 1f / (1f + tau / dt) }
}

/**
 * Smooths a 3D eye position with one [OneEuro] per axis. The defaults are Tinyfolk's (0.7 Hz, β 0.45 per m/s, here in
 * mm), and depth, the noisiest axis since it comes from the pupil gap, is smoothed twice as hard.
 */
class EyeSmoother(minCutoff: Float = 0.7f, beta: Float = 0.00045f) {
    private val fx = OneEuro(minCutoff, beta); private val fy = OneEuro(minCutoff, beta); private val fz = OneEuro(minCutoff / 2, beta / 2)
    fun reset() { fx.reset(); fy.reset(); fz.reset() }
    fun filter(p: V3, tMs: Long) = V3(fx.filter(p.x, tMs), fy.filter(p.y, tMs), fz.filter(p.z, tMs))
}

/** Eases [from] toward [to] by the share of the way that [dtMs] at a time constant of [tauMs] allows. */
fun ease(from: V3, to: V3, dtMs: Long, tauMs: Float = 400f): V3 { val a = 1f - exp(-dtMs / tauMs); return from + (to - from) * a }
