package app.ultimate.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.ultimate.core.UltimateTheme
import app.ultimate.orb.OverlayOwner
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One line drawn on the screen: by hand, or an arrow from where it began to where it ended. */
internal data class Ink(val color: Color, val arrow: Boolean, val points: List<Offset>)

internal object InkMath {
    val colors = listOf(Color(0xFFFF5A4F), Color(0xFFFFD84D), Color(0xFF5CE1C2), Color(0xFFFFFFFF))
    /** The two ends of an arrow's head, for one that ends at [b]. Short arrows get small heads. */
    fun head(a: Offset, b: Offset, most: Float): Pair<Offset, Offset> {
        val turn = atan2(b.y - a.y, b.x - a.x); val len = minOf(most, hypot(b.x - a.x, b.y - a.y) * 0.45f)
        fun at(by: Float) = Offset(b.x - len * cos(turn + by), b.y - len * sin(turn + by))
        return at(0.52f) to at(-0.52f)
    }
    /** Too small to be meant: a tap leaves a dot when drawing, but no arrow. */
    fun keep(i: Ink, least: Float) = i.points.isNotEmpty() && (!i.arrow || (i.points.last() - i.points.first()).getDistance() >= least)
}

/**
 * Drawing over whatever is on the screen while it records. A small pen waits at the side; a tap on it makes the whole screen paper, and the
 * tick gives the screen back. What you drew is in the video and nowhere else.
 */
internal class ScreenInk(private val c: Context) {
    private val wm = c.getSystemService(WindowManager::class.java)
    private val d = c.resources.displayMetrics.density
    private var pen: View? = null
    private var pad: View? = null
    private var owner: OverlayOwner? = null

    private fun window(w: Int, h: Int, flags: Int) = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or flags, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    private fun compose(owner: OverlayOwner, content: @Composable () -> Unit): Pair<FrameLayout, ComposeView> {
        val inner = ComposeView(c); val box = FrameLayout(c)
        for (v in listOf(box, inner)) { v.setViewTreeLifecycleOwner(owner); v.setViewTreeSavedStateRegistryOwner(owner); v.setViewTreeViewModelStoreOwner(owner) }
        inner.setContent { UltimateTheme { content() } }; box.addView(inner); return box to inner
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (pen != null || !Settings.canDrawOverlays(c)) return
        val o = OverlayOwner().also { it.start(); owner = it }
        val (box, _) = compose(o) { PenButton() }
        box.contentDescription = "Draw on the screen"; box.setOnClickListener { open() }
        val size = (52 * d).toInt(); val m = c.resources.displayMetrics
        val lp = window(size, size, 0).apply { x = m.widthPixels - size; y = (m.heightPixels * 0.62f).toInt() }
        var dx = 0f; var dy = 0f; var moved = false
        // The button inside only draws; the finger is for this window, which moves.
        val touch = View.OnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = lp.x - e.rawX; dy = lp.y - e.rawY; moved = false }
                MotionEvent.ACTION_MOVE -> { val nx = (e.rawX + dx).toInt(); val ny = (e.rawY + dy).toInt(); if (moved || abs(nx - lp.x) + abs(ny - lp.y) > 12 * d) { moved = true; lp.x = nx; lp.y = ny.coerceAtLeast(0); runCatching { wm.updateViewLayout(box, lp) } } }
                MotionEvent.ACTION_UP -> if (!moved) box.performClick() else { val wide = c.resources.displayMetrics.widthPixels; lp.x = if (lp.x + size / 2 < wide / 2) 0 else wide - size; runCatching { wm.updateViewLayout(box, lp) } }
            }
            true
        }
        val cover = View(c).apply { setOnTouchListener(touch); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }; box.addView(cover, FrameLayout.LayoutParams(-1, -1))
        if (runCatching { wm.addView(box, lp) }.isSuccess) pen = box else { o.stop(); owner = null }
    }

    private fun open() {
        val o = owner ?: return; if (pad != null) return
        val (box, _) = compose(o) { InkPad(onDone = ::close) }
        val lp = window(-1, -1, WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS).apply {
            if (Build.VERSION.SDK_INT >= 30) { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS; fitInsetsTypes = 0 }
        }
        if (runCatching { wm.addView(box, lp) }.isSuccess) { pad = box; pen?.visibility = View.GONE }
    }

    private fun close() { pad?.let { v -> runCatching { wm.removeView(v) } }; pad = null; pen?.visibility = View.VISIBLE }

    fun hide() { close(); pen?.let { v -> runCatching { wm.removeView(v) } }; pen = null; owner?.stop(); owner = null }
}

