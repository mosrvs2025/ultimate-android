package app.ultimate.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.ultimate.core.motionOn
import app.ultimate.inbox.Waiting
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** How liquid in a toy leans: with the phone's tilt, late and overshooting, as liquid does. Still when nothing moves. */
@Composable
private fun slosh(kick: Float = 0f): Float {
    val tilt = LocalTilt.current
    val lean by animateFloatAsState((tilt?.at?.x ?: 0f) + kick, if (motionOn()) spring(0.22f, 60f) else spring(1f, 10_000f), label = "slosh")
    return lean
}

/** Liquid up to [level] (0..1) with its surface leaning by [lean]. */
private fun DrawScope.liquid(level: Float, lean: Float, top: Color, bottom: Color) {
    if (level <= 0f) return
    val y = size.height * (1f - level); val by = (lean * size.height * 0.16f).coerceIn(-size.height * 0.2f, size.height * 0.2f)
    val p = Path().apply {
        moveTo(0f, y - by); cubicTo(size.width * 0.3f, y - by * 0.2f - size.height * 0.03f, size.width * 0.7f, y + by * 0.2f + size.height * 0.03f, size.width, y + by)
        lineTo(size.width, size.height * 1.2f); lineTo(0f, size.height * 1.2f); close()
    }
    drawPath(p, Brush.verticalGradient(listOf(top, bottom), startY = y - abs(by), endY = size.height))
}

// ---- Pages: a cube you spin ------------------------------------------------------------------------------------------------------------

/** A cube standing over the grid, one real thing on each face. Spin it sideways, fling it round, tap the face in front. */
@Composable
internal fun ToyCube(toys: Toys, modifier: Modifier = Modifier) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current; val haptic = LocalHapticFeedback.current; val density = LocalDensity.current
    val scope = rememberCoroutineScope(); val motion = motionOn(); val tilt = LocalTilt.current
    val things = toys.things; val n = things.size
    val side = 132.dp; val sidePx = with(density) { side.toPx() }
    val at = remember { Animatable(ToyMath.REST) }
    val front = Math.floorMod((at.value - ToyMath.REST).roundToInt(), n)
    val frontNow by rememberUpdatedState(things[front])
    LaunchedEffect(front) { if (at.isRunning || abs(at.value - ToyMath.REST - (at.value - ToyMath.REST).roundToInt()) > 0.02f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    fun go(to: Float) { scope.launch { if (motion) at.animateTo(to, spring(0.55f, Spring.StiffnessLow)) else at.snapTo(to) } }
    Box(modifier.fillMaxWidth().height(side + 14.dp).pointerInput(Unit) {
        val v = VelocityTracker()
        detectHorizontalDragGestures(onDragStart = { v.resetTracking() }, onDragEnd = { go(ToyMath.cubeRest(at.value, -v.calculateVelocity().x / sidePx)) }, onDragCancel = { go(ToyMath.cubeRest(at.value, 0f)) }) { c, dx ->
            c.consume(); v.addPosition(c.uptimeMillis, c.position); scope.launch { at.snapTo(at.value - dx / sidePx) }
        }
    }.pointerInput(Unit) { detectTapGestures { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); toys.touch(frontNow) } }
        .semantics {
            contentDescription = "Cube, on ${things[front].says}. Swipe sideways to spin it."
            onClick(things[front].kind.label) { toys.touch(things[front]); true }
            customActions = listOf(CustomAccessibilityAction("Next face") { go(ToyMath.cubeRest(at.value + 1f, 0f)); true }, CustomAccessibilityAction("Face before") { go(ToyMath.cubeRest(at.value - 1f, 0f)); true })
        }, contentAlignment = Alignment.Center) {
        // Its shadow on the grid under it.
        Canvas(Modifier.align(Alignment.BottomCenter).width(side * 1.25f).height(12.dp)) { drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), radius = size.width / 2f, center = center)) }
        val first = kotlin.math.floor(at.value).toInt()
        for (i in first..first + 1) {
            val t = things[Math.floorMod(i, n)]
            Box(Modifier.size(side).graphicsLayer {
                val d = i - at.value + (tilt?.at?.x ?: 0f) * 0.05f
                val (deg, edge) = FxMath.cube(d)
                // The two faces share an edge.
                translationX = d * size.width
                rotationY = deg; transformOrigin = TransformOrigin(edge, 0.5f); cameraDistance = 9f * density.density
                alpha = if (abs(d) >= 1f) 0f else 1f
            }) { Face(t, shade = { (abs(i - at.value) * 0.55f).coerceIn(0f, 0.6f) }, look, th) }
        }
    }
}

