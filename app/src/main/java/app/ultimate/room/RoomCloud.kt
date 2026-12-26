package app.ultimate.room

import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.AliveColors
import app.ultimate.core.AliveField
import app.ultimate.core.SkyLook
import app.ultimate.core.motionOn
import app.ultimate.core.sky
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ceil
import kotlin.math.sin

/** A scanned room made ready to draw: everything that doesn't depend on where you look from is worked out here, once. Pure. */
class CloudShape(points: List<P3>, stats: RoomStats) {
    /** x, y, z of every point, those of one height together. */ val xyz = FloatArray(points.size * 3)
    /** Where each height begins, in points. */ val starts = IntArray(BANDS + 1)
    val floorY = stats.floorY ?: points.minOfOrNull { it.y } ?: 0f
    val centre: P3; val x0: Float; val x1: Float; val z0: Float; val z1: Float
    val count get() = xyz.size / 3

    init {
        fun mid(f: (P3) -> Float) = if (points.isEmpty()) 0f else FloatArray(points.size) { f(points[it]) }.also { it.sort() }[points.size / 2]
        // About the middle of what was scanned (the median, so a stray cluster can't pull the pivot away).
        centre = P3(mid { it.x }, mid { it.y }, mid { it.z })
        x0 = points.minOfOrNull { it.x } ?: 0f; x1 = points.maxOfOrNull { it.x } ?: 0f; z0 = points.minOfOrNull { it.z } ?: 0f; z1 = points.maxOfOrNull { it.z } ?: 0f
        val span = (stats.height ?: 2.4f).coerceAtLeast(0.5f)
        fun band(p: P3) = (((p.y - floorY) / span) * BANDS).toInt().coerceIn(0, BANDS - 1)
        val by = Array(BANDS) { ArrayList<P3>() }; points.forEach { by[band(it)] += it }
        var i = 0; by.forEachIndexed { b, l -> starts[b] = i; l.forEach { p -> xyz[i * 3] = p.x; xyz[i * 3 + 1] = p.y; xyz[i * 3 + 2] = p.z; i++ } }; starts[BANDS] = i
    }
    companion object { const val BANDS = 8 }
}

/** Where the room is looked at from. */
@Stable
class RoomEye { var yaw by mutableFloatStateOf(35f); var pitch by mutableFloatStateOf(35f); var zoom by mutableFloatStateOf(0f); var touched by mutableStateOf(false) }

/** Turning a point as [Orbit.project] does, with the sines worked out once for all of them. */
private class Turn(yaw: Float, pitch: Float, private val c: P3, private val zoom: Float, private val mid: Offset) {
    private val cy = cos(Math.toRadians(yaw.toDouble())).toFloat(); private val sy = sin(Math.toRadians(yaw.toDouble())).toFloat()
    private val ct = cos(Math.toRadians(pitch.toDouble())).toFloat(); private val st = sin(Math.toRadians(pitch.toDouble())).toFloat()
    fun x(x: Float, z: Float) = mid.x + ((x - c.x) * cy - (z - c.z) * sy) * zoom
    fun y(x: Float, y: Float, z: Float) = mid.y - ((y - c.y) * ct - ((x - c.x) * sy + (z - c.z) * cy) * st) * zoom
    /** Toward you is more. */ fun near(x: Float, z: Float) = (x - c.x) * sy + (z - c.z) * cy
    fun at(p: P3) = Offset(x(p.x, p.z), y(p.x, p.y, p.z))
}

/**
 * A scanned room as a cloud of stars you can turn and zoom. [focus] is the thing being looked for: the room turns to it, and it glows until you
 * touch the picture. Tapping a thing calls [onThing].
 */
