package app.ultimate.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.ultimate.core.AliveColors
import app.ultimate.core.HudFrameCap
import app.ultimate.core.LocalAlive
import app.ultimate.core.Tool
import app.ultimate.core.motionOn
import app.ultimate.orb.Buddy
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Where every tool sits on the globe, and which one you touched. Pure. */
internal object GlobeMath {
    class Spot(val x: Float, val y: Float, val z: Float)

    /** Place [i] of [n], spread evenly over a ball of radius 1. */
    fun place(i: Int, n: Int): Spot {
        val y = 1f - 2f * (i + 0.5f) / n; val r = sqrt(1f - y * y); val a = i * 2.3999632f
        return Spot(cos(a) * r, y, sin(a) * r)
    }

    /** The place after turning by [yaw] and leaning by [lean]. z is towards you. */
    fun turn(s: Spot, yaw: Float, lean: Float): Spot {
        val x = s.x * cos(yaw) + s.z * sin(yaw); val z = s.z * cos(yaw) - s.x * sin(yaw)
        return Spot(x, s.y * cos(lean) - z * sin(lean), s.y * sin(lean) + z * cos(lean))
    }

    /** It rocks slowly while it turns, two turns to a rock, so the tools at the very top and bottom come round to you as well. */
    fun lean(yaw: Float) = 0.36f * cos(yaw / 2)

    /** How big something at depth [z] looks: 1 at the front, smaller behind. */
    fun size(z: Float) = 0.62f + 0.38f * (z + 1f) / 2f
    fun shine(z: Float) = 0.18f + 0.82f * ((z + 0.55f) / 1.55f).coerceIn(0f, 1f)

    /** The tool under a touch at [x], [y] (in radii from the middle), the front one if they overlap; null when it hit none within [near]. */
    fun hit(spots: List<Spot>, x: Float, y: Float, near: Float): Int? = spots.indices.filter { spots[it].z > -0.1f }
        .map { it to (abs(spots[it].x - x) to abs(spots[it].y - y)) }.filter { (_, d) -> d.first < near && d.second < near }.maxByOrNull { (i, _) -> spots[i].z }?.first

    /** The tool that faces you. */
    fun facing(spots: List<Spot>): Int = spots.indices.maxByOrNull { spots[it].z } ?: 0
    fun slow(v: Float, dt: Float) = v * exp(-1.5f * dt)
}

/**
 * Every tool on a globe you can spin, with your helper sitting on top. Swipe it sideways, tap a tool to open it. It turns by itself for a few
 * seconds after a touch and then rests. The same tools are in the list below, for reading out loud and for finding one by name.
 */