@Composable
private fun Face(t: ToyThing, shade: () -> Float, look: LookTokens, th: Palette) {
    val lean = slosh()
    val base = lerp(Color(0xFF0E141C), th.a, 0.22f)
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(lerp(base, th.a, if (t.lit) 0.5f else 0.25f), lerp(base, th.b, 0.3f)))).border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(10.dp))) {
        t.fill?.let { f -> Canvas(Modifier.fillMaxSize()) { liquid(f, lean, th.a.copy(alpha = 0.55f), th.b.copy(alpha = 0.55f)) } }
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Icon(t.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
            Column {
                Text(t.title, color = Color.White, fontSize = if (t.title.length <= 6) 28.sp else 17.sp, lineHeight = if (t.title.length <= 6) 32.sp else 20.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                if (t.line.isNotEmpty()) Text(t.line, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            }
        }
        // The face turning away is in shade: that is most of what makes it solid.
        Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = shade())) }
    }
}

// ---- Hive: cells that fill with honey ---------------------------------------------------------------------------------------------------

private val Honey = Color(0xFFFFB627); private val HoneyDeep = Color(0xFFD97706)

/** A comb of big cells over the apps: the battery and your steps are honey in them, leaning as you tilt. Touch one and it slops about. */
@Composable
internal fun ToyHoney(toys: Toys, width: Dp, modifier: Modifier = Modifier) {
    val order = listOf(ToyKind.Battery, ToyKind.Steps, ToyKind.Next, ToyKind.Music, ToyKind.Note, ToyKind.Torch)
    val cells = order.mapNotNull { toys.of(it) }.take(5)
    val top = if (cells.size >= 5) 3 else cells.size.coerceAtMost(3); val w = (width / 3f - 4.dp).coerceAtMost(116.dp); val h = w * 1.15f
    Box(modifier.fillMaxWidth().height(if (cells.size > top) h * 1.75f + 14.dp else h + 10.dp)) {
        cells.forEachIndexed { i, t ->
            val below = i >= top; val inRow = if (below) cells.size - top else top; val c = if (below) i - top else i
            HoneyCell(toys, t, Modifier.align(Alignment.TopCenter).offset(x = (w + 4.dp) * (c - (inRow - 1) / 2f), y = if (below) h * 0.75f + 4.dp else 0.dp).size(w, h))
        }
    }
}

@Composable
private fun HoneyCell(toys: Toys, t: ToyThing, modifier: Modifier) {
    val look = LocalLook.current; val haptic = LocalHapticFeedback.current; val scope = rememberCoroutineScope(); val motion = motionOn()
    var kick by remember { mutableFloatStateOf(0f) }
    val press = remember { Animatable(1f) }; val preview = LocalHomePreview.current
    val lean = slosh(kick)
    val level = remember { Animatable(if (motion && !preview) 0f else t.fill ?: 0f) }
    LaunchedEffect(t.fill) { t.fill?.let { if (motion) level.animateTo(it, spring(0.6f, 40f)) else level.snapTo(it) } }
    Box(modifier.graphicsLayer { scaleX = press.value; scaleY = press.value }.clip(HexShape).background(Brush.verticalGradient(listOf(Honey.copy(alpha = if (t.lit) 0.6f else 0.20f), HoneyDeep.copy(alpha = if (t.lit) 0.5f else 0.10f))))
        .clickable(onClickLabel = t.kind.label) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { kick = 1.6f; delay(90); kick = 0f }
            scope.launch { if (motion) { press.snapTo(0.88f); press.animateTo(1f, spring(0.3f, Spring.StiffnessMedium)) } }
            toys.touch(t)
        }.semantics(mergeDescendants = true) { contentDescription = t.says }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (t.fill != null) liquid(level.value, lean, Honey.copy(alpha = 0.95f), HoneyDeep.copy(alpha = 0.95f))
            // The wax round the cell, and light on the glass.
            val w = size.width; val h = size.height
            val p = Path().apply { moveTo(w / 2, 0f); lineTo(w, h * 0.25f); lineTo(w, h * 0.75f); lineTo(w / 2, h); lineTo(0f, h * 0.75f); lineTo(0f, h * 0.25f); close() }
            drawPath(p, Honey.copy(alpha = 0.75f), style = Stroke(3.dp.toPx()))
            drawLine(Color.White.copy(alpha = 0.35f), Offset(w * 0.10f, h * 0.32f), Offset(w * 0.10f, h * 0.55f), 3.dp.toPx(), StrokeCap.Round)
        }
        // Dark ink where there is honey behind it: the icon is higher up than the words.
        val dark = Color(0xFF241400); val pale = if (look.light && !t.lit) look.fg else Color(0xFFFFF4DC)
        val ink = if ((t.fill ?: 0f) > 0.5f) dark else pale
        Column(Modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(t.icon, null, tint = if ((t.fill ?: 0f) > 0.76f) dark else pale, modifier = Modifier.size(20.dp))
            Text(t.title, color = ink, fontSize = if (t.title.length <= 6) 20.sp else 13.sp, lineHeight = if (t.title.length <= 6) 24.sp else 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            if (t.line.isNotEmpty()) Text(t.line, color = ink.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
        }
    }
}

