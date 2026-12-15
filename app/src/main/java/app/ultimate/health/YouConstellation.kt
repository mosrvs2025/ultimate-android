package app.ultimate.health

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/** Which reflective curve the 7-day star chart traces. */
enum class ConstellationMode(
    val label: String,
    val darkColorArgb: Long,
    val lightColorArgb: Long,
) {
    Overall("Overall", 0xFF7CF4FF, 0xFF0F766E),
    Mental("Mental", 0xFF818CF8, 0xFF3730A3),
    Emotional("Emotional", 0xFFFB923C, 0xFFC2410C),
    Physical("Physical", 0xFFFBBF24, 0xFFB45309),
    Spiritual("Spiritual", 0xFFA78BFA, 0xFF6D28D9),
}

/** One day's plotted star in the 7-day weekly constellation. */
data class ConstellationStar(
    val day: Long,
    /** 0 = six days ago (leftmost), 6 = today (rightmost). */
    val dayIndex: Int,
    /** Short weekday label such as "Mon". */
    val dayLabel: String,
    /** Human-readable date such as "Tue, Mar 24". */
    val fullDateLabel: String,
    /** Reflective score for the active [ConstellationMode] in 1.0..5.0, or null if nothing logged for that mode/day. */
    val score: Double?,
    val mental: Double?,
    val emotional: Double?,
    val physical: Double?,
    val spiritual: Double?,
    val entryCount: Int,
    /** Normalized horizontal canvas position in 0..1. */
    val xFraction: Float,
    /** Normalized vertical canvas position in 0..1 (higher score -> smaller y / higher in sky). */
    val yFraction: Float,
    val isToday: Boolean,
    /** TalkBack-ready description for this day. */
    val a11yDescription: String,
)

/** Thin constellation filament linking two logged day indices. */
data class ConstellationLink(
    val fromIndex: Int,
    val toIndex: Int,
    /** True when one or more unlogged days sit between the two stars. */
    val bridgedGap: Boolean,
)

/**
 * Pure 7-day constellation layout, link builder, and twinkle math so tests can verify
 * star coordinates, unlogged days, a11y descriptions, and reduced-motion stillness on the JVM.
 */
object ConstellationEngine {
    const val DAYS = 7
    const val MIN_X = 0.09f
    const val MAX_X = 0.91f
    const val HIGH_Y = 0.18f
    const val LOW_Y = 0.78f
    const val EMPTY_Y = 0.74f
    const val STATIC_TWINKLE = 0.88f

    private val fullDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    /** Deterministic background dust stars (xFraction, yFraction, radiusScale) for the hand-inked sky. */
    val DUST_STARS: List<Triple<Float, Float, Float>> = listOf(
        Triple(0.06f, 0.14f, 0.9f), Triple(0.18f, 0.31f, 0.7f), Triple(0.27f, 0.11f, 1.0f),
        Triple(0.39f, 0.24f, 0.65f), Triple(0.47f, 0.10f, 0.85f), Triple(0.61f, 0.22f, 0.75f),
        Triple(0.73f, 0.12f, 1.0f), Triple(0.86f, 0.29f, 0.7f), Triple(0.94f, 0.16f, 0.85f),
        Triple(0.14f, 0.56f, 0.65f), Triple(0.31f, 0.63f, 0.8f), Triple(0.54f, 0.48f, 0.7f),
        Triple(0.69f, 0.59f, 0.75f), Triple(0.82f, 0.49f, 0.65f), Triple(0.93f, 0.68f, 0.7f),
        Triple(0.22f, 0.86f, 0.6f), Triple(0.45f, 0.88f, 0.75f), Triple(0.76f, 0.85f, 0.65f),
    )

