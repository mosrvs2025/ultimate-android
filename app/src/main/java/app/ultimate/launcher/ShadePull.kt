package app.ultimate.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import app.ultimate.inbox.NewsGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Pure: whether a let-go shade opens, and what it says. */
object ShadeMath {
    /** [at] is how far it is out (0..1), [from] where the finger found it, [speed] is down in pixels a second. A flick decides; otherwise a third of the way does. */
    fun opens(at: Float, speed: Float, from: Float): Boolean = when {
        speed > FLICK -> true
        speed < -FLICK -> false
        from > 0.5f -> at > 0.82f
        else -> at > 0.3f
    }

    fun line(groups: List<NewsGroup>, hidden: Boolean): String {
        val n = groups.sumOf { it.items.size }
        return when {
            n == 0 -> "All clear. Nothing needs you."
            hidden -> "$n waiting. I'm keeping them to myself."
            groups.size == 1 -> "$n from ${groups[0].app}."
            else -> "$n waiting. The newest is from ${groups.maxBy { it.items[0].at }.app}."
        }
    }

    /** How strong the blur behind is, in a few steps so the window isn't changed on every frame. */
    fun blur(at: Float): Int = (at.coerceIn(0f, 1f) * 5).toInt() * 14

    private const val FLICK = 900f
}

/** How far the shade is out. The finger moves it; let go and it settles by itself. [onGone] runs once it is all the way back up. */
@Stable
class ShadePull(private val scope: CoroutineScope, private val motion: Boolean, private val onGone: () -> Unit) {
    private val anim = Animatable(0f)
    private var job: Job? = null
    private var height = 1f
    private var from = 0f
    private var finger = 0f
    val at: Float get() = anim.value

    fun grab(h: Float) { height = h.coerceAtLeast(1f); from = anim.value; finger = anim.value; job?.cancel() }
    fun by(dy: Float) { finger = (finger + dy / height).coerceIn(0f, 1f); val to = finger; job?.cancel(); job = scope.launch { anim.snapTo(to) } }
    fun release(speed: Float) = if (ShadeMath.opens(finger, speed, from)) open(speed) else close(speed)

    fun open(speed: Float = 0f) { finger = 1f; settle(1f, speed) }
    fun close(speed: Float = 0f) { finger = 0f; settle(0f, speed) }

    private fun settle(to: Float, speed: Float) {
        job?.cancel()
        job = scope.launch {
            if (motion) anim.animateTo(to, spring(if (to == 1f) 0.86f else 1f, Spring.StiffnessMediumLow, 0.001f), speed / height) else anim.snapTo(to)
            if (to == 0f) onGone()
        }
    }

    /** Pushing up past the end of the list lifts the shade itself. */
    val scroll = object : NestedScrollConnection {
        private var lifting = false
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!lifting || source != NestedScrollSource.UserInput) return Offset.Zero
            by(available.y); if (finger >= 1f) lifting = false
            return Offset(0f, available.y)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
            if (!lifting) { lifting = true; grab(height) }
            by(available.y); return Offset(0f, available.y)
        }
        override suspend fun onPreFling(available: Velocity): Velocity {
            if (!lifting) return Velocity.Zero
            lifting = false; release(available.y); return available
        }
    }
    fun sized(h: Float) { height = h.coerceAtLeast(1f) }
}
