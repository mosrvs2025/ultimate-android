package app.ultimate.edge

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View

/**
 * One frame of the edge goo, as plain state: shared by the overlay ([GooView]) and the settings preview / screenshots.
 * [hold] goes 0..1 while the membrane collapses into the hold circle; [label] is what letting go will do.
 */
data class GooFrame(
    val edge: Edge, val screenW: Float, val startY: Float, val finger: EdgePoint,
    val direction: Direction?, val hold: Float = 0f, val label: String? = null,
)

/** Builds an Android path for the membrane (the overlay draws with plain Canvas: no Compose in the hot path). */
fun Membrane.toAndroidPath(into: Path = Path()): Path {
    into.reset()
    into.moveTo(start.x, start.y)
    curves.forEach { c -> into.cubicTo(c.c1.x, c.c1.y, c.c2.x, c.c2.y, c.end.x, c.end.y) }
    into.close()
    return into
}

/**
 * The goo overlay: a plain View in a window that can't be touched. It draws only when the service hands it a new frame
 * (a finger move, or one step of the short snap-back), so an idle phone runs no frames at all.
 */
@SuppressLint("ViewConstructor")
class GooView(context: Context, private var colour: Int) : View(context) {
    private val density = resources.displayMetrics.density
    private val sizes = GooGeometry.GooSizes.of(density)
    private val path = Path()
    private val arrowPath = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * density; color = 0xFFFFFFFF.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 12f * density; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); setShadowLayer(4f * density, 0f, 1f * density, 0xAA000000.toInt()) }
    var frame: GooFrame? = null
        set(v) { field = v; invalidate() }

    init { setColour(colour); setWillNotDraw(false) }

    fun setColour(c: Int) {
        colour = c
        fill.color = (c and 0x00FFFFFF) or (0x73 shl 24) // about 45% see-through
        rim.color = (c and 0x00FFFFFF) or (0xB0 shl 24)
        solid.color = c or (0xFF shl 24)
    }

    override fun onDraw(canvas: Canvas) {
        val f = frame ?: return
        drawGoo(canvas, f)
    }

    private fun drawGoo(canvas: Canvas, f: GooFrame) {
        val m = GooGeometry.membrane(f.edge, f.screenW, f.startY, f.finger, f.direction, sizes)
        val goo = 1f - f.hold.coerceIn(0f, 1f)
        if (goo > 0.01f) {
            fill.alpha = (0x73 * goo).toInt(); rim.alpha = (0xB0 * goo).toInt()
            m.toAndroidPath(path)
            canvas.drawPath(path, fill)
            canvas.drawPath(path, rim)
            if (m.arrow.isNotEmpty()) {
                arrowPath.reset(); arrowPath.moveTo(m.arrow[0].x, m.arrow[0].y); m.arrow.drop(1).forEach { arrowPath.lineTo(it.x, it.y) }; arrowPath.close()
                solid.alpha = (0xF0 * goo).toInt()
                canvas.drawPath(arrowPath, solid)
            }
        }
        if (f.hold > 0f) {
            val r = GooGeometry.holdRadius(f.hold, sizes)
            solid.alpha = 0xFF
            canvas.drawCircle(m.finger.x, m.finger.y, r, solid)
            canvas.drawCircle(m.finger.x, m.finger.y, r, ring)
            f.label?.let { canvas.drawText(it, m.finger.x, m.finger.y + r + 18f * density, text) }
        }
    }
}
