package app.ultimate.orb

import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.motionOn
import kotlinx.coroutines.delay

private val CLOUD = Color(0xFFF6F7FF); private val WORDS = Color(0xFF1B2030)

/** Three dots that take turns, for as long as he thinks. */
@Composable
internal fun ThinkingDots(color: Color, size: androidx.compose.ui.unit.Dp = 8.dp) {
    val motion = motionOn(); var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motion) { if (motion) { val t0 = withFrameNanos { it }; while (true) withFrameNanos { t = (it - t0) / 1e9f } } }
    Row(Modifier.padding(top = size * 0.6f), horizontalArrangement = Arrangement.spacedBy(size * 0.75f)) { repeat(3) { i ->
        Box(Modifier.size(size).graphicsLayer { val up = if (motion) kotlin.math.sin(t * 6.2f - i * 0.9f).coerceAtLeast(0f) else 0f; translationY = -this.size.height * 0.6f * up; alpha = 0.45f + 0.55f * up }.clip(CircleShape).background(color)) } }
}

/**
 * A thought: two small puffs rise from the helper, it thinks for a moment, then the words come. [left]: the helper is on its left.
 * It hangs in a window of its own, and a window that is resized on every frame flickers. So it takes the room for the words from the start, and only what is drawn grows.
 */
@Composable
fun ThoughtBubble(t: Thought, shown: Boolean, left: Boolean, onChoice: (Choice) -> Unit, onClose: () -> Unit) {
    val motion = motionOn()
    val grow by animateFloatAsState(if (shown) 1f else 0f, if (motion) spring(0.8f, Spring.StiffnessMediumLow) else tween(0), label = "bubble")
    // He thinks before the first words only: what comes after them just takes their place.
    var spoke by remember { mutableStateOf(false) }
    var thinking by remember(t.key) { mutableStateOf(motion && !spoke && t.kind != ThoughtKind.Play && t.kind != ThoughtKind.Vibe) }
    val ink = remember { Animatable(0f) }
    LaunchedEffect(t.key) { ink.snapTo(0f); if (thinking) { delay(1_100); thinking = false }; spoke = true; if (motion) ink.animateTo(1f, tween(220)) else ink.snapTo(1f) }
    val wide = remember { Animatable(0f) }; val high = remember { Animatable(0f) }; var room by remember { mutableFloatStateOf(0f) }; var goal by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    LaunchedEffect(goal) { if (goal.width == 0) return@LaunchedEffect
        if (wide.value == 0f || !motion) { wide.snapTo(goal.width.toFloat()); high.snapTo(goal.height.toFloat()) }
        else { room = maxOf(room, high.value); val soft = spring<Float>(0.85f, Spring.StiffnessMediumLow); kotlinx.coroutines.coroutineScope { launch { wide.animateTo(goal.width.toFloat(), soft) }; launch { high.animateTo(goal.height.toFloat(), soft) } } }
        room = 0f }
    val puffs: @Composable () -> Unit = {
        @Composable fun puff(size: Int, from: Float) = Box(Modifier.size(size.dp).graphicsLayer { val s = ((grow - from) / (1f - from)).coerceIn(0f, 1f); scaleX = s; scaleY = s }.clip(CircleShape).background(CLOUD))
        Row(Modifier.padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) { if (left) { puff(6, 0f); puff(11, 0.2f) } else { puff(11, 0.2f); puff(6, 0f) } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (left) Arrangement.Start else Arrangement.End, verticalAlignment = Alignment.Top) {
        if (left) { puffs(); Spacer(Modifier.width(3.dp)) }
        // Never past its own size: a window cuts off what sticks out.
        val card = Modifier.weight(1f, fill = false).graphicsLayer { val g = grow.coerceIn(0f, 1f); alpha = g; scaleX = 0.5f + 0.5f * g; scaleY = 0.5f + 0.5f * g; transformOrigin = TransformOrigin(if (left) 0f else 1f, 0.2f) }
            .drawWithContent {
                val w = wide.value.coerceIn(0f, size.width); val h = high.value.coerceIn(0f, size.height); val x = if (left) 0f else size.width - w; val r = CornerRadius(26.dp.toPx().coerceAtMost(h / 2))
                val shape = Path().apply { addRoundRect(RoundRect(Rect(Offset(x, 0f), Size(w, h)), r)) }
                drawPath(shape, CLOUD); clipPath(shape) { this@drawWithContent.drawContent() }
            }.semantics { liveRegion = LiveRegionMode.Polite }
        Layout({
            Box { if (thinking) Box(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) { ThinkingDots(WORDS.copy(alpha = 0.6f)) } }
            Column(Modifier.graphicsLayer { alpha = if (thinking) 0f else ink.value }.padding(start = 18.dp, end = 8.dp, top = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(t.text, Modifier.weight(1f, fill = false).padding(top = 10.dp), color = WORDS, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, maxLines = 6)
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Close", onClick = onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Close", Modifier.size(16.dp), tint = WORDS.copy(alpha = 0.55f)) }
                }
                if (t.choices.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(top = 8.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    t.choices.forEachIndexed { i, c -> val lead = i == 0 && c.what != ThoughtDo.Feel; Box(Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (lead) Color(0xFF5B4BD6) else Color(0xFFE2E4F6)).clickable(enabled = !thinking, role = Role.Button) { onChoice(c) }.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(c.label, color = if (lead) Color.White else WORDS, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } }
                }
            }
        }, card) { m, k ->
            val free = k.copy(minWidth = 0, minHeight = 0); val dots = m[0].measure(free); val words = m[1].measure(free); val now = if (thinking) dots else words
            goal = androidx.compose.ui.unit.IntSize(now.width, now.height)
            val w = maxOf(dots.width, words.width); val h = maxOf(dots.height, words.height, room.toInt())
            layout(w, h) { dots.place(if (left) 0 else w - dots.width, 0); words.place(if (left) 0 else w - words.width, 0) }
        }
        if (!left) { Spacer(Modifier.width(3.dp)); puffs() }
    }
}