// ---- Bubbles: loose ones to throw --------------------------------------------------------------------------------------------------------

/** Soap bubbles floating over the apps. Throw them about: they bounce, bump and drift back up. A tap pops one and does what it says. */
@Composable
internal fun ToyBubbles(toys: Toys, modifier: Modifier = Modifier) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current; val haptic = LocalHapticFeedback.current; val scope = rememberCoroutineScope()
    val motion = motionOn(); val tilt = LocalTilt.current; val density = LocalDensity.current
    val things = toys.things.take(5)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val size = 72.dp.coerceAtMost(maxWidth / things.size * 0.98f); val r = with(density) { size.toPx() } / 2f
        val w = with(density) { maxWidth.toPx() }; val h = with(density) { maxHeight.toPx() }
        val pool = remember(things.size, r) { BubblePool(things.size, r) }
        pool.size(w, h)
        var tick by remember { mutableIntStateOf(0) }; var stir by remember { mutableIntStateOf(0) }
        val lean = tilt?.at
        // The frames stop when the last bubble does.
        LaunchedEffect(pool, stir, lean, motion) {
            if (!motion) { pool.held = -1; repeat(600) { pool.step(0.016f) }; tick++; return@LaunchedEffect }
            var last = withFrameNanos { it }
            while (true) { val now = withFrameNanos { it }; val more = pool.step((now - last) / 1e9f, lean?.x ?: 0f, lean?.y ?: 0f); last = now; tick++; if (!more) break }
        }
        things.forEachIndexed { i, t ->
            val now by rememberUpdatedState(t); val pop = remember { Animatable(0f) }
            Box(Modifier.offset { tick; pool.all[i].let { IntOffset((it.x - r).roundToInt(), (it.y - r).roundToInt()) } }.size(size)
                .graphicsLayer { val p = pop.value; val s = 1f + 0.45f * p; scaleX = s; scaleY = s; alpha = 1f - p }
                .pointerInput(pool) {
                    val v = VelocityTracker(); var x = 0f; var y = 0f
                    fun free(vx: Float, vy: Float) { pool.held = -1; pool.all[i].vx = vx.coerceIn(-9000f, 9000f); pool.all[i].vy = vy.coerceIn(-9000f, 9000f); stir++ }
                    detectDragGestures(onDragStart = { v.resetTracking(); x = pool.all[i].x; y = pool.all[i].y; pool.held = i; stir++ },
                        onDragEnd = { v.calculateVelocity().let { free(it.x, it.y) } }, onDragCancel = { free(0f, 0f) }) { c, d ->
                        c.consume(); x = (x + d.x).coerceIn(r, w - r); y = (y + d.y).coerceIn(r, h - r)
                        v.addPosition(c.uptimeMillis, Offset(x, y)); pool.all[i].x = x; pool.all[i].y = y; tick++
                    }
                }
                .pointerInput(pool) { detectTapGestures {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress); toys.touch(now)
                    scope.launch { if (motion) { pop.animateTo(1f, tween(150)); delay(500); pop.snapTo(1f); pop.animateTo(0f, spring(0.5f, Spring.StiffnessLow)) } }
                } }
                .semantics(mergeDescendants = true) { contentDescription = t.says; onClick(t.kind.label) { toys.touch(now); true } }, contentAlignment = Alignment.Center) {
                val sway = slosh()
                Canvas(Modifier.fillMaxSize().clip(CircleShape)) {
                    drawCircle(Brush.radialGradient(listOf(look.fg.copy(alpha = 0.03f), th.a.copy(alpha = if (t.lit) 0.5f else 0.22f))))
                    t.fill?.let { liquid(it, sway, th.a.copy(alpha = 0.55f), th.b.copy(alpha = 0.55f)) }
                    // Soap colours round the rim, and the window's light.
                    drawCircle(Brush.sweepGradient(listOf(Color(0xFFFF9AD5), Color(0xFF9AE6FF), Color(0xFFB8FFB0), Color(0xFFFFE89A), Color(0xFFFF9AD5))), radius = this.size.minDimension / 2f - 1.dp.toPx(), alpha = 0.8f, style = Stroke(2.dp.toPx()))
                    drawArc(Color.White.copy(alpha = 0.75f), 200f, 50f, false, Offset(this.size.width * 0.12f, this.size.height * 0.12f), this.size * 0.76f, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 9.dp)) {
                    Icon(t.icon, null, tint = look.fg, modifier = Modifier.size(18.dp))
                    Text(t.title, color = look.fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                }
            }
        }
    }
}

