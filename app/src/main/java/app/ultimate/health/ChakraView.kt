package app.ultimate.health

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.PulseTempo
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal fun chakraColor(center: ChakraCenter, look: LookTokens): Color =
    Color(if (look.light) center.lightColorArgb else center.darkColorArgb)

/**
 * Calm slow breathing wave (one full breath every 6 seconds = 10 breaths/min) for the seven chakra lights.
 * Holds completely still at [PulseTempo.STATIC_LEVEL] whenever reduced motion is enabled.
 */
internal fun chakraBreathPhase(elapsedMs: Long, reducedMotion: Boolean): Float {
    if (reducedMotion) return PulseTempo.STATIC_LEVEL
    val cycles = elapsedMs / 6_000.0
    return (0.5 * (1.0 - cos(2.0 * PI * cycles))).toFloat().coerceIn(0f, 1f)
}

/**
 * Chakra day view: a fine hand-inked Compose Canvas silhouette with a vertical column of seven glowing
 * lights (Crown to Root), distinct geometric glyphs inside every center, slow breathing pulse that holds
 * still under reduced motion, and one-tap direct 1-5 rating for anyone who reflects in chakras.
 *
 * Strictly reflective: clinical Health Connect numbers are never shown or mixed here.
 */
@Composable
internal fun ChakraDayView(
    readings: List<ChakraReading>,
    onRateChakra: (ChakraCenter, Int) -> Unit,
    onBackToToday: () -> Unit,
    modifier: Modifier = Modifier,
    initialSelected: ChakraCenter? = null,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val tick = rememberLightTick()
    val elapsedMs by rememberHudFrameClock(active = true, motion = motion)
    val breath = chakraBreathPhase(elapsedMs, reducedMotion = !motion)
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }

    val cardBg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val cardBorder = look.grid.copy(alpha = if (look.light) 0.55f else 0.7f)
    val selectedReading = selected?.let { sel -> readings.firstOrNull { it.center == sel } }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Ink figure + vertical 7-light spine card
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(cardBg)
                .border(BorderStroke(1.dp, cardBorder), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Seven centers · Today",
                        color = look.fg,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = look.face,
                    )
                    Text(
                        "Tap a light to rate it from 1 to 5.",
                        color = look.dim,
                        fontSize = 12.sp,
                        fontFamily = look.face,
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(look.pulse.copy(alpha = 0.14f))
                        .clickable(onClickLabel = "Return to Today dials") { tick(); onBackToToday() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Dials", color = look.pulse, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                }
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 340.dp
                if (compact) {
                    // Fold cover screen: ink figure centered above the compact ledger
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChakraInkFigureCanvas(
                            readings = readings,
                            selected = selected,
                            breath = breath,
                            look = look,
                            onSelect = { c -> tick(); selected = if (selected == c) null else c },
                            modifier = Modifier.fillMaxWidth().height(276.dp),
                        )
                        ChakraCompactLegend(
                            readings = readings,
                            selected = selected,
                            look = look,
                            onSelect = { c -> tick(); selected = if (selected == c) null else c },
                        )
                    }
                } else {
                    // Standard phone width: hand-inked figure on left, seven labeled centers aligned on right
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChakraInkFigureCanvas(
                            readings = readings,
                            selected = selected,
                            breath = breath,
                            look = look,
                            onSelect = { c -> tick(); selected = if (selected == c) null else c },
                            modifier = Modifier.weight(0.95f).height(316.dp),
                        )
                        Column(
                            Modifier.weight(1.05f),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            readings.forEach { r ->
                                ChakraLedgerRow(
                                    reading = r,
                                    isSelected = selected == r.center,
                                    look = look,
                                    onClick = { tick(); selected = if (selected == r.center) null else r.center },
                                )
                            }
                        }
                    }
                }
            }

            // Direct 1-5 rating tray when a center is tapped
            if (selectedReading != null) {
                ChakraDirectRatePanel(
                    reading = selectedReading,
                    look = look,
                    onRate = { level ->
                        tick()
                        onRateChakra(selectedReading.center, level)
                    },
                    onClose = { selected = null },
                )
            }

            Text(
                "A personal reflection lens lit by your check-ins and direct ratings — never a medical measure or diagnosis.",
                color = look.dim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                fontFamily = look.face,
            )
        }
    }
}

