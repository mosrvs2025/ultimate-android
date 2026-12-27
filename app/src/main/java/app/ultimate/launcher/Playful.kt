package app.ultimate.launcher

import android.app.ActivityOptions
import android.os.Bundle
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import app.ultimate.core.motionOn
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/*
 * How the home screen moves under a finger. Every piece answers a touch or a change, nothing loops on its own (so it costs no battery at rest), and
 * all of it is off when animations are off in the phone's own settings.
 */

/** The sums, kept apart from drawing so they can be tested. */
internal object PlayMath {
    /** How far something stretches when pulled [by] px: easy at first, then harder, never past [most]. */
    fun stretch(by: Float, most: Float): Float = if (most <= 0f) 0f else sign(by) * most * (1f - 1f / (abs(by) / (most * 2f) + 1f))

    /** The lean, in degrees, of something carried sideways at [dx] dp a frame, eased from where it leaned before. */
    fun lean(before: Float, dx: Float): Float = (before + (dx * 0.9f).coerceIn(-7f, 7f) * 0.25f - before * 0.25f).coerceIn(-7f, 7f)
}

/** Where the last touch on home came down, so an app opens out of the spot you tapped. */
internal class TouchedAt {
    private var view: View? = null
    private var at = Offset.Zero
    private var when_ = 0L
    fun down(v: View, p: Offset) { view = v; at = p; when_ = android.os.SystemClock.uptimeMillis() }
    fun forget() { view = null }

    /** The opening for an app launched by that touch, or null (Android's usual one) when the launch had another reason. */
    fun opening(): Bundle? {
        val v = view ?: return null
        if (!v.isAttachedToWindow || android.os.SystemClock.uptimeMillis() - when_ > 1_500) return null
        val half = (28 * v.resources.displayMetrics.density).roundToInt()
        return runCatching { ActivityOptions.makeClipRevealAnimation(v, at.x.roundToInt() - half, at.y.roundToInt() - half, half * 2, half * 2).toBundle() }.getOrNull()
    }
}

internal fun Modifier.rememberTouch(at: TouchedAt, view: View) = pointerInput(at, view) {
    awaitEachGesture { at.down(view, awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position) }
}

/** Gives a little under the finger and pops back when let go. Only watches the touch, so taps and holds work as before. */
internal fun Modifier.squish(to: Float = 0.93f) = composed {
    if (!motionOn()) return@composed Modifier
    val size = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            scope.launch { size.animateTo(to, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)) }
            waitForUpOrCancellation()
            scope.launch { size.animateTo(1f, spring(Spring.DampingRatioHighBouncy, Spring.StiffnessMediumLow)) }
        }
    }.graphicsLayer { scaleX = size.value; scaleY = size.value }
}

/** The time, its digits rolling over when they change. It reads as one piece of text. */
@Composable
internal fun RollingTime(time: String, style: TextStyle, modifier: Modifier = Modifier) {
    if (!motionOn()) { Text(time, modifier, style = style); return }
    val stars = LocalGalaxy.current != null && LocalEffects.current.stars
    Row(modifier.clearAndSetSemantics { text = AnnotatedString(time) }) {
        time.forEachIndexed { i, ch ->
            // Counted from the end, so 9:59 to 10:00 keeps each digit in its own column.
            key(time.length - i) {
                if (stars) StarDigit(ch, style) else AnimatedContent(ch, transitionSpec = {
                    (slideInVertically(spring(0.7f, Spring.StiffnessLow)) { it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(220)) { -it / 2 } + fadeOut(tween(160)))
                }, label = "digit") { Text(it.toString(), style = style) }
            }
        }
    }
}

/** Home gives a little when you pull it up or down, and springs back. */
internal class Stretch(private val scope: CoroutineScope) {
    var now by mutableFloatStateOf(0f)
        private set
    private var pulled = 0f
    private var back: Job? = null
    fun start() { back?.cancel(); pulled = 0f }
    fun by(dy: Float, most: Float) { pulled += dy; now = PlayMath.stretch(pulled, most) }
    fun release() {
        back?.cancel()
        back = scope.launch { androidx.compose.animation.core.animate(now, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { v, _ -> now = v } }
    }
}

/**
 * Lets a part glide to where it now belongs instead of jumping there. The gap between where it was drawn and where it was put is worked out while it is
 * being placed, so there is never a frame in the wrong spot.
 */
internal class Glide(private val scope: CoroutineScope) {
    private val off = Animatable(Offset.Zero, Offset.VectorConverter as androidx.compose.animation.core.TwoWayConverter<Offset, AnimationVector2D>)
    private var last: Offset? = null
    private var jump = Offset.Zero
    private var job: Job? = null
    val now get() = off.value + jump

    /** The part is now laid out at [at]. [glide]: whether to travel there. */
    fun placed(at: Offset, glide: Boolean) {
        val was = last; last = at
        if (was == null || was == at) return
        if (glide) go(was - at) else if (now != Offset.Zero) go(Offset.Zero)
    }

    /** Let go [by] away from its place: it travels from there. */
    fun letGo(by: Offset) = go(by)

    private fun go(by: Offset) {
        val from = now + by; jump = from - off.value
        job?.cancel()
        job = scope.launch { off.snapTo(from); jump = Offset.Zero; off.animateTo(Offset.Zero, spring(0.68f, Spring.StiffnessMediumLow)) }
    }
}

internal fun Modifier.glide(g: Glide, on: () -> Boolean) = layout { m, c ->
    val p = m.measure(c)
    layout(p.width, p.height) {
        coordinates?.let { if (it.isAttached) g.placed(it.positionInRoot(), on()) }
        p.placeWithLayer(0, 0) { translationX = g.now.x; translationY = g.now.y }
    }
}
