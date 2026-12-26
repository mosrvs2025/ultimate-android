package app.ultimate.declutter

import app.ultimate.core.alive.houseBackdrop
import app.ultimate.core.LocalAlive
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlin.math.PI
import kotlin.math.sin

internal val DeclutterAmberDark = Color(0xFFFFC857)
internal val DeclutterAmberLight = Color(0xFF9C6500)

internal fun declutterAmber(look: LookTokens): Color = if (look.light) DeclutterAmberLight else DeclutterAmberDark

internal fun declutterCardBg(look: LookTokens): Color =
    if (look.light) Color(0xFFFFFDF8) else Color(0xFF0E1621)

internal fun declutterCardElevatedBg(look: LookTokens): Color =
    if (look.light) Color(0xFFF6F1E6) else Color(0xFF131E2C)

internal fun declutterCardStackBg(look: LookTokens): Color =
    if (look.light) Color(0xFFEDE6D8) else Color(0xFF0A111A)

internal val MonoNum = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum")

/**
 * Drafting-desk surface behind Declutter: Pulse HUD deep slate or Paper warm vellum,
 * etched with subtle hairline coordinate rules and corner registration ticks.
 */
@Composable
internal fun DeskBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val look = LocalLook.current
    val ruled = LocalAlive.current == null
    val ruleColor = look.grid.copy(alpha = if (look.light) 0.35f else 0.42f)
    Box(
        modifier
            .fillMaxSize()
            .houseBackdrop(look)
            .drawBehind {
                if (!ruled) return@drawBehind
                val step = 36.dp.toPx()
                val stroke = 0.75.dp.toPx()
                // Subtle horizontal desk rules with tiny corner registration crosshairs.
                var y = step * 2f
                while (y < size.height) {
                    drawLine(ruleColor.copy(alpha = ruleColor.alpha * 0.45f), Offset(0f, y), Offset(size.width, y), stroke)
                    y += step * 2f
                }
                val tick = 7.dp.toPx()
                val inset = 14.dp.toPx()
                val markColor = look.pulse.copy(alpha = if (look.light) 0.25f else 0.32f)
                // Top-left and bottom-right drafting registration marks.
                drawLine(markColor, Offset(inset, inset), Offset(inset + tick, inset), 1.2.dp.toPx())
                drawLine(markColor, Offset(inset, inset), Offset(inset, inset + tick), 1.2.dp.toPx())
                drawLine(markColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - tick, size.height - inset), 1.2.dp.toPx())
                drawLine(markColor, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - tick), 1.2.dp.toPx())
            },
        content = content,
    )
}

/**
 * Hand-inked vector glyphs for each Declutter pile and empty/done state.
 * Drawn directly in Canvas so they scale crisply across dark Pulse and light Paper looks with zero asset bloat.
 */
internal enum class DeclutterGlyphKind { NotUsed, Replaceable, ClearDesk }

@Composable
internal fun PileGlyph(
    kind: DeclutterGlyphKind,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = (w * 0.085f).coerceAtLeast(1.8.dp.toPx()), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            DeclutterGlyphKind.NotUsed -> {
                // Hand-inked hourglass / idle time glyph.
                drawLine(tint, Offset(w * 0.22f, h * 0.16f), Offset(w * 0.78f, h * 0.16f), stroke.width, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.84f), Offset(w * 0.78f, h * 0.84f), stroke.width, StrokeCap.Round)
                val glass = Path().apply {
                    moveTo(w * 0.28f, h * 0.16f)
                    cubicTo(w * 0.28f, h * 0.40f, w * 0.47f, h * 0.45f, w * 0.50f, h * 0.50f)
                    cubicTo(w * 0.53f, h * 0.45f, w * 0.72f, h * 0.40f, w * 0.72f, h * 0.16f)
                    moveTo(w * 0.28f, h * 0.84f)
                    cubicTo(w * 0.28f, h * 0.60f, w * 0.47f, h * 0.55f, w * 0.50f, h * 0.50f)
                    cubicTo(w * 0.53f, h * 0.55f, w * 0.72f, h * 0.60f, w * 0.72f, h * 0.84f)
                }
                drawPath(glass, tint, style = stroke)
                // Settled sand pool at bottom.
                val sand = Path().apply {
                    moveTo(w * 0.35f, h * 0.80f)
                    quadraticTo(w * 0.50f, h * 0.66f, w * 0.65f, h * 0.80f)
                    close()
                }
                drawPath(sand, tint.copy(alpha = 0.38f))
            }
            DeclutterGlyphKind.Replaceable -> {
                // Interlocking twin rings with a clean fold-in spark: external app folded into Ultimate.
                val r = w * 0.25f
                drawCircle(tint.copy(alpha = 0.45f), r, Offset(w * 0.36f, h * 0.52f), style = stroke)
                drawCircle(tint, r, Offset(w * 0.64f, h * 0.48f), style = stroke)
                // Small crisp arrow/spark inside the right (Ultimate) ring.
                val mark = Path().apply {
                    moveTo(w * 0.58f, h * 0.48f)
                    lineTo(w * 0.63f, h * 0.53f)
                    lineTo(w * 0.72f, h * 0.42f)
                }
                drawPath(mark, tint, style = stroke)
            }
            DeclutterGlyphKind.ClearDesk -> {
                // Tidy index card outline with hand-inked checkmark.
                drawRoundRect(
                    tint.copy(alpha = 0.45f),
                    topLeft = Offset(w * 0.16f, h * 0.22f),
                    size = Size(w * 0.68f, h * 0.58f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke,
                )
                drawLine(tint.copy(alpha = 0.45f), Offset(w * 0.18f, h * 0.36f), Offset(w * 0.82f, h * 0.36f), stroke.width * 0.75f)
                val check = Path().apply {
                    moveTo(w * 0.34f, h * 0.58f)
                    lineTo(w * 0.46f, h * 0.69f)
                    lineTo(w * 0.68f, h * 0.46f)
                }
                drawPath(check, tint, style = stroke)
            }
        }
    }
}

