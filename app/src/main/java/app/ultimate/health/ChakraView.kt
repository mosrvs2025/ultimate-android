package app.ultimate.health

import app.ultimate.core.alive.houseTitle
import app.ultimate.core.alive.housePane
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.ui.input.pointer.positionChange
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import app.ultimate.core.pressScale
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun chakraColor(center: ChakraCenter, look: LookTokens): Color =
    Color(if (look.light) center.lightColorArgb else center.darkColorArgb)

/**
 * Calm slow breathing wave (one full breath every 6 seconds = 10 breaths/min) for the chakra figure and lights.
 * Holds completely still at [PulseTempo.STATIC_LEVEL] whenever reduced motion is enabled.
 */
internal fun chakraBreathPhase(elapsedMs: Long, reducedMotion: Boolean): Float {
    if (reducedMotion) return PulseTempo.STATIC_LEVEL
    val cycles = elapsedMs / 6_000.0
    return (0.5 * (1.0 - cos(2.0 * PI * cycles))).toFloat().coerceIn(0f, 1f)
}

/** Subtle body scale for the meditative ink figure on the ~6 s breath cycle; strictly 1.0f under reduced motion. */
internal fun chakraFigureBreathScale(breath: Float, reducedMotion: Boolean): Float {
    if (reducedMotion) return 1f
    return 1f + (breath.coerceIn(0f, 1f) - 0.5f) * 0.032f
}

/** Soft ink glow behind the meditative silhouette on inhale; 0f under reduced motion. */
internal fun chakraFigureGlowAlpha(breath: Float, reducedMotion: Boolean, light: Boolean): Float {
    if (reducedMotion) return 0f
    val b = breath.coerceIn(0f, 1f)
    return if (light) 0.06f + b * 0.14f else 0.10f + b * 0.24f
}

/** Expanding radius of a soft rating ripple originating at a center of radius [coreR]. */
internal fun chakraRippleRadiusPx(coreR: Float, progress: Float): Float =
    coreR + progress.coerceIn(0f, 1f) * coreR * 3.4f

/** Eased fade-out alpha for a center rating ripple (`0f` at endpoints). */
internal fun chakraRippleAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f || p >= 1f) return 0f
    val inv = 1f - p
    return (inv * inv * 0.78f).coerceIn(0f, 0.78f)
}

/**
 * Chakra day view: a breathing hand-inked Compose Canvas silhouette with a vertical column of seven glowing
 * lights (Crown to Root), distinct geometric glyphs inside every center, in-place vertical drag rating (1-5)
 * with haptic ticks, expanding light ripples on rate, staggered rising light beam on check-in save, and
 * one-tap direct 1-5 rating panel.
 *
 * Strictly reflective: clinical Health Connect numbers are never shown or mixed here.
 */
