package app.ultimate.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.ultimate.core.motionOn
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.hypot
import kotlin.math.sin

/** The colour of a mood, rough to great. Without one it is plain starlight. */
internal val MOOD = listOf(Color(0xFFFF6B7D), Color(0xFFFFA25C), Color(0xFFFFE08A), Color(0xFF8FE8B0), Color(0xFF7FD6FF))
internal fun mood(m: Int?) = MOOD.getOrNull((m ?: 0) - 1) ?: Color(0xFFDDE3FF)

/** A day you wrote on, as a star. [x] and [y] go from 0 to 1, [big] by how much you wrote. */
internal data class Star(val day: Int, val x: Float, val y: Float, val mood: Int, val big: Float)

internal object SkyMap {
    /** Across by the day, up by how the day felt. Days without a mood float in the middle, a little apart so they aren't in a row. The edges stay free for the words there. */
    fun stars(all: List<JournalPage>, m: YearMonth, zone: ZoneId): List<Star> { val n = m.lengthOfMonth(); val felt = Journal.month(all, m, zone); val words = all.filter { YearMonth.from(it.day(zone)) == m }.groupBy { it.day(zone).dayOfMonth }.mapValues { (_, l) -> l.sumOf { it.text.length + it.photos.size * 200 } }
        return felt.entries.sortedBy { it.key }.map { (d, f) -> val sway = sin(d * 2.4 + m.monthValue).toFloat() * 0.05f; Star(d, 0.05f + 0.9f * (d - 0.5f) / n, if (f == 0) 0.5f + sway * 2 else 0.74f - (f - 1) * 0.125f + sway * 0.7f, f, (words[d]!! / 900f).coerceIn(0f, 1f)) } }
    /** The star nearest to a touch, if one is near enough. */
    fun near(s: List<Star>, at: Offset, w: Float, h: Float, reach: Float): Star? = s.minByOrNull { hypot(it.x * w - at.x, it.y * h - at.y) }?.takeIf { hypot(it.x * w - at.x, it.y * h - at.y) <= reach }
}

/** The month as a night sky: every day you wrote is a star, higher when it was better, and together they make that month's constellation. A day you didn't write is only dark. */
@Composable
internal fun MonthSky(all: List<JournalPage>, m: YearMonth, picked: LocalDate?, zone: ZoneId, live: Boolean, modifier: Modifier = Modifier, onDay: (LocalDate?) -> Unit) {
    val stars = remember(all, m, zone) { SkyMap.stars(all, m, zone) }; val now by rememberUpdatedState(stars); val pick by rememberUpdatedState(picked); val tell by rememberUpdatedState(onDay)
    val move = live && motionOn(); var s by remember { mutableFloatStateOf(0f) }; val drawn = remember(m) { androidx.compose.animation.core.Animatable(if (move) 0f else 1f) }
    LaunchedEffect(m, move) { if (move) drawn.animateTo(1f, androidx.compose.animation.core.tween(900)) else drawn.snapTo(1f) }
    // Twelve steps a second are enough for twinkling, and spare the battery.
    if (move) LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(80); s += 0.08f } }
    val told = if (stars.isEmpty()) "No pages this month" else "${stars.size} ${if (stars.size == 1) "day" else "days"} written this month"
    Box(modifier.semantics { contentDescription = told }.pointerInput(m) { detectTapGestures { p -> val st = SkyMap.near(now, p, size.width.toFloat(), size.height.toFloat(), 30.dp.toPx()); val d = st?.let { m.atDay(it.day) }; tell(d.takeIf { it != pick }) } }) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height; val u = 1.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color(0xFF070A1E), Color(0xFF151A45), Color(0xFF2C2458))))
            // A little milky way, tinted by the month you had.
            val felt = stars.filter { it.mood > 0 }; val tint = if (felt.isEmpty()) Color(0xFF6B7BFF) else felt.map { mood(it.mood) }.reduce { a, b -> lerp(a, b, 0.5f) }
            repeat(4) { i -> val c = Offset(w * (0.1f + 0.27f * i), h * (0.62f - 0.13f * i)); drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = 0.10f), Color.Transparent), c, h * 0.62f), h * 0.62f, c) }
            fun r(i: Int, k: Int) = sin(i * 12.9898 + k * 78.233 + m.monthValue).let { x -> val v = x * 43758.5453; (v - kotlin.math.floor(v)).toFloat() }
            repeat(90) { i -> drawCircle(Color.White.copy(alpha = (0.12f + 0.3f * r(i, 1)) * (0.75f + 0.25f * sin(s * (0.5f + r(i, 2)) + i))), u * (0.4f + 0.7f * r(i, 3)), Offset(w * r(i, 4), h * r(i, 5))) }
            val part = drawn.value * stars.size
            stars.zipWithNext().forEachIndexed { i, (a, b) -> val t = (part - i - 1).coerceIn(0f, 1f); if (t > 0f) { val p = Offset(a.x * w, a.y * h); val q = Offset(b.x * w, b.y * h); drawLine(Brush.linearGradient(listOf(mood(a.mood).copy(alpha = 0.45f), mood(b.mood).copy(alpha = 0.45f)), p, q), p, p + (q - p) * t, u * 1.2f, StrokeCap.Round) } }
            stars.forEachIndexed { i, x -> val t = (part - i).coerceIn(0f, 1f); if (t <= 0f) return@forEachIndexed; val c = mood(x.mood); val p = Offset(x.x * w, x.y * h); val on = picked?.let { YearMonth.from(it) == m && it.dayOfMonth == x.day } == true
                val z = u * (2.6f + 2.6f * x.big) * t * (if (on) 1.5f else 1f) * (1f + 0.08f * sin(s * 1.7f + i)); drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f), Color.Transparent), p, z * 4.5f), z * 4.5f, p); drawCircle(lerp(c, Color.White, 0.55f), z, p)
                if (on) drawCircle(Color.White.copy(alpha = 0.8f), z * 2.2f, p, style = androidx.compose.ui.graphics.drawscope.Stroke(u * 1.2f)) }
        }
    }
}
