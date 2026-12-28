package app.ultimate.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import app.ultimate.core.motionOn
import kotlin.math.abs
import kotlinx.coroutines.launch

/** When a card pushed sideways goes, and when it springs back. Pure. */
internal object PutAway {
    /** [x] and [width] in pixels, [speed] in pixels a second, [flick] the speed that is enough on its own. Pushed back the other way at the end, it stays. */
    fun goes(x: Float, speed: Float, width: Float, flick: Float): Boolean = width > 0 && (abs(x) > width * 0.35f && x * speed >= 0f || abs(speed) > flick && x * speed > 0f)
}

/** A push to either side puts this away; [key] is what it is, so the next one starts in its place. */
internal fun Modifier.pushAway(key: Any?, onAway: () -> Unit): Modifier = composed {
    val x = remember(key) { Animatable(0f) }; val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current; val motion = motionOn(); val away by rememberUpdatedState(onAway)
    graphicsLayer { translationX = x.value; rotationZ = x.value / size.width.coerceAtLeast(1f) * 4f; alpha = 1f - (abs(x.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f) }.pointerInput(key) {
        val v = VelocityTracker(); var at = 0f
        fun back() { scope.launch { if (motion) x.animateTo(0f, spring(0.6f, 400f)) else x.snapTo(0f) } }
        detectHorizontalDragGestures(onDragStart = { v.resetTracking(); at = x.value }, onDragCancel = { back() }, onDragEnd = {
            val speed = v.calculateVelocity().x
            if (PutAway.goes(at, speed, size.width.toFloat(), 900 * density)) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); scope.launch { if (motion) x.animateTo(if (at > 0) size.width * 1.15f else -size.width * 1.15f, spring(1f, 700f), speed); away() } }
            else back()
        }) { c, dx -> c.consume(); v.addPosition(c.uptimeMillis, androidx.compose.ui.geometry.Offset(at + dx, 0f)); at += dx; val to = at; scope.launch { x.snapTo(to) } }
    }
}
