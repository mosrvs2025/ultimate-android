package app.ultimate.room

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.Liquid
import kotlin.math.cos
import kotlin.math.sin

/** Something standing in the room: a phone, with the way it looks. */
data class RoomPhone(val name: String, val place: EyePlace, val chosen: Boolean)

private val BODY = listOf(11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16, 11 to 23, 12 to 24, 23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28, 27 to 31, 28 to 32)

/** The room from above and a little to the side, with you in it. Drag to walk round it. */
@Composable
fun RoomView(body: RoomBody?, floor: Double, phones: List<RoomPhone>, spots: List<AirSpot>, near: String?, filling: Float, modifier: Modifier) {
    var round by remember { mutableFloatStateOf(0.55f) }; var above by remember { mutableFloatStateOf(0.5f) }; val text = rememberTextMeasurer(); val warm = Color(0xFFFFC46B)
    Canvas(modifier.pointerInput(Unit) { detectDragGestures { e, d -> e.consume(); round += d.x / size.width * 3.2f; above = (above + d.y / size.height * 1.6f).coerceIn(0.05f, 1.5f) } }) {
        // Everything of interest stays in view: the middle of the phones and you, and room round it.
        val hips = body?.let { b -> val l = b.joints[23]; val r = b.joints[24]; if (l != null && r != null) (l + r) * 0.5 else null }; val all = phones.map { it.place.at } + listOf(hips ?: V3(0.0, 0.0, 2.4)); val mid = V3((all.minOf { it.x } + all.maxOf { it.x }) / 2, floor + 0.8, (all.minOf { it.z } + all.maxOf { it.z }) / 2); val wide = all.maxOf { (V3(it.x, mid.y, it.z) - mid).length } + 0.7
        val c = cos(round.toDouble()); val s = sin(round.toDouble()); val cu = cos(above.toDouble()); val su = sin(above.toDouble()); val far = wide * 3.0; val f = minOf(size.width, size.height) * 1.5f
        /** Names stay whole at the edges. */
        fun inside(o: Offset, w: Int) = Offset(o.x.coerceIn(8f, (size.width - w - 8f).coerceAtLeast(8f)), o.y)
        fun at(p: V3): Offset { val q = p - mid; val x = c * q.x - s * q.z; val z = s * q.x + c * q.z; val y = cu * q.y + su * z; val d = far + cu * z - su * q.y; return Offset(center.x + (x / d * f).toFloat(), center.y - (y / d * f).toFloat()) }
        fun big(p: V3, m: Double) = (m / (far + cu * (s * (p.x - mid.x) + c * (p.z - mid.z)) - su * (p.y - mid.y)) * f).toFloat()
        val reach = kotlin.math.ceil(wide).toInt() + 1; val cx = Math.round(mid.x).toDouble(); val cz = Math.round(mid.z).toDouble()
        for (k in -reach..reach) { val fade = 0.22f * (1 - kotlin.math.abs(k) / (reach + 1f)); drawLine(Liquid.teal.copy(alpha = fade), at(V3(cx + k, floor, cz - reach)), at(V3(cx + k, floor, cz + reach)), 1.dp.toPx()); drawLine(Liquid.teal.copy(alpha = fade), at(V3(cx - reach, floor, cz + k)), at(V3(cx + reach, floor, cz + k)), 1.dp.toPx()) }
        for (p in phones) { val pl = p.place; fun o(x: Double, y: Double, z: Double) = at(pl.toRoom(V3(x, y, z)))
            val ink = if (p.chosen) warm else Liquid.teal; val foot = at(V3(pl.at.x, floor, pl.at.z)); drawLine(ink.copy(alpha = 0.3f), at(pl.at), foot, 1.5.dp.toPx())
            // What it sees: a cone of light that fades.
            val cone = Path().apply { moveTo(o(0.0, 0.0, 0.0).x, o(0.0, 0.0, 0.0).y); for (q in listOf(o(-0.55, -0.5, 1.1), o(0.55, -0.5, 1.1), o(0.55, 0.5, 1.1), o(-0.55, 0.5, 1.1))) lineTo(q.x, q.y); close() }; drawPath(cone, Brush.radialGradient(listOf(ink.copy(alpha = 0.28f), Color.Transparent), o(0.0, 0.0, 0.0), big(pl.at, 1.3).coerceAtLeast(1f)))
            val slab = Path().apply { listOf(o(-0.09, -0.17, 0.0), o(0.09, -0.17, 0.0), o(0.09, 0.17, 0.0), o(-0.09, 0.17, 0.0)).forEachIndexed { i, q -> if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }; if (p.chosen) drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = 0.6f), Color.Transparent), at(pl.at), big(pl.at, 0.55)), big(pl.at, 0.55), at(pl.at)); drawPath(slab, Color(0xFF0E1630)); drawPath(slab, ink, style = Stroke(2.5.dp.toPx()))
            val t = text.measure(p.name, TextStyle(color = Color.White, fontSize = 12.sp), maxLines = 1); drawText(t, topLeft = inside(o(0.0, 0.3, 0.0) - Offset(t.size.width / 2f, t.size.height.toFloat()), t.size.width)) }
        for (x in spots) { val q = at(x.at); val r = big(x.at, x.wide); val on = x.id == near; drawCircle(Brush.radialGradient(listOf(warm.copy(alpha = if (on) 0.75f else 0.35f), warm.copy(alpha = 0.05f)), q, r), r, q); drawCircle(warm.copy(alpha = 0.8f), r, q, style = Stroke(1.5.dp.toPx()))
            if (on && filling > 0) drawArc(Color.White, -90f, 360f * filling, false, q - Offset(r, r), androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(4.dp.toPx(), cap = StrokeCap.Round)); val t = text.measure(x.name, TextStyle(color = Color.White, fontSize = 12.sp), maxLines = 1); drawText(t, topLeft = inside(q + Offset(-t.size.width / 2f, r + 2.dp.toPx()), t.size.width)) }
        body?.joints?.let { j -> hips?.let { val g = at(V3(it.x, floor, it.z)); drawOval(Color.Black.copy(alpha = 0.4f), g - Offset(big(it, 0.3), big(it, 0.12)), androidx.compose.ui.geometry.Size(big(it, 0.6), big(it, 0.24))) }
            for (glow in listOf(true, false)) for ((a, b) in BODY) { val p = j[a] ?: continue; val q = j[b] ?: continue; drawLine(if (glow) Color(0xFF8F7DFF).copy(alpha = 0.35f) else Color.White, at(p), at(q), if (glow) 13.dp.toPx() else 4.5.dp.toPx(), StrokeCap.Round) }
            val head = listOf(0, 7, 8).mapNotNull { j[it] }.takeIf { it.isNotEmpty() }?.let { l -> l.fold(V3.ZERO) { a, b -> a + b } * (1.0 / l.size) }; if (head != null) { val r = big(head, 0.11); drawCircle(Color(0xFF8F7DFF).copy(alpha = 0.35f), r * 1.35f, at(head)); drawCircle(Color.White, r, at(head)) }
            for (h in listOf(15, 16)) j[h]?.let { drawCircle(Liquid.teal, 6.5.dp.toPx(), at(it)) } }
    }
}
