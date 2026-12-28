package app.ultimate.journal

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.health.ChakraCenter
import app.ultimate.health.ChakraEngine
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun hue(c: ChakraCenter) = Color(c.darkColorArgb)
/** As many petals as each one has always been drawn with; the thousand of the crown are 24 here. */
private val PETALS = mapOf(ChakraCenter.Root to 4, ChakraCenter.Sacral to 6, ChakraCenter.SolarPlexus to 10, ChakraCenter.Heart to 12, ChakraCenter.Throat to 16, ChakraCenter.ThirdEye to 2, ChakraCenter.Crown to 24)

/** A center as a flower of light. [lit] 0 is only its outline, 1 is all of it; [open] is how far its petals are out. */
internal fun DrawScope.flower(c: ChakraCenter, at: Offset, r: Float, lit: Float, open: Float = 1f, turn: Float = 0f) {
    val h = hue(c); val n = PETALS.getValue(c); val glow = 0.10f + 0.55f * lit
    drawCircle(Brush.radialGradient(listOf(h.copy(alpha = glow), h.copy(alpha = glow * 0.3f), Color.Transparent), at, r * 1.75f), r * 1.75f, at)
    val tip = r * (0.62f + 0.38f * open); val wide = (tip * kotlin.math.sin(Math.PI / n.coerceAtLeast(4)).toFloat() * 0.92f).coerceAtMost(tip * 0.52f)
    translate(at.x, at.y) { val p = Path().apply { moveTo(0f, -r * 0.2f); cubicTo(wide, -tip * 0.38f, wide * 0.8f, -tip * 0.78f, 0f, -tip); cubicTo(-wide * 0.8f, -tip * 0.78f, -wide, -tip * 0.38f, 0f, -r * 0.2f); close() }
        // Two petals lie to the sides, as they do on the brow.
        val start = if (n == 2) 90f else 0f
        for (i in 0 until n) rotate(start + (if (n == 2) 0f else turn) + 360f * i / n, Offset.Zero) { drawPath(p, h.copy(alpha = 0.06f + 0.26f * lit)); drawPath(p, lerp(h, Color.White, 0.25f).copy(alpha = 0.30f + 0.55f * lit), style = Stroke(maxOf(1f, r * 0.028f))) } }
    drawCircle(lerp(h, Color.White, 0.35f + 0.5f * lit).copy(alpha = 0.35f + 0.65f * lit), r * (0.17f + 0.05f * lit), at)
}
internal fun lit(level: Double?): Float = level?.let { (0.3 + 0.7 * (it - 1) / 4).toFloat().coerceIn(0f, 1f) } ?: 0f

/** The seven in a row, from the ground up. Tap one to say how it is, or to write about it. */
@Composable
internal fun SevenLights(levels: Map<ChakraCenter, Double>, start: ChakraCenter? = null, ask: (ChakraCenter) -> String, onRate: (ChakraCenter, Int) -> Unit, onWrite: (ChakraCenter) -> Unit) {
    var on by remember { mutableStateOf(start) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) { Inner.RISING.forEach { c -> val l = levels[c]; Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(if (on == c) hue(c).copy(alpha = 0.16f) else Color.Transparent).clickable(role = Role.Button) { on = if (on == c) null else c }
            .semantics { selected = on == c; contentDescription = "${c.title}, ${ChakraEngine.toneWordFor(l).lowercase()}" }) { Canvas(Modifier.fillMaxSize().padding(4.dp)) { flower(c, center, size.minDimension * 0.44f, lit(l)) } } } }
        on?.let { c -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(c.title, color = hue(c), fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("  ${c.theme}", color = SOFT, fontSize = 13.sp, maxLines = 1) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for (n in 1..5) { val now = levels[c]?.let { Math.round(it).toInt() } == n; Column(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (now) hue(c).copy(alpha = 0.32f) else Color.White.copy(alpha = 0.06f)).clickable(role = Role.RadioButton) { onRate(c, n) }.semantics { selected = now; contentDescription = "${c.title} $n of 5, ${ChakraEngine.toneWordFor(n.toDouble()).lowercase()}" }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size((6 + n * 2).dp).clip(CircleShape).background(hue(c).copy(alpha = 0.3f + 0.14f * n))); Text(ChakraEngine.toneWordFor(n.toDouble()), color = if (now) Color.White else SOFT, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp)) } } }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Write about it") { onWrite(c) }, verticalAlignment = Alignment.CenterVertically) { Text(ask(c), color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp, modifier = Modifier.weight(1f)); Text("  Write", color = GLOW, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
        } }
    }
}

/** The month's sky as a picture to share: stars, colours and flowers, and not one of your words. */
internal object Poster {
    const val W = 1080; const val H = 1920
    fun draw(pages: List<JournalPage>, days: Map<LocalDate, Felt>, m: YearMonth, zone: ZoneId, bold: Typeface, plain: Typeface): Bitmap { val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val stars = SkyMap.stars(pages, m, zone, days); val avg = Inner.month(days, m); val w = W.toFloat()
        CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(w, H.toFloat())) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF070A1E), Color(0xFF151A45), Color(0xFF2C2458), Color(0xFF0B0E22))))
            translate(0f, 330f) { sky(stars, m, null, 1.3f, stars.size.toFloat(), Size(w, 900f), ground = false) }
            val c = drawContext.canvas.nativeCanvas; fun text(t: String, y: Float, size: Float, f: Typeface, a: Int) = c.drawText(t, w / 2, y, Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = f; color = android.graphics.Color.argb(a, 255, 255, 255); textAlign = Paint.Align.CENTER })
            text(DateTimeFormatter.ofPattern("MMMM", Locale.US).format(m), 210f, 104f, bold, 255); text("${m.year}  \u00b7  ${stars.size} ${if (stars.size == 1) "star" else "stars"}", 282f, 40f, plain, 170)
            if (avg.isNotEmpty()) Inner.RISING.forEachIndexed { i, x -> flower(x, Offset(w * (0.11f + 0.13f * i), 1_470f), 62f, lit(avg[x])) }
            text("my month, as a sky", 1_760f, 36f, plain, 130)
        }; return b }
}
