package app.ultimate.fusion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.HudMotion
import app.ultimate.core.PulseTempo
import app.ultimate.core.motionOn
import app.ultimate.core.rememberHudFrameClock
import app.ultimate.core.rememberLightTick
import app.ultimate.launcher.Backdrop
import app.ultimate.launcher.LocalLook
import app.ultimate.launcher.LookTokens
import kotlin.math.roundToInt

/**
 * A dark living blueprint plane of named places from [Blueprints]. The current place pulses slowly
 * (~50-60 cycles/min, clamped by [PulseTempo]) while neighbouring places stay dim. Cheap to draw
 * (one cached hairline grid + single Canvas pass), freezes when backgrounded, and becomes a still
 * HUD with a calm static glow when reduced motion is enabled. Reads [LocalLook] tokens only.
 */
@Composable
fun BlueprintMapView(
    places: List<Blueprints.Place>,
    currentPlaceId: String? = null,
    onSelectPlace: ((Blueprints.Place) -> Unit)? = null,
    pulseCpm: Float = PulseTempo.DEFAULT_CPM,
    modifier: Modifier = Modifier,
) {
    val look = LocalLook.current.let { if (it == LookTokens.Default) LookTokens.Pulse else it }
    val motion = motionOn()
    val lightTick = rememberLightTick()
    val layout = remember(places, currentPlaceId) { BlueprintMapMath.layout(places, currentPlaceId) }
    val hasCurrent = layout.nodes.any { it.isCurrent }
    val frameMs by rememberHudFrameClock(active = hasCurrent, motion = motion)
    val pulseLevel = PulseTempo.level(frameMs, pulseCpm, reducedMotion = !motion)
    val activeScale by animateFloatAsState(if (hasCurrent) 1f else 0.96f, HudMotion.overshootSpring(motion), label = "bp")
    val shape = RoundedCornerShape(22.dp)
    val surfaceColors = if (look.light) Backdrop.Paper.colors else Backdrop.Pulse.colors
    val currentNode = layout.nodes.firstOrNull { it.isCurrent }

    Column(
        modifier.clip(shape)
            .background(Brush.verticalGradient(surfaceColors))
            .border(BorderStroke(1.dp, look.grid), shape)
            .semantics { contentDescription = BlueprintMapMath.describeMap(layout) },
    ) {
        // Header strip: current place readout + explicit status badge (never colour-only).
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("BLUEPRINT PLANE", color = look.dim, fontSize = 10.sp, letterSpacing = 1.8.sp, fontFamily = look.face)
                Text(
                    currentNode?.label ?: if (layout.nodes.isEmpty()) "No mapped places" else "${layout.nodes.size} mapped places",
                    color = look.fg,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = look.face,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(if (hasCurrent) look.glow.copy(alpha = 0.45f) else look.grid.copy(alpha = 0.45f))
                    .border(BorderStroke(1.dp, if (hasCurrent) look.pulse.copy(alpha = 0.7f) else look.grid), RoundedCornerShape(50))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    Modifier.size(6.dp).clip(CircleShape).then(
                        if (hasCurrent) Modifier.background(look.pulse) else Modifier.border(1.dp, look.dim, CircleShape),
                    ),
                )
                Text(
                    if (hasCurrent) (if (motion) "PULSING" else "STILL HUD") else "IDLE",
                    color = if (hasCurrent) look.pulse else look.dim,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    fontFamily = look.face,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(look.grid))

        if (layout.nodes.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(18.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Walk a route twice and name it to see your living blueprint plane here.",
                    color = look.dim,
                    fontSize = 13.sp,
                    fontFamily = look.face,
                )
            }
        } else {
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f)
                    .drawWithCache {
                        val gridStep = 28.dp.toPx()
                        val hairline = 0.75.dp.toPx()
                        val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                        onDrawBehind {
                            // Cheap static blueprint grid.
                            var x = gridStep
                            while (x < size.width) {
                                drawLine(look.grid.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), hairline)
                                x += gridStep
                            }
                            var y = gridStep
                            while (y < size.height) {
                                drawLine(look.grid.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), hairline)
                                y += gridStep
                            }
                            // Subtle architectural sightlines between places.
                            for ((a, b) in layout.links) {
                                val na = layout.nodes[a]; val nb = layout.nodes[b]
                                drawLine(
                                    look.grid.copy(alpha = 0.85f),
                                    Offset(na.nx * size.width, na.ny * size.height),
                                    Offset(nb.nx * size.width, nb.ny * size.height),
                                    1.dp.toPx(),
                                    pathEffect = dash,
                                )
                            }
                        }
                    },
            ) {
                val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val minDim = minOf(wPx, hPx)

                // Single Canvas pass for all place footprints, dim neighbours, and the slow-pulsing current place.
                Canvas(Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    for (node in layout.nodes) {
                        val c = Offset(node.nx * size.width, node.ny * size.height)
                        val r = node.radiusFraction * minDim * (if (node.isCurrent) activeScale else 1f)
                        if (node.isCurrent) {
                            // Slow breath halo (50-60 cpm, or calm static glow when reduced motion is enabled).
                            val haloRadius = r * (1.25f + 0.48f * pulseLevel)
                            val haloAlpha = 0.12f + 0.24f * (1f - pulseLevel * 0.45f)
                            drawCircle(
                                Brush.radialGradient(
                                    listOf(look.pulse.copy(alpha = haloAlpha), look.glow.copy(alpha = haloAlpha * 0.5f), Color.Transparent),
                                    center = c,
                                    radius = haloRadius,
                                ),
                                radius = haloRadius,
                                center = c,
                            )
                            // Outer breath ring + inner solid core ring (shape distinguishes current from dim neighbours).
                            drawCircle(look.pulse.copy(alpha = 0.30f + 0.45f * (1f - pulseLevel)), haloRadius * 0.88f, c, style = Stroke(1.dp.toPx()))
                            // Footprint cells inside the place.
                            val cellR = (r * 0.14f).coerceIn(1.8.dp.toPx(), 4.dp.toPx())
                            for ((dx, dy) in node.cells) {
                                drawCircle(look.pulse.copy(alpha = 0.28f + 0.20f * pulseLevel), cellR, Offset(c.x + dx * r * 0.68f, c.y + dy * r * 0.68f))
                            }
                            drawCircle(look.pulse, r * 0.95f, c, style = Stroke(1.6.dp.toPx()))
                            drawCircle(look.pulse, 3.5.dp.toPx(), c)
                        } else {
                            // Dim neighbouring place: faint cells + dashed hairline ring, never competing with the current place.
                            val cellR = (r * 0.12f).coerceIn(1.5.dp.toPx(), 3.dp.toPx())
                            for ((dx, dy) in node.cells) {
                                drawCircle(look.dim.copy(alpha = 0.22f), cellR, Offset(c.x + dx * r * 0.65f, c.y + dy * r * 0.65f))
                            }
                            drawCircle(look.dim.copy(alpha = 0.48f), r * 0.88f, c, style = Stroke(1.dp.toPx(), pathEffect = dash))
                            drawCircle(look.dim.copy(alpha = 0.65f), 2.5.dp.toPx(), c)
                        }
                    }
                }

                // Tappable labels positioned cleanly beneath each node, with TalkBack descriptions.
                val density = androidx.compose.ui.platform.LocalDensity.current
                val labelW = 112.dp
                val halfW = with(density) { (labelW / 2).roundToPx() }
                val labelH = with(density) { 38.dp.roundToPx() }
                val padPx = with(density) { 6.dp.roundToPx() }
                for (node in layout.nodes) {
                    val cx = (node.nx * wPx).roundToInt()
                    val cy = (node.ny * hPx + node.radiusFraction * minDim + padPx).roundToInt()
                    val clampedX = (cx - halfW).coerceIn(padPx, (wPx.roundToInt() - halfW * 2 - padPx).coerceAtLeast(padPx))
                    val clampedY = cy.coerceIn(padPx, (hPx.roundToInt() - labelH - padPx).coerceAtLeast(padPx))
                    Column(
                        Modifier.offset { IntOffset(clampedX, clampedY) }
                            .width(labelW)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (onSelectPlace != null) Modifier.clickable { lightTick(); onSelectPlace(node.place) }
                                else Modifier,
                            )
                            .semantics(mergeDescendants = true) { contentDescription = BlueprintMapMath.describePlace(node) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (node.isCurrent) "● ${node.label}" else node.label,
                            color = if (node.isCurrent) look.fg else look.dim,
                            fontSize = if (node.isCurrent) 12.sp else 11.sp,
                            fontWeight = if (node.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                            fontFamily = look.face,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (node.isCurrent) "HERE · ${node.visits}×" else "${node.visits}×",
                            color = if (node.isCurrent) look.pulse else look.dim.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            fontFamily = look.face,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