// ---- Shelves: things that stand on one ----------------------------------------------------------------------------------------------------

/** The top shelf: a lamp that is the torch, a jar with the battery in it, a plant your steps grow, a record player and a calendar. */
@Composable
internal fun ToyShelf(toys: Toys, modifier: Modifier = Modifier) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current; val haptic = LocalHapticFeedback.current
    val things = listOf(ToyKind.Torch, ToyKind.Battery, ToyKind.Steps, ToyKind.Music, ToyKind.Next).mapNotNull { toys.of(it) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            things.forEach { t ->
                Box(Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = t.kind.label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); toys.touch(t) }.semantics { contentDescription = t.says }, contentAlignment = Alignment.BottomCenter) {
                    when (t.kind) {
                        ToyKind.Torch -> Lamp(t.lit, th); ToyKind.Battery -> Jar(t, th, look); ToyKind.Steps -> Plant(t.fill ?: 0f, th); ToyKind.Music -> Turntable(t.lit, th); else -> TearOff(toys, th)
                    }
                }
            }
        }
        // The board they stand on.
        Box(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(3.dp)).background(Brush.verticalGradient(listOf(Color(0xFFB98553), Color(0xFF6E4A2A)))))
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
            things.forEach { t -> Text(if (t.kind == ToyKind.Torch) t.line.let { "Lamp $it".lowercase().replaceFirstChar { c -> c.uppercase() } } else t.title, color = look.dim, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face, modifier = Modifier.weight(1f).padding(horizontal = 3.dp)) }
        }
    }
}

@Composable
private fun Lamp(on: Boolean, th: Palette) {
    val light by animateFloatAsState(if (on) 1f else 0f, if (motionOn()) spring(0.4f, Spring.StiffnessMedium) else spring(1f, 10_000f), label = "lamp")
    Canvas(Modifier.size(62.dp, 90.dp)) {
        val w = size.width; val h = size.height; val l = light.coerceIn(0f, 1.2f)
        if (l > 0.01f) drawPath(Path().apply { moveTo(w * 0.26f, h * 0.40f); lineTo(w * 0.74f, h * 0.40f); lineTo(w * 1.02f, h); lineTo(-w * 0.02f, h); close() }, Brush.verticalGradient(listOf(Color(0xFFFFE9A8).copy(alpha = (0.75f * l).coerceIn(0f, 1f)), Color.Transparent)))
        drawLine(Color(0xFFB9C2CC), Offset(w / 2, h * 0.38f), Offset(w / 2, h * 0.95f), 3.dp.toPx())
        drawRoundRect(Color(0xFFB9C2CC), Offset(w * 0.28f, h * 0.94f), Size(w * 0.44f, h * 0.06f), CornerRadius(4.dp.toPx()))
        val shade = lerp(lerp(th.b, Color(0xFF20262E), 0.45f), Color(0xFFFFD873), l.coerceIn(0f, 1f))
        drawPath(Path().apply { moveTo(w * 0.32f, h * 0.10f); lineTo(w * 0.68f, h * 0.10f); lineTo(w * 0.88f, h * 0.41f); lineTo(w * 0.12f, h * 0.41f); close() }, shade)
        // The cord you pull.
        drawLine(Color(0xFFB9C2CC), Offset(w * 0.70f, h * 0.41f), Offset(w * 0.70f, h * (0.58f + 0.05f * l)), 1.dp.toPx()); drawCircle(th.a, 2.5.dp.toPx(), Offset(w * 0.70f, h * (0.60f + 0.05f * l)))
    }
}

