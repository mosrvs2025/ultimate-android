package app.ultimate.health

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.HudMotion
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.launcher.LookTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure gesture-to-level, bloom, and breathing math for the four glowing check-in orbs
 * and in-place chakra center dragging.
 */
object OrbMath {
    const val MIN_LEVEL = 1
    const val MAX_LEVEL = 5

    /**
     * Converts a cumulative vertical drag delta ([dragDeltaPx], where negative is UP and positive is DOWN)
     * from [startLevel] into a clamped 1..5 level.
     */
    fun verticalDragToLevel(startLevel: Int, dragDeltaPx: Float, stepPx: Float): Int {
        val clampedStart = startLevel.coerceIn(MIN_LEVEL, MAX_LEVEL)
        if (!stepPx.isFinite() || stepPx <= 0f || !dragDeltaPx.isFinite()) return clampedStart
        val deltaSteps = (-dragDeltaPx / stepPx).coerceIn(-4f, 4f).roundToInt()
        return (clampedStart + deltaSteps).coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    /**
     * Converts a vertical tap position [yPx] inside a height [heightPx] (top = 5, bottom = 1)
     * into a clamped 1..5 level.
     */
    fun verticalPositionToLevel(yPx: Float, heightPx: Float): Int {
        if (heightPx <= 0f || !yPx.isFinite()) return 3
        val fractionFromBottom = (1f - (yPx / heightPx)).coerceIn(0f, 1f)
        return (MIN_LEVEL + (fractionFromBottom * (MAX_LEVEL - MIN_LEVEL)).roundToInt())
            .coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    /**
     * Converts a horizontal position [xPx] across a width [widthPx] (left = 1, right = 5)
     * into a clamped 1..5 level.
     */
    fun horizontalPositionToLevel(xPx: Float, widthPx: Float): Int {
        if (widthPx <= 0f || !xPx.isFinite()) return 3
        val fraction = (xPx / widthPx).coerceIn(0f, 1f)
        return (MIN_LEVEL + (fraction * (MAX_LEVEL - MIN_LEVEL)).roundToInt())
            .coerceIn(MIN_LEVEL, MAX_LEVEL)
    }

    /** Normalized 0f..1f intensity for a 1..5 level. */
    fun normalized(level: Int): Float =
        ((level.coerceIn(MIN_LEVEL, MAX_LEVEL) - MIN_LEVEL).toFloat() / (MAX_LEVEL - MIN_LEVEL).toFloat())
            .coerceIn(0f, 1f)

    /** Fractions of the canvas diameter, including intermediate spring frames. */
    fun bloomRadiusFactor(level: Float): Float = 0.34f + ((level - 1f) / 4f).coerceIn(0f, 1f) * 0.16f

    fun coreRadiusFactor(level: Float): Float = 0.24f + ((level - 1f) / 4f).coerceIn(0f, 1f) * 0.085f

    /** Restrained outer bloom peak alpha that grows with the level. */
    fun bloomAlpha(level: Int, light: Boolean): Float {
        val n = normalized(level)
        return if (light) 0.14f + n * 0.24f else 0.18f + n * 0.36f
    }

    /** Gentle living shimmer scale around 1.0f; completely static (1.0f) under reduced motion. */
    fun breathScale(elapsedMs: Long, reducedMotion: Boolean, phaseOffsetRad: Float = 0f): Float {
        if (reducedMotion) return 1.0f
        val angle = (2.0 * PI * (elapsedMs / 5_200.0)) + phaseOffsetRad
        return (1.0 + 0.032 * sin(angle)).toFloat()
    }
}

/**
 * Pure rising-light math for the save animation: sends a luminous line rising from Root (bottom, index 0)
 * up through all seven centers to Crown (top, index 6), with staggered center light-ups.
 */
object RisingLightMath {
    const val CENTER_COUNT = 7
    const val DURATION_MS = 1_150

    /**
     * Vertical spine position (in canvas height fraction) of the rising light head as [progress] moves 0..1.
     * Travels from Root (`0.85f`) upward to Crown (`0.10f`).
     */
    fun headYFraction(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val eased = 1f - (1f - p) * (1f - p) // smooth ease-out rise
        val rootY = ChakraCenter.Root.spineYFraction
        val crownY = ChakraCenter.Crown.spineYFraction
        return rootY + (crownY - rootY) * eased
    }

    /**
     * Staggered activation intensity (`0f..1f`) for [center] at rising animation [progress] (`0f..1f`).
     * Root lights first, then Sacral, SolarPlexus, Heart, Throat, ThirdEye, Crown.
     * Always returns `0f` when [reducedMotion] is true or outside `(0f, 1f)`.
     */
    fun centerGlow(center: ChakraCenter, progress: Float, reducedMotion: Boolean): Float {
        if (reducedMotion || progress <= 0f || progress >= 1f) return 0f
        // ChakraCenter.entries is Crown(0)..Root(6); invert so Root = 0, Crown = 6.
        val bottomUpIndex = (CENTER_COUNT - 1) - center.ordinal
        val triggerAt = bottomUpIndex * 0.105f
        val local = ((progress - triggerAt) / 0.34f).coerceIn(0f, 1f)
        if (local <= 0f || local >= 1f) return 0f
        // Smooth bell pulse: rises briskly, settles gracefully.
        return sin(local * PI).toFloat().coerceIn(0f, 1f)
    }

    /** Overall envelope alpha for the rising beam; always 0f under reduced motion. */
    fun beamAlpha(progress: Float, reducedMotion: Boolean): Float {
        if (reducedMotion || progress <= 0f || progress >= 1f) return 0f
        return when {
            progress < 0.12f -> progress / 0.12f
            progress > 0.78f -> ((1f - progress) / 0.22f).coerceIn(0f, 1f)
            else -> 1f
        }
    }
}

/**
 * Pure background color mix derived from today's reflective ratings (dials and/or direct chakra ratings).
 * Produces a restrained, hand-inked atmospheric wash in the app's Pulse / Paper Ink palette so foreground
 * text always stays crisp and readable.
 */
object YouAtmosphere {
    data class BackgroundMix(
        val primary: Color,
        val secondary: Color,
        /** 0f when nothing is logged today; otherwise restrained wash alpha in 0.05f..0.15f. */
        val washAlpha: Float,
        /** Crisp subtle tint for drafting lines and celestial registration arcs. */
        val lineTint: Color,
        val hasReadings: Boolean,
    )

    fun computeMix(
        entries: List<JournalEntry>,
        today: Long,
        light: Boolean,
    ): BackgroundMix {
        val readings = ChakraEngine.computeDay(entries, today)
        return computeMixFromReadings(readings, light)
    }

    fun computeMixFromReadings(
        readings: List<ChakraReading>,
        light: Boolean,
    ): BackgroundMix {
        val lit = readings.filter { it.level != null }
        val fallback = if (light) Color(0xFF8B5E3C) else Color(0xFF3EF2C8)
        if (lit.isEmpty()) {
            return BackgroundMix(
                primary = fallback,
                secondary = fallback,
                washAlpha = 0f,
                lineTint = fallback,
                hasReadings = false,
            )
        }

        // Weighted blend across all lit centers so the atmosphere truly mixes today's ratings.
        var rSum = 0f
        var gSum = 0f
        var bSum = 0f
        var wSum = 0f
        for (reading in lit) {
            val level = reading.level ?: continue
            val weight = (0.35 + ((level.coerceIn(1.0, 5.0) - 1.0) / 4.0) * 1.15).toFloat()
            val c = Color(if (light) reading.center.lightColorArgb else reading.center.darkColorArgb)
            rSum += c.red * weight
            gSum += c.green * weight
            bSum += c.blue * weight
            wSum += weight
        }
        val blended = if (wSum > 0f) {
            Color(
                red = (rSum / wSum).coerceIn(0f, 1f),
                green = (gSum / wSum).coerceIn(0f, 1f),
                blue = (bSum / wSum).coerceIn(0f, 1f),
                alpha = 1f,
            )
        } else fallback

        val strongest = lit.maxByOrNull { it.level ?: 0.0 }!!
        val strongestColor = Color(if (light) strongest.center.lightColorArgb else strongest.center.darkColorArgb)
        val primary = lerp(blended, strongestColor, 0.45f)
        val secondary = blended

        val avgNorm = lit.mapNotNull { it.level }.average().let { ((it - 1.0) / 4.0).toFloat().coerceIn(0f, 1f) }
        val washAlpha = if (light) {
            0.055f + avgNorm * 0.055f // 0.055..0.11 on light Paper
        } else {
            0.075f + avgNorm * 0.075f // 0.075..0.15 on dark Pulse
        }

        return BackgroundMix(
            primary = primary,
            secondary = secondary,
            washAlpha = washAlpha,
            lineTint = primary,
            hasReadings = true,
        )
    }
}

/**
 * Interactive glowing orb control replacing the flat dial row for Mental, Emotional, Physical, and Spiritual.
 *
 * Interaction:
 * - Drag vertically on the orb (up = brighter/higher, down = quieter/lower) with haptic tick on each step.
 * - Tap vertically on the orb, or tap / drag horizontally across the 5 orbital beads beside it.
 * - TalkBack: exposes adjustable progress semantics (`ProgressBarRangeInfo`, `setProgress`),
 *   custom `"Increase"` / `"Decrease"` actions, and the level word as `stateDescription`.
 */
@Composable
internal fun GlowingOrbControl(
    title: String,
    scaleHint: String,
    value: Int,
    valueWord: String,
    accent: Color,
    look: LookTokens,
    phaseOffsetRad: Float,
    compact: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = motionOn()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val elapsedMs by rememberHudFrameClock(active = motion, motion = motion)
    val clamped = value.coerceIn(OrbMath.MIN_LEVEL, OrbMath.MAX_LEVEL)

    val latestValue by rememberUpdatedState(clamped)
    val latestOnSelect by rememberUpdatedState(onSelect)
    // Track the latest emitted level synchronously so rapid drag events before recomposition never double-tick.
    val lastSentLevel = remember { intArrayOf(clamped) }
    SideEffect { lastSentLevel[0] = clamped }

    var dragging by remember { mutableStateOf(false) }
    var dragStartLevel by remember { mutableIntStateOf(clamped) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val animatedLevel by animateFloatAsState(
        targetValue = clamped.toFloat(),
        animationSpec = HudMotion.discreteSpring(motion),
        label = "orb-$title",
    )
    val dragBoost by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = HudMotion.discreteSpring(motion),
        label = "orb-drag-$title",
    )

    val stepPx = with(density) { 26.dp.toPx() }
    val orbSize = if (compact) 62.dp else 72.dp
    val cardBg = if (look.light) Color(0xFFF9F4EA) else Color(0xFF0A121C)
    val borderColor = if (dragging) accent.copy(alpha = 0.85f) else accent.copy(alpha = 0.22f + OrbMath.normalized(clamped) * 0.28f)

    fun commitLevel(next: Int) {
        val c = next.coerceIn(OrbMath.MIN_LEVEL, OrbMath.MAX_LEVEL)
        if (c != lastSentLevel[0]) {
            lastSentLevel[0] = c
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            latestOnSelect(c)
        }
    }

    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(BorderStroke(1.dp, borderColor), RoundedCornerShape(18.dp))
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
    ) {
        // Left: Draggable glowing orb
        Box(
            Modifier
                .size(orbSize)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$title orb, $scaleHint"
                    stateDescription = "$clamped of 5, $valueWord"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = clamped.toFloat(),
                        range = OrbMath.MIN_LEVEL.toFloat()..OrbMath.MAX_LEVEL.toFloat(),
                        steps = 3,
                    )
                    setProgress(label = "Set $title level") { target ->
                        val next = target.roundToInt().coerceIn(OrbMath.MIN_LEVEL, OrbMath.MAX_LEVEL)
                        if (next != lastSentLevel[0]) {
                            commitLevel(next)
                            true
                        } else {
                            false
                        }
                    }
                    customActions = listOf(
                        CustomAccessibilityAction("Increase") {
                            if (lastSentLevel[0] < OrbMath.MAX_LEVEL) {
                                commitLevel(lastSentLevel[0] + 1)
                                true
                            } else false
                        },
                        CustomAccessibilityAction("Decrease") {
                            if (lastSentLevel[0] > OrbMath.MIN_LEVEL) {
                                commitLevel(lastSentLevel[0] - 1)
                                true
                            } else false
                        },
                    )
                }
                .pointerInput(stepPx) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragStartLevel = latestValue
                            dragAccumY = 0f
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragAccumY += dragAmount
                            val target = OrbMath.verticalDragToLevel(dragStartLevel, dragAccumY, stepPx)
                            commitLevel(target)
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val target = OrbMath.verticalPositionToLevel(offset.y, size.height.toFloat())
                        commitLevel(target)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawGlowingOrb(
                    levelFloat = animatedLevel,
                    accent = accent,
                    look = look,
                    breath = OrbMath.breathScale(elapsedMs, reducedMotion = !motion, phaseOffsetRad = phaseOffsetRad),
                    dragBoost = dragBoost,
                )
            }
            Text(
                text = "$clamped",
                color = if (look.light) {
                    if (clamped >= 3) Color.White else look.fg
                } else {
                    if (clamped >= 3) Color(0xFF07111A) else look.fg
                },
                fontSize = if (compact) 16.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
        }

