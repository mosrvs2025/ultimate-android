package app.ultimate.echo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.AliveColors
import app.ultimate.core.AliveField
import app.ultimate.core.AliveHeart
import app.ultimate.core.SkyLook
import app.ultimate.core.sky

private val Gold = Color(0xFFFFD27A)

/** How far the picture reaches: past this a hand is rarely heard. */
internal const val REACH_CM = 70f

/** Where the hand has just been, so its star leaves a trail. Side is -1 left, 1 right, 0 when the phone can't tell. */
class HandTrail(private val keep: Int = 16) {
    private val points = ArrayDeque<Pair<Float, Float>>()
    var side = 0f; private set
    fun add(f: SonarFrame) {
        val cm = f.fix.rangeM.takeIf { !it.isNaN() && !f.phoneMoving && !f.fix.interference }?.let { (it * 100).toFloat() }
        if (cm == null) { if (points.isNotEmpty()) points.removeFirst(); return }
        val s = f.bearingDeg?.let { (it / 45).toFloat().coerceIn(-1f, 1f) } ?: f.lean?.let { it * 0.6f } ?: 0f
        side += (s - side) * 0.25f; points.addLast(cm to side); while (points.size > keep) points.removeFirst()
    }
    val all: List<Pair<Float, Float>> get() = points
}

/**
 * Echo's one picture: the phone at the bottom, the air above it as open sky, and whatever moves there lit up at its real distance. Your hand is a star.
 * The bands are what the microphone measured; nothing in the sky moves on its own except the light behind it, which wakes when a hand comes.
 */
