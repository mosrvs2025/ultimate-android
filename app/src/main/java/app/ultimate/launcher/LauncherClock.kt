package app.ultimate.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberWallClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** What the clock part of the home screen shows, laid out the way the look asks for. */
internal object ClockText {
    /** "14:05" or "2:05", in the style asked for. */
    fun time(nowMs: Long, style: ClockStyle, system24: Boolean, locale: Locale = Locale.getDefault(), tz: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
        val h24 = when (style) { ClockStyle.H24 -> true; ClockStyle.H12 -> false; ClockStyle.System -> system24 }
        return SimpleDateFormat(if (h24) "HH:mm" else "h:mm", locale).apply { timeZone = tz }.format(Date(nowMs))
    }

    fun format(pattern: String, nowMs: Long, locale: Locale = Locale.getDefault(), tz: java.util.TimeZone = java.util.TimeZone.getDefault()): String =
        SimpleDateFormat(pattern, locale).apply { timeZone = tz }.format(Date(nowMs))
}

/** The Pulse clock's time on a redraw: the system clock, never earlier than the minute [now] that the big digits show. */
internal object PulseTime {
    fun live(now: Long, wall: Long = System.currentTimeMillis()): Long = maxOf(wall, now)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClockBlock(onOpenUltimate: () -> Unit, settings: LauncherSettings, entry: Boolean = true, /** Another moment to show, while the clock is slid through the day. */ ride: (() -> Long)? = null) {
    val th = LocalLauncherTheme.current
    val look = LocalLook.current
    val system24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    // The real time, re-read at each minute, on date/time/zone changes and whenever home comes back (never counted from when home opened).
    val wall by rememberWallClock()
    val now = ride?.invoke() ?: wall
    val time = ClockText.time(now, settings.clock, system24)
    val family = look.face
    when (settings.clockLayout) {
        ClockLayout.Day -> {
            val day = ClockText.format("EEE", now).uppercase().take(3)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(day, style = TextStyle(brush = Brush.linearGradient(listOf(look.fg, th.a, th.b)), fontSize = 64.sp, fontWeight = FontWeight.Thin, letterSpacing = 10.sp, fontFamily = family))
            }
            Text(LauncherMath.clockLine(now, settings.clock, settings.showDate, system24), color = look.fg.copy(alpha = 0.75f), fontSize = 16.sp, letterSpacing = 1.sp, fontFamily = family)
        }
        ClockLayout.Digital -> {
            val big = TextStyle(color = look.fg, fontSize = 76.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = 2.sp, fontFamily = family, fontFeatureSettings = "tnum")
            // Rolling every digit would lag behind a finger.
            if (ride != null) Text(time, style = big) else RollingTime(time, big)
            if (settings.showDate) Text(ClockText.format("EEEE, d MMMM", now), color = look.dim, fontSize = 16.sp, letterSpacing = 0.5.sp, fontFamily = family)
        }
        ClockLayout.Terminal -> {
            Text("ultimate@phone:~\$ date", color = th.a, fontSize = 13.sp, fontFamily = family)
            Text(time, color = look.fg, fontSize = 32.sp, fontFamily = family)
            if (settings.showDate) Text(ClockText.format("EEE d MMM yyyy", now), color = look.dim, fontSize = 15.sp, fontFamily = family)
            Text("ultimate@phone:~\$ ▌", color = th.a, fontSize = 13.sp, fontFamily = family)
        }
        ClockLayout.Editorial -> {
            Text(ClockText.format("EEEE", now).uppercase(), color = look.dim, fontSize = 12.sp, letterSpacing = 4.sp, fontFamily = family)
            Text(ClockText.format("d", now), color = look.fg, fontSize = 92.sp, fontWeight = FontWeight.Light, fontFamily = family)
            Text(ClockText.format("MMMM yyyy", now) + "  ·  " + time, color = look.fg.copy(alpha = 0.8f), fontSize = 16.sp, fontStyle = FontStyle.Italic, fontFamily = family)
            Box(Modifier.padding(top = 10.dp).width(44.dp).height(2.dp).background(th.a))
        }
        ClockLayout.Pulse -> {
            val motion = motionOn()
            // The frame clock only says when to redraw: it stops while the screen is off or home is behind another app, so the time
            // itself always comes from the system clock (counting from when home opened left the date and seconds days behind).
            val frameMs by rememberHudFrameClock(active = true, motion = motion)
            val liveMs = if (ride != null) now else if (motion) frameMs.let { PulseTime.live(now) } else now
            val seconds = ((liveMs % 60_000L) / 1000f).coerceIn(0f, 59.999f)
            val sweep = ((seconds / 60f) * 360f).coerceAtLeast(18f)
            val secText = "%02d".format(Locale.US, seconds.toInt())
            val dateText = ClockText.format("EEE · d MMM", liveMs).uppercase()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = if (settings.showDate) "$time, $secText seconds, $dateText" else "$time, $secText seconds"
                },
            ) {
                RollingTime(
                    time,
                    style = TextStyle(
                        color = look.fg,
                        fontSize = 68.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = 2.sp,
                        fontFamily = family,
                        fontFeatureSettings = "tnum",
                    ),
                )
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.size(48.dp).drawWithCache {
                        val strokePx = 1.5.dp.toPx()
                        val glowPx = 4.5.dp.toPx()
                        val pad = glowPx
                        val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
                        val topLeft = Offset(pad, pad)
                        val radius = arcSize.minDimension / 2f
                        onDrawBehind {
                            drawArc(look.grid, 0f, 360f, false, topLeft, arcSize, style = Stroke(1.dp.toPx()))
                            drawArc(look.glow, -90f, sweep, false, topLeft, arcSize, style = Stroke(glowPx, cap = StrokeCap.Round))
                            drawArc(look.pulse, -90f, sweep, false, topLeft, arcSize, style = Stroke(strokePx, cap = StrokeCap.Round))
                            val rad = Math.toRadians((-90f + sweep).toDouble())
                            val tip = Offset(center.x + radius * cos(rad).toFloat(), center.y + radius * sin(rad).toFloat())
                            drawCircle(look.pulse, 2.2.dp.toPx(), tip)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        secText,
                        style = TextStyle(color = look.dim, fontSize = 12.sp, fontFamily = family, fontFeatureSettings = "tnum"),
                    )
                }
            }
            // Thin luminous hairline below the clock.
            Row(Modifier.padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(42.dp).height(1.dp).background(look.pulse.copy(alpha = 0.85f)))
                Box(Modifier.width(120.dp).height(1.dp).background(look.grid))
            }
            if (settings.showDate) {
                Text(dateText, color = look.dim, fontSize = 12.sp, letterSpacing = 2.5.sp, fontFamily = family)
            }
        }
        ClockLayout.Hidden -> Unit
    }
    // A quiet way into Ultimate itself (in the dock's search bar instead, when the dock is on).
    if (entry) Row(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = onOpenUltimate).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(Brush.linearGradient(listOf(th.a, th.b)), CircleShape))
        Spacer(Modifier.width(8.dp))
        Text("Ultimate", color = look.dim, fontSize = 13.sp, fontFamily = family)
    }
}
