package app.ultimate.health

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.air.BodyPose

private val GLOW = Color(0xFF9A8CFF); private val EDGE = Color(0xFFD9D3FF)

/** Your best set, doing it again next to you at the pace you did it then. Nothing until you are in view, and it fades out at its end. */
@Composable
internal fun GhostLayer(g: Ghost, t: Long, you: Stand?, modifier: Modifier) {
    val from = g.start ?: return; val at = you ?: return; val body = g.bodyAt(t)?.let { GhostPlace.beside(it, from, at) } ?: return
    val shown = ((g.ms - t) / 600f).coerceIn(0f, 1f) * (t / 500f).coerceIn(0f, 1f)
    Canvas(modifier) {
        fun pt(i: Int) = body.getOrNull(i - BodyPose.L_SHOULDER)?.let { Offset(it.first * size.width, it.second * size.height) }
        val unit = at.torso * size.height; if (shown <= 0f) return@Canvas
        fun mid(a: Offset?, b: Offset?) = if (a != null && b != null) (a + b) / 2f else a ?: b
        val ls = pt(BodyPose.L_SHOULDER); val rs = pt(BodyPose.R_SHOULDER); val lh = pt(BodyPose.L_HIP); val rh = pt(BodyPose.R_HIP); val neck = mid(ls, rs); val hip = mid(lh, rh)
        // The head goes on in the direction of the back: faces aren't kept.
        val head = if (neck != null && hip != null) { val up = neck - hip; neck + up / up.getDistance().coerceAtLeast(1f) * unit * 0.42f } else null
        val lines = BodyPose.BONES.filter { it.first <= BodyPose.R_ANKLE && it.second <= BodyPose.R_ANKLE }.mapNotNull { (a, b) -> val p = pt(a); val q = pt(b); if (p != null && q != null) p to q else null }
        val chest = if (ls != null && rs != null && lh != null && rh != null) Path().apply { moveTo(ls.x, ls.y); lineTo(rs.x, rs.y); lineTo(rh.x, rh.y); lineTo(lh.x, lh.y); close() } else null
        val all = lines.flatMap { listOf(it.first, it.second) } + listOfNotNull(head); if (all.isEmpty()) return@Canvas; val top = all.minOf { it.y } - unit * 0.4f; val foot = all.maxOf { it.y } + unit * 0.2f
        /** One shape in one go, so that where an arm crosses the chest it isn't twice as bright. It thins out towards the feet. */
        fun shape(c: Color, alpha: Float, grow: Float) { drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { this.alpha = alpha * shown })
            chest?.let { drawPath(it, c); drawPath(it, c, style = Stroke(unit * (0.2f + grow), join = StrokeJoin.Round)) }
            lines.forEach { (p, q) -> drawLine(c, p, q, unit * (0.2f + grow), StrokeCap.Round) }; head?.let { drawCircle(c, unit * (0.21f + grow / 2), it) }
            drawRect(Brush.verticalGradient(0f to Color.Black, 0.55f to Color.Black, 1f to Color.Black.copy(alpha = 0.25f), startY = top, endY = foot), blendMode = BlendMode.DstIn); drawContext.canvas.restore() }
        for (n in 4 downTo 1) shape(GLOW, 0.09f, 0.07f * n); shape(GLOW, 0.45f, 0f); shape(EDGE, 0.35f, -0.12f)
    }
}

/** How far apart you are: green in front, orange behind. */
@Composable
internal fun GapPill(gap: String) {
    val c = when { gap.endsWith("behind") -> Color(0xFFFFB35C); gap.endsWith("ahead") || gap.startsWith("Past") -> Color(0xFF3DDC97); else -> EDGE }
    Text(gap, Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 16.dp, vertical = 7.dp), color = c, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

/** What there is to race, or that this set will be it. */
@Composable
internal fun GhostLine(g: Ghost?, onForget: () -> Unit) {
    var sure by remember(g?.id) { mutableStateOf(false) }
    if (g == null) Text("Do a set now and next time you race it. Only where your joints were is kept, on this phone. No picture.", style = MaterialTheme.typography.bodySmall)
    else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("You're up against your best: ${if (g.exercise.timed) WorkoutLog.mmss(g.score) else "${g.score} in ${WorkoutLog.mmss((g.reps.last().at / 1000).toInt())}"}.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton({ if (sure) onForget() else sure = true }) { Text(if (sure) "Tap again" else "Forget it") }
    }
}
