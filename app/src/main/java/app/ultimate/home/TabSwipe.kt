package app.ultimate.home

import app.ultimate.core.glassFill
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** The numbers behind moving between the bottom bar's screens with two fingers; pure so the feel is tested. */
object TabSwipeMath {
    /** Share of the width that commits a swipe on its own, and the finger speed (px/s) that commits a shorter one. */
    const val DISTANCE = 0.28f
    const val FLING = 900f

    /**
     * Where the page sits for a finger travel of [dx]: one to one while there is a screen that way, and a rubber band (at most a tenth
     * of the width, ever slower) past the first or last screen, so the end is felt rather than hit.
     */
    fun follow(dx: Float, width: Float, canPrev: Boolean, canNext: Boolean): Float {
        val open = if (dx > 0) canPrev else canNext
        if (open || width <= 0f) return dx.coerceIn(-width, width)
        val limit = width * 0.1f
        return sign(dx) * limit * (1f - 1f / (abs(dx) / limit * 0.55f + 1f))
    }

    /** +1 to the next screen (fingers went left), -1 to the previous, 0 to stay: by distance, or by a flick the same way. */
    fun direction(offset: Float, width: Float, velocity: Float, canPrev: Boolean, canNext: Boolean): Int {
        if (width <= 0f) return 0
        val far = abs(offset) >= width * DISTANCE
        val flick = abs(velocity) >= FLING && sign(velocity) == sign(offset) && abs(offset) >= width * 0.06f
        if (!far && !flick) return 0
        return if (offset < 0) (if (canNext) 1 else 0) else (if (canPrev) -1 else 0)
    }

    /** 0..1 of how far through the move the page is, for its depth (scale, corners) and the neighbour's reveal. */
    fun progress(offset: Float, width: Float): Float = if (width <= 0f) 0f else (abs(offset) / width).coerceIn(0f, 1f)

    /** The page shrinks a little as it moves away, like a card being slid aside. */
    fun scale(progress: Float): Float = 1f - 0.08f * progress

    /** Whether two fingers have moved sideways enough, and more sideways than up or down, to be a swipe rather than a pinch or scroll. */
    fun starts(total: Offset, slop: Float): Boolean = abs(total.x) > slop && abs(total.x) > abs(total.y) * 1.3f
}

/** Where a two-finger swipe is: which screen is being moved, how far, and (after letting go) the offset it hands over from. */
@Stable
class TabSwipeState {
    var from by mutableIntStateOf(-1); private set
    var offset by mutableFloatStateOf(0f)
    /** Set once a swipe commits: the incoming screen starts right beside where the old one was let go. */
    var handoff by mutableStateOf<Float?>(null); private set
    var target by mutableIntStateOf(-1); private set
    val dragging get() = from >= 0 && handoff == null

    fun begin(index: Int) { from = index; offset = 0f; handoff = null; target = -1 }
    fun commit(to: Int) { handoff = offset; target = to }
    fun settle(scope: CoroutineScope) {
        val start = offset
        scope.launch {
            animate(start, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { v, _ -> offset = v }
            reset()
        }
    }
    fun reset() { from = -1; offset = 0f; handoff = null; target = -1 }
}

/**
 * Two fingers moving sideways anywhere move between Home and the bottom bar's tools. Watched before the screen's own touches so a
 * swipe wins over a list or slider underneath; one finger is never taken, so scrolling, sliders and scrubbing work as before.
 */
fun Modifier.twoFingerTabs(state: TabSwipeState, index: Int, count: Int, scope: CoroutineScope, onGo: (Int) -> Unit): Modifier = pointerInput(index, count) {
    val width = size.width.toFloat()
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var active = false
        var total = Offset.Zero
        val tracker = VelocityTracker()
        val canPrev = index > 0; val canNext = index < count - 1
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            if (down.size < 2) { if (active || down.isEmpty()) break else continue }
            val move = down.fold(Offset.Zero) { a, c -> a + c.positionChangeIgnoreConsumed() } / down.size.toFloat()
            total += move
            if (!active && state.handoff == null && TabSwipeMath.starts(total, viewConfiguration.touchSlop)) { active = true; state.begin(index) }
            if (active) {
                val centre = down.fold(Offset.Zero) { a, c -> a + c.position } / down.size.toFloat()
                tracker.addPosition(down.first().uptimeMillis, centre)
                state.offset = TabSwipeMath.follow(total.x, width, canPrev, canNext)
                down.forEach { it.consume() }
            }
        }
        if (active) {
            val dir = TabSwipeMath.direction(state.offset, width, runCatching { tracker.calculateVelocity().x }.getOrDefault(0f), canPrev, canNext)
            if (dir != 0) { state.commit(index + dir); onGo(index + dir) } else state.settle(scope)
        }
    }
}

/** The dragged screen: follows the fingers, shrinks a touch and rounds its corners, so the screen beside it can show. */
fun Modifier.swipedPage(state: TabSwipeState, index: Int, cornerPx: Float): Modifier = graphicsLayer {
    if (index == state.from) {
        val p = TabSwipeMath.progress(state.offset, size.width)
        translationX = state.offset
        val s = TabSwipeMath.scale(p)
        scaleX = s; scaleY = s
        shape = RoundedCornerShape(cornerPx * (p * 6f).coerceAtMost(1f))
        clip = p > 0f
        shadowElevation = 24f * (p * 6f).coerceAtMost(1f)
    }
}

/** What waits in the gap while dragging: the neighbouring screen's icon and name, growing as it is revealed. */
@Composable
fun TabPeek(state: TabSwipeState, labels: List<Pair<String, ImageVector>>, modifier: Modifier = Modifier) {
    if (state.from < 0) return
    val to = if (state.offset < 0) state.from + 1 else state.from - 1
    val (label, icon) = labels.getOrNull(to) ?: return
    val widthPx = with(LocalDensity.current) { 120.dp.toPx() }
    Box(modifier, contentAlignment = if (state.offset < 0) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.fillMaxHeight().width(120.dp).graphicsLayer {
                val p = (abs(state.offset) / widthPx).coerceIn(0f, 1f)
                alpha = p; scaleX = 0.7f + 0.3f * p; scaleY = scaleX
            },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        ) {
            Box(Modifier.size(56.dp).clip(CircleShape).glassFill(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