@Composable
internal fun ChakraDayView(
    readings: List<ChakraReading>,
    onRateChakra: (ChakraCenter, Int) -> Unit,
    onBackToToday: () -> Unit,
    onOpenConstellation: () -> Unit = {},
    modifier: Modifier = Modifier,
    initialSelected: ChakraCenter? = null,
    risingLightProgress: Float = 0f,
    rippleOverride: Pair<ChakraCenter, Float>? = null,
    breathOverride: Float? = null,
    /** Into the journal: a page about this center, and the breathing. Null where there is no journal. */
    onWrite: ((ChakraCenter) -> Unit)? = null,
    onRise: (() -> Unit)? = null,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val tick = rememberLightTick()
    val elapsedMs by rememberHudFrameClock(active = breathOverride == null, motion = motion)
    val breath = { breathOverride ?: chakraBreathPhase(elapsedMs, reducedMotion = !motion) }
    val effectiveReducedMotion = !motion && breathOverride == null
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }

    // Active ripple animation when a center is rated (disabled under reduced motion unless explicitly overridden).
    var rippleCenter by remember { mutableStateOf<ChakraCenter?>(null) }
    var rippleSeq by remember { mutableIntStateOf(0) }
    val rippleAnim = remember { Animatable(0f) }

    LaunchedEffect(rippleSeq, motion) {
        if (rippleSeq == 0 || !motion) {
            rippleAnim.snapTo(0f)
            return@LaunchedEffect
        }
        rippleAnim.snapTo(0f)
        rippleAnim.animateTo(1f, tween(durationMillis = 720, easing = FastOutSlowInEasing))
    }

    // Active in-place drag state on the figure.
    var draggingState by remember { mutableStateOf<Pair<ChakraCenter, Int>?>(null) }

    fun triggerRate(center: ChakraCenter, level: Int) {
        onRateChakra(center, level)
        if (motion) {
            rippleCenter = center
            rippleSeq++
        }
    }

    val activeRipple: Pair<ChakraCenter, Float>? = rippleOverride
        ?: rippleCenter?.let { c ->
            val p = rippleAnim.value
            if (p > 0f && p < 1f) c to p else null
        }

    val cardBg = if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)
    val cardBorder = look.grid.copy(alpha = if (look.light) 0.55f else 0.7f)
    val selectedReading = selected?.let { sel -> readings.firstOrNull { it.center == sel } }
    // From the ground up, as the seven are usually gone through.
    val asking = selectedReading ?: readings.lastOrNull { it.source != ChakraLevelSource.DirectRating } ?: readings.last()

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Ink figure + vertical 7-light spine card
        Column(
            Modifier
                .fillMaxWidth()
                .housePane(cardBg, cardBorder, 24.dp)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Seven centers · Today",
                        color = look.fg,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = look.face,
                    )
                    val drag = draggingState
                    Text(
                        if (drag != null) {
                            "${drag.first.title} · ${drag.second}/5 ${ChakraEngine.toneWordFor(drag.second.toDouble())}"
                        } else {
                            "Tap or drag any center up/down to rate 1–5."
                        },
                        color = if (drag != null) chakraColor(drag.first, look) else look.dim,
                        fontSize = 12.sp,
                        fontWeight = if (drag != null) FontWeight.SemiBold else FontWeight.Normal,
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
                        .then(if (motion) Modifier.pressScale() else Modifier)
                        .clickable(onClickLabel = "Open 7-day star constellation") { tick(); onOpenConstellation() }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                ) {
                    Text("✦ Sky", color = look.fg, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, modifier = Modifier.clearAndSetSemantics { contentDescription = "7-day sky" })
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(look.pulse.copy(alpha = 0.14f))
                        .then(if (motion) Modifier.pressScale() else Modifier)
                        .clickable(onClickLabel = "Return to Today orbs") { tick(); onBackToToday() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Orbs", color = look.pulse, fontSize = 12.sp, fontWeight = FontWeight.Medium, fontFamily = look.face)
                }
            }

            // The check-in comes first, so it is there without scrolling: it asks about one center after another.
            // Tapping a center below asks about that one.
            ChakraDirectRatePanel(
                reading = asking,
                left = readings.count { it.source != ChakraLevelSource.DirectRating },
                chosen = selectedReading != null,
                look = look,
                onRate = { level -> tick(); triggerRate(asking.center, level); selected = null },
                onClose = { selected = null },
                onWrite = onWrite?.let { w -> { tick(); w(asking.center) } },
                onRise = onRise?.let { r -> { tick(); r() } },
            )

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 340.dp
                if (compact) {
                    // Fold cover screen: ink figure centered above the compact ledger
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ChakraInkFigureCanvas(
                            readings = readings,
                            selected = selected,
                            breath = breath,
                            reducedMotion = effectiveReducedMotion,
                            activeRipple = activeRipple,
                            risingLightProgress = risingLightProgress,
                            draggingState = draggingState,
                            look = look,
                            onSelect = { c -> tick(); selected = if (selected == c) null else c },
                            onDraggingChange = { draggingState = it },
                            onDragCommit = { center, level ->
                                selected = center
                                triggerRate(center, level)
                            },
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
                            reducedMotion = effectiveReducedMotion,
                            activeRipple = activeRipple,
                            risingLightProgress = risingLightProgress,
                            draggingState = draggingState,
                            look = look,
                            onSelect = { c -> tick(); selected = if (selected == c) null else c },
                            onDraggingChange = { draggingState = it },
                            onDragCommit = { center, level ->
                                selected = center
                                triggerRate(center, level)
                            },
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
    breath: () -> Float,
    reducedMotion: Boolean,
    activeRipple: Pair<ChakraCenter, Float>?,
    risingLightProgress: Float,
    draggingState: Pair<ChakraCenter, Int>?,
    look: LookTokens,
    onSelect: (ChakraCenter) -> Unit,
    onDraggingChange: (Pair<ChakraCenter, Int>?) -> Unit,
    onDragCommit: (ChakraCenter, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val stepPx = with(density) { 24.dp.toPx() }
    val inkColor = look.fg.copy(alpha = if (look.light) 0.78f else 0.72f)
    val guideColor = look.grid.copy(alpha = if (look.light) 0.65f else 0.75f)
    val byCenter = remember(readings) { readings.associateBy { it.center } }

    val latestByCenter by rememberUpdatedState(byCenter)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnDraggingChange by rememberUpdatedState(onDraggingChange)
    val latestOnDragCommit by rememberUpdatedState(onDragCommit)

    fun hitTestCenter(pos: Offset, width: Float, height: Float): ChakraCenter? {
        val cx = width * 0.5f
        val hitRadius = minOf(width * 0.25f, height * 0.095f)
        val nearest = ChakraCenter.entries.minByOrNull { c ->
            val cy = height * c.spineYFraction
            hypot(pos.x - cx, pos.y - cy)
        } ?: return null
        val cy = height * nearest.spineYFraction
        return if (abs(pos.y - cy) <= height * 0.085f && abs(pos.x - cx) <= hitRadius) nearest else null
    }

    Canvas(
        modifier
            .semantics {
                contentDescription = "Hand-inked seated figure with seven chakra lights from Crown to Root. Tap or drag a center vertically to rate it from 1 to 5."
            }
            .pointerInput(stepPx) {
                awaitEachGesture {
                    // Hit-test before slop. A swipe through the surrounding ink belongs to the page.
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val center = hitTestCenter(down.position, size.width.toFloat(), size.height.toFloat())
                        ?: return@awaitEachGesture
                    val start = latestByCenter[center]?.level?.roundToInt() ?: 3
                    var level = start
                    var distance = 0f
                    fun update(delta: Float) {
                        distance += delta
                        val next = OrbMath.verticalDragToLevel(start, distance, stepPx)
                        if (level != next) {
                            level = next
                            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                        }
                        latestOnDraggingChange(center to level)
                    }
                    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        update(over)
                    } ?: return@awaitEachGesture
                    try {
                        val completed = verticalDrag(drag.id) { change ->
                            update(change.positionChange().y)
                            change.consume()
                        }
                        if (completed) latestOnDragCommit(center, level)
                    } finally {
                        latestOnDraggingChange(null)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val hit = hitTestCenter(tap, size.width.toFloat(), size.height.toFloat())
                    if (hit != null) {
                        latestOnSelect(hit)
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
        val breath = breath()
        val bodyScale = chakraFigureBreathScale(breath, reducedMotion)
        val bodyGlowAlpha = chakraFigureGlowAlpha(breath, reducedMotion, look.light)

        // Subtle drafting registration frame and vertical spine plumb line
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx()), 0f)
        drawLine(
            color = guideColor,
            start = Offset(cx, h * 0.04f),
            end = Offset(cx, h * 0.94f),
            strokeWidth = hairStroke.width,
            pathEffect = dash,
        )

        // Breathing quiet aura oval + meditative seated ink figure (scales gently around torso center)
        withTransform({
            scale(scaleX = bodyScale, scaleY = bodyScale, pivot = Offset(cx, h * 0.56f))
        }) {
            val auraW = figScale * 0.86f
            val auraH = h * 0.90f
            drawOval(
                color = guideColor.copy(alpha = guideColor.alpha * (0.50f + (if (reducedMotion) 0f else breath * 0.25f))),
                topLeft = Offset(cx - auraW / 2f, h * 0.04f),
                size = Size(auraW, auraH),
                style = hairStroke,
            )

            // Soft luminous ink halo behind the figure on the breath cycle
            if (bodyGlowAlpha > 0.005f) {
                val glowStroke = Stroke(width = 4.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawMeditativeInkFigure(
                    cx = cx,
                    h = h,
                    scale = figScale,
                    ink = look.pulse.copy(alpha = bodyGlowAlpha),
                    stroke = glowStroke,
                )
            }

            // Seated meditative figure drawn in continuous hand-inked Bezier lines
            drawMeditativeInkFigure(cx = cx, h = h, scale = figScale, ink = inkColor, stroke = fineStroke)
        }

        // Rising line of light from Root up to Crown when saving a check-in
        val risingActive = risingLightProgress > 0f && risingLightProgress < 1f
        if (risingActive) {
            val env = RisingLightMath.beamAlpha(risingLightProgress, reducedMotion = false)
            if (env > 0.001f) {
                val rootY = h * ChakraCenter.Root.spineYFraction
                val crownY = h * ChakraCenter.Crown.spineYFraction
                val headY = h * RisingLightMath.headYFraction(risingLightProgress)
                drawLine(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            look.pulse.copy(alpha = 0.92f * env),
                            look.glow.copy(alpha = 0.55f * env),
                            Color.Transparent,
                        ),
                        startY = headY,
                        endY = rootY,
                    ),
                    start = Offset(cx, rootY),
                    end = Offset(cx, headY.coerceIn(crownY, rootY)),
                    strokeWidth = 3.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Bright spearhead spark at the leading edge of the rising light
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.85f * env),
                            look.pulse.copy(alpha = 0.45f * env),
                            Color.Transparent,
                        ),
                        center = Offset(cx, headY),
                        radius = 16.dp.toPx(),
                    ),
                    radius = 16.dp.toPx(),
                    center = Offset(cx, headY),
                )
            }
        }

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
            val isDraggingThis = draggingState?.first == center
            val cy = h * center.spineYFraction
            val color = chakraColor(center, look)
            val isSelected = selected == center || isDraggingThis
            val level: Double? = if (isDraggingThis) draggingState!!.second.toDouble() else reading?.level
            val riseGlow = if (risingActive) RisingLightMath.centerGlow(center, risingLightProgress, reducedMotion = false) else 0f
            val baseBrightness = (if (isDraggingThis) ChakraEngine.brightnessFor(level) else (reading?.brightness ?: 0.16f))
                .coerceAtLeast(if (riseGlow > 0f) 0.35f + riseGlow * 0.65f else 0f)
            // Gentle breathing modulation: stronger when lit, subtle when unlogged
            val pulseScale = if (level != null || riseGlow > 0f) 0.92f + breath * 0.16f + riseGlow * 0.22f else 1.0f
            val coreR = (if (level != null) 7.5f + ((level - 1.0) / 4.0).toFloat() * 4.5f else 7.0f).dp.toPx()
            val haloR = coreR * (if (level != null || riseGlow > 0f) 2.5f else 1.45f) * pulseScale

            // Outer soft radial bloom (crisp atmospheric halo, no muddy blobs)
            if (level != null || riseGlow > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(alpha = (0.48f * baseBrightness + riseGlow * 0.22f).coerceIn(0.12f, 0.72f)),
                            color.copy(alpha = (0.16f * baseBrightness + riseGlow * 0.10f).coerceIn(0.04f, 0.30f)),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = haloR,
                    ),
                    radius = haloR,
                    center = Offset(cx, cy),
                )
            }

            // Soft expanding ripple when this center was just rated
            if (activeRipple != null && activeRipple.first == center) {
                val p = activeRipple.second
                val ripR = chakraRippleRadiusPx(coreR, p)
                val ripAlpha = chakraRippleAlpha(p)
                if (ripAlpha > 0.005f) {
                    drawCircle(
                        color = color.copy(alpha = ripAlpha),
                        radius = ripR,
                        center = Offset(cx, cy),
                        style = Stroke(width = (2.2f * (1f - p * 0.55f)).dp.toPx()),
                    )
                    // Delicate trailing inner echo ring
                    val echoP = (p - 0.18f).coerceAtLeast(0f)
                    val echoAlpha = chakraRippleAlpha(echoP) * 0.55f
                    if (echoAlpha > 0.005f) {
                        drawCircle(
                            color = color.copy(alpha = echoAlpha),
                            radius = chakraRippleRadiusPx(coreR, echoP),
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.1.dp.toPx()),
                        )
                    }
                }
            }

            // Selection / drag precision ring
            if (isSelected) {
                drawCircle(
                    color = if (isDraggingThis) color else look.fg.copy(alpha = 0.85f),
                    radius = coreR + 5.dp.toPx(),
                    center = Offset(cx, cy),
                    style = Stroke(
                        width = if (isDraggingThis) 1.8.dp.toPx() else 1.4.dp.toPx(),
                        pathEffect = if (isDraggingThis) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f),
                    ),
                )
            }

            // Live 5-dot vertical drag gauge next to the center while dragging in place
            if (isDraggingThis) {
                val dragLvl = draggingState!!.second
                val gx = (cx + coreR + 18.dp.toPx()).coerceAtMost(w - 10.dp.toPx())
                val span = 44.dp.toPx()
                val topY = (cy - span / 2f).coerceAtLeast(10.dp.toPx())
                val botY = (topY + span).coerceAtMost(h - 10.dp.toPx())
                drawLine(
                    color = look.grid.copy(alpha = 0.65f),
                    start = Offset(gx, topY),
                    end = Offset(gx, botY),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                for (step in 1..5) {
                    val frac = 1f - (step - 1) / 4f
                    val sy = topY + (botY - topY) * frac
                    val activeStep = step == dragLvl
                    val litStep = step <= dragLvl
                    drawCircle(
                        color = if (litStep) color else look.grid.copy(alpha = 0.6f),
                        radius = if (activeStep) 3.8.dp.toPx() else 2.0.dp.toPx(),
                        center = Offset(gx, sy),
                    )
                }
            }

            // Core light orb + ink contour
            if (level != null || riseGlow > 0.1f) {
                drawCircle(
                    color = color.copy(alpha = (0.24f + 0.68f * baseBrightness).coerceIn(0.25f, 0.96f)),
                    radius = coreR * (0.96f + 0.08f * breath + riseGlow * 0.10f),
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = color,
                    radius = coreR * (0.96f + 0.08f * breath + riseGlow * 0.10f),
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
            val glyphTint = if (level != null || riseGlow > 0.25f) {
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
            fontFamily = houseTitle(look),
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
    left: Int,
    chosen: Boolean,
    look: LookTokens,
    onRate: (Int) -> Unit,
    onClose: () -> Unit,
    onWrite: (() -> Unit)? = null,
    onRise: (() -> Unit)? = null,
) {
    val color = chakraColor(reading.center, look)
    val panelBg = if (look.light) Color(0xFFF6F1E6) else Color(0xFF131E2C)
    val currentRounded = reading.level?.let { kotlin.math.round(it).toInt().coerceIn(1, 5) }

    Column(
        Modifier
            .fillMaxWidth()
            .housePane(panelBg, color.copy(alpha = 0.55f), 18.dp, edge = color.copy(alpha = 0.55f))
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
                if (chosen) "Back" else if (left == 0) "All seven done" else "$left to go",
                color = look.dim,
                fontSize = 12.sp,
                fontFamily = look.face,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = chosen, onClick = onClose)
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
                            fontFamily = houseTitle(look),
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
        if (onWrite != null || onRise != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOfNotNull(onWrite?.let { "Write about it" to it }, onRise?.let { "Breathe through all seven" to it }).forEach { (words, go) ->
                Box(Modifier.weight(if (words.length > 16) 1.5f else 1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = go), contentAlignment = Alignment.Center) { Text(words, color = look.fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, fontFamily = look.face, maxLines = 1) }
            }
        }
    }
}