    /** Builds the 7 stars from `today - 6` through `today` (oldest left -> today right). */
    fun buildWeek(
        entries: List<JournalEntry>,
        today: Long,
        mode: ConstellationMode = ConstellationMode.Overall,
        locale: Locale = Locale.getDefault(),
    ): List<ConstellationStar> {
        val startDay = today - (DAYS - 1)
        return (0 until DAYS).map { idx ->
            val day = startDay + idx
            val dayEntries = YouJournalMath.forDayChronological(entries, day)
            val mental = dayEntries.mapNotNull { it.mental?.coerceIn(1, 5)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val emotional = dayEntries.mapNotNull { it.emotional?.coerceIn(1, 5)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val physical = dayEntries.mapNotNull { it.physical?.coerceIn(1, 5)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val spiritual = dayEntries.mapNotNull { it.spiritual?.coerceIn(1, 5)?.toDouble() }.takeIf { it.isNotEmpty() }?.average()
            val overall = YouJournalMath.dayReflectiveScore(dayEntries, day)

            val score = when (mode) {
                ConstellationMode.Overall -> overall
                ConstellationMode.Mental -> mental
                ConstellationMode.Emotional -> emotional
                ConstellationMode.Physical -> physical
                ConstellationMode.Spiritual -> spiritual
            }

            val date = LocalDate.ofEpochDay(day)
            val shortLabel = date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            val fullDate = date.format(fullDateFmt)
            val isToday = day == today
            val xFrac = MIN_X + (idx.toFloat() / (DAYS - 1).toFloat()) * (MAX_X - MIN_X)
            val yFrac = if (score != null) {
                val norm = ((score.coerceIn(1.0, 5.0) - 1.0) / 4.0).toFloat()
                LOW_Y - norm * (LOW_Y - HIGH_Y)
            } else {
                EMPTY_Y
            }

            val dayPrefix = if (isToday) "Today, $fullDate" else fullDate
            val a11y = if (score != null) {
                val countWord = if (dayEntries.size == 1) "1 check-in" else "${dayEntries.size} check-ins"
                "$dayPrefix: ${mode.label.lowercase()} ${YouJournalMath.formatScore(score)} of 5, ${ChakraEngine.toneWordFor(score)}, $countWord"
            } else if (dayEntries.isNotEmpty()) {
                "$dayPrefix: no ${mode.label.lowercase()} rating logged"
            } else {
                "$dayPrefix: no check-in logged"
            }

            ConstellationStar(
                day = day,
                dayIndex = idx,
                dayLabel = shortLabel,
                fullDateLabel = fullDate,
                score = score,
                mental = mental,
                emotional = emotional,
                physical = physical,
                spiritual = spiritual,
                entryCount = dayEntries.size,
                xFraction = xFrac,
                yFraction = yFrac,
                isToday = isToday,
                a11yDescription = a11y,
            )
        }
    }

    /** Connects consecutive logged stars with thin constellation filaments. */
    fun links(stars: List<ConstellationStar>): List<ConstellationLink> {
        val logged = stars.filter { it.score != null }
        if (logged.size < 2) return emptyList()
        return (0 until logged.lastIndex).map { i ->
            val a = logged[i].dayIndex
            val b = logged[i + 1].dayIndex
            ConstellationLink(fromIndex = a, toIndex = b, bridgedGap = (b - a) > 1)
        }
    }

    /** Gentle staggered twinkle intensity in `0.68f..1.0f`; frozen at [STATIC_TWINKLE] under reduced motion. */
    fun twinkle(starIndex: Int, elapsedMs: Long, reducedMotion: Boolean): Float {
        if (reducedMotion) return STATIC_TWINKLE
        val periodMs = 3_700.0 + (starIndex % 7) * 530.0
        val phase = starIndex * 1.17
        val wave = 0.5 * (1.0 + sin(2.0 * PI * (elapsedMs / periodMs) + phase))
        return (0.68 + wave * 0.32).toFloat().coerceIn(0.68f, 1f)
    }
}

internal fun constellationModeColor(mode: ConstellationMode, look: LookTokens): Color =
    Color(if (look.light) mode.lightColorArgb else mode.darkColorArgb)

/**
 * Weekly constellation view: plots the last 7 days' check-ins as stars linked with thin constellation lines,
 * day labels, per-day TalkBack descriptions, faint empty points for unlogged days, and a gentle twinkle that
 * holds completely still under reduced motion.
 */
@Composable
internal fun YouConstellationView(
    entries: List<JournalEntry>,
    today: Long,
    onOpenChakras: () -> Unit,
    onBackToToday: () -> Unit,
    modifier: Modifier = Modifier,
    initialMode: ConstellationMode = ConstellationMode.Overall,
    animationTimeMsOverride: Long? = null,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val tick = rememberLightTick()
    val liveElapsedMs by rememberHudFrameClock(active = animationTimeMsOverride == null, motion = motion)
    val effectiveReducedMotion = !motion && animationTimeMsOverride == null

    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    val stars = remember(entries, today, mode) { ConstellationEngine.buildWeek(entries, today, mode) }
    val links = remember(stars) { ConstellationEngine.links(stars) }
    var selectedDay by remember(today) {
        mutableStateOf(stars.lastOrNull { it.score != null }?.day ?: today)
    }
    val selectedStar = stars.firstOrNull { it.day == selectedDay } ?: stars.last()
    val selectedDayEntries = remember(entries, selectedStar.day) {
        YouJournalMath.forDayNewestFirst(entries, selectedStar.day)
    }

    val accent = constellationModeColor(mode, look)
    val cardBg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val skyBg = if (look.light) Color(0xFFF3ECE0) else Color(0xFF060C15)
    val cardBorder = look.grid.copy(alpha = if (look.light) 0.55f else 0.7f)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(BorderStroke(1.dp, cardBorder), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Seven-day sky",
                        color = look.fg,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = look.face,
                    )
                    val litCount = stars.count { it.score != null }
                    Text(
                        if (litCount > 0) "$litCount of 7 nights lit · tap a star to inspect" else "Log check-ins to light your weekly constellation.",
                        color = look.dim,
                        fontSize = 12.sp,
                        fontFamily = look.face,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(look.fg.copy(alpha = 0.08f))
                        .border(BorderStroke(1.dp, look.grid.copy(alpha = 0.45f)), RoundedCornerShape(14.dp))
                        .clickable(onClickLabel = "Open Chakra view") { tick(); onOpenChakras() }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                ) {
                    Text("Chakras", color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(look.pulse.copy(alpha = 0.14f))
                        .clickable(onClickLabel = "Return to Today") { tick(); onBackToToday() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Today", color = look.pulse, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                }
            }

            // Mode filter chips (Overall / Mental / Emotional / Physical / Spiritual)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ConstellationMode.entries.forEach { m ->
                    val active = m == mode
                    val c = constellationModeColor(m, look)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) c.copy(alpha = if (look.light) 0.18f else 0.24f) else look.fg.copy(alpha = 0.05f))
                            .border(
                                BorderStroke(1.dp, if (active) c.copy(alpha = 0.8f) else look.grid.copy(alpha = 0.45f)),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable(role = Role.RadioButton, onClickLabel = "Show ${m.label} constellation") {
                                tick()
                                mode = m
                            }
                            .semantics { selected = active }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            m.label,
                            color = if (active) c else look.dim,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = look.face,
                        )
                    }
                }
            }

