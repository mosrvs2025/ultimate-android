package app.ultimate.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Moving and resizing the home screen in place: which part is picked, and where the finger has carried it so far. */
internal class ArrangeState {
    /** The part being worked on, or null when home is just home. */
    var picked by mutableStateOf<HomePart?>(null)
    val on get() = picked != null
    var carried by mutableStateOf<HomePart?>(null)
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)
    /** The size while a corner is being pulled, before it is kept. */
    var pulling by mutableStateOf<Pair<HomePart, Float>?>(null)
    val boxes = mutableStateMapOf<HomePart, Rect>()
    val unfold = Unfold()
    /** The room the parts share. */
    var room by mutableStateOf(Rect.Zero)
    /** px left under the lowest part. */
    val free get() = room.bottom - (boxes.values.maxOfOrNull { it.bottom } ?: room.bottom)
}

/**
 * One part of home, where [arrange] puts it and at its size. While arranging it has an outline: drag it to move it, pull the corner to resize it, and
 * nothing in it can be opened by mistake. [swaps]: whether parts may change places.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArrangePart(
    part: HomePart, state: ArrangeState, arrange: HomeArrange, centred: Boolean, onChange: (HomeArrange) -> Unit, modifier: Modifier = Modifier, swaps: Boolean = true,
    shown: Boolean = true, content: @Composable () -> Unit,
) {
    val spot = arrange.spot(part)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val x = spot.x ?: if (centred) 0.5f else 0f
    val scale = state.pulling?.takeIf { it.first == part }?.second ?: spot.scale
    val arrangeNow by rememberUpdatedState(arrange); val changeNow by rememberUpdatedState(onChange); val xNow by rememberUpdatedState(x)
    val lifted = state.carried == part
    val motion = app.ultimate.core.motionOn()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val glide = remember { Glide(scope) }
    // With wobbling on it bends instead of leaning.
    val wobble = if (motion && LocalEffects.current.wobble) remember { Wobble(scope) } else null
    // It leans the way it is carried, and straightens when the finger rests.
    var lean by remember { mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(lifted) {
        if (lifted) while (true) { androidx.compose.runtime.withFrameNanos { }; lean *= 0.92f }
        else androidx.compose.animation.core.animate(lean, 0f, animationSpec = androidx.compose.animation.core.spring(0.35f, androidx.compose.animation.core.Spring.StiffnessMediumLow)) { v, _ -> lean = v }
    }
    val raise by androidx.compose.animation.core.animateFloatAsState(if (lifted) 1.05f else 1f, androidx.compose.animation.core.spring(0.5f, androidx.compose.animation.core.Spring.StiffnessMediumLow), label = "raise")
    // Only what you see leans. Turning what the finger touches would turn its movement too.
    val leaning = if (motion) Modifier.graphicsLayer { scaleX = raise; scaleY = raise; rotationZ = if (wobble == null) lean else 0f } else Modifier
    if (!shown) state.boxes.remove(part)
    Box(modifier.zIndex(if (lifted || state.picked == part) 1f else 0f).padding(top = spot.gap.dp), contentAlignment = BiasAlignment(x * 2 - 1, -1f)) {
        Box(Modifier.onGloballyPositioned { if (shown) state.boxes[part] = Rect(it.positionInRoot(), it.size.toSize()) }
            .then(if (motion) Modifier.glide(glide) { (state.on && state.pulling == null) || state.unfold.moving(android.os.SystemClock.uptimeMillis()) } else Modifier)
            .graphicsLayer {
                if (lifted) { translationX = state.dx; translationY = state.dy }
            }) {
            Box(if (state.on) leaning.wobbly(wobble) else leaning) {
                CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) { content() }
            }
            if (state.on && shown) {
                val mine = state.picked == part
                val th = LocalLauncherTheme.current
                fun toDp(px: Float) = px / density.density
                fun boxes() = state.boxes.mapValues { (_, r) -> PartBox(toDp(r.top - state.room.top), toDp(r.height)) }
                fun nudge(dy: Float): Boolean { changeNow(ArrangeMath.drop(arrangeNow, boxes(), part, dy, toDp(state.free), swaps)); return true }
                fun resize(by: Float): Boolean {
                    val s = arrangeNow.spot(part); val r = state.boxes[part] ?: return false
                    changeNow(arrangeNow.with(part, s.copy(scale = ArrangeMath.size(part, s.scale, toDp(r.width), toDp(r.height), toDp(r.width) * by, toDp(r.height) * by, toDp(state.free)))))
                    return true
                }
                // The outline stands a little outside, so it and the handle don't cover what they are around.
                Box(Modifier.matchParentSize().then(leaning).drawBehind {
                        val out = 8.dp.toPx(); val at = Offset(-out, -out); val box = Size(size.width + out * 2, size.height + out * 2); val r = CornerRadius(18.dp.toPx())
                        drawRoundRect(th.a.copy(alpha = if (mine) 0.10f else 0.03f), at, box, r)
                        drawRoundRect(th.a.copy(alpha = if (mine) 0.9f else 0.35f), at, box, r, style = Stroke((if (mine) 2.dp else 1.dp).toPx()))
                    })
                Box(Modifier.matchParentSize()
                    .semantics {
                        contentDescription = "${part.label}: drag to move"
                        customActions = listOf(CustomAccessibilityAction("Move up") { nudge(-40f) }, CustomAccessibilityAction("Move down") { nudge(40f) },
                            CustomAccessibilityAction("Bigger") { resize(0.1f) }, CustomAccessibilityAction("Smaller") { resize(-0.1f) })
                    }
                    .clickable(remember { MutableInteractionSource() }, null) { state.picked = part }
                    .pointerInput(part, swaps) {
                        fun end(keep: Boolean) {
                            val r = state.boxes[part]
                            if (keep && r != null) {
                                val to = ArrangeMath.slide(xNow, toDp(state.dx), toDp(state.room.width - r.width))
                                val a = if (to == xNow) arrangeNow else arrangeNow.with(part, arrangeNow.spot(part).copy(x = to))
                                changeNow(ArrangeMath.drop(a, boxes(), part, toDp(state.dy), toDp(state.free), swaps))
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            wobble?.letGo()
                            if (motion) glide.letGo(Offset(state.dx, state.dy))
                            state.carried = null; state.dx = 0f; state.dy = 0f
                        }
                        detectDragGestures(onDragStart = { wobble?.hold(it.x / size.width, it.y / size.height); state.picked = part; state.carried = part; state.dx = 0f; state.dy = 0f }, onDragEnd = { end(true) }, onDragCancel = { end(false) }) { c, by ->
                            c.consume(); state.dx += by.x; state.dy += by.y; wobble?.carry(by.x, by.y)
                            if (motion) lean = PlayMath.lean(lean, toDp(by.x))
                        }
                    })
                if (mine && !lifted) Box(Modifier.align(Alignment.BottomEnd).offset(22.dp, 22.dp).size(44.dp)
                    .semantics { contentDescription = "Resize ${part.label.lowercase()}" }
                    .pointerInput(part) {
                        var pulled = Offset.Zero; var from = Size.Zero; var s0 = 1f; var room = 0f
                        fun end(keep: Boolean) {
                            val s = state.pulling?.second
                            if (keep && s != null) { changeNow(arrangeNow.with(part, arrangeNow.spot(part).copy(scale = s))); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                            state.pulling = null
                        }
                        detectDragGestures(onDragStart = { pulled = Offset.Zero; from = state.boxes[part]?.size ?: Size.Zero; s0 = arrangeNow.spot(part).scale; room = state.free }, onDragEnd = { end(true) }, onDragCancel = { end(false) }) { c, by ->
                            c.consume(); pulled += by
                            state.pulling = part to ArrangeMath.size(part, s0, toDp(from.width), toDp(from.height), toDp(pulled.x), toDp(pulled.y), toDp(room))
                        }
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(th.a), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.OpenInFull, null, tint = Color(0xFF0B0F14), modifier = Modifier.size(14.dp).rotate(90f))
                    }
                }
            }
        }
    }
}

/** Shrinks something too wide for its place to fit it, so a clock made big on the inner screen isn't cut off on the cover. Only for the clock itself: anything in
 * it that fills the width (what's playing) would be given none. */