@Composable
fun RoomCloud(shape: CloudShape, room: SavedRoom, things: List<RoomObject>, eye: RoomEye, focus: String?, modifier: Modifier = Modifier, onThing: (RoomObject) -> Unit = {}) {
    val target = things.firstOrNull { it.id == focus && focus.isNotEmpty() } ?: room.objects.firstOrNull { focus != null && it.id == focus }
    val moves = motionOn(); val field = remember { AliveField() }
    var size by remember { mutableStateOf(Size.Zero) }
    fun wide() = size.minDimension / ((room.stats.length ?: (shape.x1 - shape.x0)).coerceAtLeast(1f) * 1.6f)
    LaunchedEffect(size != Size.Zero, target?.id) {
        if (size == Size.Zero) return@LaunchedEffect
        if (eye.zoom == 0f) eye.zoom = wide()
        if (target != null) { eye.touched = false; val from = eye.zoom; val to = wide() * 1.3f; val y = eye.yaw
            if (moves) animate(0f, 1f, animationSpec = tween(2_600)) { k, _ -> if (!eye.touched) { eye.zoom = from + (to - from) * k; eye.yaw = y + 70f * k } } else eye.zoom = to }
    }
    // With something to find, it is the middle of the picture.
    val pivot = if (target != null && !eye.touched) target.at else shape.centre
    Box(modifier.onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }.pointerInput(Unit) { detectTransformGestures { _, pan, z, _ -> eye.touched = true; eye.yaw += pan.x * 0.3f; eye.pitch = (eye.pitch + pan.y * 0.3f).coerceIn(-10f, 89f); eye.zoom = (eye.zoom * z).coerceIn(20f, 2000f) } }
        .pointerInput(things, pivot) { detectTapGestures { o -> val t = Turn(eye.yaw, eye.pitch, pivot, eye.zoom, Offset(size.width / 2, size.height / 2))
            things.map { it to (t.at(it.at) - o).getDistance() }.minByOrNull { it.second }?.takeIf { it.second < 40.dp.toPx() }?.let { onThing(it.first) } } }) {
        Spacer(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.sky(field, remember { SkyLook(quiet = 0.78f) }))
        val paint = remember { Paint().apply { strokeCap = Paint.Cap.ROUND } }; val buffer = remember(shape) { FloatArray(shape.count * 2) }
        val name = remember { Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true; setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK) } }
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            val zoom = if (eye.zoom > 0f) eye.zoom else return@Canvas
            val t = Turn(eye.yaw, eye.pitch, pivot, zoom, center); val fy = shape.floorY
            // A faint half-metre grid on the floor, so the room stands on something and has a scale.
            val gx0 = floor(shape.x0 * 2) / 2; val gx1 = ceil(shape.x1 * 2) / 2; val gz0 = floor(shape.z0 * 2) / 2; val gz1 = ceil(shape.z1 * 2) / 2
            var g = gx0; while (g <= gx1 + 0.01f) { drawLine(Color.White.copy(alpha = 0.07f), t.at(P3(g, fy, gz0)), t.at(P3(g, fy, gz1)), 1f); g += 0.5f }
            g = gz0; while (g <= gz1 + 0.01f) { drawLine(Color.White.copy(alpha = 0.07f), t.at(P3(gx0, fy, g)), t.at(P3(gx1, fy, g)), 1f); g += 0.5f }
            // The walls found, as faint glass over the stretch that was seen, and the floor when the room is closed.
            val a = Math.toRadians(room.stats.headingDeg.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat(); val high = room.stats.height ?: 2.4f
            fun wp(u: Float, v: Float, y: Float) = t.at(P3(u * c - v * s, y, u * s + v * c))
            fun quad(o: List<Offset>) = Path().apply { moveTo(o[0].x, o[0].y); for (i in 1 until o.size) lineTo(o[i].x, o[i].y); close() }
            room.stats.walls.forEach { w -> val (u1, v1) = if (w.axis == 0) w.pos to w.from else w.from to w.pos; val (u2, v2) = if (w.axis == 0) w.pos to w.to else w.to to w.pos
                val p = quad(listOf(wp(u1, v1, fy), wp(u2, v2, fy), wp(u2, v2, fy + high), wp(u1, v1, fy + high))); drawPath(p, AliveColors.blue.copy(alpha = 0.07f)); drawPath(p, AliveColors.blue.copy(alpha = 0.28f), style = Stroke(1.5f)) }
            val fu = room.stats.u; val fv = room.stats.v; val closed = fu != null && fv != null && fu.complete && fv.complete
            val corners = if (closed) listOf(wp(fu!!.lo, fv!!.lo, fy), wp(fu.hi, fv.lo, fy), wp(fu.hi, fv.hi, fy), wp(fu.lo, fv.hi, fy)) else emptyList()
            if (closed) drawPath(quad(corners), AliveColors.teal.copy(alpha = 0.05f))
            // The points: teal at the floor, violet at the ceiling.
            var i = 0; val n = shape.count; val xyz = shape.xyz
            // Looked at from outside it opens like a doll's house: no ceiling, and nothing tall on the side toward you.
            val open = eye.pitch > 12f; val top = fy + high * 0.86f; val sill = fy + 0.35f; val far = t.near(shape.centre.x, shape.centre.z)
            val corner = floatArrayOf(t.near(shape.x0, shape.z0), t.near(shape.x1, shape.z0), t.near(shape.x0, shape.z1), t.near(shape.x1, shape.z1)).max(); val cut = far + (corner - far) * 0.42f
            while (i < n) { val k = i * 3; val x = xyz[k]; val y = xyz[k + 1]; val z = xyz[k + 2]
                if (open && (y > top || y > sill && t.near(x, z) > cut)) { buffer[i * 2] = -9_999f; buffer[i * 2 + 1] = -9_999f } else { buffer[i * 2] = t.x(x, z); buffer[i * 2 + 1] = t.y(x, y, z) }; i++ }
            val dim = if (target != null && !eye.touched) 0.55f else 0.92f; paint.strokeWidth = (zoom * 0.020f).coerceIn(1.6f, 5f)
            for (b in 0 until CloudShape.BANDS) { val many = shape.starts[b + 1] - shape.starts[b]; if (many == 0) continue
                paint.color = Color.hsv(168f + b * 13f, 0.62f, 1f, dim).toArgb(); drawContext.canvas.nativeCanvas.drawPoints(buffer, shape.starts[b] * 2, many * 2, paint) }
            // The measured outline with its sizes: only the sides that were really measured wall to wall.
            if (closed) { name.textSize = 13.sp.toPx(); name.textAlign = Paint.Align.CENTER
                for (q in 0..3) { val p0 = corners[q]; val p1 = corners[(q + 1) % 4]; drawLine(Color.White.copy(alpha = 0.8f), p0, p1, 2.5f)
                    if (q < 2) drawContext.canvas.nativeCanvas.drawText("%.2f m".format(if (q == 0) fu!!.size else fv!!.size), (p0.x + p1.x) / 2, (p0.y + p1.y) / 2 - 8f, name) } }
            // Things: always a star, and a name only where there is room for it (most seen first), so they never pile up.
            name.textSize = 13.sp.toPx(); name.textAlign = Paint.Align.LEFT; val taken = ArrayList<Rect>()
            (listOfNotNull(target) + things.filter { it !== target }.sortedByDescending { it.seen }).forEach { o ->
                val d = t.at(o.at); drawCircle(Color.White.copy(alpha = 0.22f), 11.dp.toPx(), d); drawCircle(Color.White, 3.5.dp.toPx(), d)
                val text = "${RoomLabels.emoji(o.label)} ${o.label}"; val w = name.measureText(text); val r = Rect(d.x + 10f, d.y - name.textSize, d.x + 14.dp.toPx() + w, d.y + 6f)
                if (taken.none { it.overlaps(r) }) { taken += r; drawContext.canvas.nativeCanvas.drawText(text, d.x + 14.dp.toPx(), d.y + 4f, name) }
            }
        }
        if (target != null && !eye.touched && size != Size.Zero) Found(target, moves) { p -> Turn(eye.yaw, eye.pitch, pivot, eye.zoom, Offset(size.width / 2, size.height / 2)).at(p) to shape.floorY }
    }
}