@Composable
private fun ChakraInkFigureCanvas(
    readings: List<ChakraReading>,
    selected: ChakraCenter?,
    breath: Float,
    look: LookTokens,
    onSelect: (ChakraCenter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inkColor = look.fg.copy(alpha = if (look.light) 0.78f else 0.72f)
    val guideColor = look.grid.copy(alpha = if (look.light) 0.65f else 0.75f)
    val byCenter = remember(readings) { readings.associateBy { it.center } }

    Canvas(
        modifier
            .semantics {
                contentDescription = "Hand-inked seated figure with seven chakra lights from Crown to Root. Tap a center to reflect."
            }
            .pointerInput(readings) {
                detectTapGestures { tap ->
                    val cx = size.width * 0.5f
                    val hitRadius = (size.width * 0.34f).coerceAtLeast(48f)
                    val nearest = ChakraCenter.entries.minByOrNull { c ->
                        val cy = size.height * c.spineYFraction
                        hypot(tap.x - cx, tap.y - cy)
                    }
                    if (nearest != null) {
                        val cy = size.height * nearest.spineYFraction
                        if (abs(tap.y - cy) <= size.height * 0.08f && abs(tap.x - cx) <= hitRadius) {
                            onSelect(nearest)
                        }
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val figScale = minOf(w, h * 0.72f)
        val fineStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val hairStroke = Stroke(width = 0.85.dp.toPx(), cap = StrokeCap.Round)

        // Subtle drafting registration frame and vertical spine plumb line
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx()), 0f)
        drawLine(
            color = guideColor,
            start = Offset(cx, h * 0.04f),
            end = Offset(cx, h * 0.94f),
            strokeWidth = hairStroke.width,
            pathEffect = dash,
        )

        // Quiet aura oval framing the figure (hand-inked arc)
        val auraW = figScale * 0.86f
        val auraH = h * 0.90f
        drawOval(
            color = guideColor.copy(alpha = guideColor.alpha * 0.55f),
            topLeft = Offset(cx - auraW / 2f, h * 0.04f),
            size = Size(auraW, auraH),
            style = hairStroke,
        )

        // Seated meditative figure drawn in continuous hand-inked Bezier lines
        drawMeditativeInkFigure(cx = cx, h = h, scale = figScale, ink = inkColor, stroke = fineStroke)

        // Horizontal subtle registration ticks at each center plane
        for (center in ChakraCenter.entries) {
            val y = h * center.spineYFraction
            val tickInset = figScale * 0.37f
            val tickLen = 5.dp.toPx()
            drawLine(guideColor, Offset(cx - tickInset, y), Offset(cx - tickInset + tickLen, y), hairStroke.width)
            drawLine(guideColor, Offset(cx + tickInset - tickLen, y), Offset(cx + tickInset, y), hairStroke.width)
        }

        // Seven lights along the spine
        for (center in ChakraCenter.entries) {
            val reading = byCenter[center]
            val cy = h * center.spineYFraction
            val color = chakraColor(center, look)
            val isSelected = selected == center
            val level = reading?.level
            val baseBrightness = reading?.brightness ?: 0.16f
            // Gentle breathing modulation: stronger when lit, subtle when unlogged
            val pulseScale = if (level != null) 0.92f + breath * 0.16f else 1.0f
            val coreR = (if (level != null) 7.5f + ((level - 1.0) / 4.0).toFloat() * 4.5f else 7.0f).dp.toPx()
            val haloR = coreR * (if (level != null) 2.5f else 1.45f) * pulseScale

            // Outer soft radial bloom (only crisp atmospheric halo, no muddy blobs)
            if (level != null) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(alpha = (0.48f * baseBrightness).coerceIn(0.12f, 0.56f)),
                            color.copy(alpha = (0.16f * baseBrightness).coerceIn(0.04f, 0.22f)),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = haloR,
                    ),
                    radius = haloR,
                    center = Offset(cx, cy),
                )
            }

            // Selection precision ring
            if (isSelected) {
                drawCircle(
                    color = look.fg.copy(alpha = 0.85f),
                    radius = coreR + 5.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f)),
                )
            }

            // Core light orb + ink contour
            if (level != null) {
                drawCircle(
                    color = color.copy(alpha = (0.24f + 0.68f * baseBrightness).coerceIn(0.25f, 0.95f)),
                    radius = coreR * (0.96f + 0.08f * breath),
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = color,
                    radius = coreR * (0.96f + 0.08f * breath),
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.3.dp.toPx()),
                )
            } else {
                drawCircle(
                    color = color.copy(alpha = 0.50f),
                    radius = coreR,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()), 0f)),
                )
            }

            // Distinct geometric glyph inside each center so color is never the only indicator
            val glyphTint = if (level != null) {
                if (look.light) Color.White else Color(0xFF0A111A)
            } else {
                color.copy(alpha = 0.72f)
            }
            drawChakraGlyph(center = center, cx = cx, cy = cy, r = coreR * 0.56f, tint = glyphTint)
        }
    }
}