@Composable
internal fun PenButton() = Box(Modifier.size(52.dp).padding(4.dp).clip(CircleShape).background(Color(0xB3121820)).border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
    Icon(Icons.Rounded.Edit, null, tint = Color.White, modifier = Modifier.size(22.dp))
}

/** The screen as paper: draw, point with an arrow, take one back, done. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun InkPad(start: List<Ink> = emptyList(), onDone: () -> Unit) {
    val lines = remember { mutableStateListOf<Ink>().apply { addAll(start) } }; var now by remember { mutableStateOf<Ink?>(null) }
    var color by remember { mutableIntStateOf(0) }; var arrow by remember { mutableStateOf(false) }
    val fade = remember { Animatable(1f) }; val scope = rememberCoroutineScope(); var leaving by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.semantics { contentDescription = "Draw here" }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume(); var ink = Ink(InkMath.colors[color], arrow, listOf(down.position)); now = ink
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    // The points between two frames too, so a fast curve stays round.
                    val more = ch.historical.map { it.position } + ch.position; ch.consume()
                    ink = ink.copy(points = if (ink.arrow) listOf(ink.points.first(), ch.position) else ink.points + more); now = ink
                }
                if (InkMath.keep(ink, 16.dp.toPx())) lines += ink
                now = null
            }
        }) { lines.forEach { ink(it) }; now?.let { ink(it) } }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp).clip(CircleShape).background(Color(0xF2121820)).border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape).padding(6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            InkMath.colors.forEachIndexed { i, k ->
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { color = i }.semantics { contentDescription = listOf("Red", "Yellow", "Green", "White")[i]; selected = i == color }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (i == color) 30.dp else 20.dp).background(k, CircleShape).border(if (i == color) 3.dp else 0.dp, if (i == color) Color(0xFF121820) else Color.Transparent, CircleShape).border(1.dp, k, CircleShape))
                }
            }
            Tool(Icons.Rounded.NorthEast, "Arrow", arrow) { arrow = !arrow }
            Tool(Icons.AutoMirrored.Rounded.Undo, "Take the last one back", false) { lines.removeLastOrNull() }
            Box(Modifier.size(48.dp).clip(CircleShape).background(InkMath.colors[2]).clickable(role = Role.Button) {
                if (!leaving) { leaving = true; scope.launch { if (lines.isNotEmpty()) fade.animateTo(0f, tween(220)); onDone() } }
            }.semantics { contentDescription = "Done drawing" }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, tint = Color(0xFF0A0E14)) }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, on: Boolean, tap: () -> Unit) = Box(
    Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Color.White.copy(alpha = 0.22f) else Color.Transparent).clickable(role = Role.Button, onClick = tap).semantics { contentDescription = name; selected = on }, contentAlignment = Alignment.Center,
) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp)) }

private fun DrawScope.ink(i: Ink) {
    val p = i.points; val wide = 5.dp.toPx()
    if (p.size == 1) { drawCircle(Color.Black.copy(alpha = 0.35f), wide * 0.95f, p[0]); drawCircle(i.color, wide * 0.7f, p[0]); return }
    val path = Path().apply {
        moveTo(p[0].x, p[0].y)
        if (i.arrow) { val e = p.last(); lineTo(e.x, e.y); val (l, r) = InkMath.head(p[0], e, 30.dp.toPx()); moveTo(l.x, l.y); lineTo(e.x, e.y); lineTo(r.x, r.y) }
        else { for (n in 1 until p.size) { val a = p[n - 1]; val b = p[n]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }; lineTo(p.last().x, p.last().y) }
    }
    // A dark edge, so it can be read on white as well as on black.
    drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(wide + 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(path, i.color, style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
