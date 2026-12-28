package app.ultimate.home

import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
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
import app.ultimate.orb.OrbService
import androidx.compose.foundation.clickable
import app.ultimate.orb.Mood
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Every tool on a globe you can spin, with your helper sitting on top. Push the ball any way you like, tap a tool to open it; up and down beside the ball scrolls the page. It turns by itself for a few
 * seconds after a touch and then rests. The same tools are in the list below, for reading out loud and for finding one by name.
 */
@Composable
internal fun ToolGlobe(tools: List<Tool>, onOpen: (Tool) -> Unit, modifier: Modifier = Modifier) {
    val field = LocalAlive.current; val motion = motionOn(); val haptics = LocalHapticFeedback.current; val scope = rememberCoroutineScope()
    val home = remember(tools.size) { tools.indices.map { GlobeMath.place(it, tools.size) } }
    val icons = tools.map { key(it.id) { rememberVectorPainter(it.icon) } }; val lights = remember(tools) { tools.map { AliveColors.of(it.id) } }
    var lie by remember { mutableStateOf(GlobeMath.Lie.START) }; var spin by remember { mutableStateOf(Offset.Zero) }; var held by remember { mutableStateOf(false) }
    val open by rememberUpdatedState(onOpen); val opening = remember { Animatable(if (motion) 0.4f else 1f) }
    LaunchedEffect(Unit) { opening.animateTo(1f, spring(0.55f, 90f)) }
    if (motion && field != null) LaunchedEffect(field) {
        var last = 0L
        while (true) {
            if (!field.awake && spin.getDistance() < 0.02f) { last = 0L; snapshotFlow { field.awake || spin.getDistance() >= 0.02f }.first { it } }
            withInfiniteAnimationFrameNanos { now -> if (HudFrameCap.shouldEmit(now, last, 15_000_000L)) { val dt = HudFrameCap.dtSeconds(now, last); last = now; if (!held) { spin *= GlobeMath.slow(1f, dt); val idle = if (field.awake) 1f else 0f; lie = lie.roll((spin.x + idle * GlobeMath.IDLE_RIGHT) * dt, (spin.y + idle * GlobeMath.IDLE_DOWN) * dt) } } }
        }
    }
    fun spots(): List<GlobeMath.Spot> = home.map(lie::of)
    val front by remember(tools) { derivedStateOf { GlobeMath.facing(spots()) } }
    val recallContext = androidx.compose.ui.platform.LocalContext.current
    var glad by remember { mutableStateOf(0) }; val hop = remember { Animatable(0f) }; val pep by Buddy.pep.collectAsState()
    LaunchedEffect(glad) { if (glad > 0) { delay(1_600); glad = 0 } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(336.dp), contentAlignment = Alignment.TopCenter) {
            Canvas(
                Modifier.fillMaxSize().semantics { contentDescription = "All ${tools.size} tools on a globe. Push it any way to turn it, tap one to open it." }
                    .pointerInput(tools) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false); val r = radius(size.width.toFloat(), density); val c = middle(size.width.toFloat(), r, density)
                            val ball = (down.position - c).getDistance() < r * 1.1f
                            fun push(p: PointerInputChange, by: Offset) {
                                val d = if (ball) by / r else Offset(by.x / r, 0f); lie = lie.roll(d.x, d.y)
                                val dt = (p.uptimeMillis - p.previousUptimeMillis).coerceAtLeast(4L) / 1000f; val v = spin * 0.6f + d * (0.4f / dt); spin = if (v.getDistance() > 9f) v * (9f / v.getDistance()) else v
                            }
                            // On the ball every way turns it. Beside it only sideways does, so the page still scrolls there.
                            val first = if (ball) awaitTouchSlopOrCancellation(down.id) { p, _ -> p.consume() } else awaitHorizontalTouchSlopOrCancellation(down.id) { p, _ -> p.consume() }
                            if (first != null) { held = true; spin = Offset.Zero
                                try { if (ball) drag(first.id) { p -> push(p, p.positionChange()); p.consume() } else horizontalDrag(first.id) { p -> push(p, p.positionChange()); p.consume() } } finally { held = false } }
                        }
                    }
                    .pointerInput(tools) {
                        detectTapGestures(onPress = { spin = Offset.Zero }) { at ->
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
            // The helper sits on top of the world. Tap to bring the floating helper back.
            if (tools.any { it.id == "orb" }) BuddyFace(
                Buddy.look(androidx.compose.ui.platform.LocalContext.current), if (glad > 0) Mood.Happy else Mood.Calm,
                Modifier.offset(y = 2.dp).size(58.dp).graphicsLayer { translationY = -hop.value * 26.dp.toPx(); scaleY = 1f + 0.10f * hop.value; scaleX = 1f - 0.07f * hop.value }.semantics { contentDescription = "Bring ${app.ultimate.orb.Called.now} back" }.clickable {
                    if (!OrbService.recall(recallContext)) tools.firstOrNull { it.id == "orb" }?.let { open(it) }
                    glad++; haptics.performHapticFeedback(HapticFeedbackType.LongPress); if (motion) scope.launch { hop.animateTo(1f, tween(170)); hop.animateTo(0f, spring(0.35f, 420f)) }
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

private fun radius(width: Float, density: Float) = minOf(width * 0.40f, 130f * density)
/** The middle of the globe: far enough down to leave room for the helper on top. */
private fun middle(width: Float, r: Float, density: Float) = Offset(width / 2, 54f * density + r)