        // Right: Label, tone word, and 5-step orbital tap/drag track
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    color = look.fg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                )
                Text(
                    if (dragging) " · drag ↑↓" else " · $scaleHint",
                    color = if (dragging) accent else look.dim,
                    fontSize = 11.sp,
                    fontFamily = look.face,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    valueWord,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = look.face,
                    maxLines = 1,
                )
            }

            OrbStepRail(
                title = title,
                value = clamped,
                accent = accent,
                look = look,
                onSelect = ::commitLevel,
            )
        }
    }
}

private fun DrawScope.drawGlowingOrb(
    levelFloat: Float,
    accent: Color,
    look: LookTokens,
    breath: Float,
    dragBoost: Float,
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.5f
    val minDim = size.minDimension
    val norm = ((levelFloat - 1f) / 4f).coerceIn(0f, 1f)
    val levelRounded = levelFloat.roundToInt().coerceIn(1, 5)

    val baseCoreR = minDim * OrbMath.coreRadiusFactor(levelFloat) * breath * (1f + dragBoost * 0.06f)
    val bloomR = minDim * (OrbMath.bloomRadiusFactor(levelFloat) + dragBoost * 0.04f) * breath
    val peakAlpha = OrbMath.bloomAlpha(levelRounded, look.light) + dragBoost * 0.12f

    // 1. Expanding radial light bloom
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                accent.copy(alpha = peakAlpha.coerceIn(0.08f, 0.65f)),
                accent.copy(alpha = (peakAlpha * 0.36f).coerceIn(0.02f, 0.28f)),
                Color.Transparent,
            ),
            center = Offset(cx, cy),
            radius = bloomR,
        ),
        radius = bloomR,
        center = Offset(cx, cy),
    )

    // 2. Hand-inked outer orbital meridian ring + 270-degree level arc
    val ringR = minDim * 0.41f
    val dash = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 3.5.dp.toPx()), 0f)
    drawCircle(
        color = look.grid.copy(alpha = if (look.light) 0.55f else 0.65f),
        radius = ringR,
        center = Offset(cx, cy),
        style = Stroke(width = 0.9.dp.toPx(), pathEffect = dash),
    )
    drawArc(
        color = accent.copy(alpha = 0.55f + norm * 0.40f),
        startAngle = 135f,
        sweepAngle = (270f * ((levelFloat - 1f) / 4f).coerceIn(0.06f, 1f)),
        useCenter = false,
        topLeft = Offset(cx - ringR, cy - ringR),
        size = Size(ringR * 2f, ringR * 2f),
        style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
    )

    // Five tiny registration tick dots around the arc
    for (step in 0 until 5) {
        val deg = 135f + step * (270f / 4f)
        val rad = (deg * PI / 180.0).toFloat()
        val tx = cx + cos(rad) * ringR
        val ty = cy + sin(rad) * ringR
        val lit = (step + 1) <= levelRounded
        drawCircle(
            color = if (lit) accent else look.grid.copy(alpha = 0.65f),
            radius = if (lit) 1.8.dp.toPx() else 1.2.dp.toPx(),
            center = Offset(tx, ty),
        )
    }

    // 3. Luminous core sphere with specular top-left highlight
    val coreHighlight = lerp(accent, Color.White, if (look.light) 0.42f else 0.58f)
    val coreDeep = if (look.light) lerp(accent, Color(0xFF1E1B16), 0.18f) else lerp(accent, Color(0xFF07111A), 0.32f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                coreHighlight.copy(alpha = 0.45f + norm * 0.50f),
                accent.copy(alpha = 0.35f + norm * 0.58f),
                coreDeep.copy(alpha = 0.26f + norm * 0.56f),
            ),
            center = Offset(cx - baseCoreR * 0.28f, cy - baseCoreR * 0.30f),
            radius = baseCoreR * 1.35f,
        ),
        radius = baseCoreR,
        center = Offset(cx, cy),
    )

    // Crisp hand-inked rim around the orb
    drawCircle(
        color = accent.copy(alpha = 0.72f + norm * 0.28f),
        radius = baseCoreR,
        center = Offset(cx, cy),
        style = Stroke(width = (1.25f + dragBoost * 0.6f).dp.toPx()),
    )
}