/**
 * Freed space shown as a filling graduated vessel (laboratory ink beaker).
 * Liquid level animates on a critically damped / low-bounce spring when motion is enabled,
 * and snaps cleanly with a flat meniscus when reduced motion is on.
 */
@Composable
internal fun FreedSpaceVessel(
    fillFraction: Float,
    accent: Color,
    description: String,
    modifier: Modifier = Modifier,
    width: Dp = 56.dp,
    height: Dp = 76.dp,
) {
    val look = LocalLook.current
    val motion = motionOn()
    val clamped = fillFraction.coerceIn(0f, 1f)
    val animatedFill by animateFloatAsState(
        targetValue = clamped,
        animationSpec = if (motion) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "vesselFill",
    )
    val wavePhase = if (motion && animatedFill > 0.02f && animatedFill < 0.98f) {
        rememberInfiniteTransition(label = "meniscus").animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI.toFloat()),
            animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing)),
            label = "wave",
        ).value
    } else {
        0f
    }

    Canvas(
        modifier
            .size(width, height)
            .semantics { contentDescription = description },
    ) {
        val w = size.width
        val h = size.height
        val strokePx = 1.6.dp.toPx()
        val neckTop = h * 0.08f
        val bodyTop = h * 0.16f
        val left = w * 0.16f
        val right = w * 0.84f
        val bottom = h * 0.92f
        val corner = w * 0.16f

        val vesselPath = Path().apply {
            moveTo(left - w * 0.05f, neckTop)
            lineTo(left, bodyTop)
            lineTo(left, bottom - corner)
            quadraticTo(left, bottom, left + corner, bottom)
            lineTo(right - corner, bottom)
            quadraticTo(right, bottom, right, bottom - corner)
            lineTo(right, bodyTop)
            lineTo(right + w * 0.05f, neckTop)
        }

        // Subtle interior glass tint matching the vessel silhouette.
        val inset = strokePx * 0.6f
        val fillClip = Path().apply {
            val l = left + inset
            val r = right - inset
            val b = bottom - inset
            val c = (corner - inset).coerceAtLeast(1f)
            moveTo(l, bodyTop)
            lineTo(l, b - c)
            quadraticTo(l, b, l + c, b)
            lineTo(r - c, b)
            quadraticTo(r, b, r, b - c)
            lineTo(r, bodyTop)
            close()
        }
        drawPath(fillClip, look.grid.copy(alpha = if (look.light) 0.18f else 0.28f))

        // Liquid ink body with curved meniscus.
        if (animatedFill > 0.005f) {
            clipPath(fillClip) {
                val usableH = bottom - bodyTop - 4.dp.toPx()
                val surfaceY = bottom - usableH * animatedFill
                val amp = if (motion) 2.2.dp.toPx() else 0f
                val liquid = Path().apply {
                    moveTo(left, bottom)
                    lineTo(left, surfaceY)
                    val steps = 16
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        val x = left + (right - left) * t
                        // Subtle concave meniscus + gentle wave when motion is on.
                        val meniscusDip = sin(PI.toFloat() * t) * 1.4.dp.toPx()
                        val ripple = sin(wavePhase + t * PI.toFloat() * 2f) * amp
                        lineTo(x, surfaceY + meniscusDip + ripple)
                    }
                    lineTo(right, bottom)
                    close()
                }
                drawPath(
                    liquid,
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.92f), accent.copy(alpha = 0.58f)),
                        startY = surfaceY,
                        endY = bottom,
                    ),
                )
                // Bright meniscus rim highlight.
                drawLine(
                    color = accent,
                    start = Offset(left + 2.dp.toPx(), surfaceY + 1.dp.toPx()),
                    end = Offset(right - 2.dp.toPx(), surfaceY + 1.dp.toPx()),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

        // Hand-inked vessel wall outline.
        drawPath(
            vesselPath,
            color = look.fg.copy(alpha = if (look.light) 0.72f else 0.78f),
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Graduated volume tick marks along the right wall.
        val tickColor = look.fg.copy(alpha = if (look.light) 0.42f else 0.45f)
        for (i in 1..4) {
            val y = bottom - (bottom - bodyTop) * (i / 5f)
            val tickLen = if (i % 2 == 0) w * 0.16f else w * 0.10f
            drawLine(tickColor, Offset(right - tickLen, y), Offset(right - strokePx, y), 1.1.dp.toPx(), StrokeCap.Round)
        }
    }
}