/** Fine hand-inked meditative human contour drawn purely as Compose vector curves. */
private fun DrawScope.drawMeditativeInkFigure(cx: Float, h: Float, scale: Float, ink: Color, stroke: Stroke) {
    // Head circle (centered around Third Eye / Crown)
    val headR = scale * 0.115f
    val headCy = h * 0.205f
    drawCircle(color = ink, radius = headR, center = Offset(cx, headCy), style = stroke)

    // Delicate crown lotus arc above head
    val crownArc = Path().apply {
        moveTo(cx - headR * 0.72f, h * 0.125f)
        quadraticTo(cx, h * 0.068f, cx + headR * 0.72f, h * 0.125f)
    }
    drawPath(crownArc, ink.copy(alpha = ink.alpha * 0.55f), style = Stroke(width = stroke.width * 0.8f, cap = StrokeCap.Round))

    // Neck + shoulders + torso + resting arms
    val neckY = headCy + headR
    val shoulderY = h * 0.355f
    val shoulderW = scale * 0.29f
    val waistY = h * 0.63f
    val waistW = scale * 0.17f
    val hipY = h * 0.76f
    val kneeW = scale * 0.43f
    val baseY = h * 0.895f

    val body = Path().apply {
        // Left side from neck down shoulder, arm, and folded knee
        moveTo(cx - headR * 0.36f, neckY)
        cubicTo(
            cx - headR * 0.42f, h * 0.335f,
            cx - shoulderW * 0.78f, shoulderY - h * 0.01f,
            cx - shoulderW, shoulderY + h * 0.03f,
        )
        // Left outer arm curving down to knee
        cubicTo(
            cx - shoulderW * 1.18f, h * 0.50f,
            cx - kneeW * 0.95f, h * 0.67f,
            cx - kneeW, h * 0.79f,
        )
        // Folded left leg across to base
        cubicTo(
            cx - kneeW * 1.02f, baseY,
            cx - scale * 0.15f, baseY + h * 0.025f,
            cx, baseY + h * 0.01f,
        )
        // Folded right leg back up to right knee
        cubicTo(
            cx + scale * 0.15f, baseY + h * 0.025f,
            cx + kneeW * 1.02f, baseY,
            cx + kneeW, h * 0.79f,
        )
        // Right outer arm up to right shoulder
        cubicTo(
            cx + kneeW * 0.95f, h * 0.67f,
            cx + shoulderW * 1.18f, h * 0.50f,
            cx + shoulderW, shoulderY + h * 0.03f,
        )
        // Right shoulder back to neck
        cubicTo(
            cx + shoulderW * 0.78f, shoulderY - h * 0.01f,
            cx + headR * 0.42f, h * 0.335f,
            cx + headR * 0.36f, neckY,
        )
    }
    drawPath(body, ink, style = stroke)

    // Inner torso contour lines (separating torso from arms cleanly)
    val innerInk = ink.copy(alpha = ink.alpha * 0.48f)
    val innerStroke = Stroke(width = stroke.width * 0.75f, cap = StrokeCap.Round)
    val leftTorso = Path().apply {
        moveTo(cx - shoulderW * 0.66f, h * 0.43f)
        cubicTo(cx - waistW * 1.05f, h * 0.54f, cx - waistW, waistY, cx - scale * 0.21f, hipY)
    }
    val rightTorso = Path().apply {
        moveTo(cx + shoulderW * 0.66f, h * 0.43f)
        cubicTo(cx + waistW * 1.05f, h * 0.54f, cx + waistW, waistY, cx + scale * 0.21f, hipY)
    }
    drawPath(leftTorso, innerInk, style = innerStroke)
    drawPath(rightTorso, innerInk, style = innerStroke)

    // Crossed-ankles meditation baseline arc
    val lapArc = Path().apply {
        moveTo(cx - scale * 0.24f, h * 0.81f)
        quadraticTo(cx, h * 0.875f, cx + scale * 0.24f, h * 0.81f)
    }
    drawPath(lapArc, innerInk, style = innerStroke)
}