@Composable
private fun Jar(t: ToyThing, th: Palette, look: LookTokens) {
    val lean = slosh()
    Box(Modifier.size(50.dp, 74.dp), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.width(30.dp).height(9.dp).align(Alignment.TopCenter)) { drawRoundRect(Color(0xFFC58F5C), cornerRadius = CornerRadius(3.dp.toPx())) }
        Box(Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 9.dp, bottomEnd = 9.dp)).background(look.fg.copy(alpha = 0.10f)).border(1.5.dp, look.fg.copy(alpha = 0.45f), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 9.dp, bottomEnd = 9.dp)), contentAlignment = Alignment.Center) {
            val low = (t.fill ?: 1f) < 0.2f && !t.lit
            Canvas(Modifier.fillMaxSize()) {
                liquid((t.fill ?: 0f) * 0.92f, lean, if (low) Color(0xFFFF6B57) else th.a.copy(alpha = 0.9f), if (low) Color(0xFFB3261E) else th.b.copy(alpha = 0.9f))
                drawLine(Color.White.copy(alpha = 0.5f), Offset(size.width * 0.16f, size.height * 0.25f), Offset(size.width * 0.16f, size.height * 0.62f), 3.dp.toPx(), StrokeCap.Round)
                if (t.lit) drawPath(Path().apply { val w = size.width; val h = size.height; moveTo(w * 0.56f, h * 0.28f); lineTo(w * 0.34f, h * 0.56f); lineTo(w * 0.50f, h * 0.56f); lineTo(w * 0.44f, h * 0.78f); lineTo(w * 0.68f, h * 0.48f); lineTo(w * 0.52f, h * 0.48f); close() }, Color.White)
            }
        }
    }
}