/** The glow on the thing being looked for: a beam down onto it and rings going out. A layer of its own, so the cloud isn't painted again for it. */
@Composable
private fun Found(o: RoomObject, moves: Boolean, at: (P3) -> Pair<Offset, Float>) {
    val beat = if (moves) rememberInfiniteTransition(label = "found").animateFloat(0f, 1f, infiniteRepeatable(tween(1_900, easing = LinearEasing), RepeatMode.Restart), label = "beat") else null
    val gold = Color(0xFFFFD27A)
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val (p, floorY) = at(o.at); val (foot, _) = at(P3(o.at.x, floorY, o.at.z)); val b = beat?.value ?: 0.35f
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, gold.copy(alpha = 0.55f)), 0f, p.y), Offset(p.x - 1.5.dp.toPx(), 0f), Size(3.dp.toPx(), p.y.coerceAtLeast(0f)), blendMode = BlendMode.Plus)
        drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = 0.7f), Color.Transparent), p, 46.dp.toPx()), 46.dp.toPx(), p, blendMode = BlendMode.Plus)
        for (k in 0..1) { val q = (b + k * 0.5f) % 1f; drawCircle(gold.copy(alpha = 0.7f * (1 - q)), (10 + 54 * q).dp.toPx(), p, style = Stroke(2.dp.toPx())) }
        drawLine(gold.copy(alpha = 0.4f), p, foot, 1.5.dp.toPx())
    }
}