/** Distinct vector glyph inside each chakra light so color is never the sole indicator. */
private fun DrawScope.drawChakraGlyph(center: ChakraCenter, cx: Float, cy: Float, r: Float, tint: Color) {
    val s = Stroke(width = 1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (center) {
        ChakraCenter.Crown -> {
            // 6-ray star halo
            for (k in 0 until 6) {
                val a = (k * PI / 3.0).toFloat()
                drawLine(tint, Offset(cx + cos(a) * r * 0.35f, cy + sin(a) * r * 0.35f), Offset(cx + cos(a) * r, cy + sin(a) * r), s.width, StrokeCap.Round)
            }
        }
        ChakraCenter.ThirdEye -> {
            // Pointed eye contour + pupil
            val eye = Path().apply {
                moveTo(cx - r, cy)
                quadraticTo(cx, cy - r * 0.85f, cx + r, cy)
                quadraticTo(cx, cy + r * 0.85f, cx - r, cy)
            }
            drawPath(eye, tint, style = s)
            drawCircle(tint, radius = r * 0.26f, center = Offset(cx, cy))
        }
        ChakraCenter.Throat -> {
            // Resonance ring + inner dot
            drawCircle(tint, radius = r * 0.85f, center = Offset(cx, cy), style = s)
            drawCircle(tint, radius = r * 0.28f, center = Offset(cx, cy))
        }
        ChakraCenter.Heart -> {
            // Four-point radiant diamond star
            val star = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.36f, cy - r * 0.36f)
                lineTo(cx + r, cy)
                lineTo(cx + r * 0.36f, cy + r * 0.36f)
                lineTo(cx, cy + r)
                lineTo(cx - r * 0.36f, cy + r * 0.36f)
                lineTo(cx - r, cy)
                lineTo(cx - r * 0.36f, cy - r * 0.36f)
                close()
            }
            drawPath(star, tint, style = s)
        }
        ChakraCenter.SolarPlexus -> {
            // Upward energy triangle
            val tri = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r * 0.92f, cy + r * 0.72f)
                lineTo(cx - r * 0.92f, cy + r * 0.72f)
                close()
            }
            drawPath(tri, tint, style = s)
        }
        ChakraCenter.Sacral -> {
            // Crescent moon arc
            drawArc(
                color = tint,
                startAngle = 35f,
                sweepAngle = 210f,
                useCenter = false,
                topLeft = Offset(cx - r * 0.85f, cy - r * 0.85f),
                size = Size(r * 1.7f, r * 1.7f),
                style = s,
            )
        }
        ChakraCenter.Root -> {
            // Grounded rotated square
            val sq = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + r, cy)
                lineTo(cx, cy + r)
                lineTo(cx - r, cy)
                close()
            }
            drawPath(sq, tint, style = s)
        }
    }
}