/** A sprout at no steps, a leaf for every part of the way, a flower at the goal. */
@Composable
private fun Plant(growth: Float, th: Palette) {
    val g by animateFloatAsState(growth, if (motionOn()) spring(0.7f, 30f) else spring(1f, 10_000f), label = "plant"); val sway = slosh()
    Canvas(Modifier.size(62.dp, 92.dp)) {
        val w = size.width; val h = size.height; val pot = h * 0.72f; val tall = h * (0.10f + 0.48f * g); val green = Color(0xFF5CC26B)
        val tipX = w / 2 + sway * 5.dp.toPx(); val tip = Offset(tipX, pot - tall)
        drawPath(Path().apply { moveTo(w / 2, pot); quadraticTo(w / 2, pot - tall * 0.5f, tip.x, tip.y) }, green, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        val n = 5
        repeat(n) { i ->
            val open = ToyMath.leaf(i, n, g); if (open <= 0f) return@repeat
            val up = (i + 1f) / (n + 1f); val at = Offset(w / 2 + (tipX - w / 2) * up * up, pot - tall * up); val left = i % 2 == 0; val long = 17.dp.toPx() * open
            rotate(if (left) 205f else -25f, at) { drawPath(Path().apply { moveTo(at.x, at.y); quadraticTo(at.x + long * 0.5f, at.y - long * 0.5f, at.x + long, at.y); quadraticTo(at.x + long * 0.5f, at.y + long * 0.35f, at.x, at.y) }, lerp(green, Color(0xFF2E7D4F), i / n.toFloat())) }
        }
        if (g >= 0.995f) { repeat(6) { k -> val a = k * PI.toFloat() / 3f; drawCircle(th.b, 5.dp.toPx(), tip + Offset(cos(a), sin(a)) * 6.dp.toPx()) }; drawCircle(Color(0xFFFFD54A), 4.dp.toPx(), tip) } else drawCircle(green, 3.dp.toPx(), tip)
        drawPath(Path().apply { moveTo(w * 0.22f, pot); lineTo(w * 0.78f, pot); lineTo(w * 0.69f, h); lineTo(w * 0.31f, h); close() }, Brush.verticalGradient(listOf(Color(0xFFD9784E), Color(0xFFA34E2C)), startY = pot, endY = h))
        drawRoundRect(Color(0xFFE58B60), Offset(w * 0.18f, pot - 2.dp.toPx()), Size(w * 0.64f, 7.dp.toPx()), CornerRadius(2.dp.toPx()))
    }
}

@Composable
private fun Turntable(playing: Boolean, th: Palette) {
    val motion = motionOn(); val still = LocalHomePreview.current; val spin = remember { Animatable(0f) }; val owner = LocalLifecycleOwner.current
    // Turns only while a song plays and home is on screen.
    LaunchedEffect(playing, motion, still, owner) { if (playing && motion && !still) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { spin.snapTo(spin.value % 360f); spin.animateTo(spin.value + 360f, tween(1_800, easing = LinearEasing)) } } }
    val arm by animateFloatAsState(if (playing) 24f else 0f, if (motion) spring(0.7f, Spring.StiffnessLow) else spring(1f, 10_000f), label = "arm")
    Canvas(Modifier.size(64.dp, 70.dp)) {
        val w = size.width; val h = size.height; val c = Offset(w * 0.44f, h * 0.45f); val r = w * 0.38f
        drawRoundRect(Color(0xFF7B5233), Offset(0f, h * 0.82f), Size(w, h * 0.18f), CornerRadius(4.dp.toPx())); drawRoundRect(Color(0xFF8E6240), Offset(0f, 0f), Size(w, h * 0.86f), CornerRadius(7.dp.toPx()))
        rotate(spin.value, c) {
            drawCircle(Color(0xFF15171B), r, c); for (k in 1..3) drawCircle(Color.White.copy(alpha = 0.10f), r * (0.45f + 0.15f * k), c, style = Stroke(0.8.dp.toPx()))
            drawArc(Color.White.copy(alpha = 0.22f), 20f, 32f, true, c - Offset(r, r), Size(r * 2, r * 2)); drawArc(Color.White.copy(alpha = 0.22f), 200f, 32f, true, c - Offset(r, r), Size(r * 2, r * 2))
            drawCircle(th.a, r * 0.36f, c); drawCircle(Color.White, 1.5.dp.toPx(), c)
        }
        val hub = Offset(w * 0.90f, h * 0.12f)
        rotate(arm, hub) { drawLine(Color(0xFFDDE3EA), hub, hub + Offset(0f, h * 0.52f), 2.5.dp.toPx(), StrokeCap.Round); drawRoundRect(Color(0xFFDDE3EA), hub + Offset(-2.5.dp.toPx(), h * 0.50f), Size(5.dp.toPx(), 7.dp.toPx())) }
        drawCircle(Color(0xFFDDE3EA), 4.dp.toPx(), hub)
    }
}

/** A tear-off calendar: today, and what's next is the word under it. */
@Composable
private fun TearOff(toys: Toys, th: Palette) {
    val day = remember(toys) { java.time.LocalDate.now() }; val face = LocalLook.current.face
    Column(Modifier.padding(horizontal = 4.dp).width(54.dp).height(64.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFFF7F3EA)), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), color = inkOn(th.a), fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth().background(th.a).padding(vertical = 2.dp))
        Text("${day.dayOfMonth}", color = Color(0xFF23262B), fontSize = 27.sp, fontWeight = FontWeight.SemiBold, fontFamily = face)
    }
}

// ---- Sketch: your notes as paper ---------------------------------------------------------------------------------------------------------