            // Hand-inked celestial star chart
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(skyBg)
                    .border(BorderStroke(1.dp, look.grid.copy(alpha = 0.55f)), RoundedCornerShape(18.dp)),
            ) {
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(228.dp)
                        .semantics {
                            contentDescription = "Weekly constellation chart for ${mode.label}, showing the last 7 days as stars."
                        }
                        .pointerInput(stars) {
                            detectTapGestures { tap ->
                                val nearest = stars.minByOrNull { s ->
                                    val sx = size.width * s.xFraction
                                    val sy = size.height * s.yFraction
                                    hypot(tap.x - sx, tap.y - sy)
                                }
                                if (nearest != null) {
                                    tick()
                                    selectedDay = nearest.day
                                }
                            }
                        },
                ) {
                    drawConstellationSky(
                        stars = stars,
                        links = links,
                        selectedDay = selectedStar.day,
                        accent = accent,
                        look = look,
                        elapsedMs = animationTimeMsOverride ?: liveElapsedMs,
                        reducedMotion = effectiveReducedMotion,
                    )
                }
            }

            // Accessible day label axis (one interactive cell per day with full TalkBack description)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                stars.forEach { star ->
                    val isSelected = star.day == selectedStar.day
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) accent.copy(alpha = if (look.light) 0.14f else 0.18f) else Color.Transparent)
                            .border(
                                BorderStroke(1.dp, if (isSelected) accent.copy(alpha = 0.65f) else Color.Transparent),
                                RoundedCornerShape(10.dp),
                            )
                            .clickable(role = Role.Button, onClickLabel = "Inspect ${star.fullDateLabel}") {
                                tick()
                                selectedDay = star.day
                            }
                            .semantics {
                                contentDescription = star.a11yDescription
                                selected = isSelected
                            }
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (star.isToday) "Now" else star.dayLabel,
                            color = if (isSelected) accent else if (star.score != null) look.fg else look.dim,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected || star.isToday) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = look.face,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        Text(
                            star.score?.let { YouJournalMath.formatScore(it) } ?: "·",
                            color = if (star.score != null) accent else look.dim.copy(alpha = 0.65f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Selected day details panel
            ConstellationDayDetail(
                star = selectedStar,
                mode = mode,
                dayEntries = selectedDayEntries,
                accent = accent,
                look = look,
            )

            Text(
                "Seven days of reflective check-ins, linked like stars. Days without check-ins remain faint open points.",
                color = look.dim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = look.face,
            )
        }
    }
}

