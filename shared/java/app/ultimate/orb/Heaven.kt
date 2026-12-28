package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** The sun by day and the moon by night. [sun] 1 by day, 0 at night; [low] 1 while it rises or sets; [phase] of the moon, 0 new, 0.5 full. */
data class Heaven(val sun: Float, val low: Float, val phase: Float) {
    companion object {
        private const val MONTH = 29.530588853
        /** The time of day by the season, for the middle of the north; it doesn't know where you are, so it is about right and not to the minute. The moon's phase is the real one. */
        fun at(z: ZonedDateTime): Heaven {
            val tilt = -23.44 * cos(2 * PI * (z.dayOfYear + 10) / 365.25) * PI / 180
            val half = acos((-tan(37 * PI / 180) * tan(tilt)).coerceIn(-1.0, 1.0)) * 720 / PI
            val noon = 725 + z.zone.rules.getDaylightSavings(z.toInstant()).toMinutes(); val m = z.hour * 60 + z.minute
            // Minutes the sun has been up, or before zero, still is down.
            val up = (half - abs(m - noon)).toFloat()
            val days = (z.toEpochSecond() - 947182440L) / 86400.0
            return Heaven(((up + 25f) / 50f).coerceIn(0f, 1f), (1f - abs(up - 10f) / 70f).coerceIn(0f, 1f), (((days / MONTH) % 1 + 1) % 1).toFloat())
        }
    }
}

private val DAY = Color(0xFFFFD54A) to Color(0xFFFF9A2E); private val DUSK = Color(0xFFFF8A5C) to Color(0xFFE0447A); private val MOON = Color(0xFFF3F1E4) to Color(0xFFA9B2CC)

/** Its light: rays by day, a soft shine and three stars at night. [turn] is how far the rays have gone round, in degrees. */
internal fun DrawScope.heavenLight(h: Heaven, d: Float, c: Offset, turn: Float) {
    val ink = lerp(MOON.first, lerp(DAY.first, DUSK.first, h.low), h.sun)
    drawCircle(Brush.radialGradient(0.74f to ink.copy(alpha = 0.55f), 1f to Color.Transparent, center = c, radius = d * 0.6f), d * 0.6f, c)
    if (h.sun > 0.02f) for (k in 0 until 12) { val a = (k * 30f + turn) * PI.toFloat() / 180f; val far = d * (0.49f + (if (k % 2 == 0) 0.075f else 0.045f) * h.sun)
        drawLine(ink, c + Offset(cos(a), sin(a)) * (d * 0.49f), c + Offset(cos(a), sin(a)) * far, d * 0.04f, StrokeCap.Round, alpha = h.sun) }
    if (h.sun < 0.98f) for ((x, y, r) in listOf(Triple(-0.47f, -0.33f, 0.045f), Triple(0.5f, -0.22f, 0.032f), Triple(0.43f, 0.4f, 0.038f))) drawPath(Bits.star(c + Offset(x * d, y * d), r * d), Color.White, alpha = 0.9f * (1f - h.sun))
}

/** The ball itself: warm by day, and at night the moon with its craters, as much of it lit as there really is. */
internal fun DrawScope.heavenBall(h: Heaven, d: Float, c: Offset, shine: Offset) {
    val r = d * 0.47f; val warm = lerp(DAY.first, DUSK.first, h.low) to lerp(DAY.second, DUSK.second, h.low)
    drawCircle(Brush.linearGradient(listOf(lerp(MOON.first, warm.first, h.sun), lerp(MOON.second, warm.second, h.sun)), c - Offset(r, r), c + Offset(r, r)), r, c)
    val night = 1f - h.sun
    if (night > 0.02f) clipPath(Path().apply { addOval(Rect(c, r)) }) {
        for ((x, y, s) in listOf(Triple(-0.27f, -0.25f, 0.085f), Triple(0.3f, 0.24f, 0.1f), Triple(0.24f, -0.3f, 0.05f), Triple(-0.33f, 0.2f, 0.06f), Triple(-0.05f, 0.38f, 0.055f))) { val at = c + Offset(x * d, y * d) + shine * 0.4f
            drawCircle(Color(0xFF8790AD), s * d, at, alpha = 0.5f * night); drawCircle(Color(0xFFD9DCE6), s * d * 0.78f, at + Offset(s * d * 0.16f, s * d * 0.16f), alpha = 0.55f * night) }
        scale(if (h.phase > 0.5f) -1f else 1f, 1f, c) { drawPath(shade(h.phase, r * 1.02f, c), Color(0xFF1A2140), alpha = 0.55f * night) }
    }
    drawCircle(Color.White.copy(alpha = 0.10f + 0.18f * h.sun), d * 0.12f, c + shine + Offset(-d * 0.2f, -d * 0.25f))
}

/** The dark part, on the left as while it grows; the other half of the month it is turned over. */
private fun shade(phase: Float, r: Float, c: Offset) = Path().apply {
    val w = r * cos(2 * PI.toFloat() * phase); moveTo(c.x, c.y - r); arcTo(Rect(c, r), -90f, -180f, false)
    val e = abs(w).coerceAtLeast(0.01f); arcTo(Rect(c - Offset(e, r), Size(2 * e, 2 * r)), 90f, if (w > 0) -180f else 180f, false); close()
}