/** Your last notes as a pile of paper. Flick the top one away for the next; tap it to write. */
@Composable
internal fun ToyPaper(toys: Toys, modifier: Modifier = Modifier) {
    val haptic = LocalHapticFeedback.current; val scope = rememberCoroutineScope(); val motion = motionOn(); val density = LocalDensity.current
    val notes = toys.facts.notes.ifEmpty { listOf("") }; val n = notes.size
    var top by remember { mutableIntStateOf(0) }; val x = remember { Animatable(0f) }; val far = with(density) { 330.dp.toPx() }
    val papers = listOf(Color(0xFFFFF1A8), Color(0xFFFFD3DC), Color(0xFFCDEBFF), Color(0xFFD9F5CF), Color(0xFFEBDCFF))
    val note = toys.of(ToyKind.Note)
    fun flick(dir: Float) { if (n < 2) { scope.launch { x.animateTo(0f, spring(0.5f)) }; return }; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); scope.launch { if (motion) x.animateTo(far * dir, tween(190)); top++; x.snapTo(0f) } }
    Box(modifier.size(212.dp, 166.dp), contentAlignment = Alignment.Center) {
        for (depth in minOf(2, n - 1) downTo 0) {
            val i = Math.floorMod(top + depth, n); val front = depth == 0; val turn = listOf(-2.5f, 3f, -5f)[Math.floorMod(top + depth, 3)]
            Box(Modifier.size(184.dp, 138.dp).graphicsLayer {
                val gone = (abs(x.value) / far).coerceIn(0f, 1f)
                rotationZ = turn + if (front) x.value / far * 22f else 0f; translationX = if (front) x.value else 0f
                val s = if (front) 1f else 0.96f - 0.03f * (depth - 1) + 0.04f * gone; scaleX = s; scaleY = s; translationY = if (front) -gone * 30f else depth * 5.dp.toPx()
            }.then(if (front) Modifier.pointerInput(n) {
                val v = VelocityTracker()
                detectDragGestures(onDragStart = { v.resetTracking() }, onDragEnd = { val s = v.calculateVelocity().x; if (abs(x.value) > size.width * 0.35f || abs(s) > 1200f) flick(if (x.value + s * 0.1f < 0) -1f else 1f) else scope.launch { x.animateTo(0f, spring(0.5f)) } },
                    onDragCancel = { scope.launch { x.animateTo(0f) } }) { c, d -> c.consume(); v.addPosition(c.uptimeMillis, c.position + Offset(x.value, 0f)); scope.launch { x.snapTo(x.value + d.x) } }
            }.clickable(onClickLabel = "Write a note") { note?.let(toys.touch) }.semantics { if (n > 1) customActions = listOf(CustomAccessibilityAction("Next note") { flick(1f); true }) } else Modifier)
                .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp, bottomStart = 3.dp, bottomEnd = 20.dp)).background(Brush.linearGradient(listOf(papers[i % papers.size], lerp(papers[i % papers.size], Color(0xFFB9A98A), 0.22f))))) {
                // The tape it hangs by, and the corner that curls.
                Box(Modifier.align(Alignment.TopCenter).size(54.dp, 13.dp).background(Color.White.copy(alpha = 0.55f)))
                Text(notes[i].ifBlank { "Write a note" }, color = Color(0xFF2B2A26), fontSize = 19.sp, lineHeight = 24.sp, fontFamily = FontFamily.Cursive, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp, end = 14.dp, top = 22.dp, bottom = 12.dp))
            }
        }
    }
}

// ---- Desktop: the board from the station --------------------------------------------------------------------------------------------------

/** One line of flaps above the dock: what's next, who is waiting, the battery, your steps, each clattering over into the next. */
@Composable
internal fun ToyFlaps(toys: Toys, modifier: Modifier = Modifier) {
    val lines = ToyMath.board(toys.facts); if (lines.isEmpty()) return
    val look = LocalLook.current; val haptic = LocalHapticFeedback.current; val motion = motionOn(); val still = LocalHomePreview.current; val owner = LocalLifecycleOwner.current
    var at by remember { mutableIntStateOf(0) }
    val shown = lines[at % lines.size]; val count by rememberUpdatedState(lines.size)
    LaunchedEffect(owner, still, motion) { if (!still && motion) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { while (true) { delay(7_000); at = (at + 1) % count } } }
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xE6101317)).clickable(onClickLabel = shown.kind.label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); toys.touch(shown) }
        .semantics(mergeDescendants = true) { contentDescription = shown.says }.padding(5.dp)) {
        val cells = ((maxWidth.value + 2f) / 16f).toInt().coerceIn(8, 40); val cellW = (maxWidth - 2.dp * (cells - 1)) / cells
        val text = ToyMath.flapText(shown, cells)
        var from by remember(cells) { mutableStateOf(text) }; var to by remember(cells) { mutableStateOf(text) }; val p = remember { Animatable(1f) }
        LaunchedEffect(text) { if (text != to) { from = to; to = text; if (motion) { p.snapTo(0f); p.animateTo(1f, tween(900, easing = LinearEasing)) } else p.snapTo(1f) } }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(cells) { i ->
                val c = ToyMath.flap(from.getOrElse(i) { ' ' }, to.getOrElse(i) { ' ' }, p.value, i, cells)
                Box(Modifier.width(cellW).height(25.dp).clip(RoundedCornerShape(3.dp)).background(Brush.verticalGradient(0f to Color(0xFF2B3038), 0.49f to Color(0xFF22262D), 0.5f to Color(0xFF14171B), 1f to Color(0xFF1B1F25))), contentAlignment = Alignment.Center) {
                    Text(c.toString(), color = if (shown.kind == ToyKind.News) Color(0xFFFFC94A) else Color(0xFFF3F0E6), fontSize = 15.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.7f)))
                }
            }
        }
    }
}