private fun DrawScope.drawConstellationSky(
    stars: List<ConstellationStar>,
    links: List<ConstellationLink>,
    selectedDay: Long,
    accent: Color,
    look: LookTokens,
    elapsedMs: Long,
    reducedMotion: Boolean,
) {
    val w = size.width
    val h = size.height
    val grid = look.grid.copy(alpha = if (look.light) 0.45f else 0.40f)
    val fineDash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx()), 0f)
    val bridgeDash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx()), 0f)

    // Subtle hand-inked astrolabe arc in the sky
    val arcR = minOf(w * 0.46f, h * 0.92f)
    drawArc(
        color = grid.copy(alpha = grid.alpha * 0.55f),
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(w * 0.5f - arcR, h * 0.12f),
        size = Size(arcR * 2f, arcR * 1.45f),
        style = Stroke(width = 0.8.dp.toPx(), pathEffect = fineDash),
    )

    // Horizontal score altitude guide lines (level 5, level 3, level 1)
    for (lvl in listOf(1.0, 3.0, 5.0)) {
        val norm = ((lvl - 1.0) / 4.0).toFloat()
        val y = h * (ConstellationEngine.LOW_Y - norm * (ConstellationEngine.LOW_Y - ConstellationEngine.HIGH_Y))
        drawLine(
            color = grid.copy(alpha = grid.alpha * 0.55f),
            start = Offset(w * 0.04f, y),
            end = Offset(w * 0.96f, y),
            strokeWidth = 0.75.dp.toPx(),
            pathEffect = fineDash,
        )
    }

    // Vertical day meridian guide lines
    stars.forEach { s ->
        val sx = w * s.xFraction
        drawLine(
            color = grid.copy(alpha = grid.alpha * 0.30f),
            start = Offset(sx, h * 0.08f),
            end = Offset(sx, h * 0.92f),
            strokeWidth = 0.7.dp.toPx(),
        )
    }

    // Subtle seeded dust stars
    val dustBase = if (look.light) look.fg.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.32f)
    ConstellationEngine.DUST_STARS.forEachIndexed { idx, (dx, dy, rScale) ->
        val tw = ConstellationEngine.twinkle(idx + 11, elapsedMs, reducedMotion)
        drawCircle(
            color = dustBase.copy(alpha = dustBase.alpha * tw),
            radius = (1.1f * rScale).dp.toPx(),
            center = Offset(w * dx, h * dy),
        )
    }

    // Constellation filament links between logged days
    links.forEach { link ->
        val a = stars[link.fromIndex]
        val b = stars[link.toIndex]
        val p1 = Offset(w * a.xFraction, h * a.yFraction)
        val p2 = Offset(w * b.xFraction, h * b.yFraction)
        // Soft atmospheric outer glow along solid filaments
        if (!link.bridgedGap) {
            drawLine(
                color = accent.copy(alpha = if (look.light) 0.14f else 0.22f),
                start = p1,
                end = p2,
                strokeWidth = 4.5.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawLine(
            color = accent.copy(alpha = if (link.bridgedGap) 0.42f else 0.82f),
            start = p1,
            end = p2,
            strokeWidth = if (link.bridgedGap) 1.0.dp.toPx() else 1.4.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = if (link.bridgedGap) bridgeDash else null,
        )
    }

    // Day stars (radiant 4-point star flares when logged, faint hollow points when empty)
    stars.forEach { star ->
        val cx = w * star.xFraction
        val cy = h * star.yFraction
        val isSelected = star.day == selectedDay
        val tw = ConstellationEngine.twinkle(star.dayIndex, elapsedMs, reducedMotion)

        if (star.score != null) {
            val norm = ((star.score.coerceIn(1.0, 5.0) - 1.0) / 4.0).toFloat()
            val coreR = (4.2f + norm * 3.0f).dp.toPx()
            val haloR = coreR * (2.6f + norm * 1.1f) * (0.92f + tw * 0.12f)

            // Radial starlight bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = (0.50f * tw).coerceIn(0.18f, 0.58f)),
                        accent.copy(alpha = (0.14f * tw).coerceIn(0.04f, 0.20f)),
                        Color.Transparent,
                    ),
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )

            // Crisp 4-point celestial star flare
            val flareR = coreR * (1.85f + tw * 0.25f)
            val waistR = coreR * 0.34f
            val flare = Path().apply {
                moveTo(cx, cy - flareR)
                lineTo(cx + waistR, cy - waistR)
                lineTo(cx + flareR, cy)
                lineTo(cx + waistR, cy + waistR)
                lineTo(cx, cy + flareR)
                lineTo(cx - waistR, cy + waistR)
                lineTo(cx - flareR, cy)
                lineTo(cx - waistR, cy - waistR)
                close()
            }
            drawPath(flare, color = accent.copy(alpha = (0.78f * tw).coerceIn(0.45f, 0.96f)))

            // Bright white/ink core pinpoint
            drawCircle(
                color = if (look.light) Color.White else Color(0xFFF6FDFF),
                radius = coreR * 0.48f,
                center = Offset(cx, cy),
            )

            // Today outer precision compass ring
            if (star.isToday) {
                drawCircle(
                    color = accent.copy(alpha = 0.65f),
                    radius = coreR + 6.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.0.dp.toPx(), pathEffect = fineDash),
                )
            }
        } else {
            // Faint empty point for days with no check-in
            drawCircle(
                color = look.dim.copy(alpha = 0.45f),
                radius = 4.0.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.1.dp.toPx(), pathEffect = bridgeDash),
            )
            drawCircle(
                color = look.dim.copy(alpha = 0.22f),
                radius = 1.4.dp.toPx(),
                center = Offset(cx, cy),
            )
        }

        // Selected day ring
        if (isSelected) {
            drawCircle(
                color = look.fg.copy(alpha = 0.85f),
                radius = 13.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.3.dp.toPx()),
            )
        }
    }
}