@Composable
private fun ChakraLedgerRow(
    reading: ChakraReading,
    isSelected: Boolean,
    look: LookTokens,
    onClick: () -> Unit,
) {
    val color = chakraColor(reading.center, look)
    val bg = when {
        isSelected -> color.copy(alpha = if (look.light) 0.16f else 0.22f)
        reading.level != null -> look.fg.copy(alpha = 0.04f)
        else -> Color.Transparent
    }
    val borderColor = if (isSelected) color.copy(alpha = 0.75f) else look.grid.copy(alpha = 0.35f)
    val scoreText = reading.level?.let { "${YouJournalMath.formatScore(it)}/5" } ?: "—"
    val a11y = "${reading.center.title}, ${reading.center.theme}, ${reading.toneWord}" +
        (reading.level?.let { ", level ${YouJournalMath.formatScore(it)} of 5" } ?: "")

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Reflect on ${reading.center.title}", onClick = onClick)
            .semantics {
                contentDescription = a11y
                selected = isSelected
            }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = if (reading.level != null) 0.26f else 0.10f))
                .border(BorderStroke(1.dp, color.copy(alpha = if (reading.level != null) 0.85f else 0.40f)), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(reading.center.glyphSymbol, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(
                reading.center.shortLabel,
                color = look.fg,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                reading.toneWord,
                color = if (reading.level != null) color else look.dim,
                fontSize = 11.sp,
                fontFamily = look.face,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            scoreText,
            color = if (reading.level != null) look.fg else look.dim,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun ChakraCompactLegend(
    readings: List<ChakraReading>,
    selected: ChakraCenter?,
    look: LookTokens,
    onSelect: (ChakraCenter) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        readings.forEach { r ->
            ChakraLedgerRow(
                reading = r,
                isSelected = selected == r.center,
                look = look,
                onClick = { onSelect(r.center) },
            )
        }
    }
}

@Composable
private fun ChakraDirectRatePanel(
    reading: ChakraReading,
    look: LookTokens,
    onRate: (Int) -> Unit,
    onClose: () -> Unit,
) {
    val color = chakraColor(reading.center, look)
    val panelBg = if (look.light) Color(0xFFF6F1E6) else Color(0xFF131E2C)
    val currentRounded = reading.level?.let { kotlin.math.round(it).toInt().coerceIn(1, 5) }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(panelBg)
            .border(BorderStroke(1.dp, color.copy(alpha = 0.55f)), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${reading.center.glyphSymbol}  ${reading.center.title}",
                color = look.fg,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = look.face,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Done",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClose)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        Text(
            "${reading.center.theme} · ${reading.basis}",
            color = look.dim,
            fontSize = 12.sp,
            fontFamily = look.face,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (level in 1..5) {
                val active = currentRounded == level && reading.source == ChakraLevelSource.DirectRating
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) color.copy(alpha = 0.28f) else look.fg.copy(alpha = 0.06f))
                        .border(
                            BorderStroke(1.dp, if (active) color else look.grid.copy(alpha = 0.5f)),
                            RoundedCornerShape(12.dp),
                        )
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Rate ${reading.center.title} $level of 5",
                        ) { onRate(level) }
                        .semantics {
                            contentDescription = "${reading.center.title} $level of 5, ${ChakraEngine.toneWordFor(level.toDouble())}"
                            selected = active
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "$level",
                            color = if (active) color else look.fg,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            ChakraEngine.toneWordFor(level.toDouble()),
                            color = if (active) color else look.dim,
                            fontSize = 9.sp,
                            fontFamily = look.face,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(0.dp))
    }
}