// ---- Tiles: live ones ------------------------------------------------------------------------------------------------------------------------

/** Turns between its [sides] every few seconds, a flip each time, while home is on screen. [start] keeps the wall from turning all at once. */
@Composable
internal fun FlipBox(sides: Int, start: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val motion = motionOn(); val still = LocalHomePreview.current; val owner = LocalLifecycleOwner.current; val density = LocalDensity.current
    var side by remember(sides) { mutableIntStateOf(0) }; val turn = remember(sides) { Animatable(0f) }
    LaunchedEffect(sides, motion, still, owner) {
        if (sides < 2 || still || !motion) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // Left half way round when home was left: back to flat.
            turn.snapTo(0f); delay(1_600L + start * 700L)
            while (true) { turn.animateTo(-90f, tween(170)); side = (side + 1) % sides; turn.snapTo(90f); turn.animateTo(0f, spring(0.5f, Spring.StiffnessLow)); delay(5_200) }
        }
    }
    Box(modifier.graphicsLayer { rotationX = turn.value; cameraDistance = 14f * density.density }) { content(side.coerceAtMost(sides - 1)) }
}

/** A tile that shows one of Ultimate's own things after another. */
@Composable
internal fun LiveTile(toys: Toys, kinds: List<ToyKind>, start: Int, colour: Color, modifier: Modifier = Modifier) {
    val mine = kinds.mapNotNull { toys.of(it) }; if (mine.isEmpty()) return
    val look = LocalLook.current; val haptic = LocalHapticFeedback.current; val lean = slosh()
    FlipBox(mine.size, start, modifier) { i ->
        val t = mine[i]; val ink = inkOn(colour)
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(colour).clickable(onClickLabel = t.kind.label) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); toys.touch(t) }.semantics(mergeDescendants = true) { contentDescription = t.says }) {
            t.fill?.let { f -> Canvas(Modifier.fillMaxSize()) { liquid(f, lean * 0.6f, ink.copy(alpha = 0.16f), ink.copy(alpha = 0.22f)) } }
            Icon(t.icon, null, tint = ink, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(20.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 8.dp, bottom = 8.dp)) {
                Text(t.title, color = ink, fontSize = if (t.title.length <= 7) 26.sp else 16.sp, lineHeight = if (t.title.length <= 7) 29.sp else 19.sp, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
                if (t.line.isNotEmpty()) Text(t.line, color = ink.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = look.face)
            }
        }
    }
}

/** The other side of an app's tile: what is waiting from it. */
@Composable
internal fun NewsSide(w: Waiting, more: Int, ink: Color, large: Boolean, modifier: Modifier = Modifier) {
    val face = LocalLook.current.face
    Column(modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row { Text(w.title.ifBlank { w.app }, color = ink, fontSize = if (large) 17.sp else 13.sp, lineHeight = if (large) 21.sp else 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontFamily = face, modifier = Modifier.weight(1f)); if (more > 1) Text("$more", color = ink.copy(alpha = 0.85f), fontSize = 12.sp, fontFamily = face) }
        Text(w.text, color = ink.copy(alpha = 0.9f), fontSize = if (large) 15.sp else 12.sp, lineHeight = if (large) 20.sp else 15.sp, maxLines = if (large) 4 else 2, overflow = TextOverflow.Ellipsis, fontFamily = face, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.weight(1f)); if (large) Text(w.app, color = ink.copy(alpha = 0.75f), fontSize = 12.sp, fontFamily = face)
    }
}