@Composable
private fun ConstellationDayDetail(
    star: ConstellationStar,
    mode: ConstellationMode,
    dayEntries: List<JournalEntry>,
    accent: Color,
    look: LookTokens,
) {
    val bg = if (look.light) Color(0xFFF6F1E6) else Color(0xFF131E2C)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.42f)), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (star.isToday) "Today · ${star.fullDateLabel}" else star.fullDateLabel,
                color = look.fg,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
                modifier = Modifier.weight(1f),
            )
            Text(
                star.score?.let { "${YouJournalMath.formatScore(it)}/5 · ${ChakraEngine.toneWordFor(it)}" } ?: "Quiet sky",
                color = if (star.score != null) accent else look.dim,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
            )
        }
        val dialLine = listOfNotNull(
            star.mental?.let { "Mental ${YouJournalMath.formatScore(it)}" },
            star.emotional?.let { "Emotional ${YouJournalMath.formatScore(it)}" },
            star.physical?.let { "Physical ${YouJournalMath.formatScore(it)}" },
            star.spiritual?.let { "Spiritual ${YouJournalMath.formatScore(it)}" },
        ).joinToString(" · ")
        if (dialLine.isNotEmpty()) {
            Text(dialLine, color = look.dim, fontSize = 12.sp, fontFamily = look.face)
        } else if (star.entryCount == 0) {
            Text(
                "No check-in logged on this day.",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
        } else {
            Text(
                "No ${mode.label.lowercase()} dial logged on this day (${star.entryCount} ${if (star.entryCount == 1) "entry" else "entries"}).",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
            )
        }
        val tags = dayEntries.flatMap { listOfNotNull(it.feeling, it.practice) }.distinct().take(4)
        if (tags.isNotEmpty()) {
            Text(tags.joinToString(" · "), color = look.fg.copy(alpha = 0.85f), fontSize = 12.sp, fontFamily = look.face)
        }
    }
}