@Composable
fun EchoScene(sight: Sight, trail: HandTrail, on: Boolean, job: HandJob, dial: AirDial.State, note: Int?, gesture: Long?, modifier: Modifier = Modifier) {
    val field = remember { AliveField() }; AliveHeart(field)
    val tick = sight.tick; val cm = sight.cm.takeIf { on && tick >= 0 && it != null && sight.frame?.phoneMoving != true && !sight.loud }
    LaunchedEffect(cm != null) { if (cm != null) field.wake(20f) }
    val near by animateFloatAsState((cm ?: 30).toFloat(), spring(0.9f, 700f), label = "hand")
    val lit by animateFloatAsState(if (cm != null) 1f else 0f, spring(1f, 260f), label = "lit")
    val hot by animateFloatAsState(if (dial.phase == AirDial.Phase.Held) 1f else 0f, spring(0.7f, 300f), label = "hot")
    // A push, a pull or a hold: one ring from the hand, because Echo understood something.
    val ring = remember { Animatable(1f) }
    LaunchedEffect(gesture) { if (gesture != null) { ring.snapTo(0f); ring.animateTo(1f, androidx.compose.animation.core.tween(900)) } }
    val text = rememberTextMeasurer()
    val say = when { !on -> "Echo is off"; cm == null -> "Listening"; else -> "Hand at $cm centimetres" }
    Box(modifier.clip(RoundedCornerShape(30.dp)).semantics { contentDescription = say }) {
        Spacer(Modifier.matchParentSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.sky(field, remember { SkyLook(quiet = 0.62f, a = AliveColors.teal, b = AliveColors.violet) }))
        val fades = remember { Fades() }
        Canvas(Modifier.matchParentSize()) {
            if (tick < 0) return@Canvas
            val from = Offset(size.width / 2, size.height - 30.dp.toPx()); val far = size.height - 96.dp.toPx()
            fun up(c: Float) = (c / REACH_CM) * far
            if (fades.at != from) { fades.clear(); fades.at = from }
            // Every arc melts away at its ends.
            fun arc(r: Float, c: Color, w: Float) = drawArc(fades.of(c), 206f, 128f, false, Offset(from.x - r, from.y - r), Size(r * 2, r * 2), alpha = c.alpha, style = Stroke(w), blendMode = BlendMode.Plus)
            // Marks every 20 cm.
            for (m in listOf(20f, 40f, 60f)) { arc(up(m), Color.White.copy(alpha = 0.10f), 1.dp.toPx())
                val t = text.measure("${m.toInt()} cm", TextStyle(color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)); drawText(t, topLeft = Offset(size.width - t.size.width - 12.dp.toPx(), from.y - up(m) * 0.80f - t.size.height / 2)) }
            if (job == HandJob.Play && on) for (n in 0 until AirNotes.COUNT) { val mine = n == note; arc(up((AirNotes.middle(n) * 100).toFloat()), (if (mine) Gold else Color(0xFF9BB2FF)).copy(alpha = if (mine) 0.75f else 0.13f), (if (mine) 9f else 2f).dp.toPx()) }
            if (on) { val one = 100f / Sight.BANDS
                for (b in 0 until Sight.BANDS) { val c = (b + 0.5f) * one; val v = sight.glow[b]; if (v > 0.05f && c < REACH_CM + 4) { val k = lerp(AliveColors.teal, AliveColors.violet, (c / REACH_CM).coerceIn(0f, 1f)); arc(up(c), k.copy(alpha = 0.10f + 0.30f * v), up(one) * 1.5f); arc(up(c), k.copy(alpha = 0.35f * v), up(one) * 0.5f) } } }
            // The hand.
            fun at(c: Float, side: Float) = Offset(from.x + side * size.width * 0.26f, from.y - up(c.coerceAtMost(REACH_CM)))
            if (lit > 0.01f) {
                trail.all.forEachIndexed { i, (c, s) -> val k = (i + 1f) / trail.all.size; drawCircle(AliveColors.teal.copy(alpha = 0.28f * k * k * lit), (2 + 7 * k).dp.toPx(), at(c, s), blendMode = BlendMode.Plus) }
                val p = at(near, trail.side); star(p, lit, 0.55f + 0.45f * sight.clear, lerp(AliveColors.teal, Gold, hot))
                if (ring.value < 1f) drawCircle(Color.White.copy(alpha = 0.6f * (1 - ring.value)), (20 + 120 * ring.value).dp.toPx(), p, style = Stroke(2.dp.toPx()))
                val r = 34.dp.toPx(); fun around(part: Float, c: Color, w: Float) = drawArc(c, -90f, 360f * part, false, Offset(p.x - r, p.y - r), Size(r * 2, r * 2), style = Stroke(w, cap = StrokeCap.Round))
                when (dial.phase) {
                    AirDial.Phase.Idle -> if (dial.hold > 0.15f && (job == HandJob.Volume || job == HandJob.Light)) around(dial.hold, Color.White.copy(alpha = 0.8f), 3.dp.toPx())
                    AirDial.Phase.Held -> { around(1f, Color.White.copy(alpha = 0.16f), 7.dp.toPx()); around(dial.level.toFloat(), Gold, 7.dp.toPx()) }
                    AirDial.Phase.Set -> around(dial.level.toFloat(), Color(0xFF7CF0A0), 4.dp.toPx())
                }
            }
            // The phone, lying flat: its lower edge is where it listens.
            drawRoundRect(Brush.horizontalGradient(listOf(AliveColors.teal, AliveColors.violet), from.x - 34.dp.toPx(), from.x + 34.dp.toPx()), Offset(from.x - 34.dp.toPx(), from.y + 6.dp.toPx()), Size(68.dp.toPx(), 6.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()), alpha = if (on) 1f else 0.4f)
        }
        val (big, small) = words(on, sight, cm, job, dial, note)
        Column(Modifier.align(Alignment.TopStart).padding(20.dp, 16.dp)) {
            Text(big, color = if (hot > 0.5f || note != null) Gold else Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            if (small.isNotEmpty()) Text(small, color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp)
        }
    }
}

/** What the picture says, big and small. Pure. */
internal fun words(on: Boolean, sight: Sight, cm: Int?, job: HandJob, dial: AirDial.State, note: Int?): Pair<String, String> = when {
    !on -> "Echo" to "Lay the phone flat and start"
    sight.frame == null -> "Listening…" to "Learning the room. Hands away for a second"
    sight.frame?.phoneMoving == true -> "Moving" to "Waiting for the phone to lie still"
    sight.loud -> "Too noisy" to "Something else is as high as Echo's own sound"
    dial.phase == AirDial.Phase.Held -> percent(dial.level) to if (dial.hold > 0.2f) "Letting go…" else "${job.label}. Hold still to let go"
    dial.phase == AirDial.Phase.Set -> percent(dial.level) to "Set. Take your hand away"
    note != null -> AirNotes.name(note) to (cm?.let { "$it cm" } ?: "")
    cm == null -> "Nothing near" to if (job == HandJob.See) "Hold a hand over the bottom edge" else if (job == HandJob.Play) "Hold a hand over the bottom edge to play" else "Hold a hand still over the bottom edge"
    else -> "$cm cm" to if (dial.hold > 0.15f) "Hold still…" else when { sight.clear > 0.6f -> "Your hand, very clear"; else -> "Your hand" }
}

private fun DrawScope.star(p: Offset, a: Float, k: Float, c: Color) {
    val r = 58.dp.toPx() * k
    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f * a), c.copy(alpha = 0.14f * a), Color.Transparent), p, r), r, p, blendMode = BlendMode.Plus)
    for (h in 0..1) { val d = if (h == 0) Offset(r * 0.95f, 0f) else Offset(0f, r * 0.95f)
        drawLine(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f * a), Color.Transparent), p - d, p + d), p - d, p + d, 1.6.dp.toPx(), blendMode = BlendMode.Plus) }
    drawCircle(Color.White.copy(alpha = a), 7.dp.toPx() * (0.7f + 0.3f * k), p)
}

/** One brush for each colour of arc, made once: full in the middle and gone at both ends. */
private class Fades : HashMap<Color, Brush>() {
    var at = Offset.Unspecified
    fun of(c: Color): Brush { val k = c.copy(alpha = 1f); return getOrPut(k) { val no = k.copy(alpha = 0f); Brush.sweepGradient(0f to no, 206f / 360 to no, 238f / 360 to k, 302f / 360 to k, 334f / 360 to no, 1f to no, center = at) } }
}
