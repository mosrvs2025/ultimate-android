package app.ultimate.room

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Where the camera is in a saved room, as the matrices OpenGL and [Depth.toScreen] take. Pure. */
object ModelView {
    const val FOV = 58f
    /** Standing at [at], turned by [yaw] (0 looks along -z, more is to the left) and tilted up by [pitch], in degrees. */
    fun stand(at: P3, yaw: Float, pitch: Float): FloatArray { val b = back(yaw, pitch); val y = Math.toRadians(yaw.toDouble()); val cy = cos(y).toFloat(); val sy = sin(y).toFloat(); val cp = cos(Math.toRadians(pitch.toDouble())).toFloat()
        val u = P3(-b.y * sy, cp, -b.y * cy); fun dot(x: Float, yy: Float, z: Float) = -(x * at.x + yy * at.y + z * at.z)
        return floatArrayOf(cy, u.x, b.x, 0f, 0f, u.y, b.y, 0f, -sy, u.z, b.z, 0f, dot(cy, 0f, -sy), dot(u.x, u.y, u.z), dot(b.x, b.y, b.z), 1f) }
    /** From outside: [pitch] is how far above it you are. The same turns as [RoomCloud] uses. */
    fun orbit(pivot: P3, yaw: Float, pitch: Float, away: Float): FloatArray { val b = back(yaw, -pitch); return stand(P3(pivot.x + b.x * away, pivot.y + b.y * away, pivot.z + b.z * away), yaw, -pitch) }
    private fun back(yaw: Float, pitch: Float): P3 { val y = Math.toRadians(yaw.toDouble()); val p = Math.toRadians(pitch.toDouble()); return P3((sin(y) * cos(p)).toFloat(), -sin(p).toFloat(), (cos(y) * cos(p)).toFloat()) }
    /** The angle is across the longer side, so a narrow screen isn't a keyhole. */
    fun lens(w: Int, h: Int, near: Float = 0.08f, far: Float = 60f): FloatArray { val t = tan(Math.toRadians(FOV / 2.0)).toFloat() * (if (h >= w) 1.15f else 1f); val y = if (h >= w) t else t * h / w; val x = y * w / h
        return FloatArray(16).also { it[0] = 1 / x; it[5] = 1 / y; it[10] = -(far + near) / (far - near); it[11] = -1f; it[14] = -2 * far * near / (far - near) } }
    /** Which way a spot on the screen (0..1) lies. */
    fun ray(view: FloatArray, lens: FloatArray, x: Float, y: Float): P3 { val a = (x * 2 - 1) / lens[0]; val b = (1 - y * 2) / lens[5]; val l = sqrt(a * a + b * b + 1); fun at(k: Int) = (view[k * 4] * a + view[k * 4 + 1] * b - view[k * 4 + 2]) / l
        return P3(at(0), at(1), at(2)) }
    /** Where a tap takes you: the spot on the floor you touched, or a step that way when that is the wall or the sky. Never out of the room. */
    fun walk(from: P3, way: P3, floorY: Float, m: ModelShape): P3 { val t = if (way.y < -0.05f) (floorY - from.y) / way.y else 99f; val flat = sqrt(way.x * way.x + way.z * way.z).coerceAtLeast(0.01f); val go = if (t * flat < 5f) t else 1.2f / flat
        return P3((from.x + way.x * go).coerceIn(m.lo.x, m.hi.x), from.y, (from.z + way.z * go).coerceIn(m.lo.z, m.hi.z)) }
}

/** A mesh with what is needed to look at it: its middle, its edges and how much to brighten a room scanned in dim light. */
class ModelShape(val mesh: Mesh) {
    val lo: P3; val hi: P3; val centre: P3; val gain: Float
    init { val a = FloatArray(3) { 1e9f }; val b = FloatArray(3) { -1e9f }; val s = DoubleArray(3); for (i in mesh.xyz.indices) { val v = mesh.xyz[i]; val k = i % 3; if (v < a[k]) a[k] = v; if (v > b[k]) b[k] = v; s[k] += v.toDouble() }
        val n = mesh.corners.coerceAtLeast(1); centre = P3((s[0] / n).toFloat(), (s[1] / n).toFloat(), (s[2] / n).toFloat()); lo = P3(a[0], a[1], a[2]); hi = P3(b[0], b[1], b[2])
        var light = 0.0; for (c in mesh.rgb) light += 0.3 * (c shr 16 and 255) + 0.59 * (c shr 8 and 255) + 0.11 * (c and 255); gain = (112 / (light / n).coerceAtLeast(1.0)).toFloat().coerceIn(1f, 1.7f) }
}