internal fun Modifier.fitWidth() = layout { m, c ->
    val p = m.measure(Constraints(maxWidth = Constraints.Infinity, maxHeight = c.maxHeight))
    val f = if (c.hasBoundedWidth && p.width > c.maxWidth) c.maxWidth / p.width.toFloat() else 1f
    layout((p.width * f).roundToInt(), (p.height * f).roundToInt()) {
        p.placeWithLayer(0, 0) { scaleX = f; scaleY = f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    }
}

/** What to do with the picked part, along the bottom while arranging. */
@Composable
internal fun ArrangeBar(state: ArrangeState, arrange: HomeArrange, onStyle: (HomePart) -> Unit, onReset: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val part = state.picked ?: return
    val th = LocalLauncherTheme.current
    BackHandler(onBack = onDone)
    Column(modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xF0101620)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Drag to move. Pull the corner to resize.", color = Color.White, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(when (part) { HomePart.Clock -> "Clock style"; HomePart.Cards -> "Choose cards"; HomePart.Apps -> "Favourites" }, Color(0x22FFFFFF), Color.White) { onStyle(part) }
            Spacer(Modifier.size(8.dp))
            if (arrange.touched) Pill("Reset", Color(0x22FFFFFF), Color.White, onReset)
            Spacer(Modifier.weight(1f))
            Pill("Done", th.a, Color(0xFF0B0F14), onDone)
        }
    }
}

@Composable
private fun Pill(label: String, back: Color, ink: Color, onClick: () -> Unit) = Box(Modifier.clip(RoundedCornerShape(50)).background(back).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp)) {
    Text(label, color = ink, fontSize = 14.sp, maxLines = 1)
}

/** A tap on the clock opens the month under it (and closes it again); a hold starts arranging, with the clock picked. */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.touchClock(open: Boolean, onTap: () -> Unit, onEdit: () -> Unit) =
    combinedClickable(null, null, onClickLabel = if (open) "Close the calendar" else "Open the calendar", onLongClickLabel = "Move or resize the clock", onLongClick = onEdit, onClick = onTap)