@Composable
internal fun ToolGlobe(tools: List<Tool>, onOpen: (Tool) -> Unit, modifier: Modifier = Modifier) {
    val field = LocalAlive.current; val motion = motionOn(); val haptics = LocalHapticFeedback.current; val scope = rememberCoroutineScope()
    val home = remember(tools.size) { tools.indices.map { GlobeMath.place(it, tools.size) } }
    val icons = tools.map { key(it.id) { rememberVectorPainter(it.icon) } }; val lights = remember(tools) { tools.map { AliveColors.of(it.id) } }
    var yaw by remember { mutableFloatStateOf(0.6f) }; var spin by remember { mutableFloatStateOf(0f) }; var held by remember { mutableStateOf(false) }
    val open by rememberUpdatedState(onOpen); val opening = remember { Animatable(if (motion) 0.4f else 1f) }
    LaunchedEffect(Unit) { opening.animateTo(1f, spring(0.55f, 90f)) }
    if (motion && field != null) LaunchedEffect(field) {
        var last = 0L
        while (true) {
            if (!field.awake && abs(spin) < 0.02f) { last = 0L; snapshotFlow { field.awake || abs(spin) >= 0.02f }.first { it } }
            withInfiniteAnimationFrameNanos { now -> if (HudFrameCap.shouldEmit(now, last, 15_000_000L)) { val dt = HudFrameCap.dtSeconds(now, last); last = now; if (!held) { spin = GlobeMath.slow(spin, dt); yaw += (spin + if (field.awake) 0.14f else 0f) * dt } } }
        }
    }
    fun spots(): List<GlobeMath.Spot> = home.map { GlobeMath.turn(it, yaw, GlobeMath.lean(yaw)) }
    val front by remember(tools) { derivedStateOf { GlobeMath.facing(spots()) } }
    var glad by remember { mutableStateOf(0) }; val hop = remember { Animatable(0f) }; val pep by Buddy.pep.collectAsState()
    LaunchedEffect(glad) { if (glad > 0) { delay(1_600); glad = 0 } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(306.dp), contentAlignment = Alignment.TopCenter) {
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = "All ${tools.size} tools on a globe. Swipe to spin, tap one to open it." }
                    .pointerInput(tools) {
                        detectHorizontalDragGestures(onDragStart = { held = true; spin = 0f }, onDragEnd = { held = false }, onDragCancel = { held = false }) { c, dx ->
                            c.consume(); val r = radius(size.width.toFloat(), density); val by = dx / r; yaw += by
                            val dt = (c.uptimeMillis - c.previousUptimeMillis).coerceAtLeast(4L) / 1000f; spin = (spin * 0.6f + by / dt * 0.4f).coerceIn(-9f, 9f)
                        }
                    }
                    .pointerInput(tools) {
                        detectTapGestures(onPress = { spin = 0f }) { at ->
                            val r = radius(size.width.toFloat(), density); val c = middle(size.width.toFloat(), r, density)
                            GlobeMath.hit(spots(), (at.x - c.x) / r, -(at.y - c.y) / r, 27.dp.toPx() / r)?.let { haptics.performHapticFeedback(HapticFeedbackType.LongPress); open(tools[it]) }
                        }
                    },
            ) {
                val r = radius(size.width, density); val c = middle(size.width, r, density); val s = spots(); val big = opening.value
                drawCircle(Brush.radialGradient(listOf(AliveColors.violet.copy(alpha = 0.22f), AliveColors.blue.copy(alpha = 0.08f), Color.Transparent), c, r * 1.35f), r * 1.35f, c)
                for (i in s.indices.sortedBy { s[it].z }) {
                    val p = s[i]; val k = GlobeMath.size(p.z) * (0.4f + 0.6f * big) * if (i == front) 1.22f else 1f; val side = 45.dp.toPx() * k; val shine = GlobeMath.shine(p.z)
                    val at = Offset(c.x + p.x * r * big - side / 2, c.y - p.y * r * big - side / 2); val round = CornerRadius(side * 0.30f); val (a, b) = lights[i]
                    if (i == front) drawCircle(Brush.radialGradient(listOf(a.copy(alpha = 0.55f), Color.Transparent), at + Offset(side / 2, side / 2), side), side, at + Offset(side / 2, side / 2))
                    drawRoundRect(Brush.linearGradient(listOf(a, b), at, at + Offset(side, side)), at, Size(side, side), round, alpha = shine)
                    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.Transparent), at.y, at.y + side * 0.5f), at, Size(side, side * 0.5f), round, alpha = shine * 0.6f)
                    val mark = side * 0.56f
                    translate(at.x + (side - mark) / 2, at.y + (side - mark) / 2) { with(icons[i]) { draw(Size(mark, mark), alpha = shine, colorFilter = ColorFilter.tint(Color.White)) } }
                }
            }
            // The helper sits on top of the world. Tap it and it hops.
            if (tools.any { it.id == "orb" }) BuddyFace(
                Buddy.look(androidx.compose.ui.platform.LocalContext.current), if (glad > 0) Mood.Happy else Mood.Calm,
                Modifier.offset(y = 2.dp).size(58.dp).graphicsLayer { translationY = -hop.value * 26.dp.toPx(); scaleY = 1f + 0.10f * hop.value; scaleX = 1f - 0.07f * hop.value }.pointerInput(Unit) {
                    detectTapGestures { glad++; haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (motion) scope.launch { hop.animateTo(1f, tween(170)); hop.animateTo(0f, spring(0.35f, 420f)) } }
                },
                pep = pep,
            )
        }
        val t = tools.getOrNull(front)
        if (t != null) {
            Text(t.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            Text(t.tagline, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun radius(width: Float, density: Float) = minOf(width * 0.40f, 116f * density)
/** The middle of the globe: far enough down to leave room for the helper on top. */
private fun middle(width: Float, r: Float, density: Float) = Offset(width / 2, 54f * density + r)