@Composable
private fun OrbStepRail(
    title: String,
    value: Int,
    accent: Color,
    look: LookTokens,
    onSelect: (Int) -> Unit,
) {
    val latestOnSelect by rememberUpdatedState(onSelect)
    Box(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val level = OrbMath.horizontalPositionToLevel(change.position.x, size.width.toFloat())
                    latestOnSelect(level)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Fine connecting meridian line behind the 5 step orbs
        Canvas(Modifier.fillMaxWidth().height(12.dp).padding(horizontal = 16.dp)) {
            val y = size.height / 2f
            drawLine(
                color = look.grid.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val fillFrac = OrbMath.normalized(value)
            if (fillFrac > 0f) {
                drawLine(
                    color = accent.copy(alpha = 0.75f),
                    start = Offset(0f, y),
                    end = Offset(size.width * fillFrac, y),
                    strokeWidth = 2.0.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (n in OrbMath.MIN_LEVEL..OrbMath.MAX_LEVEL) {
                val active = n == value
                val filled = n <= value
                val beadSize = (24 + n * 2).dp
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.RadioButton, onClickLabel = "$title $n of 5") { onSelect(n) }
                        .semantics {
                            contentDescription = "$title $n of 5"
                            selected = active
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(if (active) beadSize else (beadSize - 4.dp))
                            .clip(CircleShape)
                            .background(
                                when {
                                    active -> accent.copy(alpha = if (look.light) 0.28f else 0.34f)
                                    filled -> accent.copy(alpha = if (look.light) 0.14f else 0.16f)
                                    else -> look.fg.copy(alpha = 0.05f)
                                },
                            )
                            .border(
                                BorderStroke(
                                    width = if (active) 1.6.dp else 1.dp,
                                    color = if (active) accent else if (filled) accent.copy(alpha = 0.45f) else look.grid.copy(alpha = 0.5f),
                                ),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$n",
                            color = if (active) accent else if (filled) look.fg else look.dim,
                            fontSize = if (active) 12.sp else 11.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Subtle, non-blocking rising shimmer of seven staggered lights (Root -> Crown) drawn along the right edge
 * of Today whenever a check-in is saved. Immediately silent when [reducedMotion] is true or [progress] is 0/1.
 */
@Composable
internal fun TodayRisingShimmerOverlay(
    progress: Float,
    look: LookTokens,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val envelope = RisingLightMath.beamAlpha(progress, reducedMotion)
    if (envelope <= 0.001f) return

    Canvas(modifier.width(26.dp)) {
        val x = size.width * 0.5f
        val rootY = size.height * ChakraCenter.Root.spineYFraction
        val crownY = size.height * ChakraCenter.Crown.spineYFraction
        val headY = size.height * RisingLightMath.headYFraction(progress)

        // Luminous vertical rising thread from Root to current beam head
        drawLine(
            brush = Brush.verticalGradient(
                colors = listOf(
                    look.pulse.copy(alpha = 0.85f * envelope),
                    look.glow.copy(alpha = 0.45f * envelope),
                    Color.Transparent,
                ),
                startY = headY,
                endY = rootY,
            ),
            start = Offset(x, rootY),
            end = Offset(x, headY.coerceIn(crownY, rootY)),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round,
        )

        // Staggered seven chakra nodes lighting up bottom-to-top
        for (center in ChakraCenter.entries) {
            val glow = RisingLightMath.centerGlow(center, progress, reducedMotion)
            if (glow <= 0.01f) continue
            val cy = size.height * center.spineYFraction
            val c = chakraColor(center, look)
            val haloR = (8f + glow * 10f).dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        c.copy(alpha = 0.62f * glow),
                        c.copy(alpha = 0.16f * glow),
                        Color.Transparent,
                    ),
                    center = Offset(x, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(x, cy),
            )
            drawCircle(
                color = c.copy(alpha = (0.45f + 0.55f * glow).coerceIn(0f, 1f)),
                radius = (3.2f + glow * 2.2f).dp.toPx(),
                center = Offset(x, cy),
            )
        }
    }
}