/**
 * Architectural HUD / archival index card frame: crisp hairline border, optional top ruled tab header
 * like an index card on a drafting desk.
 */
@Composable
internal fun IndexCardSurface(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    backgroundColor: Color? = null,
    headerTag: String? = null,
    headerCounter: String? = null,
    accent: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val look = LocalLook.current
    val bg = backgroundColor ?: declutterCardBg(look)
    val border = borderColor ?: look.grid
    val shape = RoundedCornerShape(18.dp)
    val ruleTint = (accent ?: look.pulse).copy(alpha = if (look.light) 0.35f else 0.42f)

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape),
    ) {
        if (headerTag != null || headerCounter != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(declutterCardElevatedBg(look))
                    .drawBehind {
                        // Signature index-card double horizontal rule.
                        val y1 = size.height - 3.dp.toPx()
                        val y2 = size.height - 0.8.dp.toPx()
                        drawLine(ruleTint, Offset(0f, y1), Offset(size.width, y1), 1.dp.toPx())
                        drawLine(border.copy(alpha = 0.6f), Offset(0f, y2), Offset(size.width, y2), 0.75.dp.toPx())
                    }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (headerTag != null) {
                    Text(
                        headerTag.uppercase(),
                        color = accent ?: look.pulse,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (headerCounter != null) {
                    Text(
                        headerCounter,
                        style = MonoNum,
                        color = look.dim,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Angled archival ink stamp displayed while dragging a deck card (KEEP · 90D / FILE TO REMOVE / LATER). */
@Composable
internal fun StampSeal(
    label: String,
    color: Color,
    rotationDeg: Float,
    alpha: Float,
    modifier: Modifier = Modifier,
) {
    if (alpha <= 0.02f) return
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .graphicsLayer {
                this.alpha = alpha.coerceIn(0f, 1f)
                rotationZ = rotationDeg
            }
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(BorderStroke(2.dp, color), shape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = color,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 1.5.sp,
        )
    }
}

/** Compact monospace pill tag used for status badges (APK ONLY, REMOVED, KEPT, FAILED, PRECIOUS). */
@Composable
internal fun DeclutterTag(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.42f), shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** High-contrast large-target primary action button (min height 50.dp for Fold cover screen & TalkBack). */
@Composable
internal fun DeclutterPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val look = LocalLook.current
    val fill = if (enabled) (accent ?: look.pulse) else look.grid
    val fg = if (!enabled) look.dim else if (look.light) Color.White else Color(0xFF070B10)
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            color = fg,
            fontFamily = look.face,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Crisp outlined hairline secondary button with >= 48.dp touch height. */
@Composable
internal fun DeclutterOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
) {
    val look = LocalLook.current
    val color = if (enabled) (tint ?: look.fg) else look.dim.copy(alpha = 0.5f)
    val border = if (enabled) (tint?.copy(alpha = 0.5f) ?: look.grid) else look.grid.copy(alpha = 0.4f)
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(declutterCardElevatedBg(look).copy(alpha = if (enabled) 0.7f else 0.35f))
            .border(1.dp, border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = color,
            fontFamily = look.face,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
